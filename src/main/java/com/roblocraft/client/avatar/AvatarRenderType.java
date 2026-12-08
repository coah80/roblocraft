package com.roblocraft.client.avatar;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;

public final class AvatarRenderType extends RenderType {
    private AvatarRenderType(){super("roblocraft_avatar",com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,1536,true,false,()->{},()->{});}
    /** Fraction of visible texels that are semi-transparent, per texture. */
    private static final Map<ResourceLocation,Float> ALPHA=new HashMap<>(),DYNAMIC_ALPHA=new HashMap<>();
    private static final Map<ResourceLocation,RenderType> CUTOUT=new HashMap<>(),TRANSLUCENT=new HashMap<>(),SMOOTH=new HashMap<>(),SMOOTH_TRANSLUCENT=new HashMap<>();
    private static final Map<ResourceLocation,RenderType> GLOW=new HashMap<>(),PARTICLE=new HashMap<>(),PARTICLE_ADD=new HashMap<>();
    private static final Map<ResourceLocation,RenderType> SMOOTH_CULLED=new HashMap<>(),SMOOTH_TRANSLUCENT_CULLED=new HashMap<>(),GLOW_CULLED=new HashMap<>();
    /** Camera facing particle quads of avatar accessories: alpha blended entity translucent, or additive (the eyes shader) for light emitting particles. */
    public static RenderType particle(ResourceLocation texture,boolean additive){
        return (additive?PARTICLE_ADD:PARTICLE).computeIfAbsent(texture,t->{
            var state=CompositeState.builder().setShaderState(additive?RENDERTYPE_EYES_SHADER:RENDERTYPE_ENTITY_TRANSLUCENT_SHADER).setTextureState(new TextureStateShard(t,false,false))
                .setTransparencyState(additive?ADDITIVE_TRANSPARENCY:TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false);
            return create(additive?"roblocraft_avatar_particle_add":"roblocraft_avatar_particle",com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,1536,false,true,state);
        });
    }
    /** Emissive layer: additive, full bright, triangles. Shader packs treat the eyes shader as a glowing entity (it blooms), without them it is simply drawn unlit. */
    public static RenderType glow(ResourceLocation texture){return glow(texture,false);}
    public static RenderType glow(ResourceLocation texture,boolean cull){
        return (cull?GLOW_CULLED:GLOW).computeIfAbsent(texture,t->{
            var state=CompositeState.builder().setShaderState(RENDERTYPE_EYES_SHADER).setTextureState(new TextureStateShard(t,false,false)).setTransparencyState(ADDITIVE_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).setCullState(cull?CULL:NO_CULL).createCompositeState(false);
            var type=create("roblocraft_avatar_glow",com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,1536,true,false,state);
            com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);return type;
        });
    }
    public static RenderType cutout(ResourceLocation texture){return CUTOUT.computeIfAbsent(texture,t->{var type=RenderType.entityCutoutNoCull(t);com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);return type;});}
    private static final Map<ResourceLocation,RenderType> ADDITIVE=new HashMap<>();
    public static RenderType additive(ResourceLocation texture){return ADDITIVE.computeIfAbsent(texture,t->{
        var state=CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER).setTextureState(new TextureStateShard(t,false,false))
            .setTransparencyState(ADDITIVE_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false);
        var type=create("roblocraft_avatar_additive",com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,1536,false,true,state);
        com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);return type;
    });}
    public static RenderType translucent(ResourceLocation texture){return TRANSLUCENT.computeIfAbsent(texture,t->{var type=RenderType.entityTranslucent(t);com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);return type;});}
    /** Triangle-mode twins of the entity types: Iris overwrites the normals of every quad it sees with the face normal (flat shading), but keeps the vertex normals of triangles, which is what smooth meshes need. */
    public static RenderType smooth(ResourceLocation texture,float alpha){return smooth(texture,alpha,false);}
    public static RenderType smooth(ResourceLocation texture,float alpha,boolean cull){
        boolean translucent=alpha<.999f||blended(texture);
        return (cull?translucent?SMOOTH_TRANSLUCENT_CULLED:SMOOTH_CULLED:translucent?SMOOTH_TRANSLUCENT:SMOOTH).computeIfAbsent(texture,t->{
            var state=CompositeState.builder().setShaderState(translucent?RENDERTYPE_ENTITY_TRANSLUCENT_SHADER:RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER).setTextureState(new TextureStateShard(t,false,false))
                .setTransparencyState(translucent?TRANSLUCENT_TRANSPARENCY:NO_TRANSPARENCY).setCullState(cull?CULL:NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(true);
            var type=create(translucent?"roblocraft_avatar_translucent":"roblocraft_avatar_cutout",com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,1536,true,false,state);
            com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);return type;
        });
    }
    /** Which type a mesh with this texture should use: textures with more than 5% semi-transparent texels (hair cards, glass) keep the sorted quad type, everything else gets smooth normals. */
    public static boolean sortedQuads(ResourceLocation texture){return semi(texture)>SORTED_FRACTION;}
    private static final float SORTED_FRACTION=.05f;
    public static void alpha(ResourceLocation texture,float semi){DYNAMIC_ALPHA.put(texture,semi);}
    public static void forget(ResourceLocation texture){ALPHA.remove(texture);DYNAMIC_ALPHA.remove(texture);CUTOUT.remove(texture);GLOW.remove(texture);GLOW_CULLED.remove(texture);SMOOTH_CULLED.remove(texture);SMOOTH_TRANSLUCENT_CULLED.remove(texture);PARTICLE.remove(texture);PARTICLE_ADD.remove(texture);TRANSLUCENT.remove(texture);SMOOTH.remove(texture);SMOOTH_TRANSLUCENT.remove(texture);}
    public static void reload(){ALPHA.clear();}
    private static boolean blended(ResourceLocation texture){return semi(texture)>0;}
    /** Whether a mesh with this texture and alpha needs the alpha blended type. */
    public static boolean blend(ResourceLocation texture,float alpha){return alpha<.999f||blended(texture);}
    private static float semi(ResourceLocation texture) {
        Float dynamic=DYNAMIC_ALPHA.get(texture);if(dynamic!=null)return dynamic;
        return ALPHA.computeIfAbsent(texture,t->{
            try(var stream=Minecraft.getInstance().getResourceManager().open(ResourceLocation.fromNamespaceAndPath(t.getNamespace(),"textures/"+t.getPath().replaceFirst("^textures/","")));var image=NativeImage.read(stream)) {
                long visible=0,semi=0;for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int a=image.getPixelRGBA(x,y)>>>24;if(a>0){visible++;if(a<255)semi++;}}
                return visible==0?0f:(float)semi/visible;
            }catch(java.io.IOException ignored) {}
            return 0f;
        });
    }
    public static RenderType texture(ResourceLocation texture,float alpha) {
        return alpha<.999f||blended(texture)?translucent(texture):cutout(texture);
    }
}
