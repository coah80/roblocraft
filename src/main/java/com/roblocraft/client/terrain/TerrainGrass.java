package com.roblocraft.client.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.roblocraft.client.PartShadows;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Terrain;
import com.roblocraft.luau.env.Visuals;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.terrain.TerrainMesher;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

final class TerrainGrass {
    private static final float HUE_LUMA=.287255f,HUE_CO=.0803922f,HUE_CG=.05f;
    private static final int VERTEX=12,BLADE=VERTEX*3,TABLE=1024,MAX_BUILDS=2,MAX_UPLOAD=8<<20,UNIT_SHADOW=23,UNIT_LIGHTS=27,UNIT_ATLAS=28;
    private static final float STUD=.36f,CHUNK=TerrainMesher.CHUNK_STUDS*STUD,PAD=8*STUD;
    private static final float MAX_DISTANCE=290f,BASE_FADE=15f,HIRES_DISTANCE=64f,HIRES_FADE=48f,BUILD_MARGIN=24f,DROP_MARGIN=64f,SPEC_FADE_DISTANCE=500f;
    private static final float WIND_SCALE=.28f,WIND_LIMIT=5f,WIND_WRAP=3216.99f;
    private static final float[] SAMPLES_BASE={0f,0f,-.88372f,.46036f,.91077f,-.39807f,-.03131f,.99309f,-.80379f,-.53314f,.13051f,-.93973f,.8085f,.51431f,-.53471f,-.02991f,-.23458f,-.51797f,.32825f,-.44311f,.22689f,.52763f,.56574f,.07126f,-.2381f,.45099f,.43f,.86141f,-.4904f,-.8635f,-.5862f,.79898f,-.94898f,.05289f,.65722f,-.7188f,.9323f,-.04412f,.95955f,.25326f,-.5457f,.44892f,.00972f,-.34876f,.29707f,-.04601f,-.50864f,-.35495f,-.26604f,.76481f,-.27033f,.1592f,.08185f,-.63711f,.66102f,-.21685f,.0556f,.29244f,-.16325f,-.83555f,.51921f,.45599f,.36447f,-.74888f};
    private static final float[] SAMPLES_HIRES={-.05821f,-.49744f,-.07088f,-.33082f,-.5986f,.58063f,.52324f,-.78905f,-.61764f,-.84894f,-.08081f,-.59488f,-.09491f,.70668f,.73028f,.1277f,-.07404f,-.71268f,-.09575f,.45309f,-.55779f,-.49651f,-.30599f,.32549f,-.41062f,-.66886f,-.28706f,.24894f,.32967f,.37498f,-.65599f,-.34197f,-.59544f,-.88859f,.70934f,.62513f,.048f,.46712f,-.60002f,.03643f,-.44161f,.3664f,-.94901f,.5137f,-.90908f,.69045f,-.03395f,.70694f,.16443f,.05211f,.65055f,.65871f,.69077f,-.95885f,.38665f,-.27196f,-.5536f,-.43615f,-.36959f,.73115f,-.6273f,-.90618f,.53901f,-.32058f};
    private static final int BASE_BLADES=13,HIRES_BLADES=16;
    private static final float HIRES_LENGTH=.85f,DENSITY_SHORT=2f,DENSITY_LONG=.7f,DENSITY_PIVOT=.7f;
    private static final float[][] BLADES=blades();
    private static final FrustumIntersection FRUSTUM=new FrustumIntersection();
    private static final Matrix4f CLIP=new Matrix4f();
    private static final ConcurrentLinkedQueue<Built> BUILT=new ConcurrentLinkedQueue<>();
    private static final AtomicInteger RUNNING=new AtomicInteger();
    private static final float[] COLOR=new float[3];
    private static int program,chunkAt,frameAt,windAt,rangeAt,heightAt,colorAt,shadowAt,lightsAt,atlasAt;
    private static int stamp=1;
    private static float length=Float.NaN,windX,windZ;
    private static boolean decoration=true;
    private static long lastNanos,firstNanos;

    private record Built(TerrainClient.Section section,int version,byte[] data,boolean hires){}

    private TerrainGrass(){}

