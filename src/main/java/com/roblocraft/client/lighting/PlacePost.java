package com.roblocraft.client.lighting;

import com.mojang.blaze3d.platform.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import net.minecraft.client.renderer.ShaderInstance;

public final class PlacePost {
    private static final double BASE_PIXELS=2073600,BASE_SIZE=7,MAX_DEPTH=5.999;
    private static final int MAX_LEVELS=5,QUARTERS=4,GAUSS_PAIRS=7,RAY_BASE_STEPS=12,AO_TARGETS=3,AO_UNIT=29,BEHIND_UNIT=31;
    private static final float AO_MAX_TEXELS=18f;
    private static final int[] RAY_STEPS={3,6,9,12};
    private static final String VERTEX="""
        #version 150
        out vec2 uv;
        void main(){vec2 p=vec2((gl_VertexID&1)*4-1,(gl_VertexID&2)*2-1);uv=p*.5+.5;gl_Position=vec4(p,0.0,1.0);}
        """;
    private static final String DOWN="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        uniform vec2 Bloom;
        uniform float Bright;
        in vec2 uv;
        out vec4 color;
        vec3 tap(vec2 o){vec3 c=texture(Source,uv+o*Step).rgb;return Bright>.5?c*c:c;}
        void main(){
            vec3 s=tap(vec2(0))+tap(vec2(.75,0))+tap(vec2(-.75,0))+tap(vec2(0,.75))+tap(vec2(0,-.75))+tap(vec2(.7051228))+tap(vec2(-.7051228))+tap(vec2(.7051228,-.7051228))+tap(vec2(-.7051228,.7051228));
            s/=9.0;
            if(Bright>.5){float m=max(s.r,max(s.g,s.b));s*=max(m-Bloom.y,0.0)/(m+.001)*Bloom.x;}
            color=vec4(s,1.0);
        }
        """;
    private static final String UP="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        uniform float Weight;
        in vec2 uv;
        out vec4 color;
        vec3 tap(float x,float y){return texture(Source,uv+vec2(x,y)*2.0*Step).rgb;}
        void main(){
            vec3 s=tap(-1.0,-1.0)+tap(1.0,-1.0)+tap(-1.0,1.0)+tap(1.0,1.0)+2.0*(tap(0.0,-1.0)+tap(0.0,1.0)+tap(-1.0,0.0)+tap(1.0,0.0))+4.0*tap(0.0,0.0);
            color=vec4(s*.0625*Weight,1.0);
        }
        """;
    private static final String AVERAGE="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        in vec2 uv;
        out vec4 color;
        void main(){color=vec4((texture(Source,uv+Step).rgb+texture(Source,uv-Step).rgb+texture(Source,uv+vec2(Step.x,-Step.y)).rgb+texture(Source,uv+vec2(-Step.x,Step.y)).rgb)*.25,1.0);}
        """;
    private static final String COMPOSITE="""
        #version 150
        uniform sampler2D Source;
        uniform sampler2D Glow;
        uniform sampler2D Rays;
        in vec2 uv;
        out vec4 color;
        void main(){vec3 t=texture(Source,uv).rgb;color=vec4(sqrt(clamp(t*t+texture(Glow,uv).rgb+texture(Rays,uv).rgb,0.0,4.0)),1.0);}
        """;
    private static final String GAUSSIAN="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        uniform vec2 Taps[7];
        uniform float Total;
        in vec2 uv;
        out vec4 color;
        void main(){
            vec3 sum=texture(Source,uv).rgb;
            for(int i=0;i<7;i++){vec2 o=Step*Taps[i].x;sum+=(texture(Source,uv+o).rgb+texture(Source,uv-o).rgb)*Taps[i].y;}
            color=vec4(sum/Total,1.0);
        }
        """;
    private static final String MASK="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        in vec2 uv;
        out vec4 color;
        void main(){
            float z=max(max(texture(Source,uv+Step).r,texture(Source,uv-Step).r),max(texture(Source,uv+vec2(Step.x,-Step.y)).r,texture(Source,uv+vec2(-Step.x,Step.y)).r));
            color=vec4(vec3(step(.99999,z)),1.0);
        }
        """;
    private static final String MARCH="""
        float reach(vec2 clip){
            vec2 d=Sun-clip;
            d=mix(d,vec2(.00001),lessThan(abs(d),vec2(.00001)));
            vec2 s=(sign(d)-clip)/d;
            return min(min(s.x<0.0?1.0:s.x,s.y<0.0?1.0:s.y),1.0);
        }
        """;
    private static final String RAYS="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Sun;
        uniform vec2 Size;
        uniform vec2 Frustum;
        uniform vec3 SunView;
        uniform vec3 Tint;
        uniform float Phase;
        uniform int Steps;
        in vec2 uv;
        out vec4 color;
        """+MARCH+"""
        void main(){
            vec2 clip=uv*2.0-1.0,stepv=(clip-Sun)*.5*reach(clip)/float(Steps);
            float jitter=fract(52.9829189*fract(dot(floor(uv*Size),vec2(.06711056,.00583715))));
            vec2 p=uv+stepv*jitter-stepv;
            float count=0.0;
            for(int i=0;i<Steps;i++){count+=texture(Source,p).r>=.5?1.0:0.0;p-=stepv;}
            float s=inversesqrt(clamp(1.0+Phase*Phase-2.0*Phase*dot(normalize(vec3(clip*Frustum,-1.0)),SunView),.01,1.0));
            color=vec4(Tint*(count/float(Steps))*(1.0-Phase*Phase)*s*s*s,1.0);
        }
        """;
    private static final String RADIAL="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Sun;
        uniform int Steps;
        in vec2 uv;
        out vec4 color;
        """+MARCH+"""
        void main(){
            vec2 clip=uv*2.0-1.0,stepv=(clip-Sun)*.25*reach(clip)/float(Steps),p=uv-stepv;
            vec3 sum=vec3(0);
            for(int i=0;i<Steps;i++){sum+=texture(Source,p).rgb;p-=stepv;}
            color=vec4(sum/float(Steps),1.0);
        }
        """;
    private static final String AO_DEPTH="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Linear;
        out vec4 color;
        float studs(ivec2 p){float z=texelFetch(Source,p,0).r;return z>=1.0?100000.0:Linear.y/(z*2.0-1.0+Linear.x)/.36;}
        void main(){ivec2 p=ivec2(gl_FragCoord.xy)*2;color=vec4(min(min(studs(p),studs(p+ivec2(1,0))),min(studs(p+ivec2(0,1)),studs(p+ivec2(1,1)))),0.0,0.0,1.0);}
        """;
    private static final String BEHIND="""
        #version 150
        uniform sampler2D Source;
        uniform sampler2D Depth;
        uniform vec2 Linear;
        out vec4 color;
        void main(){ivec2 p=ivec2(gl_FragCoord.xy);float z=texelFetch(Depth,p,0).r;gl_FragDepth=z;color=vec4(texelFetch(Source,p,0).rgb,z>=1.0?-1.0:Linear.y/(z*2.0-1.0+Linear.x)/.36);}
        """;
    private static final String DEPTH_ONLY="""
        #version 150
        uniform sampler2D Source;
        out vec4 color;
        void main(){gl_FragDepth=texelFetch(Source,ivec2(gl_FragCoord.xy),0).r;color=vec4(0.0);}
        """;
    private static final String AO_MAIN="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Size;
        uniform vec2 Project;
        uniform vec2 Reach;
        out vec4 color;
        const float RADIUS=5.0,FALLOFF=1.0/(RADIUS*RADIUS),STRENGTH=2.25,BIAS=.3,TAIL=.03,FADE_START=500.0,FADE_END=800.0;
        const int DIRECTIONS=8,STEPS=4;
        vec3 at(ivec2 p){p=clamp(p,ivec2(0),ivec2(Size)-1);float z=texelFetch(Source,p,0).r;return vec3(((vec2(p)+.5)/Size*2.0-1.0)/Project*z,z);}
        void main(){
            ivec2 p=ivec2(gl_FragCoord.xy);
            vec3 here=at(p);
            if(here.z>=FADE_END){color=vec4(1.0,here.z,0.0,1.0);return;}
            vec3 left=here-at(p-ivec2(1,0)),right=at(p+ivec2(1,0))-here,down=here-at(p-ivec2(0,1)),up=at(p+ivec2(0,1))-here;
            vec3 n=normalize(cross(dot(down,down)<dot(up,up)?down:up,dot(left,left)<dot(right,right)?left:right));
            float reach=min(Reach.x,RADIUS*Reach.y/here.z);
            int mixed=p.x^p.y;
            float pattern=float((mixed&1)<<3|(p.y&1)<<2|(mixed&2)|(p.y&2)>>1)/16.0;
            float turn=pattern*.7853982,jitter=fract(pattern*5.0+.03125),sum=0.0;
            for(int i=0;i<DIRECTIONS;i++){
                float angle=turn+float(i)*.7853982;
                vec2 direction=vec2(cos(angle),sin(angle));
                for(int j=0;j<STEPS;j++){
                    vec3 toward=at(p+ivec2(round(direction*max((float(j)+jitter)/float(STEPS)*reach,1.0))))-here;
                    float squared=dot(toward,toward),fall=max(1.0-squared*FALLOFF,0.0);
                    sum+=max(dot(n,toward)/sqrt(squared+.000001)-BIAS,0.0)*max(fall*fall,TAIL);
                }
            }
            float occlusion=max(1.0-STRENGTH*sum/float(DIRECTIONS*STEPS),0.0);
            color=vec4(mix(occlusion,1.0,clamp((here.z-FADE_START)/(FADE_END-FADE_START),0.0,1.0)),here.z,0.0,1.0);
        }
        """;
    private static final String AO_BLUR="""
        #version 150
        uniform sampler2D Source;
        uniform vec2 Step;
        in vec2 uv;
        out vec4 color;
        void main(){
            vec2 center=texture(Source,uv).rg;
            float limit=center.y*.064,sum=center.x,total=1.0;
            for(int i=1;i<=4;i++){
                float w=exp(-float(i*i)*.08);
                vec2 a=texture(Source,uv+Step*float(i)).rg,b=texture(Source,uv-Step*float(i)).rg;
                if(abs(a.y-center.y)<limit){sum+=a.x*w;total+=w;}
                if(abs(b.y-center.y)<limit){sum+=b.x*w;total+=w;}
            }
            color=vec4(sum/total,center.y,0.0,1.0);
        }
        """;
    private static final int[] AO_TEXTURES=new int[AO_TARGETS],AO_BUFFERS=new int[AO_TARGETS];
    private static final int[] LEVEL_TEXTURES=new int[MAX_LEVELS],LEVEL_BUFFERS=new int[MAX_LEVELS],LEVEL_W=new int[MAX_LEVELS],LEVEL_H=new int[MAX_LEVELS];
    private static final int[] QUARTER_TEXTURES=new int[QUARTERS],QUARTER_BUFFERS=new int[QUARTERS];
    private static final float[] GAUSS_TAPS=new float[GAUSS_PAIRS*2];
    private static int down,downStep,downBloom,downBright,up,upStep,upWeight,average,averageStep,composite,gaussian,gaussianStep,gaussianTaps,gaussianTotal,mask,maskStep;
    private static int rays,raySun,raySize,rayFrustum,rayView,rayTint,rayPhase,raySteps,radial,radialSun,radialSteps;
    private static int aoDepth,aoDepthLinear,aoMain,aoMainSize,aoMainProject,aoMainReach,aoBlur,aoBlurStep,aoW,aoH,aoProgram,behind,behindLinear,behindTexture,behindBuffer,behindProgram,behindDepth,behindMain,depthOnly;
    private static int vao,black,width,height,quarterW,quarterH,sceneTexture,sceneBuffer,oldProgram,oldVao;
    private static boolean failed;
    private PlacePost(){}
    public static boolean prepare(int w,int h){
        if(failed)return false;
        if(down==0&&!link())return false;
        if(w==width&&h==height&&sceneBuffer!=0)return true;
        release();
        width=w;height=h;
        quarterW=Math.max(w>>2,1);quarterH=Math.max(h>>2,1);
        sceneTexture=target(w,h);sceneBuffer=buffer(sceneTexture);
        behindTexture=target(w,h);behindBuffer=buffer(behindTexture);
        behindDepth=depthTarget(w,h);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_DEPTH_ATTACHMENT,GL11.GL_TEXTURE_2D,behindDepth,0);
        behindMain=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,behindMain);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_DEPTH_ATTACHMENT,GL11.GL_TEXTURE_2D,behindDepth,0);
        GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
        boolean complete=complete(sceneBuffer)&&complete(behindBuffer);
        for(int i=0;i<MAX_LEVELS;i++){
            LEVEL_W[i]=Math.max(w>>(i+1),1);LEVEL_H[i]=Math.max(h>>(i+1),1);
            LEVEL_TEXTURES[i]=target(LEVEL_W[i],LEVEL_H[i]);LEVEL_BUFFERS[i]=buffer(LEVEL_TEXTURES[i]);
            complete&=complete(LEVEL_BUFFERS[i]);
        }
        for(int i=0;i<QUARTERS;i++){
            QUARTER_TEXTURES[i]=target(quarterW,quarterH);QUARTER_BUFFERS[i]=buffer(QUARTER_TEXTURES[i]);
            complete&=complete(QUARTER_BUFFERS[i]);
        }
        aoW=Math.max(w>>1,1);aoH=Math.max(h>>1,1);
        for(int i=0;i<AO_TARGETS;i++){
            AO_TEXTURES[i]=format(aoW,aoH,i==0?GL30.GL_R32F:GL30.GL_RG16F,i==0?GL11.GL_RED:GL30.GL_RG);AO_BUFFERS[i]=buffer(AO_TEXTURES[i]);
            complete&=complete(AO_BUFFERS[i]);
        }
        if(!complete){com.roblocraft.Roblocraft.LOGGER.warn("[PlacePost] framebuffer incomplete");release();failed=true;}
        return complete;
    }
    public static void bindScene(){
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,sceneBuffer);
        GlStateManager._viewport(0,0,width,height);
    }
    public static int scene(){return sceneTexture;}
    public static int none(){return black();}
    public static int occlusion(int depth,float m00,float m11,float m22,float m32){
        begin();
        GL20.glUseProgram(aoDepth);
        GL20.glUniform2f(aoDepthLinear,m22,m32);
        pass(AO_BUFFERS[0],depth,aoW,aoH);
        GL20.glUseProgram(aoMain);
        GL20.glUniform2f(aoMainSize,aoW,aoH);
        GL20.glUniform2f(aoMainProject,m00,m11);
        GL20.glUniform2f(aoMainReach,AO_MAX_TEXELS,m11*aoH*.5f);
        pass(AO_BUFFERS[1],AO_TEXTURES[0],aoW,aoH);
        GL20.glUseProgram(aoBlur);
        GL20.glUniform2f(aoBlurStep,1f/aoW,0f);
        pass(AO_BUFFERS[2],AO_TEXTURES[1],aoW,aoH);
        GL20.glUniform2f(aoBlurStep,0f,1f/aoH);
        pass(AO_BUFFERS[1],AO_TEXTURES[2],aoW,aoH);
        end();
        return AO_TEXTURES[1];
    }
    public static void bindOcclusion(ShaderInstance shader,int texture){
        int old=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+AO_UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
        GL13.glActiveTexture(old);
        if(aoProgram==shader.getId())return;
        aoProgram=shader.getId();
        int program=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(aoProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(aoProgram,"AoMap"),AO_UNIT);
        GL20.glUseProgram(program);
    }
    public static void captureBehind(int color,int depth,float m22,float m32){
        begin();
        GL20.glUseProgram(behind);
        GL20.glUniform2f(behindLinear,m22,m32);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);GlStateManager._bindTexture(depth);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        pass(behindBuffer,color,width,height);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);GlStateManager._bindTexture(0);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        end();
    }
    public static void bindBehindDepth(int color){
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,behindMain);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,color,0);
    }
    public static void writeBehindDepth(int buffer,int w,int h){
        begin();
        GL20.glUseProgram(depthOnly);
        pass(buffer,behindDepth,w,h);
        end();
    }
    public static void bindBehind(ShaderInstance shader){
        int old=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+BEHIND_UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,behindTexture);
        GL13.glActiveTexture(old);
        if(behindProgram==shader.getId())return;
        behindProgram=shader.getId();
        int program=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(behindProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(behindProgram,"BehindColor"),BEHIND_UNIT);
        GL20.glUseProgram(program);
    }
    public static int bloom(float intensity,float size,float threshold){
        if(intensity<=0||threshold>=4)return black();
        double base=Math.log(pixelScale())/Math.log(2),wide=Math.max(Math.log(size/BASE_SIZE)/Math.log(2),0);
        double depth=Math.min(Math.max(base+wide,-1)+3,MAX_DEPTH);
        int count=(int)depth;float fraction=(float)(depth-count);
        int srcRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),dstRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),srcAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),dstAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        begin();
        GL20.glUseProgram(down);
        GL20.glUniform2f(downBloom,intensity,threshold);
        for(int i=0;i<count;i++){
            GL20.glUniform1f(downBright,i==0?1f:0f);
            GL20.glUniform2f(downStep,1f/LEVEL_W[i],1f/LEVEL_H[i]);
            pass(LEVEL_BUFFERS[i],i==0?sceneTexture:LEVEL_TEXTURES[i-1],LEVEL_W[i],LEVEL_H[i]);
        }
        GL20.glUseProgram(up);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE,GL11.GL_ONE);
        for(int i=count-2;i>=0;i--){
            GL20.glUniform1f(upWeight,i==count-2?fraction:1f);
            GL20.glUniform2f(upStep,1f/LEVEL_W[i],1f/LEVEL_H[i]);
            pass(LEVEL_BUFFERS[i],LEVEL_TEXTURES[i+1],LEVEL_W[i],LEVEL_H[i]);
        }
        GL11.glDisable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(srcRgb,dstRgb,srcAlpha,dstAlpha);
        end();
        return LEVEL_TEXTURES[0];
    }
    public static int sunRays(int depth,float sunX,float sunY,float frustumX,float frustumY,float viewX,float viewY,float viewZ,float phase,float red,float green,float blue){
        int steps=RAY_STEPS[RAY_STEPS.length-1];
        for(int candidate:RAY_STEPS)if(pixelScale()*RAY_BASE_STEPS<=candidate){steps=candidate;break;}
        begin();
        GL20.glUseProgram(mask);
        GL20.glUniform2f(maskStep,1f/width,1f/height);
        pass(QUARTER_BUFFERS[0],depth,quarterW,quarterH);
        GL20.glUseProgram(rays);
        GL20.glUniform2f(raySun,sunX,sunY);
        GL20.glUniform2f(raySize,quarterW,quarterH);
        GL20.glUniform2f(rayFrustum,frustumX,frustumY);
        GL20.glUniform3f(rayView,viewX,viewY,viewZ);
        GL20.glUniform3f(rayTint,red,green,blue);
        GL20.glUniform1f(rayPhase,phase);
        GL20.glUniform1i(raySteps,steps);
        pass(QUARTER_BUFFERS[1],QUARTER_TEXTURES[0],quarterW,quarterH);
        GL20.glUseProgram(radial);
        GL20.glUniform2f(radialSun,sunX,sunY);
        GL20.glUniform1i(radialSteps,steps);
        pass(QUARTER_BUFFERS[0],QUARTER_TEXTURES[1],quarterW,quarterH);
        end();
        return QUARTER_TEXTURES[0];
    }
    public static int blur(int glow,int sunRays,float size){
        float sigma=Math.clamp(size*.125f,1f,7f),total=1;
        for(int i=0;i<GAUSS_PAIRS;i++){
            float near=2*i+1,far=near+1,q=2*sigma*sigma,nearWeight=(float)Math.exp(-near*near/q),farWeight=(float)Math.exp(-far*far/q),weight=nearWeight+farWeight;
            GAUSS_TAPS[2*i]=near+farWeight/weight;GAUSS_TAPS[2*i+1]=weight;total+=2*weight;
        }
        begin();
        GL20.glUseProgram(average);
        GL20.glUniform2f(averageStep,1f/width,1f/height);
        pass(QUARTER_BUFFERS[1],sceneTexture,quarterW,quarterH);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);GlStateManager._bindTexture(glow);
        GlStateManager._activeTexture(GL13.GL_TEXTURE2);GlStateManager._bindTexture(sunRays);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(composite);
        pass(QUARTER_BUFFERS[2],QUARTER_TEXTURES[1],quarterW,quarterH);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);GlStateManager._bindTexture(0);
        GlStateManager._activeTexture(GL13.GL_TEXTURE2);GlStateManager._bindTexture(0);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GL20.glUseProgram(gaussian);
        GL20.glUniform2fv(gaussianTaps,GAUSS_TAPS);
        GL20.glUniform1f(gaussianTotal,total);
        GL20.glUniform2f(gaussianStep,1f/quarterW,0f);
        pass(QUARTER_BUFFERS[3],QUARTER_TEXTURES[2],quarterW,quarterH);
        GL20.glUniform2f(gaussianStep,0f,1f/quarterH);
        pass(QUARTER_BUFFERS[1],QUARTER_TEXTURES[3],quarterW,quarterH);
        end();
        return QUARTER_TEXTURES[1];
    }
    private static double pixelScale(){return Math.sqrt(width*(double)height/BASE_PIXELS);}
    private static void begin(){
        oldProgram=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        GL30.glBindVertexArray(vao);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GL11.glDisable(GL11.GL_BLEND);
    }
    private static void end(){
        GlStateManager._bindTexture(0);
        GL20.glUseProgram(oldProgram);GL30.glBindVertexArray(oldVao);
    }
    private static void pass(int buffer,int source,int w,int h){
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,buffer);
        GlStateManager._viewport(0,0,w,h);
        GlStateManager._bindTexture(source);
        GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
    }
    private static int target(int w,int h){return format(w,h,GL30.GL_RGBA16F,GL11.GL_RGBA);}
    private static int format(int w,int h,int internal,int layout){
        int id=GL11.glGenTextures();
        GlStateManager._bindTexture(id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,internal,w,h,0,layout,GL11.GL_FLOAT,(ByteBuffer)null);
        filter();
        GlStateManager._bindTexture(0);
        return id;
    }
    private static int depthTarget(int w,int h){
        int id=GL11.glGenTextures();
        GlStateManager._bindTexture(id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL30.GL_DEPTH_COMPONENT32F,w,h,0,GL11.GL_DEPTH_COMPONENT,GL11.GL_FLOAT,(ByteBuffer)null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(0);
        return id;
    }
    private static void filter(){
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
    }
    private static int buffer(int texture){
        int id=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,id);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,texture,0);
        GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        return id;
    }
    private static boolean complete(int buffer){
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,buffer);
        return GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)==GL30.GL_FRAMEBUFFER_COMPLETE;
    }
    private static void release(){
        if(sceneBuffer!=0){GL30.glDeleteFramebuffers(sceneBuffer);GlStateManager._deleteTexture(sceneTexture);sceneBuffer=0;sceneTexture=0;}
        if(behindBuffer!=0){GL30.glDeleteFramebuffers(behindBuffer);GlStateManager._deleteTexture(behindTexture);behindBuffer=0;behindTexture=0;}
        if(behindMain!=0){GL30.glDeleteFramebuffers(behindMain);GlStateManager._deleteTexture(behindDepth);behindMain=0;behindDepth=0;}
        for(int i=0;i<MAX_LEVELS;i++)if(LEVEL_BUFFERS[i]!=0){GL30.glDeleteFramebuffers(LEVEL_BUFFERS[i]);GlStateManager._deleteTexture(LEVEL_TEXTURES[i]);LEVEL_BUFFERS[i]=0;LEVEL_TEXTURES[i]=0;}
        for(int i=0;i<QUARTERS;i++)if(QUARTER_BUFFERS[i]!=0){GL30.glDeleteFramebuffers(QUARTER_BUFFERS[i]);GlStateManager._deleteTexture(QUARTER_TEXTURES[i]);QUARTER_BUFFERS[i]=0;QUARTER_TEXTURES[i]=0;}
        for(int i=0;i<AO_TARGETS;i++)if(AO_BUFFERS[i]!=0){GL30.glDeleteFramebuffers(AO_BUFFERS[i]);GlStateManager._deleteTexture(AO_TEXTURES[i]);AO_BUFFERS[i]=0;AO_TEXTURES[i]=0;}
    }
    private static int black(){
        if(black!=0)return black;
        black=GL11.glGenTextures();
        GlStateManager._bindTexture(black);
        ByteBuffer pixel=org.lwjgl.BufferUtils.createByteBuffer(4);
        pixel.put(0,(byte)0).put(1,(byte)0).put(2,(byte)0).put(3,(byte)-1);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,1,1,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixel);
        filter();
        GlStateManager._bindTexture(0);
        return black;
    }
    private static boolean link(){
        int previous=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int vertex=compile(GL20.GL_VERTEX_SHADER,VERTEX);
        int[] programs=new int[13];
        String[] sources={DOWN,UP,AVERAGE,COMPOSITE,GAUSSIAN,MASK,RAYS,RADIAL,AO_DEPTH,AO_MAIN,AO_BLUR,BEHIND,DEPTH_ONLY};
        boolean linked=vertex!=0;
        for(int i=0;i<sources.length&&linked;i++){
            int fragment=compile(GL20.GL_FRAGMENT_SHADER,sources[i]);
            programs[i]=fragment==0?0:program(vertex,fragment);
            if(fragment!=0)GL20.glDeleteShader(fragment);
            linked=programs[i]!=0;
        }
        if(vertex!=0)GL20.glDeleteShader(vertex);
        if(!linked){failed=true;return false;}
        down=programs[0];up=programs[1];average=programs[2];composite=programs[3];gaussian=programs[4];mask=programs[5];rays=programs[6];radial=programs[7];aoDepth=programs[8];aoMain=programs[9];aoBlur=programs[10];behind=programs[11];depthOnly=programs[12];
        for(int program:programs){GL20.glUseProgram(program);GL20.glUniform1i(GL20.glGetUniformLocation(program,"Source"),0);}
        GL20.glUseProgram(composite);
        GL20.glUniform1i(GL20.glGetUniformLocation(composite,"Glow"),1);GL20.glUniform1i(GL20.glGetUniformLocation(composite,"Rays"),2);
        GL20.glUseProgram(behind);
        GL20.glUniform1i(GL20.glGetUniformLocation(behind,"Depth"),1);
        GL20.glUseProgram(previous);
        downStep=GL20.glGetUniformLocation(down,"Step");downBloom=GL20.glGetUniformLocation(down,"Bloom");downBright=GL20.glGetUniformLocation(down,"Bright");
        upStep=GL20.glGetUniformLocation(up,"Step");upWeight=GL20.glGetUniformLocation(up,"Weight");
        averageStep=GL20.glGetUniformLocation(average,"Step");
        gaussianStep=GL20.glGetUniformLocation(gaussian,"Step");gaussianTaps=GL20.glGetUniformLocation(gaussian,"Taps");gaussianTotal=GL20.glGetUniformLocation(gaussian,"Total");
        maskStep=GL20.glGetUniformLocation(mask,"Step");
        raySun=GL20.glGetUniformLocation(rays,"Sun");raySize=GL20.glGetUniformLocation(rays,"Size");rayFrustum=GL20.glGetUniformLocation(rays,"Frustum");rayView=GL20.glGetUniformLocation(rays,"SunView");rayTint=GL20.glGetUniformLocation(rays,"Tint");rayPhase=GL20.glGetUniformLocation(rays,"Phase");raySteps=GL20.glGetUniformLocation(rays,"Steps");
        radialSun=GL20.glGetUniformLocation(radial,"Sun");radialSteps=GL20.glGetUniformLocation(radial,"Steps");
        aoDepthLinear=GL20.glGetUniformLocation(aoDepth,"Linear");
        behindLinear=GL20.glGetUniformLocation(behind,"Linear");
        aoMainSize=GL20.glGetUniformLocation(aoMain,"Size");aoMainProject=GL20.glGetUniformLocation(aoMain,"Project");aoMainReach=GL20.glGetUniformLocation(aoMain,"Reach");
        aoBlurStep=GL20.glGetUniformLocation(aoBlur,"Step");
        vao=GL30.glGenVertexArrays();
        return true;
    }
    private static int program(int vertex,int fragment){
        int linked=GL20.glCreateProgram();
        GL20.glAttachShader(linked,vertex);GL20.glAttachShader(linked,fragment);
        GL30.glBindFragDataLocation(linked,0,"color");
        GL20.glLinkProgram(linked);
        GL20.glDetachShader(linked,vertex);GL20.glDetachShader(linked,fragment);
        if(GL20.glGetProgrami(linked,GL20.GL_LINK_STATUS)!=0)return linked;
        com.roblocraft.Roblocraft.LOGGER.warn("[PlacePost] link failed: {}",GL20.glGetProgramInfoLog(linked));
        GL20.glDeleteProgram(linked);
        return 0;
    }
    private static int compile(int type,String source){
        int shader=GL20.glCreateShader(type);
        GL20.glShaderSource(shader,source);
        GL20.glCompileShader(shader);
        if(GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS)!=0)return shader;
        com.roblocraft.Roblocraft.LOGGER.warn("[PlacePost] compile failed: {}",GL20.glGetShaderInfoLog(shader));
        GL20.glDeleteShader(shader);
        return 0;
    }
}
