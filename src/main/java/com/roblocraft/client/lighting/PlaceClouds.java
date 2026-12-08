package com.roblocraft.client.lighting;

import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Visuals;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.vm.LuaVector;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

public final class PlaceClouds {
    private static final int BEER_SIZE=512,MARCH_STEPS=13,READ_DELAY=3,MAP_UNIT=13,FIELD_UNIT=14,DETAIL_UNIT=15,ADVECTION_UNIT=16,BEER_UNIT=17,ENV_UNIT=18,DDS_HEADER=128,DX10_HEADER=148,DX10_TAG=0x30315844;
    private static final float KM=.00028f,STUD=.36f,WIND_RATE=.00084f,WIND_WRAP=32.0513f,WIND_MAX=600,SUN_FLOOR=.5f,SUN_EASE=.15f,CEILING=6000,FADE_ABOVE=.001f;
    private static final long START=System.nanoTime();
    private static final String VERTEX="""
        #version 150
        out vec2 uv;
        void main(){vec2 p=vec2((gl_VertexID&1)*4-1,(gl_VertexID&2)*2-1);uv=p*.5+.5;gl_Position=vec4(p,0.0,1.0);}
        """;
    private static final String FIELD="""
        #version 150
        uniform sampler3D Field;
        uniform sampler3D Detail;
        uniform sampler2D Advection;
        uniform vec4 Shift;
        uniform vec3 LampDir;
        uniform vec2 Layer;
        in vec2 uv;
        out vec4 color;
        float field(vec3 p,float dens,float lod){
            vec3 adv=vec3(textureLod(Advection,p.xz*.125+vec2(0.0,Shift.w*-17.5),lod).xy*2.0-1.0,0.0).xzy;
            vec3 q=p;q.x+=Shift.w*39.0625;
            vec2 k=mix(vec2(.15,.07),vec2(.075,.05),dens);
            vec2 fine=vec2(.25,.0875)*(vec2(textureLod(Detail,q*.125+adv*k.x,lod).x,textureLod(Detail,q*.5+adv*k.y,lod).x)*2.0-1.0);
            return textureLod(Field,((p+adv*.75)*vec3(.03125,1.0,.03125)).xzy,lod).x+fine.x+fine.y;
        }
        """;
    private static final String BEER=FIELD+"""
        void main(){
            vec3 dir=-LampDir;
            dir.y=dir.y<0.0?min(-.3,dir.y):max(.3,dir.y);
            dir=normalize(dir);
            float s=(1.0/12.0)/max(abs(dir.y),1e-4);
            vec3 start=vec3(32.0*uv.x,dir.y<=0.0?.984375:.015625,32.0*uv.y);
            float dens=Layer.y,edge=1.04*Layer.x,through=1.0,sum=0.0,count=1.0,first=-1.0,depth=0.0;
            for(int i=0;i<13;i++){
                float d=field(start+dir*float(i)*s,dens,0.0);
                if(d<edge&&through>1e-5){float sig=dens*(edge-d);sum+=sig;depth=sum*1.488095;if(first<0.0)first=depth;through*=exp2(sig*-.12022459);count+=1.0;}
            }
            float back=through,sumBack=0.0;
            if(count>1.0)for(int i=0;i<13;i++){
                float d=field(start+dir*float(12-i)*s,dens,0.0);
                if(d<edge){float sig=dens*(edge-d);back*=exp2(sig*-.12022459);sumBack+=sig;if(back<=1e-5)break;}
            }
            color=vec4(1.0-.5*depth,sum/count,1.0-.5*first,sumBack);
        }
        """;
    private static final String MARCH=FIELD+"""
        uniform sampler2D Beer;
        uniform sampler2D Env;
        uniform mat4 InverseProjection;
        uniform mat4 SkyRotation;
        uniform vec3 Cam;
        uniform vec3 Lamp;
        uniform vec3 Tint;
        uniform vec3 CubeX0;
        uniform vec3 CubeX1;
        uniform vec3 CubeY0;
        uniform vec3 CubeY1;
        uniform vec3 CubeZ0;
        uniform vec3 CubeZ1;
        uniform vec3 GradTop;
        uniform vec3 GradBottom;
        uniform vec3 Ambient;
        uniform vec3 SkyAmbient;
        uniform vec3 Fog;
        uniform float Steps;
        const float NOISE=.5284314;
        const float PHASE[48]=float[48](15.7179,12.8941,7.71998,5.10776,3.95709,3.12854,2.46798,1.94061,1.51927,1.17206,.906811,.696639,.53098,.403742,.304674,.230043,.172465,.128985,.096062,.072035,.054671,.041893,.032902,.026549,.022501,.020169,.018803,.018286,.018086,.022949,.028057,.033098,.033073,.036,.051087,.108068,.172808,.2078,.132369,.111766,.110401,.105231,.104189,.108498,.127474,.207567,.319779,.46794);
        vec3 environment(vec3 ray,float level){
            return textureLod(Env,vec2(atan(ray.z,ray.x+1e-6)*.15915494+.5,acos(clamp(ray.y,-1.0,1.0))*.31830989),level).rgb*mix(GradBottom,GradTop,clamp(ray.y*1.588235,0.0,1.0));
        }
        void main(){
            vec4 view=InverseProjection*vec4(uv*2.0-1.0,1.0,1.0);
            vec3 ray=normalize((SkyRotation*vec4(normalize(view.xyz/view.w),0.0)).xyz);
            if(ray.y<0.0){color=vec4(0.0);return;}
            vec3 sphere=Cam+vec3(0.0,971.0,0.0);
            float b=dot(ray,sphere);
            vec2 roots=(vec2(b*-2.0)+sqrt(vec2(4.0*b*b)-(vec2(dot(sphere,sphere))-vec2(946729.0,951600.25))*4.0))*.5;
            float near=roots.x,thick=roots.y-near,n=Steps,dt=thick/n,stride=1.0/max(ray.y,1e-4)/n;
            vec3 entry=Cam+ray*near;entry.y=0.0;
            vec3 p=entry+ray*thick*(.15+.95*NOISE);p.y=0.0;p+=Shift.xyz;
            float cs=dot(LampDir,ray);
            float at=(.5+.5*cs)*46.5;
            int lowIndex=clamp(int(at),0,46);
            float ph=mix(PHASE[lowIndex],PHASE[lowIndex+1],fract(at));
            float ph8=ph*.125,dens=Layer.y;
            vec3 pos=max(ray,vec3(0.0)),neg=max(-ray,vec3(0.0));pos*=pos;neg*=neg;
            vec3 cube=CubeX0*pos.x+CubeX1*neg.x+CubeY0*pos.y+CubeY1*neg.y+CubeZ0*pos.z+CubeZ1*neg.z;
            float dusk=clamp(exp2(LampDir.y),0.0,1.0),sides=mix(.08,1.0,smoothstep(0.0,1.5,abs(cs)));
            vec3 acc=vec3(0.0);
            float through=1.0,sum=0.0,t=near;
            bool hit=false;
            for(int i=0;i<int(n);i++){
                float d=field(p,dens,t*t*t*2.6315789e-5);
                if(d<Layer.x){
                    vec4 beer=textureLod(Beer,p.xz*.03125,0.0);
                    float o=min(beer.z*.5,(beer.y+.35*NOISE)*max(0.0,(1.0-(float(i)/n+d/n))-beer.x));
                    float sigma=dens*50.0*(Layer.x-d);
                    sum+=sigma;
                    float tau=(1.442695/n)*sigma;
                    vec3 fill=max(mix(vec3(.15+.3*p.y),mix(GradBottom,GradTop,p.y),dusk)*cube,SkyAmbient+Ambient);
                    float direct=(.29*exp2(o*-23.70142)+.169*sides*exp2(o*-659.51776)+(1.0-dens)*320.0*clamp(cs*ph8,0.0,1.0)*exp2(o*-10.0))*(ph*.02925)+.092*exp2(beer.w*-2.325);
                    vec3 s=(fill+Lamp*(4.0*direct+.0425+(sigma/n)*.135*p.y)*2.1)*Tint*tau;
                    float pass=exp2(-tau);
                    acc+=(s-s*pass)*through/max(tau,1e-4);
                    through*=pass;
                    if(through<=1e-5){through=0.0;break;}
                    hit=true;
                }
                t+=dt;
                p+=ray*stride;
            }
            if(!hit&&through>0.0){color=vec4(environment(ray,0.0),0.0);return;}
            float a=1.0-through;
            vec3 col=acc+Lamp*clamp(1.0-.08*sum/n,0.0,1.0)*2.0*clamp(-cs,0.0,1.0)*ph8*a*exp2(.11-.035*sum)*Tint;
            float f=Fog.z>.5?pow(max(exp(-Fog.x*3.5714286*near*near),1e-4),.125):1.0;
            float far=clamp((near-227.45)*.09756,0.0,1.0);
            vec3 tinted=Fog.z>.5?mix(environment(ray,max(Fog.y,f)*5.0),col,f):col;
            color=vec4(tinted,a*max(f,Fog.y)*(1.0-far*far));
        }
        """;
    private static final String SUN="""
        #version 150
        uniform sampler2D Beer;
        uniform vec4 Shift;
        uniform vec3 LampDir;
        uniform vec3 Cam;
        out vec4 color;
        vec2 at;
        float tap(vec2 o){return textureLod(Beer,at+o*.01953125,0.0).y;}
        void main(){
            vec3 l=-LampDir,sphere=Cam+vec3(0.0,971.0,0.0);
            float b=dot(l,sphere);
            vec2 roots=(vec2(b*-2.0)+sqrt(vec2(4.0*b*b)-(vec2(dot(sphere,sphere))-vec2(946729.0,951600.25))*4.0))*.5;
            at=(Cam+l*roots.y+Shift.xyz*Shift.w*50.0).xz*.03125;
            float sum=tap(vec2(0.0));
            for(int i=0;i<10;i++){float a=float(i)*.62831853;sum+=tap(vec2(cos(a),sin(a))*.54);}
            for(int i=0;i<17;i++){float a=float(i)*.36959914;sum+=tap(vec2(cos(a),sin(a)));}
            float mean=sum*.035714287;
            color=vec4(max(0.0,1.0-40.0*mean*mean));
        }
        """;
    private static final class Pass {
        final int id;
        private final HashMap<String,Integer> names=new HashMap<>();
        Pass(int id){this.id=id;}
        private int at(String name){return names.computeIfAbsent(name,n->GL20.glGetUniformLocation(id,n));}
        void set(String name,float... v){
            int at=at(name);
            switch(v.length){
                case 1->GL20.glUniform1f(at,v[0]);
                case 2->GL20.glUniform2f(at,v[0],v[1]);
                case 3->GL20.glUniform3f(at,v[0],v[1],v[2]);
                default->GL20.glUniform4f(at,v[0],v[1],v[2],v[3]);
            }
        }
        void unit(String name,int unit){GL20.glUniform1i(at(name),unit);}
        void matrix(String name,Matrix4f value){value.get(MATRIX);GL20.glUniformMatrix4fv(at(name),false,MATRIX);}
    }
    private static final FloatBuffer MATRIX=BufferUtils.createFloatBuffer(16);
    private static final int[] VIEWPORT=new int[4];
    private static Pass beerPass,marchPass,sunPass;
    private static int vao,field,detail,advection,beer,beerBuffer,map,mapBuffer,mapW,mapH,sunTexture,sunBuffer,sunRead,sunPhase,oldProgram,oldVao,oldRead,oldDraw,oldUnit,boundProgram;
    private static boolean loading,failed,linked,rendered,active,hasBeer,oldBlend,oldDepth,oldCull;
    private static float sun=1,sunTarget=1,keyCover,keyDensity,keyLight,windX,windZ;
    private static long lastFrame;
    private PlaceClouds(){}

