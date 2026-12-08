package com.roblocraft.luau.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.LuauFxClient;
import com.roblocraft.client.lighting.PlacePost;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.*;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.*;
import org.lwjgl.opengl.*;
import java.lang.Math;

public final class VisualLighting {
    private VisualLighting() {}
    private static ShaderInstance shader;
    private static TextureTarget copy;
    private static final Matrix4f INVERSE = new Matrix4f(), ROTATION = new Matrix4f(), PROJECTION = new Matrix4f();
    private static net.minecraft.world.phys.Vec3 cameraAt = net.minecraft.world.phys.Vec3.ZERO;
    private static final float SUN_DISC_STRENGTH=6f,RAY_STRENGTH=.6016f,RAY_PHASE_BASE=.98f,RAY_PHASE_SPREAD=.34f,BLUR_FULL_SIZE=12f;
    private static final String[] FACES = {"SkyboxRt","SkyboxLf","SkyboxUp","SkyboxDn","SkyboxBk","SkyboxFt","SunTextureId","MoonTextureId"};
    private static final String[] CONTENT = {"SkyboxRightContent","SkyboxLeftContent","SkyboxUpContent","SkyboxDownContent","SkyboxBackContent","SkyboxFrontContent","SunTextureContent","MoonTextureContent"};
    private static final String[] DEFAULT_SKY = {"rbxasset://textures/sky/sky512_rt.tex","rbxasset://textures/sky/sky512_lf.tex","rbxasset://textures/sky/sky512_up.tex","rbxasset://textures/sky/sky512_dn.tex","rbxasset://textures/sky/sky512_bk.tex","rbxasset://textures/sky/sky512_ft.tex","rbxasset://sky/sun.jpg","rbxasset://sky/moon.jpg"};
    private static final float[][] SKY_TINT = {
        {0,.039f,.054f,.054f,.059f,.083f,.098f},{1,.042f,.062f,.068f,.055f,.07f,.082f},{2,.048f,.067f,.081f,.051f,.056f,.061f},{3,.072f,.082f,.089f,.013f,.038f,.045f},{3.5f,.104f,.124f,.159f,.009f,.032f,.042f},
        {4,.142f,.165f,.227f,.003f,.029f,.034f},{4.5f,.205f,.206f,.245f,.049f,.062f,.093f},{5,.273f,.238f,.262f,.089f,.108f,.152f},{5.5f,.367f,.282f,.246f,.242f,.202f,.044f},{6,.288f,.205f,.246f,.241f,.202f,.044f},
        {6.5f,1,1,1,1,1,1},{17.5f,1,1,1,1,1,1},{17.75f,.722f,.647f,.59f,.742f,.636f,.556f},{18,.426f,.295f,.178f,.463f,.258f,.093f},{18.25f,.279f,.198f,.229f,.116f,.082f,.045f},{18.5f,.22f,.157f,.24f,.003f,.029f,.04f},
        {20,.229f,.166f,.249f,.013f,.04f,.047f},{20.5f,.138f,.124f,.171f,.033f,.05f,.059f},{21,.058f,.083f,.094f,.05f,.055f,.06f},{22,.052f,.076f,.079f,.052f,.06f,.074f},{23,.043f,.059f,.068f,.056f,.076f,.086f},{24,.039f,.054f,.054f,.059f,.083f,.098f}};
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/white.png");
    public static Instance lighting() { RbxEnv env=ClientHost.env; if(env==null)return null; return scripted(env)?env.service("Lighting"):null; }
    public static boolean placeMaterials() { RbxEnv env=ClientHost.env; return env!=null&&env.placeWorld; }
    public static float exposure() { Instance lighting=lighting(); if(lighting==null)return 1f; double value=Visuals.number(lighting,"ExposureCompensation",0); return (float)Math.pow(2,Math.clamp(value,-6,6)); }
    public static boolean scripted(RbxEnv env) {
        if(env==null)return false;
        Instance i=env.service("Lighting");
        var camera=env.currentCamera();
        boolean effects=camera!=null&&camera.children().stream().anyMatch(c -> c.isA("PostEffect"));
        return i!=null&&(env.placeWorld||Visuals.configured(i)||!i.children().isEmpty()||effects);
    }
    public static void initialize() {
        CoreShaderRegistrationCallback.EVENT.register(c -> c.register(ResourceLocation.fromNamespaceAndPath("roblocraft","luau_visuals"),DefaultVertexFormat.POSITION,s -> shader=s));
        WorldRenderEvents.BEFORE_ENTITIES.register(c -> { PROJECTION.set(c.projectionMatrix()); INVERSE.set(c.projectionMatrix()).invert(); ROTATION.rotation(c.camera().rotation()); cameraAt=c.camera().getPosition(); com.roblocraft.client.lighting.PlaceClouds.nextFrame(); if(com.roblocraft.client.lighting.RbxRender.refresh()==com.roblocraft.client.lighting.RbxRender.Mode.INLINE)drawSkyUnder(); });
    }
    private static void f(String name,float... v) { var u=shader.safeGetUniform(name); if(v.length==1)u.set(v[0]);else if(v.length==2)u.set(v[0],v[1]);else if(v.length==3)u.set(v[0],v[1],v[2]);else u.set(v[0],v[1],v[2],v[3]); }
    private static float n(Instance i,String name,double fallback) { return (float)Visuals.number(i,name,fallback); }
    private static void color(String name,Instance i,String property,RbxColor3 fallback) { var c=Visuals.color(i,property,fallback);f(name,c.r,c.g,c.b); }
    private static List<Instance> effects(Instance lighting) {
        ArrayList<Instance> out=new ArrayList<>(lighting.children());
        var camera=ClientHost.env.currentCamera();if(camera!=null)out.addAll(camera.children());
        return out;
    }
    private static boolean copyHdr;
    public static boolean postRuns() {return shader!=null&&lighting()!=null&&Minecraft.getInstance().level!=null;}
    private static float glowIntensity,glowSize,glowThreshold,blurSize,rayIntensity,raySpread;
    private static void postUniforms(Instance lighting,int width,int height) {
        var mc=Minecraft.getInstance();
        shader.safeGetUniform("InverseProjection").set(INVERSE);shader.safeGetUniform("SkyRotation").set(ROTATION);shader.safeGetUniform("SkyOrientation").set(new Matrix4f());
        boolean place=placeMaterials();
        f("Texel",1f/width,1f/height);f("Exposure",place?1f:(float)Math.pow(2,n(lighting,"ExposureCompensation",0)));f("SkyExposure",place?exposure():1f);
        f("Correction",0,0,0);f("Tint",1,1,1);f("Bloom",0,24,.95f);f("Blur",0);f("Dof",0,0,10,0);f("Rays",0,1);
        com.roblocraft.client.lighting.PlaceLight.atmosphere(false,0,0);
        f("HasAtmosphere",0);f("Atmosphere",0,0,0,0);f("AtmosColor",.7843f,.6667f,.4235f);f("GlareCurve",0,0,0);f("HazeCurve",0,0);f("FogRate",0);
        var lamp=com.roblocraft.client.lighting.RbxLighting.LAMP_TINT;float lampScale=.525f*n(lighting,"Brightness",1)*com.roblocraft.client.lighting.PlaceClouds.sunCover();f("Lamp",lamp.x*lamp.x*lampScale,lamp.y*lamp.y*lampScale,lamp.z*lamp.z*lampScale);
        skyTint(n(lighting,"ClockTime",14));
        color("SceneFog",lighting,"FogColor",new RbxColor3(.75f,.75f,.75f));f("Fog",n(lighting,"FogStart",0)*.36f,n(lighting,"FogEnd",100000)*.36f);
        f("Cloud",0,0);f("CloudColor",1,1,1);f("Sky",0,0,0,0);f("Celestial",0,0);f("Time",mc.level.getGameTime()/20f);
        Vector3f light=new Vector3f(com.roblocraft.client.lighting.RbxLighting.LIGHT);f("Sun",light.x,light.y,light.z);Vector3f sunTrue=com.roblocraft.client.lighting.RbxLighting.SUN;f("SunTrue",sunTrue.x,sunTrue.y,sunTrue.z);
        Vector3f celestial=celestialColor(light.y);f("SunGlow",celestial.x*celestial.x*SUN_DISC_STRENGTH,celestial.y*celestial.y*SUN_DISC_STRENGTH,celestial.z*celestial.z*SUN_DISC_STRENGTH);
        float brightness=0,contrast=0,saturation=0;glowIntensity=1;glowSize=24;glowThreshold=2;blurSize=0;rayIntensity=0;raySpread=1;RbxColor3 tint=new RbxColor3(1,1,1);boolean retro=false,hasSky=false;
        for(Instance i:effects(lighting)) {
            if(i.destroyed()||!Visuals.bool(i,"Enabled",true))continue;
            switch(i.className()) {
                case "ColorCorrectionEffect" -> { brightness+=n(i,"Brightness",0);contrast+=n(i,"Contrast",0);saturation+=n(i,"Saturation",0);var t=Visuals.color(i,"TintColor",new RbxColor3(1,1,1));tint=new RbxColor3(tint.r*t.r,tint.g*t.g,tint.b*t.b); }
                case "BloomEffect" -> { glowIntensity=n(i,"Intensity",.4);glowSize=n(i,"Size",24);glowThreshold=n(i,"Threshold",.95);f("Bloom",glowIntensity,glowSize,glowThreshold); }
                case "BlurEffect" -> { blurSize=n(i,"Size",24);f("Blur",blurSize); }
                case "DepthOfFieldEffect" -> f("Dof",n(i,"NearIntensity",.75),n(i,"FarIntensity",.75),n(i,"InFocusRadius",10)*.36f,n(i,"FocusDistance",.05)*.36f);
                case "SunRaysEffect" -> { rayIntensity=n(i,"Intensity",.25);raySpread=n(i,"Spread",1);f("Rays",rayIntensity,raySpread); }
                case "ColorGradingEffect" -> retro=Visuals.text(i,"TonemapperPreset").equals("Retro");
                case "Atmosphere" -> atmosphere(i);
                case "Sky" -> { sky(i);hasSky=true; }
            }
        }
        Instance clouds=null;
        for(Instance i:ClientHost.env.visuals.nodes)if(i.isA("Clouds")&&i.parent()!=null&&i.parent().isA("Terrain")&&Visuals.bool(i,"Enabled",true)) { clouds=i;break; }
        f("CloudOn",0);
        if(place) {
            if(clouds==null)com.roblocraft.client.lighting.PlaceClouds.off();
            else if(com.roblocraft.client.lighting.PlaceClouds.render(clouds,ClientHost.env.workspace(),INVERSE,ROTATION,cameraAt,width,height)) { com.roblocraft.client.lighting.PlaceClouds.composite(shader);f("CloudOn",1); }
        }else if(clouds!=null) { f("Cloud",n(clouds,"Cover",.5),n(clouds,"Density",.7));color("CloudColor",clouds,"Color",new RbxColor3(1,1,1)); }
        if(!hasSky&&place)sky(null);
        f("ToneMap",place&&!retro?1:0);
        int prefiltered=com.roblocraft.client.lighting.PlaceLight.environment();RenderSystem.setShaderTexture(11,prefiltered);f("EnvReady",prefiltered==0?0:1);
        f("Correction",brightness,contrast,saturation);f("Tint",tint.r,tint.g,tint.b);
    }
    public static void drawSkyUnder() {
        Instance lighting=lighting();var mc=Minecraft.getInstance();
        if(shader==null||lighting==null||mc.level==null||!placeMaterials())return;
        var main=mc.getMainRenderTarget();
        int[] textures=new int[12];for(int i=0;i<12;i++)textures[i]=RenderSystem.getShaderTexture(i);
        var previous=RenderSystem.getShader();
        RenderSystem.setShader(() -> shader);
        postUniforms(lighting,main.width,main.height);
        f("Overlay",0);f("Stage",-1);
        int func=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(false);RenderSystem.disableBlend();RenderSystem.disableCull();
        var quad=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);quad.addVertex(-1,-1,1);quad.addVertex(1,-1,1);quad.addVertex(1,1,1);quad.addVertex(-1,1,1);BufferUploader.drawWithShader(quad.buildOrThrow());
        RenderSystem.depthFunc(func);RenderSystem.depthMask(mask);if(!depth)RenderSystem.disableDepthTest();if(blend)RenderSystem.enableBlend();if(cull)RenderSystem.enableCull();
        RenderSystem.setShader(() -> previous);
        for(int i=0;i<12;i++)RenderSystem.setShaderTexture(i,textures[i]);
    }
    public static void drawPost() {
        Instance lighting=lighting();var mc=Minecraft.getInstance();
        if(shader==null||lighting==null||mc.level==null)return;
        var main=mc.getMainRenderTarget();
        boolean hdr=com.roblocraft.client.lighting.RbxRender.hdrTarget();
        if(copy==null||copy.width!=main.width||copy.height!=main.height||copyHdr!=hdr) { if(copy!=null)copy.destroyBuffers();copy=new TextureTarget(main.width,main.height,true,false);copy.setFilterMode(GL11.GL_LINEAR);copyHdr=hdr;if(hdr)com.roblocraft.client.lighting.RbxRender.storeColor(copy.getColorTextureId(),copy.width,copy.height,true); }
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
        GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,copy.width,copy.height,GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        main.bindWrite(true);
        RenderSystem.setShader(() -> shader);RenderSystem.setShaderTexture(0,copy.getColorTextureId());RenderSystem.setShaderTexture(1,copy.getDepthTextureId());
        int overlay=com.roblocraft.client.ui.GuiWorldRender.overlayTexture();RenderSystem.setShaderTexture(10,overlay);
        postUniforms(lighting,main.width,main.height);
        boolean place=placeMaterials();
        Vector3f light=new Vector3f(com.roblocraft.client.lighting.RbxLighting.LIGHT);
        f("Overlay",overlay==0?0:1);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableBlend();RenderSystem.disableCull();
        if(place&&PlacePost.prepare(main.width,main.height)) {
            PlacePost.bindOcclusion(shader,PlacePost.occlusion(com.roblocraft.client.lighting.RbxRender.occlusionDepth(copy.getDepthTextureId()),PROJECTION.m00(),PROJECTION.m11(),PROJECTION.m22(),PROJECTION.m32()));
            f("AoOn",1);
            boolean behind=com.roblocraft.client.lighting.RbxRender.behindFresh();
            PlacePost.bindBehind(shader);
            f("BehindOn",behind?1:0);
            PlacePost.bindScene();
            f("Stage",0);quad();
            f("AoOn",0);f("BehindOn",0);
            int glow=PlacePost.bloom(glowIntensity,glowSize,glowThreshold);
            int rays=sunRays(rayIntensity,raySpread,light,copy.getDepthTextureId());
            float blurMix=Math.clamp(blurSize/BLUR_FULL_SIZE,0f,1f);
            int soft=blurMix>0?PlacePost.blur(glow,rays,blurSize):rays;
            main.bindWrite(true);
            RenderSystem.setShaderTexture(0,PlacePost.scene());RenderSystem.setShaderTexture(2,glow);RenderSystem.setShaderTexture(3,soft);RenderSystem.setShaderTexture(4,rays);
            f("BlurMix",blurMix);
            f("Stage",1);quad();
        } else {
            main.bindWrite(true);
            f("Stage",2);quad();
        }
        RenderSystem.depthMask(mask);if(depth)RenderSystem.enableDepthTest();if(blend)RenderSystem.enableBlend();if(cull)RenderSystem.enableCull();
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
    }
    private static int sunRays(float intensity,float spread,Vector3f sun,int depth) {
        Vector3f look=ROTATION.transformDirection(new Vector3f(0,0,-1));
        float facing=Math.clamp(look.dot(sun),0f,1f),rising=Math.clamp(sun.y*10,0f,1f);
        if(intensity<=0||com.roblocraft.client.lighting.RbxLighting.moon||facing<=0||rising<=0)return PlacePost.none();
        Vector3f view=new Matrix4f(ROTATION).invert().transformDirection(new Vector3f(sun));
        Vector4f clip=PROJECTION.transform(new Vector4f(view,0));
        Vector3f celestial=celestialColor(sun.y);float scale=RAY_STRENGTH*intensity*facing*rising*exposure();
        return PlacePost.sunRays(depth,clip.x/clip.w,clip.y/clip.w,1/PROJECTION.m00(),1/PROJECTION.m11(),view.x,view.y,view.z,RAY_PHASE_BASE-RAY_PHASE_SPREAD*spread,celestial.x*celestial.x*scale,celestial.y*celestial.y*scale,celestial.z*celestial.z*scale);
    }
    private static Vector3f celestialColor(float height) {
        float day=Math.clamp((height-.25f)/.15f,0f,1f);
        return new Vector3f(1-.25f*day,.625f+.175f*day,day);
    }
    private static void quad() { var quad=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);quad.addVertex(-1,-1,0);quad.addVertex(1,-1,0);quad.addVertex(1,1,0);quad.addVertex(-1,1,0);BufferUploader.drawWithShader(quad.buildOrThrow()); }
    private static void atmosphere(Instance i) {
        double density=Math.max(n(i,"Density",.395),0),haze=n(i,"Haze",0);
        f("HasAtmosphere",1);
        f("Atmosphere",(float)density,n(i,"Offset",0),(float)haze,n(i,"Glare",0));
        f("FogRate",(float)(.085*Math.pow(density,3.8)));
        com.roblocraft.client.lighting.PlaceLight.atmosphere(true,(float)(.085*Math.pow(density,3.8)),n(i,"Offset",0));
        f("HazeCurve",haze<=0?0:(float)(.0235+1.1*Math.clamp(haze-2,0.0,1.0)+.0271*Math.max(haze-3,0)),(float)(.54+.56*haze));
        color("AtmosColor",i,"Color",new RbxColor3(.7843f,.6667f,.4235f));
        var decay=Visuals.color(i,"Decay",new RbxColor3(.3608f,.2353f,.0549f));
        f("GlareCurve",glareCurve(decay.r),glareCurve(decay.g),glareCurve(decay.b));
    }
    private static float glareCurve(float decay) { float g=1-decay;return (float)Math.pow(2,g*g+4*g)-1; }
    private static final Vector3f TINT_TOP=new Vector3f(),TINT_BOTTOM=new Vector3f();
    private static void skyTint(double clock) {
        skyGradient(clock,TINT_BOTTOM,TINT_TOP);
        f("SkyBottom",TINT_BOTTOM.x,TINT_BOTTOM.y,TINT_BOTTOM.z);
        f("SkyTop",TINT_TOP.x,TINT_TOP.y,TINT_TOP.z);
    }
    public static void skyGradient(double clock,Vector3f bottom,Vector3f top) {
        clock=(clock%24+24)%24;
        for(int k=1;k<SKY_TINT.length;k++)if(clock<=SKY_TINT[k][0]) {
            float[] a=SKY_TINT[k-1],b=SKY_TINT[k];float t=(float)(clock-a[0])/(b[0]-a[0]);
            bottom.set(a[1]+(b[1]-a[1])*t,a[2]+(b[2]-a[2])*t,a[3]+(b[3]-a[3])*t);
            top.set(a[4]+(b[4]-a[4])*t,a[5]+(b[5]-a[5])*t,a[6]+(b[6]-a[6])*t);
            return;
        }
    }
    private static void sky(Instance i) {
        boolean loaded=true,standard=true;
        ResourceLocation[] faces=new ResourceLocation[6];
        for(int j=0;j<FACES.length;j++) {
            String content=i==null?DEFAULT_SKY[j]:Visuals.text(i,CONTENT[j]);if(content.isEmpty())content=Visuals.text(i,FACES[j]);
            ResourceLocation texture=content.isEmpty()?null:LuauFxClient.texture(content);
            if(j<6&&texture==null)loaded=false;
            if(j<6){faces[j]=texture;standard&=content.contains("sky512_");}
            if(texture==null)texture=WHITE;
            RenderSystem.setShaderTexture(j+2,texture);
        }
        if(loaded)com.roblocraft.client.lighting.PlaceLight.sky(faces,standard);
        f("Sky",loaded?1:0,i==null?3000:n(i,"StarCount",3000),i==null||Visuals.bool(i,"CelestialBodiesShown",true)?1:0,com.roblocraft.client.lighting.RbxLighting.moon?1:0);
        f("Celestial",i==null?21:n(i,"SunAngularSize",21),i==null?11:n(i,"MoonAngularSize",11));
        if(i==null)return;
        Object orientation=Visuals.get(i,"SkyboxOrientation");
        Matrix4f rotation=new Matrix4f();
        if(orientation instanceof com.roblocraft.luau.vm.LuaVector v)rotation.rotationYXZ((float)Math.toRadians(-v.y),(float)Math.toRadians(-v.x),(float)Math.toRadians(-v.z));
        shader.safeGetUniform("SkyOrientation").set(rotation);
    }
}
