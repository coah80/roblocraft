package com.roblocraft.client.lighting;

import com.mojang.blaze3d.platform.GlStateManager;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Visuals;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

public final class PlaceLight {
    private static final int WIDTH=512,HEIGHT=256,BRDF=64,BRDF_SAMPLES=128,MAX_FACE=256,ENV_LEVELS=6,ENV_SAMPLES=32,ENV_CHAIN_FROM=3;
    private static final double[] ENV_ALPHA={0,.04,.165,.33,.64,1};
    private static final float[][] ENV_LOSS={{1.02f,1.023f,1.017f},{.999f,1.002f,.978f},{.989f,.994f,.969f},{.985f,.989f,.961f},{.983f,.983f,.951f},{.98f,.979f,.942f}};
    private static final float LAMP=1.056f,OPEN_SKY=.988f,KEY=.535f,FILL=.213f,SKY_SCALE=1.09f,OWN=.54f,SIDE=.115f,FADE=1/1800f;
    private static final float[][] DEFAULT_CUBE={{.2594f,.5782f,.8428f},{.2274f,.5703f,.8281f},{.1778f,.4427f,.7199f},{.2099f,.5379f,.8281f},{.2594f,.5703f,.8428f},{.2243f,.5615f,.8281f}};
    private static final float[] NOON={.2331f,.5458f,.8193f},DEFAULT_MEAN={.2137f,.5114f,.7608f},INDOOR_SIDE={.0457f,.0408f,.0379f},INDOOR_TOP={.0566f,.0546f,.0497f};
    private static final float[][] DIFFUSE_BY_CLOCK={
        {0,.0058f,.0096f,.0186f},{2,.0058f,.0096f,.0186f},{3,.0058f,.0139f,.0186f},{3.5f,.0058f,.0139f,.0235f},{4,.0058f,.0096f,.034f},{4.5f,.0096f,.0186f,.0394f},{5,.0139f,.0235f,.0505f},{5.25f,.0186f,.0286f,.0448f},{5.5f,.0235f,.0394f,.0394f},{5.75f,.0186f,.0286f,.0394f},{6,.0186f,.0235f,.0394f},{6.25f,.097f,.2149f,.3076f},
        {6.5f,.2331f,.5458f,.8193f},{17.5f,.2331f,.5458f,.8193f},{17.75f,.1211f,.2408f,.294f},{18,.0448f,.0448f,.0235f},{18.25f,.0139f,.0186f,.034f},{18.5f,.0096f,.0096f,.0394f},{19,.0096f,.0096f,.0394f},{20,.0096f,.0139f,.0394f},{21,.0058f,.0139f,.0235f},{22,.0058f,.0139f,.0186f},{23,.0058f,.0096f,.0186f},{24,.0058f,.0096f,.0186f}};
    static final Vector3f AMBIENT=new Vector3f(),SKY=new Vector3f(),LAMP_KEY=new Vector3f(),TOP=new Vector3f(1,1,1),BOTTOM=new Vector3f(1,1,1);
    private static final Vector3f LAMP_FILL=new Vector3f();
    static final float[][] CUBE=new float[6][3];
    private static final float[][] SKY_CUBE=new float[6][3];
    static final float[] INDOOR_SIDES=new float[3],INDOOR_TOPS=new float[3];
    private static final float[][] FACE_MEANS=new float[6][3];
    private static final String[] CUBE_NAMES={"RbxCubeX0","RbxCubeX1","RbxCubeY0","RbxCubeY1","RbxCubeZ0","RbxCubeZ1"};
    private static final int[][] CUBE_FACES={{1,4,5,2,3},{0,4,5,2,3},{2,0,1,4,5},{3,0,1,4,5},{4,0,1,2,3},{5,0,1,2,3}};
    private static float envSpec,shadows,indoorScale=1,fogRate,fogOffset,sunSpec=1;
    private static boolean fogOn;
    private static int environment,brdf,environmentGeneration;
    private static ResourceLocation[] built;
    static{for(int i=0;i<6;i++)SKY_CUBE[i]=DEFAULT_CUBE[i].clone();}
    private PlaceLight(){}

