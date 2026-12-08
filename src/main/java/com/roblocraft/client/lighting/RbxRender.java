package com.roblocraft.client.lighting;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import com.roblocraft.client.PartMaterials;
import java.util.*;

/**
 * Draws Roblox things with the 2016 shader (shaders/core/rbx_part) instead of the vanilla entity shader.
 * Without a shader pack the geometry goes through the normal entity buffers. With a pack, Iris would light and tone map it like any entity,
 * so the geometry is collected here and drawn once Iris has finished compositing the frame (the same moment the particles are drawn),
 * and the pack only ever sees the shadow caster copy of it.
 */
public final class RbxRender extends RenderType {
    public enum Mode {
        /** Not in the world (inventory, previews): vanilla entity types and the old flat tint. */
        LEGACY,
        /** Shader pack off: rbx_part runs in the entity pass. */
        INLINE,
        DEFERRED,
        NATIVE,
        /** Shader pack shadow pass: vanilla entity types so the pack gets a caster. */
        SHADOW,
        /** Inventory and avatar previews: rbx_part with the fixed 2016 daytime light instead of the world's. */
        GUI
    }
    public static final ResourceLocation ENVIRONMENT=ResourceLocation.fromNamespaceAndPath("roblocraft","textures/fx/environment.png");
    /** What the draw that is being recorded right now should do; refreshed by every entry point that writes vertices (cheap, once per mesh or part). */
    public static Mode current=Mode.LEGACY;
    private static ShaderInstance shader,depthShader,beamShader;
    private static final Map<ResourceLocation,RenderType> BEAMS=new HashMap<>();
    private static boolean inWorld;
    private static int materialSpecular=102,materialPower=9;
    private static boolean materialEmissive,materialGlass;
    public static void glass(boolean value){materialGlass=value;}
    private static boolean materialDecal;
    public static void decal(boolean value){materialDecal=value;}
    private static PartMaterials.Maps materialMaps;
    private static final float SURFACE_ALPHA_CUT=.05f,SMOOTH_ROUGHNESS=.089f+.911f*102f/255f,COLOR_MAP_GAIN=.976f;
    private static boolean materialLinear;
    private static boolean materialFilter;
    public static void filtered(boolean value){materialFilter=value;}
    private static int materialFlatRough=-1,materialFlatMetal;
    private static boolean materialTexOpaque;
    public static void flatMaterial(int rough,int metal,boolean opaqueTexture){materialFlatRough=rough;materialFlatMetal=metal;materialTexOpaque=opaqueTexture;materialFilter=true;materialEmissive=false;materialGlass=false;}
    private static float materialExposure=1,frameExposure=1;
    private static float materialUv=1;
    private static float materialNormal=1;
    public static void normalStrength(float value){materialNormal=value;}
    public static String maps(){return String.format(java.util.Locale.ROOT,"linear=%b maps=%s normal=%.3f exposure=%.3f",materialLinear,materialMaps==null?"none":materialMaps.key,materialNormal,materialExposure);}
    private static final int[] MATERIAL_SPEC=materialSpecs();
    private static final boolean MATERIAL_CACHE=!Boolean.getBoolean("roblocraft.render.materialAlloc");
    private static int[] materialSpecs(){var materials=com.roblocraft.physics.Material.values();int[] result=new int[materials.length];for(var material:materials){var spec=specular(material);result[material.ordinal()]=spec[0]<<16|spec[1];}return result;}
    /** Set around draws that must go through the vanilla entity types even while rbx_part is active (emissive things under a shader pack, so the pack makes them glow). */
    private static boolean vanillaDraw;
    private static final Map<Key,RenderType> TYPES=new HashMap<>();
    private static final IdentityHashMap<RenderType,Integer> RBX=new IdentityHashMap<>();
    private static int sceneColor,sceneDepth,sceneWidth,sceneHeight;
    private static boolean sceneFresh,occlusionFresh;
    private static int occlusionDepth,occlusionWidth,occlusionHeight;
    private static final Deferred DEFERRED=new Deferred();
    private static final Matrix4f VIEW=new Matrix4f(),PROJECTION=new Matrix4f();
    private static final float[] FOG=new float[4];
    private static float fogStart,fogEnd;
    private static com.mojang.blaze3d.shaders.FogShape fogShape;
    private static boolean captured;
    private static ThreadLocal<Boolean> irisSkipExtension;
    private static java.lang.reflect.Field irisExtendedFormat;
    private static boolean irisChecked;
    /** Shader pack water: the tint of things seen through a translucent surface, the haze colour and density under water, and the main depth texture that tells which pixels are covered. */
    private static final float[] cover={1,1,1,0},haze={0,0,0,0};
    private static int coverDepth;
    private record Key(ResourceLocation texture,PartMaterials.Maps maps,int mapUv,boolean linear,boolean translucent,VertexFormat.Mode mode,int specular,int power,int reflect,boolean emissive,boolean gui,boolean blend,boolean cull,boolean filter,boolean glass,boolean decal,int flatRough,int flatMetal,boolean texOpaque) {}
    private static final TransparencyStateShard PLACE_TRANSLUCENT=new TransparencyStateShard("roblocraft_place_translucent",()->{
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA);
        org.lwjgl.opengl.GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD,GL14.GL_MIN);
    },()->{
        GL14.glBlendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });
    private static final TransparencyStateShard PLACE_BEAM=new TransparencyStateShard("roblocraft_place_beam",()->{
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
    },()->{
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });
    private RbxRender(){super("roblocraft_rbx",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.TRIANGLES,1536,true,false,()->{},()->{});}
    public static void initialize() {
        CoreShaderRegistrationCallback.EVENT.register(c->{
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_part"),DefaultVertexFormat.NEW_ENTITY,s->{shader=s;bindUniforms(s);TYPES.clear();BEAMS.clear();RBX.clear();PREPASS.clear();generation++;});
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_depth"),DefaultVertexFormat.POSITION,s->depthShader=s);
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_terrain"),DefaultVertexFormat.NEW_ENTITY,s->terrainShader=s);
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_water"),DefaultVertexFormat.NEW_ENTITY,s->waterShader=s);
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_grass"),DefaultVertexFormat.NEW_ENTITY,s->grassShader=s);
            c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","rbx_beam"),DefaultVertexFormat.NEW_ENTITY,s->{beamShader=s;BEAMS.clear();});
        });
        WorldRenderEvents.START.register(c->{inWorld=true;captured=false;sceneFresh=false;occlusionFresh=false;behindFresh=false;frameUploadId++;});
        com.roblocraft.client.terrain.TerrainRender.initialize();
        WorldRenderEvents.AFTER_TRANSLUCENT.register(c->{if(!com.roblocraft.client.avatar.VertexLighting.shadowPass())capture();});
    }
    public static int generation;
    public static int signature(){return current.ordinal()|(blend()?16:0)|(com.roblocraft.client.avatar.VertexLighting.cullBack?32:0)|(vanillaDraw?64:0)|(materialLinear?128:0)|generation<<8|(PartMaterials.version()&255)<<24;}
    static boolean blend(){return RbxLighting.blendEnabled();}
    public static boolean ready(){return shader!=null;}
    private static net.minecraft.client.renderer.ShaderInstance terrainShader,waterShader,grassShader;
    public static net.minecraft.client.renderer.ShaderInstance grassShader(){return grassShader;}
    public static net.minecraft.client.renderer.ShaderInstance waterShader(){return waterShader;}
    public static int sceneColorTexture(){copyScene();return sceneColor;}
    public static int sceneDepthTexture(){copyScene();return sceneDepth;}
    public static void sceneChanged(){sceneFresh=false;}
    public static net.minecraft.client.renderer.ShaderInstance terrainShader(){return terrainShader;}
    public static void placeUniforms(net.minecraft.client.renderer.ShaderInstance target){
        RbxLighting.upload(target,false,false);
        target.safeGetUniform("RbxMatExposure").set(frameExposure);
        com.roblocraft.client.PartShadows.upload(target);
        RbxLights.uniforms(target);
        com.roblocraft.client.PartSkylight.uniforms(target);
    }
    public static void enterWorld(){inWorld=true;}
    public static boolean beamsReady(){return beamShader!=null;}
    public static VertexConsumer beamBuffer(ResourceLocation texture){return DEFERRED.buffer(BEAMS.computeIfAbsent(texture,RbxRender::createBeam));}
    private static RenderType createBeam(ResourceLocation texture){
        var manager=Minecraft.getInstance().getTextureManager();
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(manager.getTexture(texture).getId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_MAX_LEVEL,1000);
        GL11.glTexParameterf(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_MAX_LOD,1000f);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        var state=CompositeState.builder().setShaderState(new ShaderStateShard(()->{
            RbxLighting.upload(beamShader,false,false);
            beamShader.safeGetUniform("RbxMatExposure").set(frameExposure);
            com.roblocraft.client.PartShadows.upload(beamShader);
            com.roblocraft.client.PartSkylight.uniforms(beamShader);
            RenderSystem.setShaderTexture(1,com.roblocraft.client.PartShadows.texture());
            return beamShader;
        })).setTextureState(new TextureStateShard(texture,true,true)).setTransparencyState(PLACE_BEAM).setCullState(NO_CULL).setLightmapState(NO_LIGHTMAP).setOverlayState(NO_OVERLAY).setWriteMaskState(COLOR_WRITE).createCompositeState(false);
        var type=create("roblocraft_rbx_beam",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,1536,false,false,state);
        RBX.put(type,3);
        return type;
    }
    public static Mode refresh(){return current=detect();}
    public static boolean lit(){return !vanillaDraw&&(current==Mode.INLINE||current==Mode.DEFERRED||current==Mode.GUI);}
    /** While on, {@link #lit()} is false: the draws in between use the vanilla entity types and vertex format words. */
    public static void vanilla(boolean on){vanillaDraw=on;}
    /** Whether the pack composites the frame after rbx_part would draw, so only the vanilla types can bloom: emissive things (Neon, glow layers) are left to it. */
    public static boolean packGlow(){return !com.roblocraft.luau.client.VisualLighting.placeMaterials()&&(current==Mode.DEFERRED||current==Mode.SHADOW||current==Mode.NATIVE);}
    /** UV1 of a vertex: rbx_part does not use the overlay texture, so the vanilla overlay word is only written for the vanilla types. */
    public static int overlay(){return lit()?0:net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;}
    /**
     * UV1 of a brick face vertex: the face size in 1/16 stud (width in the low half, height in the high half). A negative height marks a studded face whose UV0 counts 2 stud tiles;
     * otherwise UV0 runs 0 to 1 over the face. rbx_part turns it into the distance to the nearest edge for the 2016 brick outline. Zero means no outline.
     */
    public static int brickOverlay(float studsWide,float studsHigh,boolean tiled) {
        int w=Math.clamp(Math.round(studsWide*16),1,32767),h=Math.clamp(Math.round(studsHigh*16),1,32767);
        return (w&0xffff)|((tiled?-h:h)&0xffff)<<16;
    }
    /** Adds the sun visibility through the blocks at this point to a packed light (see SunShade); only for the world draws, the previews have no sun to shade. */
    public static int shade(int light,net.minecraft.world.level.Level level,double x,double y,double z) {
        return !vanillaDraw&&(current==Mode.INLINE||current==Mode.DEFERRED)&&level!=null?SunShade.apply(light,level,x,y,z):light;
    }
    public static int unshade(int light){return light&0x00ffffff;}
    public static void material(com.roblocraft.physics.Material material) {
        if(MATERIAL_CACHE){int spec=MATERIAL_SPEC[material.ordinal()];materialSpecular=spec>>>16;materialPower=spec&65535;}
        else{int[] spec=specular(material);materialSpecular=spec[0];materialPower=spec[1];}
        materialEmissive=material==com.roblocraft.physics.Material.Neon;
        materialGlass=material==com.roblocraft.physics.Material.Glass;
    }
    /** SurfaceAppearance roughness and metalness (the means over the maps, see Pbr): the sun highlight gets brighter and tighter with gloss, from Plastic (0.4, 9) up to Metal-like (0.9, 120). */
    public static void pbr(float gloss,float metalness) {
        if(gloss<=0&&metalness<=0)return;
        float scale=.5f+1.7f*Math.max(gloss,metalness*.6f),tight=Math.clamp(Math.max(gloss,metalness*.6f),0,1);
        materialSpecular=Math.min(255,Math.round(102*scale/8f)*8);materialPower=Math.round((9+111*tight)/4f)*4;
    }
    public static void resetMaterial(){materialSpecular=102;materialPower=9;materialEmissive=false;materialGlass=false;}
    public static void materialMaps(PartMaterials.Maps maps,float exposure){materialMaps=maps;materialExposure=exposure;materialUv=maps!=null?maps.uvScale:1;}
    public static void materialMaps(PartMaterials.Maps maps,float exposure,float uv){materialMaps=maps;materialExposure=exposure;materialUv=uv;}
    public static void linear(boolean value){materialLinear=value;}
    public static boolean linearShaded(){return materialLinear;}
    public static PartMaterials.Maps materialMaps(){return materialMaps;}
    public static boolean materialShaded(){return materialMaps!=null;}
    public static void resetMaps(){materialMaps=null;materialExposure=1;materialLinear=false;materialFilter=false;materialGlass=false;materialDecal=false;materialFlatRough=-1;materialFlatMetal=0;materialTexOpaque=false;}
    public static RenderType partType(ResourceLocation texture,boolean translucent,VertexFormat.Mode mode,float reflectance) {
        return type(texture,translucent,mode,materialSpecular,materialPower,reflectance,materialEmissive);
    }
    public static RenderType blockType(ResourceLocation texture,boolean translucent,VertexFormat.Mode mode,float reflectance) {
        boolean outer=com.roblocraft.client.avatar.VertexLighting.cullBack;
        com.roblocraft.client.avatar.VertexLighting.cullBack=outer||com.roblocraft.luau.client.VisualLighting.placeMaterials();
        try{return partType(texture,translucent,mode,reflectance);}
        finally{com.roblocraft.client.avatar.VertexLighting.cullBack=outer;}
    }
    /** Same, with the emissive flag forced on (Neon avatar meshes). */
    public static RenderType partType(ResourceLocation texture,boolean translucent,VertexFormat.Mode mode,float reflectance,boolean emissive) {
        return type(texture,translucent,mode,materialSpecular,materialPower,reflectance,emissive||materialEmissive);
    }
    /** MaterialGenerator.cpp getSpecular: Extra.g (intensity out of 255) and Extra.b (power). Materials added after 2016 borrow the closest 2016 one. */
    public static int[] specular(com.roblocraft.physics.Material material) {
        return switch(material) {
            case Plastic->new int[]{102,9};
            case SmoothPlastic,Neon,Glass->new int[]{191,81};
            case Wood->new int[]{64,32};
            case WoodPlanks->new int[]{71,53};
            case Marble->new int[]{179,54};
            case Slate,Rock,Basalt->new int[]{36,20};
            case Concrete->new int[]{38,22};
            case Granite->new int[]{48,24};
            case Brick->new int[]{33,44};
            case Pebble,Ground->new int[]{18,22};
            case Cobblestone->new int[]{54,22};
            case CorrodedMetal->new int[]{89,103};
            case DiamondPlate->new int[]{230,160};
            case Foil->new int[]{238,240};
            case Metal->new int[]{204,120};
            case Grass->new int[]{43,18};
            case Sand,Sandstone,Mud->new int[]{18,6};
            case Fabric,Snow->new int[]{8,16};
            case Ice,Water->new int[]{255,190};
        };
    }
    public static boolean packNative(){return com.roblocraft.client.avatar.AvatarConfig.blendedLighting&&!com.roblocraft.luau.client.VisualLighting.placeMaterials();}
    public static Mode detect() {
        if(shader==null)return Mode.LEGACY;
        if(!inWorld||com.roblocraft.client.avatar.VertexLighting.preview)return com.roblocraft.client.avatar.VertexLighting.preview||com.roblocraft.client.avatar.AvatarClient.inventoryDraw()?Mode.GUI:Mode.LEGACY;
        if(com.roblocraft.client.avatar.VertexLighting.shaderPackInUse())return com.roblocraft.client.avatar.VertexLighting.shadowPass()?Mode.SHADOW:packNative()?Mode.NATIVE:Mode.DEFERRED;
        return Mode.INLINE;
    }
    /** The rbx_part type for this texture and material; specular is the Roblox Extra.g/Extra.b pair (MaterialGenerator::getSpecular, 0..255 and the power). */
    public static RenderType type(ResourceLocation texture,boolean translucent,VertexFormat.Mode mode,int specular,int power,float reflectance,boolean emissive) {
        var key=new Key(texture,materialMaps,Math.round(materialUv*1000),materialLinear,translucent,mode,specular,power,Math.round(reflectance*100),emissive,current==Mode.GUI,current==Mode.INLINE&&blend(),com.roblocraft.client.avatar.VertexLighting.cullBack,materialMaps!=null||materialFilter,materialGlass&&materialLinear&&translucent&&!emissive&&current!=Mode.GUI,materialDecal,materialFlatRough,materialFlatMetal,materialTexOpaque);
        return TYPES.computeIfAbsent(key,RbxRender::create);
    }
    /** Plastic.hlsl and default.hlsl read the stud atlas as albedo = colour * (r * 2): a mid grey texel of 128 leaves the colour alone. */
    private static boolean studAtlas(ResourceLocation texture){
        String path=texture.getPath();
        return path.endsWith("part_studs.png")||path.endsWith("part_inlets.png")||path.endsWith("surface_studs.png")||path.endsWith("surface_inlets.png")||path.endsWith("surface_weld.png")||path.endsWith("surface_glue.png")||path.endsWith("surface_universal.png");
    }
    private static com.mojang.blaze3d.shaders.AbstractUniform uSpec,uReflect,uEmissive,uStuds,uCover,uHaze,uMatOn,uMatNormal,uMatRough,uMatMetal,uTexOpaque,uMatExposure,uMapGain,uLinear,uMark,uSolid,uGlass,uScreen,uMatUv,uPlastic,uOrganic,uFar,uSurface,uSurfaceTint,uSurfaceGlow,uAlphaCut;
    private static int frameUploadId,uploadedId=-1;
    private static boolean uploadedGui,uploadedBlend,uploadedLinear;
    private static void bindUniforms(ShaderInstance s) {
        uSpec=s.safeGetUniform("RbxSpec");uReflect=s.safeGetUniform("RbxReflect");uEmissive=s.safeGetUniform("RbxEmissive");uStuds=s.safeGetUniform("RbxStuds");
        uCover=s.safeGetUniform("RbxCover");uHaze=s.safeGetUniform("RbxHaze");uMatOn=s.safeGetUniform("RbxMatOn");uMatNormal=s.safeGetUniform("RbxMatNormal");
        uMatRough=s.safeGetUniform("RbxMatRough");uMatMetal=s.safeGetUniform("RbxMatMetal");uTexOpaque=s.safeGetUniform("RbxTexOpaque");uMatExposure=s.safeGetUniform("RbxMatExposure");
        uMapGain=s.safeGetUniform("RbxMapGain");uLinear=s.safeGetUniform("RbxLinear");uMark=s.safeGetUniform("RbxMark");uSolid=s.safeGetUniform("RbxSolid");
        uGlass=s.safeGetUniform("RbxGlass");uScreen=s.safeGetUniform("RbxScreen");uMatUv=s.safeGetUniform("RbxMatUv");uPlastic=s.safeGetUniform("RbxPlastic");
        uOrganic=s.safeGetUniform("RbxOrganic");uFar=s.safeGetUniform("RbxFar");uSurface=s.safeGetUniform("RbxSurface");uSurfaceTint=s.safeGetUniform("RbxSurfaceTint");
        uSurfaceGlow=s.safeGetUniform("RbxSurfaceGlow");uAlphaCut=s.safeGetUniform("RbxAlphaCut");
        uploadedId=-1;
    }
    private static RenderType create(Key key) {
        boolean studs=studAtlas(key.texture);
        var state=CompositeState.builder().setShaderState(new ShaderStateShard(()->{
            if(uploadedId!=frameUploadId||uploadedGui!=key.gui||uploadedBlend!=key.blend||uploadedLinear!=key.linear){
                uploadedId=frameUploadId;uploadedGui=key.gui;uploadedBlend=key.blend;uploadedLinear=key.linear;
                RbxLighting.upload(shader,key.gui,key.blend);
                uCover.set(cover[0],cover[1],cover[2],cover[3]);
                uHaze.set(haze[0],haze[1],haze[2],haze[3]);
                uMatExposure.set(frameExposure);
                if(key.linear)com.roblocraft.client.PartShadows.upload(shader);
                RbxLights.uniforms(shader);
                RbxLights.upload();
                com.roblocraft.client.PartSkylight.uniforms(shader);
            }
            uSpec.set(key.specular/255f,(float)key.power);
            uReflect.set(key.reflect/100f);
            uEmissive.set(key.emissive?1f:0f);
            uStuds.set(studs?1f:0f);
            boolean maps=key.maps!=null&&key.maps.ready;
            uMatOn.set(maps?1f:0f);
            uMatNormal.set(materialNormal);
            uMatRough.set(maps?key.maps.roughness:key.flatRough>=0?.089f+.911f*key.flatRough/255f:key.power<20?.59f:SMOOTH_ROUGHNESS);
            uMatMetal.set(maps?key.maps.metalness:key.flatRough>=0?key.flatMetal/255f:0f);
            uTexOpaque.set(key.texOpaque||maps&&key.maps.lenient&&key.maps.surfaceMode==0?1f:0f);
            uMapGain.set(maps&&key.maps.colorGain()?COLOR_MAP_GAIN:1f);
            uLinear.set(key.linear?1f:0f);
            uMark.set(key.linear&&!key.gui?1f:0f);
            uSolid.set(key.linear&&!key.gui&&(!key.translucent||key.glass)?1f:0f);
            uGlass.set(key.glass?1f:0f);
            if(key.glass){
                copyScene();
                var main=Minecraft.getInstance().getMainRenderTarget();
                uScreen.set((float)main.viewWidth,(float)main.viewHeight);
                RenderSystem.setShaderTexture(9,sceneColor);RenderSystem.setShaderTexture(10,sceneDepth);
            }
            uMatUv.set(key.mapUv/1000f);
            uPlastic.set(maps&&key.maps.detail!=null?key.maps.detailTile:0f);
            if(maps)RenderSystem.setShaderTexture(5,key.maps.surface);
            if(key.maps!=null&&key.maps.detail!=null)RenderSystem.setShaderTexture(11,key.maps.detail);
            var noiseMap=maps&&key.maps.organic?PartMaterials.noise():null;
            uOrganic.set(noiseMap!=null?1f:0f);
            uFar.set(maps?key.maps.farTile:0f,maps?key.maps.farReach:1f);
            if(noiseMap!=null)RenderSystem.setShaderTexture(11,noiseMap);
            boolean surfaceOn=maps&&key.maps.surfaceMode>0;
            uSurface.set(surfaceOn?(float)key.maps.surfaceMode:0f);
            uSurfaceTint.set(surfaceOn?key.maps.tint[0]:1f,surfaceOn?key.maps.tint[1]:1f,surfaceOn?key.maps.tint[2]:1f);
            boolean glowOn=surfaceOn&&key.maps.glow!=null;
            uSurfaceGlow.set(glowOn?key.maps.glowColor[0]:0f,glowOn?key.maps.glowColor[1]:0f,glowOn?key.maps.glowColor[2]:0f);
            uAlphaCut.set(surfaceOn&&key.maps.surfaceMode==PartMaterials.SURFACE_TRANSPARENCY?SURFACE_ALPHA_CUT:0f);
            if(glowOn)RenderSystem.setShaderTexture(11,key.maps.glow);
            if(key.linear){RenderSystem.setShaderTexture(6,PlaceLight.environment());RenderSystem.setShaderTexture(7,PlaceLight.brdf());RenderSystem.setShaderTexture(8,com.roblocraft.client.PartShadows.texture());}
            if(!key.blend)RenderSystem.setShaderTexture(2,coverDepth);
            return shader;
        })).setTextureState(key.filter?new TextureStateShard(key.texture,true,true):key.reflect>0?MultiTextureStateShard.builder().add(key.texture,false,false).add(ENVIRONMENT,false,false).build():new TextureStateShard(key.texture,false,false))
            .setTransparencyState(!key.translucent||key.glass?NO_TRANSPARENCY:key.linear&&!key.gui?PLACE_TRANSLUCENT:TRANSLUCENT_TRANSPARENCY).setCullState(key.cull?CULL:NO_CULL).setLightmapState(key.blend?LIGHTMAP:NO_LIGHTMAP).setOverlayState(NO_OVERLAY).setLayeringState(key.decal?POLYGON_OFFSET_LAYERING:NO_LAYERING).createCompositeState(true);
        var type=create("roblocraft_rbx"+(key.translucent?"_translucent":"")+(key.blend?"_blend":"")+(key.cull?"_cull":""),DefaultVertexFormat.NEW_ENTITY,key.mode,1536,true,key.translucent&&key.mode==VertexFormat.Mode.QUADS,state);
        com.roblocraft.client.PartRenderBatch.INSTANCE.track(type);RBX.put(type,key.glass?1:key.translucent?2:0);
        boolean alphaCut=key.maps!=null&&key.maps.surfaceMode==PartMaterials.SURFACE_TRANSPARENCY;
        boolean solidOpaque=!key.translucent&&!key.glass&&!key.decal&&!alphaCut&&(key.texOpaque||key.maps!=null&&key.maps.ready);
        PREPASS.put(type,solidOpaque?(key.cull?2:1):0);
        if(key.decal)DECAL_TYPES.add(type);
        return type;
    }
    private static final IdentityHashMap<RenderType,Integer> PREPASS=new IdentityHashMap<>();
    public static int opaquePrepass(RenderType type){return PREPASS.getOrDefault(type,0);}
    private static final java.util.Set<RenderType> DECAL_TYPES=java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private static int drawOrder(RenderType type){return RBX.get(type)*2-(DECAL_TYPES.contains(type)?1:0);}
    public static boolean opaque(RenderType type){Integer rank=RBX.get(type);return rank!=null&&rank==0;}
    public static boolean translucent(RenderType type){Integer rank=RBX.get(type);return rank!=null&&rank==2;}
    /** Where vertices for this type go: the entity buffers, or the queue that is drawn after Iris. */
    public static VertexConsumer buffer(net.minecraft.client.renderer.MultiBufferSource buffers,RenderType type) {
        if(com.roblocraft.client.StaticParts.building())return buffers.getBuffer(type);
        if(DEFERRED.queueing(type))return DEFERRED.buffer(type);
        return com.roblocraft.client.PartRenderBatch.INSTANCE.getBuffer(buffers,type);
    }
    private static int hdrColor,hdrWidth,hdrHeight;
    public static boolean hdrTarget(){return hdrColor!=0;}
    public static void storeColor(int texture,int width,int height,boolean hdr) {
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(texture);
        if(hdr)GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,org.lwjgl.opengl.GL30.GL_RGBA16F,width,height,0,GL11.GL_RGBA,GL11.GL_FLOAT,(java.nio.ByteBuffer)null);
        else GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,width,height,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,(java.nio.ByteBuffer)null);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(0);
    }
    public static void prepareTarget() {
        frameExposure=com.roblocraft.luau.client.VisualLighting.exposure();
        var mc=Minecraft.getInstance();
        var main=mc.getMainRenderTarget();
        boolean want=mc.level!=null&&com.roblocraft.luau.client.VisualLighting.placeMaterials();
        int id=main.getColorTextureId();
        boolean have=hdrColor==id&&hdrWidth==main.width&&hdrHeight==main.height;
        if(want==have)return;
        storeColor(id,main.width,main.height,want);
        hdrColor=want?id:0;hdrWidth=main.width;hdrHeight=main.height;
    }
    public static int occlusionDepth(int fallback){return occlusionFresh?occlusionDepth:fallback;}
    public static boolean behindFresh(){return behindFresh;}
    private static boolean behindFresh,separateDepth;
    public static boolean useOpaqueDepth(com.mojang.blaze3d.pipeline.RenderTarget main){
        if(!behindFresh)return false;
        PlacePost.bindBehindDepth(main.getColorTextureId());
        return true;
    }
    public static boolean writeOpaqueDepth(int buffer,int w,int h){
        if(!behindFresh)return false;
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),test=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int func=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        GL11.glEnable(GL11.GL_DEPTH_TEST);GL11.glDepthFunc(GL11.GL_ALWAYS);GL11.glDepthMask(true);GL11.glColorMask(false,false,false,false);
        PlacePost.writeBehindDepth(buffer,w,h);
        GL11.glColorMask(true,true,true,true);GL11.glDepthMask(mask);GL11.glDepthFunc(func);
        if(!test)GL11.glDisable(GL11.GL_DEPTH_TEST);
        if(blend)GL11.glEnable(GL11.GL_BLEND);
        return true;
    }
    private static void captureBehind() {
        var main=Minecraft.getInstance().getMainRenderTarget();
        int buffer=GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if(!com.roblocraft.luau.client.VisualLighting.placeMaterials()||!PlacePost.prepare(main.width,main.height)){GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,buffer);return;}
        boolean mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.disableBlend();RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_ALWAYS);GL11.glDepthMask(true);RenderSystem.disableCull();
        PlacePost.captureBehind(main.getColorTextureId(),separateDepth?OpaqueDepth.privateTexture:main.getDepthTextureId(),PROJECTION.m22(),PROJECTION.m32());
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,buffer);
        RenderSystem.viewport(0,0,main.viewWidth,main.viewHeight);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);GL11.glDepthMask(mask);
        behindFresh=true;
    }
    private static void beforeTranslucent() {
        if(com.roblocraft.client.terrain.TerrainRender.hasGrass()){
            com.roblocraft.client.terrain.TerrainRender.drawGrass(true);
            copyOcclusionDepth();
            com.roblocraft.client.terrain.TerrainRender.drawGrass(false);
            sceneFresh=false;
        }
        com.roblocraft.client.terrain.TerrainRender.drawWater();
    }
    private static void copyOcclusionDepth() {
        var main=Minecraft.getInstance().getMainRenderTarget();
        int w=main.width,h=main.height;
        if(occlusionDepth==0)occlusionDepth=GL11.glGenTextures();
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(occlusionDepth);
        if(w!=occlusionWidth||h!=occlusionHeight) {
            occlusionWidth=w;occlusionHeight=h;
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL14.GL_DEPTH_COMPONENT24,w,h,0,GL11.GL_DEPTH_COMPONENT,GL11.GL_UNSIGNED_INT,(java.nio.ByteBuffer)null);
            sceneParameters(GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL14.GL_TEXTURE_COMPARE_MODE,GL11.GL_NONE);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,w,h);
        occlusionFresh=true;
    }
    private static void copyScene() {
        if(sceneFresh)return;
        sceneFresh=true;
        var main=Minecraft.getInstance().getMainRenderTarget();
        int w=main.width,h=main.height;
        if(sceneColor==0){sceneColor=GL11.glGenTextures();sceneDepth=GL11.glGenTextures();}
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        if(w!=sceneWidth||h!=sceneHeight) {
            sceneWidth=w;sceneHeight=h;
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(sceneColor);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,org.lwjgl.opengl.GL30.GL_RGBA16F,w,h,0,GL11.GL_RGBA,GL11.GL_FLOAT,(java.nio.ByteBuffer)null);
            sceneParameters(GL11.GL_LINEAR);
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(sceneDepth);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL14.GL_DEPTH_COMPONENT24,w,h,0,GL11.GL_DEPTH_COMPONENT,GL11.GL_UNSIGNED_INT,(java.nio.ByteBuffer)null);
            sceneParameters(GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL14.GL_TEXTURE_COMPARE_MODE,GL11.GL_NONE);
        }
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(sceneColor);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,w,h);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(sceneDepth);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,0,0,w,h);
    }
    private static void sceneParameters(int filter) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,filter);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
    }
    private static void capture() {
        var mode=detect();
        if(mode!=Mode.DEFERRED&&mode!=Mode.INLINE)return;
        VIEW.set(RenderSystem.getModelViewMatrix());PROJECTION.set(RenderSystem.getProjectionMatrix());
        fogStart=RenderSystem.getShaderFogStart();fogEnd=RenderSystem.getShaderFogEnd();fogShape=RenderSystem.getShaderFogShape();
        System.arraycopy(RenderSystem.getShaderFogColor(),0,FOG,0,4);
        captured=true;
    }
    /** Called right after LevelRenderer.renderLevel returns, so Iris has composited and the main target holds the finished frame and its depth. */
    public static void drawAfterIris() {
        inWorld=false;
        boolean statics=com.roblocraft.client.StaticParts.pendingDeferred()||com.roblocraft.client.MeshInstances.pendingDeferred()||com.roblocraft.client.MeshInstances.translucentPending();
        if(!DEFERRED.any()&&!statics&&!com.roblocraft.client.terrain.TerrainRender.pending())return;
        if(!captured){DEFERRED.discard();return;}
        boolean pack=com.roblocraft.client.avatar.VertexLighting.shaderPackInUse();
        captured=false;
        var main=Minecraft.getInstance().getMainRenderTarget();
        RenderSystem.backupProjectionMatrix();
        var model=RenderSystem.getModelViewStack();model.pushMatrix();
        float start=RenderSystem.getShaderFogStart(),end=RenderSystem.getShaderFogEnd();
        var shape=RenderSystem.getShaderFogShape();var color=RenderSystem.getShaderFogColor();
        float cr=color[0],cg=color[1],cb=color[2],ca=color[3];
        boolean depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        if(pack)water(main);
        frameUploadId++;
        int opaque=pack?OpaqueDepth.texture():0;
        boolean separate=opaque!=0&&OpaqueDepth.prepare(main,opaque);
        separateDepth=separate;
        if(!separate)main.bindWrite(true);
        RenderSystem.viewport(0,0,main.viewWidth,main.viewHeight);
        model.set(VIEW);RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(PROJECTION,VertexSorting.DISTANCE_TO_ORIGIN);
        // The pack lights, fogs and tints its own world; vanilla fog would only add a second, different haze (and a black one underwater), so the Roblox things get none.
        RenderSystem.setShaderFogStart(1e9f);RenderSystem.setShaderFogEnd(2e9f);RenderSystem.setShaderFogColor(FOG[0],FOG[1],FOG[2],FOG[3]);RenderSystem.setShaderFogShape(fogShape);
        RenderSystem.enableDepthTest();RenderSystem.depthMask(true);
        com.roblocraft.luau.client.VisualLighting.drawSkyUnder();
        com.roblocraft.client.terrain.TerrainRender.drawDeferred();
        com.roblocraft.client.StaticParts.drawDeferred();
        com.roblocraft.client.MeshInstances.drawDeferred();
        DEFERRED.draw();
        if(separate)OpaqueDepth.merge(main);
        RenderSystem.setShaderFogStart(start);RenderSystem.setShaderFogEnd(end);RenderSystem.setShaderFogColor(cr,cg,cb,ca);RenderSystem.setShaderFogShape(shape);
        cover[3]=0;haze[3]=0;
        model.popMatrix();RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        GL11.glDepthMask(depthWrite);
        main.bindWrite(true);
    }
    private static Object waterLevel;
    private static long waterPos=Long.MIN_VALUE;
    private static int waterColor=0x3F76E4;
    private static void water(com.mojang.blaze3d.pipeline.RenderTarget main) {
        var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera();
        coverDepth=main.getDepthTextureId();
        boolean inWater=camera.getFluidInCamera()==net.minecraft.world.level.material.FogType.WATER;
        if(!inWater&&com.roblocraft.luau.client.VisualLighting.placeMaterials()){
            cover[0]=.65f;cover[1]=.78f;cover[2]=1f;cover[3]=1;
            haze[3]=0;
            return;
        }
        var position=camera.getBlockPosition();
        long posKey=position.asLong();
        if(waterLevel!=mc.level||waterPos!=posKey){
            waterLevel=mc.level;waterPos=posKey;
            waterColor=net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(mc.level,position);
        }
        int water=waterColor;
        float r=(water>>16&255)/255f,g=(water>>8&255)/255f,b=(water&255)/255f;
        cover[0]=.45f+.55f*Math.min(1,r*1.5f);cover[1]=.45f+.55f*Math.min(1,g*1.5f);cover[2]=.45f+.55f*Math.min(1,b*1.5f);cover[3]=1;
        haze[3]=0;
        if(inWater) {
            // Under water the pack hazes the whole frame; its colour is read back from the finished frame so every pack gets its own.
            float[] sum=new float[3];int n=0;
            try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
                var pixel=stack.mallocFloat(4);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);
                for(int iy=1;iy<=3;iy++)for(int ix=1;ix<=3;ix++){
                    GL11.glReadPixels(main.width*ix/4,main.height*iy/4,1,1,GL11.GL_RGBA,GL11.GL_FLOAT,pixel);
                    sum[0]+=pixel.get(0);sum[1]+=pixel.get(1);sum[2]+=pixel.get(2);n++;
                }
            }
            haze[0]=sum[0]/n;haze[1]=sum[1]/n;haze[2]=sum[2]/n;haze[3]=.05f;
        }
    }
    /**
     * Pack water, glass and clouds write depth too, so against the main depth buffer anything below a water surface would vanish when seen from above.
     * The Roblox things are depth tested against the depthtex1 of Iris (opaque depth, a private copy here) instead, and their depth is merged into the main depth afterwards so the particles drawn next still sit correctly around them.
     */
    private static final class OpaqueDepth {
        private static java.lang.reflect.Method managerOf,pipelineOf,textureOf,idOf;
        private static java.lang.reflect.Field targetsOf;
        private static int sourceFbo,privateFbo,privateTexture,width,height,format,attachedOpaque,attachedColor,attachedW,attachedH;
        private static boolean complete;
        static int texture() {
            try {
                if(managerOf==null)managerOf=Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager");
                Object manager=managerOf.invoke(null);
                if(pipelineOf==null)pipelineOf=manager.getClass().getMethod("getPipelineNullable");
                Object pipeline=pipelineOf.invoke(manager);
                if(pipeline==null||!pipeline.getClass().getName().endsWith("IrisRenderingPipeline"))return 0;
                if(targetsOf==null){targetsOf=pipeline.getClass().getDeclaredField("renderTargets");targetsOf.setAccessible(true);}
                Object targets=targetsOf.get(pipeline);
                if(textureOf==null)textureOf=targets.getClass().getMethod("getDepthTextureNoTranslucents");
                Object depth=textureOf.invoke(targets);
                if(idOf==null)idOf=depth.getClass().getMethod("getTextureId");
                return (int)idOf.invoke(depth);
            }catch(ReflectiveOperationException|RuntimeException e){return 0;}
        }
        static boolean prepare(com.mojang.blaze3d.pipeline.RenderTarget main,int opaque) {
            if(depthShader==null)return false;
            int w=main.width,h=main.height,colorId=main.getColorTextureId();
            if(sourceFbo==0){sourceFbo=GL30.glGenFramebuffers();privateFbo=GL30.glGenFramebuffers();privateTexture=GL11.glGenTextures();}
            if(opaque!=attachedOpaque||colorId!=attachedColor||w!=attachedW||h!=attachedH) {
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(opaque);
                int internal=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_INTERNAL_FORMAT);
                boolean stencil=internal==GL30.GL_DEPTH24_STENCIL8||internal==GL30.GL_DEPTH32F_STENCIL8;
                if(w!=width||h!=height||internal!=format) {
                    width=w;height=h;format=internal;
                    com.mojang.blaze3d.platform.GlStateManager._bindTexture(privateTexture);
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,internal,w,h,0,stencil?GL30.GL_DEPTH_STENCIL:GL11.GL_DEPTH_COMPONENT,stencil?(internal==GL30.GL_DEPTH24_STENCIL8?GL30.GL_UNSIGNED_INT_24_8:GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV):GL11.GL_FLOAT,(java.nio.ByteBuffer)null);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL14.GL_TEXTURE_COMPARE_MODE,GL11.GL_NONE);
                }
                int attachment=stencil?GL30.GL_DEPTH_STENCIL_ATTACHMENT:GL30.GL_DEPTH_ATTACHMENT;
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,sourceFbo);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,attachment,GL11.GL_TEXTURE_2D,opaque,0);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,privateFbo);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,attachment,GL11.GL_TEXTURE_2D,privateTexture,0);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,colorId,0);
                complete=GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)==GL30.GL_FRAMEBUFFER_COMPLETE;
                attachedOpaque=opaque;attachedColor=colorId;attachedW=w;attachedH=h;
                if(!complete){main.bindWrite(true);return false;}
            } else if(!complete){main.bindWrite(true);return false;}
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,sourceFbo);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,privateFbo);
            GL30.glBlitFramebuffer(0,0,w,h,0,0,w,h,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,privateFbo);
            return true;
        }
        static void merge(com.mojang.blaze3d.pipeline.RenderTarget main) {
            main.bindWrite(false);
            RenderSystem.colorMask(false,false,false,false);RenderSystem.depthFunc(GL11.GL_LESS);RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.disableCull();
            RenderSystem.setShader(()->depthShader);
            RenderSystem.setShaderTexture(0,privateTexture);RenderSystem.setShaderTexture(1,texture());
            var quad=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
            quad.addVertex(-1,-1,0);quad.addVertex(1,-1,0);quad.addVertex(1,1,0);quad.addVertex(-1,1,0);
            BufferUploader.drawWithShader(quad.buildOrThrow());
            RenderSystem.colorMask(true,true,true,true);RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.enableCull();
        }
    }
    /** One buffer per type, filled during the entity pass and drained after Iris. Opaque types first, then translucent ones. */
    @SuppressWarnings("unchecked")
    private static void findIrisState(){
        if(irisChecked)return;
        irisChecked=true;
        try{
            var state=Class.forName("net.irisshaders.iris.vertices.ImmediateState");
            irisSkipExtension=(ThreadLocal<Boolean>)state.getField("skipExtension").get(null);
            irisExtendedFormat=state.getField("renderWithExtendedVertexFormat");
        }catch(ReflectiveOperationException|RuntimeException ignored){
            irisSkipExtension=null;
            irisExtendedFormat=null;
        }
    }
    private static final class Deferred {
        private final IdentityHashMap<RenderType,ByteBufferBuilder> bytes=new IdentityHashMap<>();
        private final IdentityHashMap<RenderType,BufferBuilder> builders=new IdentityHashMap<>();
        private final List<RenderType> order=new ArrayList<>();
        boolean queueing(RenderType type){Integer rank=RBX.get(type);return rank!=null&&(current==Mode.DEFERRED||current==Mode.INLINE&&(rank==1||rank>1&&com.roblocraft.luau.client.VisualLighting.placeMaterials()));}
        boolean any(){return !order.isEmpty();}
        VertexConsumer buffer(RenderType type) {
            var builder=builders.get(type);
            if(builder==null) {
                var storage=bytes.computeIfAbsent(type,t->new ByteBufferBuilder(262144));
                findIrisState();
                if(irisSkipExtension!=null)irisSkipExtension.set(true);
                try{builder=new BufferBuilder(storage,type.mode(),type.format());}
                finally{if(irisSkipExtension!=null)irisSkipExtension.set(false);}
                builders.put(type,builder);order.add(type);
            }
            return builder;
        }
        void discard() {
            for(var type:order){var builder=builders.get(type);var mesh=builder.build();if(mesh!=null)mesh.close();}
            order.clear();builders.clear();
        }
        void draw() {
            order.sort(Comparator.comparingInt(RbxRender::drawOrder));
            boolean extended=extendedFormat(false),water=false,instanced=false,late=false;
            try{
                for(var type:order) {
                    int rank=drawOrder(type);
                    if(!water&&rank>0){beforeTranslucent();water=true;}
                    if(!instanced&&rank>3){captureBehind();com.roblocraft.client.MeshInstances.drawTranslucent();instanced=true;}
                    if(!late&&rank>4){useOpaqueDepth(Minecraft.getInstance().getMainRenderTarget());late=true;}
                    var mesh=builders.get(type).build();
                    if(mesh==null)continue;
                    if(type.sortOnUpload())mesh.sortQuads(bytes.get(type),RenderSystem.getVertexSorting());
                    type.draw(mesh);
                }
                if(!water)beforeTranslucent();
                if(!instanced&&com.roblocraft.client.MeshInstances.translucentPending()){captureBehind();com.roblocraft.client.MeshInstances.drawTranslucent();}
            }finally{extendedFormat(extended);}
            order.clear();builders.clear();
        }
        private boolean extendedFormat(boolean value){
            findIrisState();
            if(irisExtendedFormat==null)return value;
            try{
                boolean before=irisExtendedFormat.getBoolean(null);
                irisExtendedFormat.setBoolean(null,value);
                return before;
            }catch(IllegalAccessException ex){return value;}
        }
    }
}

