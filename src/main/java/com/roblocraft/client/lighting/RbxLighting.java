package com.roblocraft.client.lighting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * The Roblox 2016 lighting model, one frame at a time (research/lighting.md section 3 and 4, Rendering/GfxRender/RenderView.cpp presetLighting,
 * g3d LightingParameters::setTime). This class only holds the CPU side numbers; the per pixel math lives in shaders/core/rbx_part.fsh.
 * Nothing in here knows about Iris, so other lighting inputs (SurfaceAppearance, Neon) can sit on top of it.
 */
public final class RbxLighting {
    private static final float DAY=86400,HOUR=3600;
    private static final float[] TIMES={0,5*HOUR,6*HOUR,6*HOUR+HOUR/8,6*HOUR+HOUR/2,18*HOUR-HOUR/2,18*HOUR-HOUR/4,18*HOUR,18*HOUR+HOUR/2,DAY};
    private static final float[][] COLORS={{.2f,.2f,.2f},{.1f,.1f,.1f},{0,0,0},{.6f,.6f,0},{.75f,.75f,.75f},{.75f,.75f,.75f},{.1f,.1f,.075f},{.1f,.05f,.05f},{.1f,.1f,.1f},{.2f,.2f,.2f}};
    private static final double EARTH_TILT=Math.toRadians(23.5),LATITUDE=Math.toRadians(41.7333),HALF_YEAR=182.6282;
    /** Lighting.Brightness, Ambient, OutdoorAmbient, ColorShift: the new place template values (research/lighting.md section 5). */
    public static float brightness=1;
    public static final Vector3f AMBIENT=new Vector3f(0,0,0),OUTDOOR_AMBIENT=new Vector3f(128/255f);
    public static final Vector3f TOP_SHIFT=new Vector3f(),BOTTOM_SHIFT=new Vector3f();
    /** Unit vector towards the sun (or the moon at night), world space. */
    public static final Vector3f LIGHT=new Vector3f(0,1,0);
    public static final Vector3f KEY=new Vector3f(),FILL=new Vector3f(),SKY=new Vector3f(),LAMP_TINT=new Vector3f(1,1,1);
    /** With Faithful night off the sky ambient follows the Minecraft sky darkness but never below this share, so Roblox things stay readable at night. */
    private static final float NIGHT_FLOOR=.4f;
    /** Multiplies the sky ambient so Roblox things darken with the Minecraft night; 1 is the 2016 look where Ambient never changes. */
    public static float skyDim=1;
    /** Light direction of the inventory and preview figures, in the frame of the pose stack they are drawn with (screen x right, y down, z into the screen). */
    public static final Vector3f GUI_LIGHT=new Vector3f(-.35f,-.55f,-.76f).normalize();
    public static final Vector3f VIEWPORT_LIGHT=new Vector3f();
    public static boolean viewport;
    public static float blockScale=1;
    private static final float BLEND_AMBIENT=.58f,BLEND_KEY=.46f,BLEND_FILL=.2f,BLEND_SPECULAR=.675f,BLEND_SHADE_FLOOR=.5f;
    public static boolean blended;
    public static boolean blendEnabled(){return blended;}
    public static String debug(){
        return String.format(java.util.Locale.ROOT,"lighting scripted=%b blended=%b brightness=%.3f ambient=%.3f,%.3f,%.3f outdoor=%.3f,%.3f,%.3f sky=%.3f,%.3f,%.3f key=%.3f,%.3f,%.3f fill=%.3f,%.3f,%.3f light=%.2f,%.2f,%.2f blockScale=%.2f skyDim=%.2f mode=%s",
            scripted,blended,brightness,AMBIENT.x,AMBIENT.y,AMBIENT.z,OUTDOOR_AMBIENT.x,OUTDOOR_AMBIENT.y,OUTDOOR_AMBIENT.z,SKY.x,SKY.y,SKY.z,KEY.x,KEY.y,KEY.z,FILL.x,FILL.y,FILL.z,LIGHT.x,LIGHT.y,LIGHT.z,blockScale,skyDim,com.roblocraft.client.lighting.RbxRender.refresh());
    }
    public static final Vector3f BLEND_KEY_COLOR=new Vector3f(),BLEND_FILL_COLOR=new Vector3f(),BLEND_SPEC=new Vector3f();
    public static final Vector3f REFLECT_TINT=new Vector3f(1,1,1);
    public static float blendAmbient,blendHemi=1,blendFloor=BLEND_SHADE_FLOOR;
    public static boolean moon;
    public static final Vector3f SUN=new Vector3f(0,1,0);
    public static boolean lightsOut;
    private static final Vector3f TMP=new Vector3f(),AXIS=new Vector3f();
    private static boolean scripted;
    private static float previousBrightness;
    private static boolean previousOutlines;
    private static final Vector3f PREVIOUS_AMBIENT=new Vector3f(),PREVIOUS_TOP=new Vector3f(),PREVIOUS_BOTTOM=new Vector3f();
    private RbxLighting(){}
    /** Once per frame, before anything is drawn. */
    public static void prepare(float partial) {
        var level=Minecraft.getInstance().level;
        if(level!=null)SunShade.frame(level.getGameTime());
        float c=level==null?0:level.getTimeOfDay(partial);
        if(lightsOut)c=.5f;
        double clock=((c*24.0)+12.0)%24.0;
        var scriptLighting=com.roblocraft.luau.client.VisualLighting.lighting();
        if(scriptLighting!=null&&!scripted){previousBrightness=brightness;previousOutlines=outlines;PREVIOUS_AMBIENT.set(AMBIENT);PREVIOUS_TOP.set(TOP_SHIFT);PREVIOUS_BOTTOM.set(BOTTOM_SHIFT);scripted=true;}
        if(scriptLighting==null&&scripted){brightness=previousBrightness;outlines=previousOutlines;AMBIENT.set(PREVIOUS_AMBIENT);TOP_SHIFT.set(PREVIOUS_TOP);BOTTOM_SHIFT.set(PREVIOUS_BOTTOM);scripted=false;}
        if(scriptLighting!=null){
            clock=com.roblocraft.luau.env.Visuals.number(scriptLighting,"ClockTime",14);
            brightness=(float)com.roblocraft.luau.env.Visuals.number(scriptLighting,"Brightness",1);
            var ambient=com.roblocraft.luau.env.Visuals.color(scriptLighting,"Ambient",new com.roblocraft.luau.env.types.RbxColor3(.5f,.5f,.5f));AMBIENT.set(ambient.r,ambient.g,ambient.b);
            var top=com.roblocraft.luau.env.Visuals.color(scriptLighting,"ColorShift_Top",new com.roblocraft.luau.env.types.RbxColor3(0,0,0));TOP_SHIFT.set(top.r,top.g,top.b);
            var bottom=com.roblocraft.luau.env.Visuals.color(scriptLighting,"ColorShift_Bottom",new com.roblocraft.luau.env.types.RbxColor3(0,0,0));BOTTOM_SHIFT.set(bottom.r,bottom.g,bottom.b);
            outlines=com.roblocraft.luau.env.Visuals.bool(scriptLighting,"Outlines",true);
        }
        double latitude=scriptLighting!=null?Math.toRadians(com.roblocraft.luau.env.Visuals.number(scriptLighting,"GeographicLatitude",41.7333)):LATITUDE;
        direction(clock,latitude);
        float time=(float)(clock*HOUR);
        if(lightsOut)OUTDOOR_AMBIENT.set(0,0,0);else OUTDOOR_AMBIENT.set(128/255f,128/255f,128/255f);
        if(scriptLighting!=null){var ambient=com.roblocraft.luau.env.Visuals.color(scriptLighting,"OutdoorAmbient",new com.roblocraft.luau.env.types.RbxColor3(.5f,.5f,.5f));OUTDOOR_AMBIENT.set(ambient.r,ambient.g,ambient.b);}
        colors(time);
        if(scriptLighting!=null)PlaceLight.update(scriptLighting,clock,brightness);
        SKY.set(Math.max(OUTDOOR_AMBIENT.x-AMBIENT.x,0),Math.max(OUTDOOR_AMBIENT.y-AMBIENT.y,0),Math.max(OUTDOOR_AMBIENT.z-AMBIENT.z,0));
        skyDim=com.roblocraft.client.avatar.AvatarConfig.faithfulNight||level==null?1:NIGHT_FLOOR+(1-NIGHT_FLOOR)*Math.clamp((level.getSkyDarken(partial)-.2f)/.8f,0,1);
        blended=com.roblocraft.client.avatar.AvatarConfig.blendedLighting&&level!=null&&scriptLighting==null;
        blockScale=scriptLighting!=null?0f:1f;
        if(blended)blend(level,partial);
        if(scriptLighting!=null){direction(clock,latitude);BLEND_KEY_COLOR.set(KEY);BLEND_FILL_COLOR.set(FILL);BLEND_SPEC.set(KEY);blendAmbient=1;blendHemi=1;}
        if(blended) {float r=Math.min(1,BLEND_KEY_COLOR.x*2f+.12f),g=Math.min(1,BLEND_KEY_COLOR.y*2f+.12f),b=Math.min(1,BLEND_KEY_COLOR.z*2f+.12f);REFLECT_TINT.set(r,g,b);}
        else REFLECT_TINT.set(Math.min(1,SKY.x*skyDim+KEY.x),Math.min(1,SKY.y*skyDim+KEY.y),Math.min(1,SKY.z*skyDim+KEY.z));
    }
    private static void blend(net.minecraft.client.multiplayer.ClientLevel level,float partial) {
        float time=level.getTimeOfDay(partial),angle=time*Mth.TWO_PI,sx=-Mth.sin(angle),sy=Mth.cos(angle);
        boolean sky=level.dimensionType().hasSkyLight();
        float day=smooth(sy/.3f),night=smooth(-sy/.3f)*.35f*(.4f+.6f*level.getMoonBrightness());
        float weather=(1-.75f*level.getRainLevel(partial))*(1-.15f*level.getThunderLevel(partial));
        float strength=sky?(sy>=0?day:night)*weather:0;
        float tilt=.3f*Math.max(Math.abs(sy),.3f);
        LIGHT.set(sy>=0?sx:-sx,Math.abs(sy),tilt).normalize();moon=sy<0;
        float tr=1,tg=1,tb=1;
        if(sy<0){tr=.72f;tg=.82f;tb=1;}
        else{float[] sunrise=level.effects().getSunriseColor(time,partial);if(sunrise!=null){float a=sunrise[3]*.7f;tr=1-a+sunrise[0]*a;tg=1-a+sunrise[1]*a;tb=1-a+sunrise[2]*a;}}
        BLEND_KEY_COLOR.set(tr,tg,tb).mul(BLEND_KEY*strength);
        BLEND_FILL_COLOR.set(tr,tg,tb).mul(BLEND_FILL*strength);
        BLEND_SPEC.set(tr,tg,tb).mul(BLEND_SPECULAR*strength);
        blendAmbient=BLEND_AMBIENT*strength;blendHemi=1-strength;blendFloor=BLEND_SHADE_FLOOR;
    }
    private static float smooth(float x){x=Math.clamp(x,0,1);return x*x*(3-2*x);}
    /** G3D::LightingParameters::setTime for the sun; Lighting:GetMoonDirection mirrors x and y, and lights the scene once the sun is more than 17 degrees below the horizon. */
    private static void direction(double clock,double latitude) {
        double t=clock*HOUR,a=2*Math.PI*t/DAY;
        double dayOfYear=t/DAY;
        double sunOffset=-EARTH_TILT*Math.cos(Math.PI*(dayOfYear-HALF_YEAR)/HALF_YEAR)-latitude;
        TMP.set((float)Math.sin(a),(float)-Math.cos(a),0);
        AXIS.set(0,0,1).cross(TMP);
        TMP.rotateAxis((float)sunOffset,AXIS.x,AXIS.y,AXIS.z);
        SUN.set(TMP);
        if(TMP.y>-.3f){LIGHT.set(TMP);moon=false;return;}
        LIGHT.set(-TMP.x,-TMP.y,TMP.z);moon=true;
    }
    /** Lamp0Color (key) and Lamp1Color (fill, 0.4 of the key); RenderView::presetLighting. */
    private static void colors(float time) {
        float r=COLORS[0][0],g=COLORS[0][1],b=COLORS[0][2];
        for(int i=1;i<TIMES.length;i++)if(time<TIMES[i]) {
            float f=(time-TIMES[i-1])/(TIMES[i]-TIMES[i-1]);float[] from=COLORS[i-1],to=COLORS[i];
            r=from[0]+f*(to[0]-from[0]);g=from[1]+f*(to[1]-from[1]);b=from[2]+f*(to[2]-from[2]);break;
        }
        LAMP_TINT.set(r/.75f,g/.75f,b/.75f);
        float k=Math.clamp(brightness,.05f,5f);
        r*=.9f;g*=.9f;b*=.9f;
        float keyR=r*k,keyG=g*k,keyB=b*k,keyLength=(float)Math.sqrt(keyR*keyR+keyG*keyG+keyB*keyB);
        float topBase=(TOP_SHIFT.x+TOP_SHIFT.y+TOP_SHIFT.z)*.3333f;
        KEY.set(Math.min(keyR+(TOP_SHIFT.x-topBase)*keyLength,1),Math.min(keyG+(TOP_SHIFT.y-topBase)*keyLength,1),Math.min(keyB+(TOP_SHIFT.z-topBase)*keyLength,1));
        float fillR=r*k*.4f,fillG=g*k*.4f,fillB=b*k*.4f,fillLength=(float)Math.sqrt(fillR*fillR+fillG*fillG+fillB*fillB);
        float bottomBase=(BOTTOM_SHIFT.x+BOTTOM_SHIFT.y+BOTTOM_SHIFT.z)*.3333f;
        FILL.set(Math.min(fillR+(BOTTOM_SHIFT.x-bottomBase)*fillLength,1),Math.min(fillG+(BOTTOM_SHIFT.y-bottomBase)*fillLength,1),Math.min(fillB+(BOTTOM_SHIFT.z-bottomBase)*fillLength,1));
    }
    /** Lighting.Outlines of the new place template. */
    public static boolean outlines=true;
    /**
     * FrameRateManager shadingDistance in studs for the graphics level (Rendering/GfxBase/FrameRateManager.cpp lockstep table); outlines and the other per pixel material effects only reach this far.
     * Automatic graphics sit at the top level; the slider maps like FxSystem.throttle does.
     */
    public static float shadingDistance() {
        float[] table={300,0,0,0,0,40,40,40,50,60,70,80,90,120,150,180,210,240,270,300,300,300};
        int level=21;
        if(!com.roblocraft.client.ui.UiConfig.graphicsAutomatic) {
            int slider=Math.clamp(com.roblocraft.client.ui.UiConfig.graphicsQuality,1,10);
            level=slider==1?1:(int)Math.floor(21.0*slider/10.0);
            if(level==20)level=21;else if(level>22)level=21;
        }
        return Math.max(table[Math.min(level,21)],.1f);
    }
    /** Pushes the frame's numbers into rbx_part. Uniforms stay set between draws, so this only runs when a draw state is set up. */
    static void upload(ShaderInstance shader,boolean gui,boolean blend) {
        shader.safeGetUniform("RbxViewport").set(gui&&viewport?1f:0f);
        if(gui&&viewport) {
            shader.safeGetUniform("RbxOrigin").set(0f,0f,0f);
            shader.safeGetUniform("RbxLightDir").set(VIEWPORT_LIGHT.x,VIEWPORT_LIGHT.y,VIEWPORT_LIGHT.z);
            shader.safeGetUniform("RbxLamp0Color").set(.578f,.578f,.578f);
            shader.safeGetUniform("RbxLamp1Color").set(0f,0f,0f);
            shader.safeGetUniform("RbxAmbient").set(.757f,.719f,.722f);
            shader.safeGetUniform("RbxSkyAmbient").set(0f,0f,0f);
            shader.safeGetUniform("RbxBlockScale").set(0f);
        }else if(gui) {
            // Previews are lit like the default place at 14:00 (key 0.675, fill 0.27, open sky) from a fixed direction in the frame of the figure; the full bright light value must not add torch light.
            shader.safeGetUniform("RbxLightDir").set(GUI_LIGHT.x,GUI_LIGHT.y,GUI_LIGHT.z);
            shader.safeGetUniform("RbxLamp0Color").set(.675f,.675f,.675f);
            shader.safeGetUniform("RbxLamp1Color").set(.27f,.27f,.27f);
            shader.safeGetUniform("RbxAmbient").set(AMBIENT.x,AMBIENT.y,AMBIENT.z);
            shader.safeGetUniform("RbxSkyAmbient").set(SKY.x,SKY.y,SKY.z);
            shader.safeGetUniform("RbxBlockScale").set(0f);
        }else if(blend){
            shader.safeGetUniform("RbxLightDir").set(LIGHT.x,LIGHT.y,LIGHT.z);
            shader.safeGetUniform("RbxLamp0Color").set(BLEND_SPEC.x,BLEND_SPEC.y,BLEND_SPEC.z);
            shader.safeGetUniform("RbxKey").set(BLEND_KEY_COLOR.x,BLEND_KEY_COLOR.y,BLEND_KEY_COLOR.z);
            shader.safeGetUniform("RbxFill").set(BLEND_FILL_COLOR.x,BLEND_FILL_COLOR.y,BLEND_FILL_COLOR.z);
            shader.safeGetUniform("RbxAmb").set(blendAmbient);
            shader.safeGetUniform("RbxHemi").set(blendHemi);
            shader.safeGetUniform("RbxFloor").set(blendFloor);
            shader.safeGetUniform("RbxBlockScale").set(blockScale);
        }else{
        shader.safeGetUniform("RbxLightDir").set(LIGHT.x,LIGHT.y,LIGHT.z);
        shader.safeGetUniform("RbxLamp0Color").set(KEY.x,KEY.y,KEY.z);
        shader.safeGetUniform("RbxLamp1Color").set(FILL.x,FILL.y,FILL.z);
        shader.safeGetUniform("RbxAmbient").set(AMBIENT.x,AMBIENT.y,AMBIENT.z);
        shader.safeGetUniform("RbxSkyAmbient").set(SKY.x*skyDim,SKY.y*skyDim,SKY.z*skyDim);
        shader.safeGetUniform("RbxBlockScale").set(blockScale);
        PlaceLight.upload(shader);
        }
        shader.safeGetUniform("RbxReflectTint").set(REFLECT_TINT.x,REFLECT_TINT.y,REFLECT_TINT.z);
        shader.safeGetUniform("RbxBlend").set(blend&&!gui?1f:0f);
        // default.hlsl outline: edgePixels = studs to the edge * pixels per stud; K folds the 1/4 and 1/2 of the viewport height of RenderView::prepare (outlineScaling) into one factor.
        var target=Minecraft.getInstance().getMainRenderTarget();
        float k=.125f*com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().m11()*target.height;
        shader.safeGetUniform("RbxOutline").set(k,shadingDistance(),outlines?1f:0f);
    }
    /**
     * CPU mirror of rbx_part for one point on a flat face: the 2016 colour of albedo (r,g,b) with this world normal, seen from camera, under this packed light.
     * Used by the capture probe to check the GPU pixels and by the reference swatches.
     */
    public static void reference(Vector3f normal,Vector3f point,Vector3f camera,int packedLight,float r,float g,float b,float specular,float power,Vector3f out) {
        if(blended){referenceBlended(normal,point,camera,packedLight,r,g,b,specular,power,out);return;}
        float sky=net.minecraft.client.renderer.LightTexture.sky(packedLight)/15f,block=net.minecraft.client.renderer.LightTexture.block(packedLight)/15f;
        float skylight=252f/255f*(1-(float)Math.pow(1-sky,4)),visible=Math.clamp((sky*15-12)/3,0,1);
        float torch=block/(4-3*block),tr=torch,tg=torch*((torch*.6f+.4f)*.6f+.4f),tb=torch*(torch*torch*.6f+.4f);
        float d=normal.dot(LIGHT),key=Math.max(d,0),fill=Math.max(-d,0);
        float lr=skylight*SKY.x*skyDim+tr*blockScale,lg=skylight*SKY.y*skyDim+tg*blockScale,lb=skylight*SKY.z*skyDim+tb*blockScale;
        Vector3f view=new Vector3f(camera).sub(point).normalize(),half=new Vector3f(LIGHT).add(view).normalize();
        float s=d>0?specular*visible*(float)Math.pow(Math.clamp(normal.dot(half),0,1),power):0;
        out.set((AMBIENT.x+(key*KEY.x+fill*FILL.x)*visible+lr)*r+KEY.x*s,(AMBIENT.y+(key*KEY.y+fill*FILL.y)*visible+lg)*g+KEY.y*s,(AMBIENT.z+(key*KEY.z+fill*FILL.z)*visible+lb)*b+KEY.z*s);
        out.set(Math.clamp(out.x,0,1),Math.clamp(out.y,0,1),Math.clamp(out.z,0,1));
    }
    public static void lightmap(int block,int sky,Vector3f out) {
        var pixels=((com.roblocraft.mixin.client.LightTextureAccess)Minecraft.getInstance().gameRenderer.lightTexture()).roblocraft$pixels();
        if(pixels==null){out.set(1,1,1);return;}
        int abgr=pixels.getPixelRGBA(Math.clamp(block,0,15),Math.clamp(sky,0,15));
        out.set((abgr&255)/255f,(abgr>>8&255)/255f,(abgr>>16&255)/255f);
    }
    private static void referenceBlended(Vector3f normal,Vector3f point,Vector3f camera,int packedLight,float r,float g,float b,float specular,float power,Vector3f out) {
        int block=net.minecraft.client.renderer.LightTexture.block(packedLight),sky=net.minecraft.client.renderer.LightTexture.sky(packedLight);
        Vector3f total=new Vector3f(),skyOnly=new Vector3f();lightmap(block,sky,total);lightmap(0,sky,skyOnly);
        float visible=Math.clamp((sky-12)/3f,0,1),vis=blendFloor+(1-blendFloor)*visible,hemi=.775f+.225f*normal.y,d=normal.dot(LIGHT),key=Math.max(d,0),fill=Math.max(-d,0);
        Vector3f view=new Vector3f(camera).sub(point).normalize(),half=new Vector3f(LIGHT).add(view).normalize();
        float s=d>0?specular*vis*(float)Math.pow(Math.clamp(normal.dot(half),0,1),power):0;
        float[] albedo={r,g,b};float[] sk={skyOnly.x,skyOnly.y,skyOnly.z},tot={total.x,total.y,total.z},keyColor={BLEND_KEY_COLOR.x,BLEND_KEY_COLOR.y,BLEND_KEY_COLOR.z},fillColor={BLEND_FILL_COLOR.x,BLEND_FILL_COLOR.y,BLEND_FILL_COLOR.z},spec={BLEND_SPEC.x,BLEND_SPEC.y,BLEND_SPEC.z},result=new float[3];
        for(int i=0;i<3;i++){
            float blockPart=Math.max(tot[i]-sk[i],0),light=sk[i]*(blendAmbient+blendHemi*hemi+(keyColor[i]*key+fillColor[i]*fill)*vis)+blockPart*hemi*blockScale;
            result[i]=Math.clamp(light*albedo[i]+spec[i]*s,0,1);
        }
        out.set(result[0],result[1],result[2]);
    }
}
