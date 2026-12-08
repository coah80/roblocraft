package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;

public abstract class ExactTextType extends RenderType {
    private static final int BUFFER=786432;
    private static ShaderInstance shader;
    private ExactTextType(){super("roblocraft_text",DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,VertexFormat.Mode.QUADS,BUFFER,false,false,()->{},()->{});}
    public static void initialize(){
        CoreShaderRegistrationCallback.EVENT.register(c->c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rendertype_roblocraft_text"),DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,s->shader=s));
    }
    public static GlyphRenderTypes types(AbstractTexture atlas){
        RenderType type=create("roblocraft_text",DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,VertexFormat.Mode.QUADS,BUFFER,false,false,
            CompositeState.builder().setShaderState(new ShaderStateShard(()->shader))
            .setTextureState(new EmptyTextureStateShard(()->{atlas.setFilter(true,false);RenderSystem.setShaderTexture(0,atlas.getId());},()->{}))
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        return new GlyphRenderTypes(type,type,type);
    }
}