    public static void update(Instance lighting,double clock,float brightness) {
        Vector3f a=RbxLighting.AMBIENT,o=RbxLighting.OUTDOOR_AMBIENT,tint=RbxLighting.LAMP_TINT;
        float ed=(float)Visuals.number(lighting,"EnvironmentDiffuseScale",0);
        envSpec=(float)Visuals.number(lighting,"EnvironmentSpecularScale",0);
        boolean cast=Visuals.bool(lighting,"GlobalShadows",false);
        shadows=cast?1:0;
        AMBIENT.set(LAMP*a.x*a.x,LAMP*a.y*a.y,LAMP*a.z*a.z);
        float cover=PlaceClouds.sunCover();
        sunSpec=cover*cover;
        float sky=LAMP*OPEN_SKY*(2-cover);
        SKY.set(sky*Math.max(o.x*o.x-a.x*a.x,0),sky*Math.max(o.y*o.y-a.y*a.y,0),sky*Math.max(o.z*o.z-a.z*a.z,0));
        shifted(LAMP_KEY,KEY*brightness*cover,tint,RbxLighting.TOP_SHIFT);
        if(cast)LAMP_FILL.set(0,0,0);else shifted(LAMP_FILL,FILL*brightness,tint,RbxLighting.BOTTOM_SHIFT);
        float[] scale=diffuseScale(clock);
        for(int i=0;i<6;i++)for(int c=0;c<3;c++)CUBE[i][c]=ed*SKY_CUBE[i][c]*scale[c];
        for(int c=0;c<3;c++){INDOOR_SIDES[c]=ed*INDOOR_SIDE[c]*indoorScale*scale[c];INDOOR_TOPS[c]=ed*INDOOR_TOP[c]*indoorScale*scale[c];}
        com.roblocraft.luau.client.VisualLighting.skyGradient(clock,BOTTOM,TOP);
        BOTTOM.mul(BOTTOM);TOP.mul(TOP);
    }
    private static void shifted(Vector3f out,float strength,Vector3f tint,Vector3f shift) {
        float r=strength*tint.x*tint.x,g=strength*tint.y*tint.y,b=strength*tint.z*tint.z;
        float length=(float)Math.sqrt(r*r+g*g+b*b),base=(shift.x+shift.y+shift.z)/3;
        out.set(Math.max(r+(shift.x-base)*length,0),Math.max(g+(shift.y-base)*length,0),Math.max(b+(shift.z-base)*length,0));
    }
    private static float[] diffuseScale(double clock) {
        clock=(clock%24+24)%24;
        for(int k=1;k<DIFFUSE_BY_CLOCK.length;k++)if(clock<=DIFFUSE_BY_CLOCK[k][0]) {
            float[] a=DIFFUSE_BY_CLOCK[k-1],b=DIFFUSE_BY_CLOCK[k];float t=(float)(clock-a[0])/Math.max(b[0]-a[0],.0001f);
            return new float[]{(a[1]+(b[1]-a[1])*t)/NOON[0],(a[2]+(b[2]-a[2])*t)/NOON[1],(a[3]+(b[3]-a[3])*t)/NOON[2]};
        }
        return new float[]{1,1,1};
    }
    public static void upload(ShaderInstance shader) {
        shader.safeGetUniform("RbxLinAmbient").set(AMBIENT.x,AMBIENT.y,AMBIENT.z);
        shader.safeGetUniform("RbxLinSky").set(SKY.x,SKY.y,SKY.z);
        shader.safeGetUniform("RbxLinKey").set(LAMP_KEY.x,LAMP_KEY.y,LAMP_KEY.z);
        shader.safeGetUniform("RbxSunSpec").set(sunSpec);
        shader.safeGetUniform("RbxLinFill").set(LAMP_FILL.x,LAMP_FILL.y,LAMP_FILL.z);
        for(int i=0;i<6;i++)shader.safeGetUniform(CUBE_NAMES[i]).set(CUBE[i][0],CUBE[i][1],CUBE[i][2]);
        shader.safeGetUniform("RbxIndoorSide").set(INDOOR_SIDES[0],INDOOR_SIDES[1],INDOOR_SIDES[2]);
        shader.safeGetUniform("RbxIndoorTop").set(INDOOR_TOPS[0],INDOOR_TOPS[1],INDOOR_TOPS[2]);
        shader.safeGetUniform("RbxEnvTop").set(TOP.x,TOP.y,TOP.z);
        shader.safeGetUniform("RbxEnvBottom").set(BOTTOM.x,BOTTOM.y,BOTTOM.z);
        shader.safeGetUniform("RbxEnvSpec").set(environment==0?0f:envSpec);
        shader.safeGetUniform("RbxEnvFade").set(FADE);
        shader.safeGetUniform("RbxShadows").set(shadows);
    }
    public static int environment(){return environment;}
    public static void atmosphere(boolean on,float rate,float offset){fogOn=on;fogRate=rate;fogOffset=offset;}
    static boolean fogOn(){return fogOn;}
    static float fogRate(){return fogRate;}
    static float fogOffset(){return fogOffset;}
    public static boolean castsShadows(){return shadows>.5f;}
    public static int brdf(){if(brdf==0)brdf=buildBrdf();return brdf;}
    public static void sky(ResourceLocation[] faces,boolean standard) {
        if(Arrays.equals(faces,built))return;
        built=faces.clone();
        int[][] sizes=new int[6][2];ByteBuffer[] pixels=new ByteBuffer[6];
        for(int i=0;i<6;i++)pixels[i]=readFace(faces[i],sizes[i]);
        for(int i=0;i<6;i++)if(pixels[i]==null){for(ByteBuffer p:pixels)if(p!=null)MemoryUtil.memFree(p);built=null;return;}
        for(int i=0;i<6;i++)mean(pixels[i],sizes[i],FACE_MEANS[i]);
        int generation=++environmentGeneration;
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                FloatBuffer[] levels=prefilter(pixels,sizes);
                for(ByteBuffer p:pixels)MemoryUtil.memFree(p);
                Minecraft.getInstance().execute(()->{
                    if(generation==environmentGeneration)uploadEnvironment(levels);
                    else for(FloatBuffer level:levels)MemoryUtil.memFree(level);
                });
            });
        }catch(java.util.concurrent.RejectedExecutionException ex){
            for(ByteBuffer p:pixels)MemoryUtil.memFree(p);
            built=null;
        }
        float luminance=0,standardLuminance=0;
        for(int c=0;c<3;c++){float sum=0;for(float[] face:FACE_MEANS)sum+=face[c]/6;luminance+=sum;standardLuminance+=DEFAULT_MEAN[c];}
        indoorScale=standard?1:luminance/standardLuminance;
        for(int i=0;i<6;i++) {
            if(standard){SKY_CUBE[i]=DEFAULT_CUBE[i].clone();continue;}
            int[] order=CUBE_FACES[i];
            for(int c=0;c<3;c++)SKY_CUBE[i][c]=SKY_SCALE*(OWN*FACE_MEANS[order[0]][c]+SIDE*(FACE_MEANS[order[1]][c]+FACE_MEANS[order[2]][c]+FACE_MEANS[order[3]][c]+FACE_MEANS[order[4]][c]));
        }
    }
    private static ByteBuffer readFace(ResourceLocation face,int[] size) {
        var texture=Minecraft.getInstance().getTextureManager().getTexture(face);
        if(texture==null)return null;
        GlStateManager._bindTexture(texture.getId());
        int level=0,width=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH);
        while(width>MAX_FACE){int next=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,level+1,GL11.GL_TEXTURE_WIDTH);if(next<=0)break;level++;width=next;}
        int height=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,level,GL11.GL_TEXTURE_HEIGHT);
        if(width<=0||height<=0)return null;
        ByteBuffer out=MemoryUtil.memAlloc(width*height*4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,1);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D,level,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,out);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,4);
        size[0]=width;size[1]=height;
        return out;
    }
    private static void mean(ByteBuffer pixels,int[] size,float[] out) {
        double r=0,g=0,b=0;int n=size[0]*size[1];
        for(int i=0;i<n;i++){float x=(pixels.get(i*4)&255)/255f,y=(pixels.get(i*4+1)&255)/255f,z=(pixels.get(i*4+2)&255)/255f;r+=x*x;g+=y*y;b+=z*z;}
        out[0]=(float)(r/n);out[1]=(float)(g/n);out[2]=(float)(b/n);
    }
    private static FloatBuffer[] prefilter(ByteBuffer[] pixels,int[][] sizes) {
        FloatBuffer[] levels=new FloatBuffer[ENV_LEVELS];
        float[] color=new float[3],source=null;
        for(int level=0;level<ENV_LEVELS;level++) {
            int w=WIDTH>>level,h=HEIGHT>>level,samples=level==0?1:ENV_SAMPLES<<level;
            double alpha=ENV_ALPHA[level];
            float[] loss=ENV_LOSS[level],filtered=level>=ENV_CHAIN_FROM-1?new float[w*h*3]:null;
            double[] hx=new double[samples],hy=new double[samples],hz=new double[samples];
            for(int i=0;i<samples;i++) {
                double u=(i+.5)/samples,v=Integer.toUnsignedLong(Integer.reverse(i))*2.3283064365386963e-10;
                double cos=level==0?1:Math.sqrt((1-v)/(1+(alpha*alpha-1)*v)),sin=Math.sqrt(Math.max(1-cos*cos,0));
                hx[i]=sin*Math.cos(2*Math.PI*u);hy[i]=sin*Math.sin(2*Math.PI*u);hz[i]=cos;
            }
            FloatBuffer data=MemoryUtil.memAllocFloat(w*h*4);
            for(int y=0;y<h;y++) {
                double theta=(y+.5)/h*Math.PI,ry=Math.cos(theta),s=Math.sin(theta);
                for(int x=0;x<w;x++) {
                    double phi=((x+.5)/w-.5)*2*Math.PI,rx=s*Math.cos(phi),rz=s*Math.sin(phi);
                    double ax=Math.abs(rz)<.9?0:1,az=Math.abs(rz)<.9?1:0;
                    double tx=ry*az,ty=az*-rx+ax*rz,tz=-ry*ax,length=Math.sqrt(tx*tx+ty*ty+tz*tz);
                    tx/=length;ty/=length;tz/=length;
                    double bx=ry*tz-rz*ty,by=rz*tx-rx*tz,bz=rx*ty-ry*tx;
                    double r=0,g=0,b=0,weight=0;
                    for(int i=0;i<samples;i++) {
                        double px=tx*hx[i]+bx*hy[i]+rx*hz[i],py=ty*hx[i]+by*hy[i]+ry*hz[i],pz=tz*hx[i]+bz*hy[i]+rz*hz[i];
                        double dot=px*rx+py*ry+pz*rz,lx=2*dot*px-rx,ly=2*dot*py-ry,lz=2*dot*pz-rz,lit=lx*rx+ly*ry+lz*rz;
                        if(lit<=0)continue;
                        if(level>=ENV_CHAIN_FROM)sampleLevel(source,w*2,h*2,lx,ly,lz,color);
                        else sampleSky(pixels,sizes,lx,ly,lz,color);
                        r+=color[0]*lit;g+=color[1]*lit;b+=color[2]*lit;weight+=lit;
                    }
                    float red=(float)(r/weight),green=(float)(g/weight),blue=(float)(b/weight);
                    if(filtered!=null){int at=(y*w+x)*3;filtered[at]=red;filtered[at+1]=green;filtered[at+2]=blue;}
                    data.put(red*loss[0]).put(green*loss[1]).put(blue*loss[2]).put(1f);
                }
            }
            data.flip();
            levels[level]=data;
            source=filtered;
        }
        return levels;
    }
    private static void uploadEnvironment(FloatBuffer[] levels) {
        if(environment==0)environment=GL11.glGenTextures();
        GlStateManager._bindTexture(environment);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_BASE_LEVEL,0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL12.GL_TEXTURE_MAX_LEVEL,ENV_LEVELS-1);
        for(int level=0;level<ENV_LEVELS;level++) {
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D,level,GL30.GL_RGBA16F,WIDTH>>level,HEIGHT>>level,0,GL11.GL_RGBA,GL11.GL_FLOAT,levels[level]);
            MemoryUtil.memFree(levels[level]);
        }
        GlStateManager._bindTexture(0);
    }
    private static void sampleLevel(float[] map,int w,int h,double rx,double ry,double rz,float[] out) {
        double fx=(Math.atan2(rz,rx)/(2*Math.PI)+.5)*w-.5,fy=Math.acos(Math.clamp(ry,-1,1))/Math.PI*h-.5;
        int x0=(int)Math.floor(fx),y0=(int)Math.floor(fy);
        float tx=(float)(fx-x0),ty=(float)(fy-y0);
        int x1=Math.floorMod(x0+1,w),y1=Math.clamp(y0+1,0,h-1);x0=Math.floorMod(x0,w);y0=Math.clamp(y0,0,h-1);
        for(int c=0;c<3;c++) {
            float a=map[(y0*w+x0)*3+c],b=map[(y0*w+x1)*3+c],d=map[(y1*w+x0)*3+c],e=map[(y1*w+x1)*3+c];
            out[c]=(a+(b-a)*tx)*(1-ty)+(d+(e-d)*tx)*ty;
        }
    }
    private static void sampleSky(ByteBuffer[] pixels,int[][] sizes,double rx,double ry,double rz,float[] out) {
        double ax=Math.abs(rx),ay=Math.abs(ry),az=Math.abs(rz),u,v;int face;
        if(ax>=ay&&ax>=az){face=rx>0?1:0;u=(rx>0?rz:-rz)/ax;v=-ry/ax;}
        else if(ay>=ax&&ay>=az){face=ry>0?2:3;u=-rz/ay;v=(ry>0?-rx:rx)/ay;}
        else{face=rz>0?4:5;u=(rz>0?-rx:rx)/az;v=-ry/az;}
        bilinear(pixels[face],sizes[face],u*.5+.5,v*.5+.5,out);
    }
    private static void bilinear(ByteBuffer pixels,int[] size,double u,double v,float[] out) {
        int w=size[0],h=size[1];
        double fx=Math.clamp(u,0,1)*w-.5,fy=Math.clamp(v,0,1)*h-.5;
        int x0=(int)Math.floor(fx),y0=(int)Math.floor(fy);
        float tx=(float)(fx-x0),ty=(float)(fy-y0);
        int x1=Math.clamp(x0+1,0,w-1),y1=Math.clamp(y0+1,0,h-1);x0=Math.clamp(x0,0,w-1);y0=Math.clamp(y0,0,h-1);
        for(int c=0;c<3;c++) {
            float a=linear(pixels,(y0*w+x0)*4+c),b=linear(pixels,(y0*w+x1)*4+c),d=linear(pixels,(y1*w+x0)*4+c),e=linear(pixels,(y1*w+x1)*4+c);
            out[c]=(a+(b-a)*tx)*(1-ty)+(d+(e-d)*tx)*ty;
        }
    }
    private static float linear(ByteBuffer pixels,int at){float value=(pixels.get(at)&255)/255f;return value*value;}
    private static int buildBrdf() {
        FloatBuffer data=BufferUtils.createFloatBuffer(BRDF*BRDF*2);
        for(int y=0;y<BRDF;y++)for(int x=0;x<BRDF;x++) {
            float[] pair=integrate((x+.5f)/BRDF,(y+.5f)/BRDF);
            data.put(pair[0]).put(pair[1]);
        }
        data.flip();
        int id=GL11.glGenTextures();
        GlStateManager._bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_RG16F,BRDF,BRDF,0,GL30.GL_RG,GL11.GL_FLOAT,data);
        GlStateManager._bindTexture(0);
        return id;
    }
    private static float[] integrate(float roughness,float cosView) {
        float alpha=roughness*roughness,k=alpha*.5f,viewX=(float)Math.sqrt(Math.max(1-cosView*cosView,0));
        float scale=0,bias=0;
        for(int i=0;i<BRDF_SAMPLES;i++) {
            float u=(i+.5f)/BRDF_SAMPLES,v=Integer.reverse(i)*2.3283064365386963e-10f;
            if(v<0)v+=1;
            float cos=(float)Math.sqrt((1-v)/(1+(alpha*alpha-1)*v)),sin=(float)Math.sqrt(Math.max(1-cos*cos,0));
            float halfX=sin*(float)Math.cos(2*Math.PI*u),viewDotHalf=viewX*halfX+cosView*cos;
            float lightZ=2*viewDotHalf*cos-cosView;
            if(lightZ<=0||viewDotHalf<=0)continue;
            float visibility=(cosView/(cosView*(1-k)+k))*(lightZ/(lightZ*(1-k)+k))*viewDotHalf/(cos*cosView);
            float fresnel=(float)Math.pow(1-viewDotHalf,5);
            scale+=(1-fresnel)*visibility;bias+=fresnel*visibility;
        }
        return new float[]{scale/BRDF_SAMPLES,bias/BRDF_SAMPLES};
    }
}