    private static final class Pcg {
        private static final long MULTIPLY=0x5851f42d4c957f2dL,SEED=0x399d2694695129deL,STEP=0x69L;
        private long state;
        Pcg(long seed){state=seed*MULTIPLY+SEED;}
        int next(){
            long old=state;
            state=old*MULTIPLY+STEP;
            return Integer.rotateRight((int)(old>>>45^old>>>27),(int)(old>>>59));
        }
        double unit(){
            long low=next()&0xffffffffL,high=next()&0xffffffffL,bits=high<<32|low;
            double value=bits>=0?(double)bits:(double)(bits>>>1|bits&1L)*2;
            return Math.scalb(value,-64);
        }
        double range(double low,double high){
            double t=unit(),value=(1-t)*low+t*high;
            return low>value?low:Math.min(high,value);
        }
        int below(int count){return (int)((next()&0xffffffffL)*count>>>32);}
    }

    private static float[][] blades(){
        Pcg random=new Pcg(0xdeadbeefL);
        float[][] table=new float[TABLE][];
        for(int i=0;i<TABLE;i++){
            double lean=random.range(.1745329,.6981317);
            random.range(.0872665,.2617994);
            double yaw=random.range(0,6.2831855);
            double angle=random.unit()>.5?yaw:-yaw;
            float cos=(float)Math.cos(angle),sin=(float)Math.sin(angle),leanCos=(float)Math.cos(lean),leanSin=(float)Math.sin(lean);
            float sideX=cos,sideZ=-sin,dirX=sin*leanSin,dirY=leanCos,dirZ=cos*leanSin;
            float ax=dirX-sideX,ay=dirY,az=dirZ-sideZ,bx=2*sideX,bz=2*sideZ;
            float nx=ay*bz,ny=az*bx-ax*bz,nz=-ay*bx,size=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            table[i]=new float[]{sideX,sideZ,dirX,dirY,dirZ,nx/size,ny/size,nz/size};
        }
        return table;
    }

    private static int bladeCount(float grassLength,int base){
        float density=grassLength>DENSITY_PIVOT?1f+(DENSITY_LONG-1f)*(grassLength-DENSITY_PIVOT)/.3f:grassLength<DENSITY_PIVOT?1f+(DENSITY_SHORT-1f)*(DENSITY_PIVOT-grassLength)/.6f:1f;
        return Math.clamp((int)(base*density+.001f),0,SAMPLES_BASE.length/2);
    }

    static byte[] build(float[] triangles,float lengthScale,int count,float[] samples){
        int total=triangles.length/TerrainMesher.GRASS_STRIDE;
        byte[] out=new byte[total*count*BLADE];
        int size=0;
        for(int at=0;at<triangles.length;at+=TerrainMesher.GRASS_STRIDE){
            float ox=triangles[at],oy=triangles[at+1],oz=triangles[at+2],ax=triangles[at+3],ay=triangles[at+4],az=triangles[at+5],bx=triangles[at+6],by=triangles[at+7],bz=triangles[at+8],weight=triangles[at+9];
            long cellX=Math.floorDiv((int)(ox*512f),2048),cellY=Math.floorDiv((int)(oy*512f),2048),cellZ=Math.floorDiv((int)(oz*512f),2048);
            Pcg random=new Pcg((cellZ<<32)+(cellY<<16)+cellX);
            int blades=Math.min(Math.max((int)(count*weight),Math.min(3,count)),count);
            float scale=weight*lengthScale;
            for(int k=0;k<blades;k++){
                float x=weight*samples[k*2]*.5f+.5f,y=weight*samples[k*2+1]*.5f+.5f,over=Math.max(x+y-1f,0f);
                x-=over;y-=over;
                float px=ox+ax*x+bx*y,py=oy+ay*x+by*y,pz=oz+az*x+bz*y;
                float height=(float)random.range(1.65,3.8)*scale,width=(float)random.range(.1,.3)*scale;
                float[] blade=BLADES[random.below(TABLE)];
                vertex(out,size,px-blade[0]*width,py,pz-blade[1]*width,.1f,blade,255);
                vertex(out,size+VERTEX,px+blade[0]*width,py,pz+blade[1]*width,.1f,blade,255);
                vertex(out,size+VERTEX*2,px+blade[2]*height,py+blade[3]*height,pz+blade[4]*height,height+.1f,blade,0);
                size+=BLADE;
            }
        }
        return shuffled(out,size);
    }