    public static float sunCover(){return active?sun:1f;}
    public static void nextFrame(){rendered=false;}
    public static void off(){active=false;}
    public static boolean render(Instance clouds,Instance workspace,Matrix4f inverse,Matrix4f rotation,Vec3 camera,int width,int height) {
        if(failed)return false;
        if(field==0||detail==0||advection==0){load();return false;}
        if(rendered)return active;
        rendered=true;
        begin();
        if(!linked&&!link()){end();failed=true;return false;}
        allocate(width,height);
        double now=(System.nanoTime()-START)*1e-9;
        float dt=lastFrame==0?0:(float)Math.min((System.nanoTime()-lastFrame)*1e-9,1);
        lastFrame=System.nanoTime();
        moveWind(workspace,dt);
        float cover=(float)Visuals.number(clouds,"Cover",.5),density=(float)Visuals.number(clouds,"Density",.7);
        float studsY=(float)(camera.y/STUD),dens=density*Math.clamp(1+FADE_ABOVE*(CEILING-studsY),0f,1f),coverMapped=cover*cover;
        Vector3f light=RbxLighting.LIGHT;
        float[] shift={windX,0,windZ,(float)(now/1000)};
        float[] layer={coverMapped,dens};
        float[] lampDir={-light.x,-light.y,-light.z};
        float[] cam={(float)(camera.x/STUD)*KM,studsY*KM,(float)(camera.z/STUD)*KM};
        if(!hasBeer||keyCover!=coverMapped||keyDensity!=dens||keyLight!=light.y){
            hasBeer=true;keyCover=coverMapped;keyDensity=dens;keyLight=light.y;
            GL20.glUseProgram(beerPass.id);
            common(beerPass,shift,layer,lampDir);
            draw(beerBuffer,BEER_SIZE,BEER_SIZE);
        }
        GL20.glUseProgram(marchPass.id);
        common(marchPass,shift,layer,lampDir);
        marchPass.matrix("InverseProjection",inverse);marchPass.matrix("SkyRotation",rotation);
        marchPass.set("Cam",cam);
        Vector3f dimmed=PlaceLight.LAMP_KEY;float cleared=1f/sunCover();
        marchPass.set("Lamp",dimmed.x*cleared,dimmed.y*cleared,dimmed.z*cleared);
        RbxColor3 tint=Visuals.color(clouds,"Color",new RbxColor3(1,1,1));
        marchPass.set("Tint",tint.r,tint.g,tint.b);
        for(int i=0;i<6;i++) {
            float[] indoor=i==2||i==3?PlaceLight.INDOOR_TOPS:PlaceLight.INDOOR_SIDES,cube=PlaceLight.CUBE[i];
            marchPass.set(CUBES[i],cube[0]+indoor[0],cube[1]+indoor[1],cube[2]+indoor[2]);
        }
        vec(marchPass,"GradTop",PlaceLight.TOP);vec(marchPass,"GradBottom",PlaceLight.BOTTOM);vec(marchPass,"Ambient",PlaceLight.AMBIENT);vec(marchPass,"SkyAmbient",PlaceLight.SKY);
        marchPass.set("Fog",PlaceLight.fogRate(),PlaceLight.fogOffset(),PlaceLight.fogOn()?1:0);
        marchPass.set("Steps",MARCH_STEPS);
        bind(ENV_UNIT,GL11.GL_TEXTURE_2D,PlaceLight.environment());
        draw(mapBuffer,mapW,mapH);
        measureSun(shift,lampDir,cam,dt);
        active=true;
        end();
        return true;
    }
    public static void composite(ShaderInstance shader) {
        int old=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        bind(MAP_UNIT,GL11.GL_TEXTURE_2D,map);
        GL13.glActiveTexture(old);
        if(boundProgram==shader.getId())return;
        boundProgram=shader.getId();
        int program=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(boundProgram);
        GL20.glUniform1i(GL20.glGetUniformLocation(boundProgram,"CloudMap"),MAP_UNIT);
        GL20.glUseProgram(program);
    }
    private static final String[] CUBES={"CubeX0","CubeX1","CubeY0","CubeY1","CubeZ0","CubeZ1"};
    private static void vec(Pass pass,String name,Vector3f value){pass.set(name,value.x,value.y,value.z);}
    private static void common(Pass pass,float[] shift,float[] layer,float[] lampDir) {
        pass.set("Shift",shift);pass.set("Layer",layer);pass.set("LampDir",lampDir);
    }
    private static void moveWind(Instance workspace,float dt) {
        Object wind=workspace==null?null:Visuals.get(workspace,"GlobalWind");
        if(!(wind instanceof LuaVector v))return;
        float x=(float)v.x,y=(float)v.y,z=(float)v.z,length=(float)Math.sqrt(x*x+y*y+z*z),scale=length>WIND_MAX?WIND_MAX/length:1;
        windX=(windX-WIND_RATE*x*scale*dt)%WIND_WRAP;
        windZ=(windZ-WIND_RATE*z*scale*dt)%WIND_WRAP;
    }
    private static void measureSun(float[] shift,float[] lampDir,float[] cam,float dt) {
        if(sunPhase==0) {
            GL20.glUseProgram(sunPass.id);
            sunPass.set("Shift",shift);sunPass.set("LampDir",lampDir);sunPass.set("Cam",cam);
            draw(sunBuffer,1,1);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,sunRead);
            GL11.glReadPixels(0,0,1,1,GL11.GL_RED,GL11.GL_UNSIGNED_BYTE,0L);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
            sunPhase=1;
        }else if(++sunPhase>READ_DELAY) {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,sunRead);
            ByteBuffer mapped=GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER,GL15.GL_READ_ONLY);
            if(mapped!=null){sunTarget=Math.max((mapped.get(0)&255)/255f,SUN_FLOOR);GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);}
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
            sunPhase=0;
        }
        sun+=(1-(float)Math.pow(SUN_EASE,dt))*(sunTarget-sun);
    }
    private static void draw(int buffer,int w,int h) {
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,buffer);
        GL11.glViewport(0,0,w,h);
        GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
    }
    private static void bind(int unit,int target,int texture) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0+unit);
        GL11.glBindTexture(target,texture);
    }
    private static void begin() {
        oldProgram=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        oldRead=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);oldDraw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        oldUnit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,VIEWPORT);
        oldBlend=GL11.glIsEnabled(GL11.GL_BLEND);oldDepth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);oldCull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);GL11.glDisable(GL11.GL_DEPTH_TEST);GL11.glDisable(GL11.GL_CULL_FACE);
    }
    private static void end() {
        if(oldBlend)GL11.glEnable(GL11.GL_BLEND);
        if(oldDepth)GL11.glEnable(GL11.GL_DEPTH_TEST);
        if(oldCull)GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glViewport(VIEWPORT[0],VIEWPORT[1],VIEWPORT[2],VIEWPORT[3]);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,oldRead);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,oldDraw);
        GL20.glUseProgram(oldProgram);GL30.glBindVertexArray(oldVao);
        GL13.glActiveTexture(oldUnit);
    }
    private static void allocate(int width,int height) {
        GL30.glBindVertexArray(vao);
        int w=(width+1)>>2,h=(height+1)>>2;
        bind(FIELD_UNIT,GL12.GL_TEXTURE_3D,field);
        bind(DETAIL_UNIT,GL12.GL_TEXTURE_3D,detail);
        bind(ADVECTION_UNIT,GL11.GL_TEXTURE_2D,advection);
        if(beer==0) {
            beer=target(BEER_SIZE,BEER_SIZE,GL30.GL_RGBA16F,GL11.GL_REPEAT);
            beerBuffer=buffer(beer);
            sunTexture=target(1,1,GL30.GL_R8,GL12.GL_CLAMP_TO_EDGE);
            sunBuffer=buffer(sunTexture);
            sunRead=GL15.glGenBuffers();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,sunRead);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER,4L,GL15.GL_STREAM_READ);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
        }
        bind(BEER_UNIT,GL11.GL_TEXTURE_2D,beer);
        if(w!=mapW||h!=mapH) {
            if(map!=0){GL30.glDeleteFramebuffers(mapBuffer);GL11.glDeleteTextures(map);}
            map=target(w,h,GL30.GL_RGBA16F,GL12.GL_CLAMP_TO_EDGE);
            mapBuffer=buffer(map);
            mapW=w;mapH=h;
        }
    }
    private static int target(int w,int h,int format,int wrap) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0+MAP_UNIT);
        int id=GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,format,w,h,0,format==GL30.GL_R8?GL11.GL_RED:GL11.GL_RGBA,GL11.GL_FLOAT,(ByteBuffer)null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,wrap);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,wrap);
        return id;
    }
    private static int buffer(int texture) {
        int id=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,id);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,texture,0);
        GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        return id;
    }
    private static void load() {
        if(loading)return;
        loading=true;
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                try{
                    var assets=com.roblocraft.client.LuauFxClient.assets();
                    byte[] fieldData=assets.builtinTexture("sky/clouds.dds"),detailData=assets.builtinTexture("sky/cloudDetail3D.dds");
                    BufferedImage flow=com.roblocraft.roblox.AvatarPipeline.image(assets.builtinTexture("sky/cloudAdvection.dds"));
                    int w=flow.getWidth(),h=flow.getHeight();
                    int[] pixels=flow.getRGB(0,0,w,h,null,0,w);
                    Minecraft.getInstance().execute(()->upload(fieldData,detailData,pixels,w,h));
                }catch(Exception failure){
                    com.roblocraft.Roblocraft.LOGGER.warn("[PlaceClouds] textures unavailable: {}",failure.toString());
                    failed=true;
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException stopped){loading=false;}
    }
    private static void upload(byte[] fieldData,byte[] detailData,int[] flow,int w,int h) {
        int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE),alignment=GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT),rowLength=GL11.glGetInteger(GL12.GL_UNPACK_ROW_LENGTH),skipRows=GL11.glGetInteger(GL12.GL_UNPACK_SKIP_ROWS),skipPixels=GL11.glGetInteger(GL12.GL_UNPACK_SKIP_PIXELS);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,1);GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH,0);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_ROWS,0);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_PIXELS,0);
        field=volume(fieldData);
        detail=volume(detailData);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+ADVECTION_UNIT);
        ByteBuffer rgba=MemoryUtil.memAlloc(w*h*4);
        for(int i=0;i<w*h;i++){int p=flow[i];rgba.put(i*4,(byte)(p>>16)).put(i*4+1,(byte)(p>>8)).put(i*4+2,(byte)p).put(i*4+3,(byte)-1);}
        advection=GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,advection);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL11.GL_RGBA8,w,h,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,rgba);
        MemoryUtil.memFree(rgba);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL11.GL_REPEAT);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,alignment);GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH,rowLength);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_ROWS,skipRows);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_PIXELS,skipPixels);
        GL13.glActiveTexture(unit);
    }
    private static int volume(byte[] dds) {
        ByteBuffer header=ByteBuffer.wrap(dds).order(ByteOrder.LITTLE_ENDIAN);
        int h=header.getInt(12),w=header.getInt(16),d=header.getInt(24),levels=header.getInt(28),at=header.getInt(84)==DX10_TAG?DX10_HEADER:DDS_HEADER;
        GL13.glActiveTexture(GL13.GL_TEXTURE0+FIELD_UNIT);
        int id=GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D,id);
        ByteBuffer body=MemoryUtil.memAlloc(dds.length-at);
        body.put(0,dds,at,dds.length-at);
        int offset=0;
        for(int level=0;level<levels;level++) {
            int size=w*h*d;
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D,level,GL30.GL_R8,w,h,d,0,GL11.GL_RED,GL11.GL_UNSIGNED_BYTE,MemoryUtil.memSlice(body,offset,size));
            offset+=size;
            w=Math.max(w>>1,1);h=Math.max(h>>1,1);d=Math.max(d>>1,1);
        }
        MemoryUtil.memFree(body);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL12.GL_TEXTURE_MAX_LEVEL,levels-1);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_WRAP_T,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL12.GL_TEXTURE_WRAP_R,GL11.GL_REPEAT);
        return id;
    }
    private static boolean link() {
        int vertex=compile(GL20.GL_VERTEX_SHADER,VERTEX);
        if(vertex==0)return false;
        beerPass=pass(vertex,BEER);marchPass=pass(vertex,MARCH);sunPass=pass(vertex,SUN);
        GL20.glDeleteShader(vertex);
        if(beerPass==null||marchPass==null||sunPass==null)return false;
        for(Pass pass:new Pass[]{beerPass,marchPass}) {
            GL20.glUseProgram(pass.id);
            pass.unit("Field",FIELD_UNIT);pass.unit("Detail",DETAIL_UNIT);pass.unit("Advection",ADVECTION_UNIT);
        }
        GL20.glUseProgram(marchPass.id);
        marchPass.unit("Beer",BEER_UNIT);marchPass.unit("Env",ENV_UNIT);
        GL20.glUseProgram(sunPass.id);
        sunPass.unit("Beer",BEER_UNIT);
        vao=GL30.glGenVertexArrays();
        linked=true;
        return true;
    }
    private static Pass pass(int vertex,String source) {
        int fragment=compile(GL20.GL_FRAGMENT_SHADER,source);
        if(fragment==0)return null;
        int program=GL20.glCreateProgram();
        GL20.glAttachShader(program,vertex);GL20.glAttachShader(program,fragment);
        GL30.glBindFragDataLocation(program,0,"color");
        GL20.glLinkProgram(program);
        GL20.glDetachShader(program,vertex);GL20.glDetachShader(program,fragment);
        GL20.glDeleteShader(fragment);
        if(GL20.glGetProgrami(program,GL20.GL_LINK_STATUS)!=0)return new Pass(program);
        com.roblocraft.Roblocraft.LOGGER.warn("[PlaceClouds] link failed: {}",GL20.glGetProgramInfoLog(program));
        GL20.glDeleteProgram(program);
        return null;
    }
    private static int compile(int type,String source) {
        int shader=GL20.glCreateShader(type);
        GL20.glShaderSource(shader,source);
        GL20.glCompileShader(shader);
        if(GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS)!=0)return shader;
        com.roblocraft.Roblocraft.LOGGER.warn("[PlaceClouds] compile failed: {}",GL20.glGetShaderInfoLog(shader));
        GL20.glDeleteShader(shader);
        return 0;
    }
}
