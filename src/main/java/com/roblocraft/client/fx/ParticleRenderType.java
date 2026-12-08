package com.roblocraft.client.fx;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import java.util.*;

public abstract class ParticleRenderType extends RenderType {
    private static ShaderInstance shader;
    private static final float[] MODULATE={1,1,1,1};
    private static final Map<EmitterSettings.Appearance,RenderType> TYPES=new HashMap<>();
    public static void modulate(float r,float g,float b,float a){MODULATE[0]=r;MODULATE[1]=g;MODULATE[2]=b;MODULATE[3]=a;}
    private ParticleRenderType(){super("fx",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,65536,false,false,()->{},()->{});}
    public static ResourceLocation texture(String name){return ResourceLocation.fromNamespaceAndPath("roblocraft","textures/fx/"+name+".png");}
    public static void initialize(){CoreShaderRegistrationCallback.EVENT.register(c->c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rendertype_roblocraft_particle"),DefaultVertexFormat.NEW_ENTITY,s->{shader=s;TYPES.clear();}));}
    public static ShaderInstance shader(){return shader;}
    public static RenderType type(EmitterSettings.Appearance a){
        return TYPES.computeIfAbsent(a,key->create("roblocraft_particle",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,65536,false,false,
            CompositeState.builder().setShaderState(new ShaderStateShard(()->{
                shader.getUniform("SoftParticles").set(com.roblocraft.client.ui.UiConfig.softParticles?1f:0f);shader.getUniform("ParticleMode").set(a.shader().ordinal());shader.getUniform("BlendRatio").set(a.ratio());
                shader.getUniform("ModulateColor").set(MODULATE[0],MODULATE[1],MODULATE[2],MODULATE[3]);shader.getUniform("ZOffset").set(a.z()*ParticleEmitter.STUD);
                return shader;
            })).setTextureState(MultiTextureStateShard.builder().add(texture(a.main()),true,false).add(texture(a.color()),true,false).add(texture(a.alpha()),true,false).build())
            .setTransparencyState(new TransparencyStateShard("rbx_"+a.blend(),()->{
                for(int unit=1;unit<=2;unit++){RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0+unit);RenderSystem.bindTexture(net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(texture(unit==1?a.color():a.alpha())).getId());org.lwjgl.opengl.GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);org.lwjgl.opengl.GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);}RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
                RenderSystem.enableBlend();int src=switch(a.blend()){case ALPHA,ALPHA_ONE->GL11.GL_SRC_ALPHA;case MODULATE->GL11.GL_DST_COLOR;default->GL11.GL_ONE;};
                int dst=switch(a.blend()){case ADDITIVE,ALPHA_ONE->GL11.GL_ONE;case MODULATE->GL11.GL_ZERO;default->GL11.GL_ONE_MINUS_SRC_ALPHA;};
                RenderSystem.blendFunc(src,dst);
            },()->{RenderSystem.disableBlend();RenderSystem.defaultBlendFunc();}))
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).setDepthTestState(LEQUAL_DEPTH_TEST).createCompositeState(false)));
    }
}