    private static byte[] shuffled(byte[] blades,int size){
        byte[] out=Arrays.copyOf(blades,size),held=new byte[BLADE];
        Pcg random=new Pcg(size);
        for(int i=size/BLADE-1;i>0;i--){
            int j=random.below(i+1);
            System.arraycopy(out,i*BLADE,held,0,BLADE);
            System.arraycopy(out,j*BLADE,out,i*BLADE,BLADE);
            System.arraycopy(held,0,out,j*BLADE,BLADE);
        }
        return out;
    }

    private static void vertex(byte[] out,int at,float x,float y,float z,float sink,float[] blade,int base){
        put(out,at,(int)(x*TerrainMesher.SCALE));
        put(out,at+2,(int)(y*TerrainMesher.SCALE));
        put(out,at+4,(int)(z*TerrainMesher.SCALE));
        put(out,at+6,(int)(sink*TerrainMesher.SCALE));
        out[at+8]=normal(blade[5]);
        out[at+9]=normal(blade[6]);
        out[at+10]=normal(blade[7]);
        out[at+11]=(byte)base;
    }
    private static void put(byte[] out,int at,int value){out[at]=(byte)value;out[at+1]=(byte)(value>>8);}
    private static byte normal(float value){return (byte)Math.clamp((int)(value*128f+127f),0,255);}

    static void remove(TerrainClient.Section s){
        if(s.grassVao!=0){GL30.glDeleteVertexArrays(s.grassVao);GL15.glDeleteBuffers(s.grassVbo);}
        s.grassVao=0;s.grassVbo=0;s.grassCount=0;s.grassBuilt=0;
        removeHires(s);
    }

    private static void removeHires(TerrainClient.Section s){
        if(s.grassHiresVao!=0){GL30.glDeleteVertexArrays(s.grassHiresVao);GL15.glDeleteBuffers(s.grassHiresVbo);}
        s.grassHiresVao=0;s.grassHiresVbo=0;s.grassHiresCount=0;s.grassHiresBuilt=0;
    }

    private static void update(Vec3 camera,Terrain terrain){
        float wanted=(float)terrain.grassLength();
        boolean on=terrain.decoration();
        if(wanted!=length||on!=decoration){length=wanted;decoration=on;stamp++;}
        Built built;
        int budget=MAX_UPLOAD;
        while(budget>0&&(built=BUILT.poll())!=null){
            TerrainClient.Section s=built.section();
            if(built.hires())s.grassHiresBusy=false;else s.grassBusy=false;
            if(built.version()!=s.grassVersion+stamp||!decoration||s.grass==null)continue;
            budget-=built.data().length;
            if(built.hires()){
                if(s.grassHiresVao==0){s.grassHiresVao=GL30.glGenVertexArrays();s.grassHiresVbo=GL15.glGenBuffers();attributes(s.grassHiresVao,s.grassHiresVbo);}
                s.grassHiresCount=upload(s.grassHiresVbo,built.data());
                s.grassHiresBuilt=built.version();
            }else{
                if(s.grassVao==0){s.grassVao=GL30.glGenVertexArrays();s.grassVbo=GL15.glGenBuffers();attributes(s.grassVao,s.grassVbo);}
                s.grassCount=upload(s.grassVbo,built.data());
                s.grassBuilt=built.version();
            }
        }
        TerrainClient.Section nearest=null;
        boolean nearestHires=false;
        double best=Double.MAX_VALUE;
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values()){
            if(s.grass==null&&s.grassVao==0&&s.grassHiresVao==0)continue;
            double distance=distance(s,camera);
            if(s.grass==null||!decoration||distance>MAX_DISTANCE+DROP_MARGIN){remove(s);continue;}
            if(distance>HIRES_DISTANCE+DROP_MARGIN&&s.grassHiresVao!=0)removeHires(s);
            if(!s.grassBusy&&s.grassBuilt!=s.grassVersion+stamp&&distance<MAX_DISTANCE+BUILD_MARGIN&&distance<best){best=distance;nearest=s;nearestHires=false;}
            if(!s.grassHiresBusy&&s.grassHiresBuilt!=s.grassVersion+stamp&&distance<HIRES_DISTANCE+BUILD_MARGIN&&distance<best){best=distance;nearest=s;nearestHires=true;}
        }
        if(nearest!=null&&RUNNING.get()<MAX_BUILDS){
            TerrainClient.Section s=nearest;
            boolean hires=nearestHires;
            if(hires)s.grassHiresBusy=true;else s.grassBusy=true;
            float[] triangles=s.grass;
            float lengthScale=lengthFactor()*(hires?HIRES_LENGTH:1f);
            int bladesPerTriangle=bladeCount(length,hires?HIRES_BLADES:BASE_BLADES);
            float[] samples=hires?SAMPLES_HIRES:SAMPLES_BASE;
            int version=s.grassVersion+stamp;
            RUNNING.incrementAndGet();
            TerrainClient.submit(()->{
                try{BUILT.add(new Built(s,version,build(triangles,lengthScale,bladesPerTriangle,samples),hires));}
                catch(Throwable failure){com.roblocraft.Roblocraft.LOGGER.warn("[Terrain] grass failed",failure);BUILT.add(new Built(s,-1,new byte[0],hires));}
                finally{RUNNING.decrementAndGet();}
            });
        }
    }

    private static float lengthFactor(){return length*.825f+.45f;}

    private static float density(double distance){
        return (float)Math.clamp((MAX_DISTANCE-distance)/(MAX_DISTANCE+distance),0,1);
    }

    private static double distance(TerrainClient.Section s,Vec3 camera){
        double half=CHUNK*.5,dx=Math.max(Math.abs(s.cx*(double)CHUNK+half-camera.x)-half,0),dy=Math.max(Math.abs(s.cy*(double)CHUNK+half-camera.y)-half,0),dz=Math.max(Math.abs(s.cz*(double)CHUNK+half-camera.z)-half,0);
        return Math.sqrt(dx*dx+dy*dy+dz*dz)/STUD;
    }

    private static void attributes(int vao,int vbo){
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);
        GL20.glEnableVertexAttribArray(0);GL20.glVertexAttribPointer(0,4,GL11.GL_SHORT,false,VERTEX,0L);
        GL20.glEnableVertexAttribArray(1);GL20.glVertexAttribPointer(1,4,GL11.GL_UNSIGNED_BYTE,false,VERTEX,8L);
    }

    private static int upload(int vbo,byte[] data){
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);
        if(data.length==0){GL15.glBufferData(GL15.GL_ARRAY_BUFFER,0L,GL15.GL_STATIC_DRAW);return 0;}
        ByteBuffer buffer=MemoryUtil.memAlloc(data.length);
        buffer.put(data).flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER,buffer,GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(buffer);
        return data.length/VERTEX;
    }

    private static void locate(ShaderInstance shader){
        int id=shader.getId();
        if(id==program)return;
        program=id;
        chunkAt=GL20.glGetUniformLocation(id,"RbxChunk");
        frameAt=GL20.glGetUniformLocation(id,"RbxGrassFrame");
        windAt=GL20.glGetUniformLocation(id,"RbxGrassWind");
        rangeAt=GL20.glGetUniformLocation(id,"RbxGrassRange");
        heightAt=GL20.glGetUniformLocation(id,"RbxGrassHeight");
        colorAt=GL20.glGetUniformLocation(id,"RbxGrassColor");
        shadowAt=GL20.glGetUniformLocation(id,"RbxShadowMap");
        lightsAt=GL20.glGetUniformLocation(id,"RbxLightMap");
        atlasAt=GL20.glGetUniformLocation(id,"RbxLightAtlas");
    }

    private static void color(){
        float[] tint=new float[4];
        var tints=TerrainTextures.tints();
        int at=TerrainMesher.GRASS*3*4;
        for(int i=0;i<4;i++)tint[i]=tints.get(at+i);
        float r,g,b;
        if(tint[3]!=0f){
            float[] mean=TerrainTextures.meanColor(TerrainMesher.GRASS*3);
            r=mean[0]*tint[0];g=mean[1]*tint[1];b=mean[2]*tint[2];
        }else{
            float luma=tint[0]*HUE_LUMA,ca=tint[1]*HUE_CO-tint[2]*HUE_CG,cb=tint[2]*HUE_CO+tint[1]*HUE_CG,base=luma-cb;
            r=base+ca;g=luma+cb;b=base-ca;
        }
        COLOR[0]=r*r;COLOR[1]=g*g;COLOR[2]=b*b;
    }

    static void draw(Matrix4f view,Matrix4f projection,Vec3 camera,Terrain terrain,boolean hiresPass){
        ShaderInstance shader=RbxRender.grassShader();
        if(shader==null||terrain==null)return;
        if(hiresPass)update(camera,terrain);
        boolean any=false;
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values())if(hiresPass?s.grassHiresCount>0:s.grassCount>0){any=true;break;}
        if(!any)return;
        long now=System.nanoTime();
        if(firstNanos==0){firstNanos=now;lastNanos=now;}
        float dt=Math.min((now-lastNanos)*1e-9f,.25f),time=(now-firstNanos)*1e-9f;
        if(hiresPass)lastNanos=now;
        float windLength=0,dirX=0,dirZ=0;
        var env=ClientHost.env();
        Instance workspace=env==null?null:env.service("Workspace");
        Object wind=workspace==null?null:Visuals.get(workspace,"GlobalWind");
        if(wind instanceof LuaVector v){
            float x=(float)v.x*WIND_SCALE,z=(float)v.z*WIND_SCALE;
            windLength=(float)Math.sqrt(x*x+z*z);
            if(windLength>0){dirX=x/windLength;dirZ=z/windLength;}
        }
        float strength=Math.min(WIND_LIMIT,windLength),blend=Math.min(1f,strength);
        float leanX=(dirX-.5f)*blend+.5f,leanZ=(dirZ-.5f)*blend+.5f;
        if(hiresPass){
            windX=(windX+dt*strength*leanX)%WIND_WRAP;
            windZ=(windZ+dt*strength*leanZ)%WIND_WRAP;
        }
        color();
        locate(shader);
        RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.disableBlend();RenderSystem.enableCull();GL11.glCullFace(GL11.GL_FRONT);
        RenderSystem.setShader(()->shader);
        RbxRender.placeUniforms(shader);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES,view,projection,Minecraft.getInstance().getWindow());
        shader.apply();
        GL20.glUniform4f(frameAt,SPEC_FADE_DISTANCE,time,strength,0f);
        GL20.glUniform4f(windAt,leanX,leanZ,windX,windZ);
        GL20.glUniform3f(colorAt,COLOR[0],COLOR[1],COLOR[2]);
        GL20.glUniform1i(shadowAt,UNIT_SHADOW);
        GL20.glUniform1i(lightsAt,UNIT_LIGHTS);
        GL20.glUniform1i(atlasAt,UNIT_ATLAS);
        bind(UNIT_SHADOW,PartShadows.texture());
        bind(UNIT_LIGHTS,com.roblocraft.client.lighting.RbxLights.texture());
        bind(UNIT_ATLAS,com.roblocraft.client.LightShadows.texture());
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        CLIP.set(projection).mul(view);
        FRUSTUM.set(CLIP,false);
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values()){
            if(hiresPass?s.grassHiresCount==0:s.grassCount==0)continue;
            float x=(float)(s.cx*(double)CHUNK-camera.x),y=(float)(s.cy*(double)CHUNK-camera.y),z=(float)(s.cz*(double)CHUNK-camera.z);
            if(!FRUSTUM.testAab(x-PAD,y-PAD,z-PAD,x+CHUNK+PAD,y+CHUNK+PAD,z+CHUNK+PAD))continue;
            double distance=distance(s,camera);
            float share=density(distance);
            if(share<=0f)continue;
            GL20.glUniform3f(chunkAt,x,y,z);
            if(!hiresPass){
                GL20.glUniform4f(rangeAt,MAX_DISTANCE,1f/BASE_FADE,lengthFactor(),1f);
                GL20.glUniform2f(heightAt,1f,0f);
                GL30.glBindVertexArray(s.grassVao);
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,(int)(s.grassCount/3*share)*3);
            }
            if(hiresPass&&distance<HIRES_DISTANCE){
                GL20.glUniform4f(rangeAt,HIRES_DISTANCE,1f/HIRES_FADE,lengthFactor(),1f);
                GL20.glUniform2f(heightAt,1.2f,.6f);
                GL30.glBindVertexArray(s.grassHiresVao);
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,(int)(s.grassHiresCount/3*share)*3);
            }
        }
        shader.clear();
        GL11.glCullFace(GL11.GL_BACK);
        RenderSystem.enableCull();
    }

    private static void bind(int unit,int texture){
        GL13.glActiveTexture(GL13.GL_TEXTURE0+unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
    }
}
