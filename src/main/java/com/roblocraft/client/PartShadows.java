package com.roblocraft.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.lighting.PlaceLight;
import com.roblocraft.client.lighting.RbxLighting;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.client.NpcClient;
import com.roblocraft.luau.client.VisualLighting;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.parts.PhysicsPartEntity;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

public final class PartShadows {
    private static final int SIZE=2048,FLOATS=10,HOLD=40,SLICES=16,BAKE_GAP=30;
    private static final long MAX_GEOMETRY_BYTES=256L*1024*1024;
    private static final float RADIUS=92.16f,DEPTH=360f,CELL=5.76f,CUTOFF=.252f;
    private static final String VERTEX="""
        #version 150
        in vec3 Position;
        in vec3 InstancePosition;
        in vec4 InstanceRotation;
        in vec3 InstanceSize;
        in vec2 Uv;
        uniform mat4 ShadowMatrix;
        out vec2 texCoord;
        void main(){texCoord=Uv;vec3 p=Position*InstanceSize;p+=2.0*cross(InstanceRotation.xyz,cross(InstanceRotation.xyz,p)+InstanceRotation.w*p);gl_Position=ShadowMatrix*vec4(p+InstancePosition,1.0);}
        """;
    private static final String FRAGMENT="""
        #version 150
        uniform sampler2D Diffuse;
        uniform float Keep;
        in vec2 texCoord;
        void main(){if(Keep>0.0&&texture(Diffuse,texCoord).a*Keep<%s)discard;}
        """.formatted(CUTOFF);
    private static final class Geo {
        final int vbo,vertices,stride;
        final ResourceLocation texture;
        final float keep;
        final int type;
        float[] batch=new float[FLOATS*16];
        int filled;
        Geo(int buffer,int count,int bytes,int attribute){vbo=buffer;vertices=count;stride=bytes;texture=null;keep=0;type=attribute;}
        Geo(Geo base,ResourceLocation holes,float kept){vbo=base.vbo;vertices=base.vertices;stride=base.stride;texture=holes;keep=kept;type=GL11.GL_FLOAT;}
        Geo(float[] data,int floatsPerVertex){
            vbo=GL15.glGenBuffers();vertices=data.length/floatsPerVertex;stride=floatsPerVertex*4;texture=null;keep=0;type=GL11.GL_FLOAT;
            int bound=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);GL15.glBufferData(GL15.GL_ARRAY_BUFFER,data,GL15.GL_STATIC_DRAW);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,bound);
            geometryBytes+=data.length*4L;
        }
    }
    private static final class Caster {
        int version=Integer.MIN_VALUE,quiet=HOLD,seen=-1,narrowSeen;
        boolean casts,baked,placed,watch,listed;
        Geo geo;
        float ox,oy,oz,sx,sy,sz,radius;
        double x,y,z;
        float qx,qy,qz,qw=1;
    }
    private static final HashMap<String,Geo> SHAPES=new HashMap<>();
    private static final IdentityHashMap<float[],Geo> MESHES=new IdentityHashMap<>();
    private record Holes(Geo base,ResourceLocation texture,float keep){}
    private static final HashMap<Holes,Geo> CUTOUTS=new HashMap<>();
    private static final ArrayList<Geo> USED=new ArrayList<>();
    private static final ArrayList<Caster> DYNAMIC=new ArrayList<>();
    private static final ArrayList<PhysicsPartEntity> WATCHED=new ArrayList<>();
    private static boolean rebake,settled,stillDirty=true;
    private static long gameTime;
    private static int stillVersion=-1,stillBuiltTick=Integer.MIN_VALUE;
    private static final ArrayList<Caster> STILL=new ArrayList<>(),NEARBY=new ArrayList<>();
    private static final double GRID_CELL=16.0;
    private static final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<ArrayList<Caster>> STILL_GRID=new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    private static int narrowStamp;
    private static final NpcClient.ShadowShape SHAPE=new NpcClient.ShadowShape();
    private static final Vector3d POSITION=new Vector3d();
    private static final Quaternionf ROTATION=new Quaternionf();
    private static final Matrix4f CASTER=new Matrix4f(),RECEIVER=new Matrix4f();
    private static double[] moves=new double[256];
    private static int moveCount;
    private static double originX,originY,originZ,nearX,nearY,nearZ,probeReach;
    private static int localTexture,localBuffer,savedRead,savedDraw,savedProgram,savedVao,savedArray,savedFunc,savedUnit,savedTexture;
    private static boolean savedDepth,savedBlend,savedCull,savedScissor,savedOffset,savedMask;
    private static final int[] SAVED_VIEW=new int[4];
    private static final FloatBuffer MATRIX=BufferUtils.createFloatBuffer(16);
    private static final double[] FOCUS=new double[3];
    private static FloatBuffer stream=MemoryUtil.memAllocFloat(FLOATS*1024);
    private static long geometryBytes;
    private static Object level;
    private static int program,matrixLocation,keepLocation,vao,instanceBuffer,staticTexture,staticBuffer,frameTexture,frameBuffer,visible;
    private static boolean ready,baked,failed,frameReady,frameHasDynamic;
    private static long lastFrameHash;
    private static final IdentityHashMap<BasePart,double[]> LIMB_POS=new IdentityHashMap<>();
    private static int tick,lastBake,bakedTerrain;
    private static float lx,ly=1,lz,rx=1,ry,rz,ux,uy,uz=1;
    private static double centerX,centerY,centerZ,centerU,centerV,centerW;
    private PartShadows(){}
    public static void initialize(){WorldRenderEvents.START.register(c->{RbxRender.enterWorld();render(c);com.roblocraft.client.lighting.RbxLights.prepare(c);});}
    public static int localTexture(){return localTexture;}
    public static int texture(){return visible;}
    public static void upload(ShaderInstance shader){
        shader.safeGetUniform("RbxShadowMatrix").set(RECEIVER);
        shader.safeGetUniform("RbxPartShadow").set(ready?1f:0f);
    }
    private static void render(WorldRenderContext context){
        ready=false;
        var mc=Minecraft.getInstance();
        if(level!=mc.level){clear();level=mc.level;}
        if(failed||mc.level==null||!VisualLighting.placeMaterials()||!RbxRender.ready())return;
        var renderer=PhysicsPartRenderer.instance();
        if(renderer==null||program==0&&!setup())return;
        float sunX=RbxLighting.LIGHT.x,sunY=RbxLighting.LIGHT.y,sunZ=RbxLighting.LIGHT.z,length=(float)Math.sqrt(sunX*sunX+sunY*sunY+sunZ*sunZ);
        boolean sun=PlaceLight.castsShadows()&&length>=1e-4f&&sunY/length>=.01f;
        var camera=context.camera().getPosition();
        boolean bake=false,terrainChanged=false;
        moveCount=0;
        if(sun){
            sunX/=length;sunY/=length;sunZ/=length;
            if(!NpcClient.shadowFocus(FOCUS)){FOCUS[0]=camera.x;FOCUS[1]=camera.y;FOCUS[2]=camera.z;}
            bake=!baked||sunX*lx+sunY*ly+sunZ*lz<.999999f;
            int terrainShape=com.roblocraft.client.terrain.TerrainClient.shapeVersion();
            terrainChanged=terrainShape!=bakedTerrain;
            if(bake)basis(sunX,sunY,sunZ);
            double fu=FOCUS[0]*rx+FOCUS[1]*ry+FOCUS[2]*rz,fv=FOCUS[0]*ux+FOCUS[1]*uy+FOCUS[2]*uz,fw=FOCUS[0]*lx+FOCUS[1]*ly+FOCUS[2]*lz;
            if(bake||Math.abs(fu-centerU)>CELL||Math.abs(fv-centerV)>CELL||Math.abs(fw-centerW)>CELL*4){recenter(fu,fv,fw);bake=true;}
            RECEIVER.set(CASTER).translate((float)(camera.x-centerX),(float)(camera.y-centerY),(float)(camera.z-centerZ));
            nearX=centerX;nearY=centerY;nearZ=centerZ;
        }else{nearX=camera.x;nearY=camera.y;nearZ=camera.z;}
        tick++;
        float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
        long frame=PhysicsPartRenderer.frameStamp();
        DYNAMIC.clear();
        rebake=bake;settled=false;gameTime=mc.level.getGameTime();
        var loose=ClientEntities.dynamicParts();
        for(int i=0,n=loose.size();i<n;i++){
            var part=loose.get(i);
            if(part.clientStatic==null)visit(part,(i+tick)%SLICES==0&&((i+tick)%(SLICES*4)==0||!StaticParts.settled(part,gameTime)),partial,frame,renderer);
        }
        var parts=ClientEntities.parts();
        for(int i=Math.floorMod(-tick,SLICES*4),n=parts.size();i<n;i+=SLICES*4){
            var part=parts.get(i);
            if(part.clientStatic!=null)visit(part,true,partial,frame,renderer);
        }
        for(int i=WATCHED.size()-1;i>=0;i--){
            var part=WATCHED.get(i);
            Caster c=(Caster)part.clientShadow;
            if(c!=null&&c.seen!=tick&&part.clientStatic!=null)visit(part,false,partial,frame,renderer);
            if(c!=null&&c.watch&&!part.isRemoved())continue;
            if(c!=null)c.watch=c.listed=false;
            int last=WATCHED.size()-1;
            WATCHED.set(i,WATCHED.get(last));
            WATCHED.remove(last);
        }
        bake=rebake;
        boolean pending=settled;
        var limbParts=limbs();
        trackLimbs(limbParts);
        if(!sun)return;
        if((pending||terrainChanged)&&tick-lastBake>=BAKE_GAP)bake=true;
        boolean limbs=!limbParts.isEmpty();
        if(!bake&&DYNAMIC.isEmpty()&&!limbs){visible=staticTexture;ready=baked;frameReady=false;return;}
        long frameHash=dynamicFrameHash(limbParts);
        if(!bake&&frameReady&&frameHash==lastFrameHash){visible=frameHasDynamic?frameTexture:staticTexture;ready=true;return;}
        pushState();
        GlStateManager._viewport(0,0,SIZE,SIZE);
        CASTER.get(MATRIX);GL20.glUniformMatrix4fv(matrixLocation,false,MATRIX);
        originX=centerX;originY=centerY;originZ=centerZ;
        if(bake)bakeStatic();
        boolean moving=false;
        for(Caster c:DYNAMIC)if(!c.baked){add(c);moving=true;}
        for(int i=0,n=limbParts.size();i<n;i++)limb(limbParts.get(i));
        if(!USED.isEmpty())moving=true;
        if(moving){
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,staticBuffer);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,frameBuffer);
            GL30.glBlitFramebuffer(0,0,SIZE,SIZE,0,0,SIZE,SIZE,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,frameBuffer);
            flush();
        }
        lastFrameHash=frameHash;frameHasDynamic=moving;frameReady=true;
        visible=moving?frameTexture:staticTexture;ready=true;
        popState();
    }
    private static void trackLimbs(ArrayList<BasePart> limbParts){
        if(limbParts.isEmpty()){
            if(!LIMB_POS.isEmpty()){
                for(double[] p:LIMB_POS.values())move(p[0],p[1],p[2],p[3]);
                LIMB_POS.clear();
            }
            return;
        }
        if(LIMB_POS.size()>limbParts.size()*2+16){
            for(double[] p:LIMB_POS.values())move(p[0],p[1],p[2],p[3]);
            LIMB_POS.clear();
        }
        for(int i=0,n=limbParts.size();i<n;i++){
            BasePart part=limbParts.get(i);
            double x=part.cframe.x*.36,y=part.cframe.y*.36,z=part.cframe.z*.36;
            double r=.87*.36*Math.max(part.sx,Math.max(part.sy,part.sz));
            double[] prev=LIMB_POS.get(part);
            if(prev==null){
                LIMB_POS.put(part,new double[]{x,y,z,r,part.cframe.r00,part.cframe.r11,part.cframe.r22});
                move(x,y,z,r);
            }else if(Math.abs(x-prev[0])>.03||Math.abs(y-prev[1])>.03||Math.abs(z-prev[2])>.03||Math.abs(part.cframe.r00-prev[4])>.02||Math.abs(part.cframe.r11-prev[5])>.02||Math.abs(part.cframe.r22-prev[6])>.02){
                move(prev[0],prev[1],prev[2],prev[3]);
                move(x,y,z,r);
                prev[0]=x;prev[1]=y;prev[2]=z;prev[3]=r;prev[4]=part.cframe.r00;prev[5]=part.cframe.r11;prev[6]=part.cframe.r22;
            }
        }
    }
    private static long dynamicFrameHash(ArrayList<BasePart> limbParts){
        long h=Double.doubleToLongBits(centerX)*31L+Double.doubleToLongBits(centerY)*17L+Double.doubleToLongBits(centerZ);
        for(int i=0,n=DYNAMIC.size();i<n;i++){
            Caster c=DYNAMIC.get(i);
            if(c.baked)continue;
            h=h*31L+System.identityHashCode(c.geo);
            h=h*31L+Math.round(c.x*100)+Math.round(c.y*100)*7L+Math.round(c.z*100)*13L;
            h=h*31L+Math.round(c.qx*1000)+Math.round(c.qy*1000)*7L+Math.round(c.qz*1000)*13L+Math.round(c.qw*1000)*19L;
        }
        for(int i=0,n=limbParts.size();i<n;i++){
            BasePart p=limbParts.get(i);
            h=h*31L+Math.round(p.cframe.x*36)+Math.round(p.cframe.y*36)*7L+Math.round(p.cframe.z*36)*13L;
            h=h*31L+Math.round(p.cframe.r00*500)+Math.round(p.cframe.r11*500)*7L+Math.round(p.cframe.r22*500)*13L;
        }
        return h;
    }
    private static void visit(PhysicsPartEntity part,boolean periodic,float partial,long frame,PhysicsPartRenderer renderer){
        if(part.isRemoved())return;
        Caster c=(Caster)part.clientShadow;
        if(c==null){c=new Caster();part.clientShadow=c;}
        if(c.seen==tick)return;
        c.seen=tick;
        boolean still=part.clientStatic!=null;
        ClientParts.Look look=ClientParts.of(part);
        if(!periodic&&c.version==part.dataVersion&&look==null){
            if(!c.casts&&!c.baked){c.watch=false;return;}
            if(c.placed&&c.baked&&(still||c.quiet>=HOLD&&part.anchored)){c.watch=false;return;}
        }
        boolean was=c.casts&&c.placed;
        step(part,c,still,periodic,partial,frame,renderer,look);
        if(still&&was!=(c.casts&&c.placed))stillDirty=true;
    }
    private static void step(PhysicsPartEntity part,Caster c,boolean still,boolean periodic,float partial,long frame,PhysicsPartRenderer renderer,ClientParts.Look look){
        boolean check=c.version!=part.dataVersion||(!still&&periodic&&c.geo==null);
        if(look!=null&&periodic)check=true;
        if(check){boolean had=c.casts;Geo old=c.geo;rebake|=refresh(part,c,renderer,look);if(c.placed&&(had!=c.casts||old!=c.geo))move(c.x,c.y,c.z,c.radius);}
        if(!c.casts){if(c.baked){c.baked=false;rebake=true;}c.watch=false;return;}
        if((still||StaticParts.settled(part,gameTime))&&c.placed&&(look==null||(look.mask&1)==0)){
            if(c.quiet<HOLD&&++c.quiet==HOLD)settled=true;
            boolean loose=!c.baked&&inRange(c);
            if(loose){DYNAMIC.add(c);if(c.quiet>=HOLD)settled=true;}
            watch(part,c,loose||c.quiet<HOLD);
            return;
        }
        part.interpolate(partial,frame,POSITION,ROTATION);
        if(look!=null&&(look.mask&1)!=0){POSITION.set(look.x,look.y,look.z);ROTATION.set(look.rotation);}
        boolean moved=!c.placed||Math.abs(POSITION.x-c.x)>.005||Math.abs(POSITION.y-c.y)>.005||Math.abs(POSITION.z-c.z)>.005||Math.abs(ROTATION.x-c.qx)>5e-4f||Math.abs(ROTATION.y-c.qy)>5e-4f||Math.abs(ROTATION.z-c.qz)>5e-4f||Math.abs(ROTATION.w-c.qw)>5e-4f;
        if(moved){
            if(c.placed)move(c.x,c.y,c.z,c.radius);
            move(POSITION.x,POSITION.y,POSITION.z,c.radius);
            c.x=POSITION.x;c.y=POSITION.y;c.z=POSITION.z;c.qx=ROTATION.x;c.qy=ROTATION.y;c.qz=ROTATION.z;c.qw=ROTATION.w;
            if(c.placed){c.quiet=0;if(c.baked){c.baked=false;rebake=true;}}
            c.placed=true;
        }else if(c.quiet<HOLD&&++c.quiet==HOLD)settled=true;
        if(!c.baked&&inRange(c)){DYNAMIC.add(c);if(c.quiet>=HOLD)settled=true;}
        watch(part,c,true);
    }
    private static void watch(PhysicsPartEntity part,Caster c,boolean needed){
        c.watch=needed;
        if(needed&&!c.listed){c.listed=true;WATCHED.add(part);}
    }
    private static void pushState(){
        savedRead=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);savedDraw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,SAVED_VIEW);
        savedProgram=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);savedVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);savedArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);savedFunc=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        savedUnit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);GL13.glActiveTexture(GL13.GL_TEXTURE0);savedTexture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        savedDepth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);savedBlend=GL11.glIsEnabled(GL11.GL_BLEND);savedCull=GL11.glIsEnabled(GL11.GL_CULL_FACE);savedScissor=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);savedOffset=GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);savedMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(true);RenderSystem.disableBlend();RenderSystem.disableCull();
        GlStateManager._disableScissorTest();GlStateManager._enablePolygonOffset();GlStateManager._polygonOffset(1.5f,2f);GL11.glEnable(GL32.GL_DEPTH_CLAMP);
        GL20.glUseProgram(program);GL30.glBindVertexArray(vao);
    }
    private static void popState(){
        GL11.glDisable(GL32.GL_DEPTH_CLAMP);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,savedArray);GL30.glBindVertexArray(savedVao);GL20.glUseProgram(savedProgram);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,savedTexture);GL13.glActiveTexture(savedUnit);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,savedRead);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,savedDraw);
        GlStateManager._viewport(SAVED_VIEW[0],SAVED_VIEW[1],SAVED_VIEW[2],SAVED_VIEW[3]);
        RenderSystem.depthFunc(savedFunc);RenderSystem.depthMask(savedMask);
        if(!savedDepth)RenderSystem.disableDepthTest();
        if(savedBlend)RenderSystem.enableBlend();
        if(savedCull)RenderSystem.enableCull();else RenderSystem.disableCull();
        if(savedScissor)GlStateManager._enableScissorTest();else GlStateManager._disableScissorTest();
        if(!savedOffset)GlStateManager._disablePolygonOffset();
    }
    private static void move(double x,double y,double z,double radius){
        if(moveCount+4>moves.length)moves=Arrays.copyOf(moves,moves.length*2);
        moves[moveCount++]=x;moves[moveCount++]=y;moves[moveCount++]=z;moves[moveCount++]=radius;
    }
    static boolean changedNear(double x,double y,double z,double reach){
        for(int i=0;i<moveCount;i+=4){
            double dx=moves[i]-x,dy=moves[i+1]-y,dz=moves[i+2]-z,r=reach+moves[i+3];
            if(dx*dx+dy*dy+dz*dz<r*r)return true;
        }
        return false;
    }
    static boolean beginLocal(){
        if(program==0)return false;
        pushState();
        GL11.glDisable(GL32.GL_DEPTH_CLAMP);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,localBuffer);
        RenderSystem.clearDepth(1.0);
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_BACK);
        GlStateManager._enableScissorTest();
        return true;
    }
    static void endLocal(){
        popState();
    }
    private static final ArrayList<BasePart> LIMBS=new ArrayList<>();
    private static int limbsFrame=-1;
    private static void ensureStill(){
        int ver=ClientEntities.version();
        if(!stillDirty&&!STILL.isEmpty()){
            if(stillVersion==ver)return;
            if(tick-stillBuiltTick<20)return;
        }
        stillDirty=false;stillVersion=ver;stillBuiltTick=tick;
        STILL.clear();
        for(var bucket:STILL_GRID.values())bucket.clear();
        var parts=ClientEntities.parts();
        for(int i=0,n=parts.size();i<n;i++){
            var part=parts.get(i);
            if(part.clientStatic!=null&&!part.isRemoved()&&part.clientShadow instanceof Caster c&&c.casts&&c.placed){
                STILL.add(c);
                int gx0=(int)Math.floor((c.x-c.radius)/GRID_CELL),gx1=(int)Math.floor((c.x+c.radius)/GRID_CELL);
                int gz0=(int)Math.floor((c.z-c.radius)/GRID_CELL),gz1=(int)Math.floor((c.z+c.radius)/GRID_CELL);
                for(int gx=gx0;gx<=gx1;gx++)for(int gz=gz0;gz<=gz1;gz++){
                    long key=((long)gx<<32)|(gz&0xFFFFFFFFL);
                    ArrayList<Caster> bucket=STILL_GRID.get(key);
                    if(bucket==null){bucket=new ArrayList<>(4);STILL_GRID.put(key,bucket);}
                    bucket.add(c);
                }
            }
        }
    }
    private static ArrayList<BasePart> limbs(){
        int now=PhysicsPartRenderer.frameIndex();
        if(limbsFrame==now)return LIMBS;
        limbsFrame=now;
        LIMBS.clear();
        NpcClient.characterParts(LIMBS::add);
        return LIMBS;
    }
    private static final ArrayList<Caster> NEAR=new ArrayList<>();
    static void narrowLocal(double x0,double y0,double z0,double x1,double y1,double z1){
        NEARBY.clear();
        ensureStill();
        int stamp=++narrowStamp;
        if(stamp==0){
            for(int i=0,n=STILL.size();i<n;i++)STILL.get(i).narrowSeen=0;
            stamp=++narrowStamp;
        }
        int gx0=(int)Math.floor(x0/GRID_CELL),gx1=(int)Math.floor(x1/GRID_CELL);
        int gz0=(int)Math.floor(z0/GRID_CELL),gz1=(int)Math.floor(z1/GRID_CELL);
        for(int gx=gx0;gx<=gx1;gx++)for(int gz=gz0;gz<=gz1;gz++){
            ArrayList<Caster> bucket=STILL_GRID.get(((long)gx<<32)|(gz&0xFFFFFFFFL));
            if(bucket==null)continue;
            for(int i=0,n=bucket.size();i<n;i++){
                Caster c=bucket.get(i);
                if(c.narrowSeen==stamp)continue;
                c.narrowSeen=stamp;
                if(c.x+c.radius>x0&&c.x-c.radius<x1&&c.y+c.radius>y0&&c.y-c.radius<y1&&c.z+c.radius>z0&&c.z-c.radius<z1)NEARBY.add(c);
            }
        }
        var loose=ClientEntities.dynamicParts();
        for(int i=0,n=loose.size();i<n;i++){
            var part=loose.get(i);
            if(part.clientStatic==null&&!part.isRemoved()&&part.clientShadow instanceof Caster c&&c.casts&&c.placed){
                if(c.x+c.radius>x0&&c.x-c.radius<x1&&c.y+c.radius>y0&&c.y-c.radius<y1&&c.z+c.radius>z0&&c.z-c.radius<z1)NEARBY.add(c);
            }
        }
    }
    static void gatherLocal(double x,double y,double z,double reach){
        originX=x;originY=y;originZ=z;probeReach=reach;
        NEAR.clear();
        var casters=NEARBY;
        for(int i=0,n=casters.size();i<n;i++){
            Caster c=casters.get(i);
            double dx=c.x-x,dy=c.y-y,dz=c.z-z,r=reach+c.radius;
            if(dx*dx+dy*dy+dz*dz<r*r)NEAR.add(c);
        }
    }
    static void drawLocal(Matrix4f matrix,float ax,float ay,float az){
        matrix.get(MATRIX);GL20.glUniformMatrix4fv(matrixLocation,false,MATRIX);
        for(int i=0,n=NEAR.size();i<n;i++){
            Caster c=NEAR.get(i);
            if((c.x-originX)*ax+(c.y-originY)*ay+(c.z-originZ)*az>=-c.radius)add(c);
        }
        var limbs=limbs();
        for(int i=0,n=limbs.size();i<n;i++)limb(limbs.get(i));
        com.roblocraft.client.terrain.TerrainRender.sections(PartShadows::localTerrain);
        flush();
    }
    private static void localTerrain(int vbo,int vertices,double x,double y,double z){
        double half=com.roblocraft.terrain.TerrainMesher.CHUNK_STUDS*.18,dx=x+half-originX,dy=y+half-originY,dz=z+half-originZ,reach=probeReach+half*1.8;
        if(dx*dx+dy*dy+dz*dz>=reach*reach)return;
        float scale=.36f/com.roblocraft.terrain.TerrainMesher.SCALE;
        put(new Geo(vbo,vertices,com.roblocraft.terrain.TerrainMesher.CORNER,GL11.GL_SHORT),(float)(x-originX),(float)(y-originY),(float)(z-originZ),0,0,0,1,scale,scale,scale);
    }
    private static void basis(float x,float y,float z){
        lx=x;ly=y;lz=z;
        float upX=Math.abs(y)>.9f?0:0,upY=Math.abs(y)>.9f?0:1,upZ=Math.abs(y)>.9f?1:0;
        float ax=upY*z-upZ*y,ay=upZ*x-upX*z,az=upX*y-upY*x,length=(float)Math.sqrt(ax*ax+ay*ay+az*az);
        rx=ax/length;ry=ay/length;rz=az/length;
        ux=ly*rz-lz*ry;uy=lz*rx-lx*rz;uz=lx*ry-ly*rx;
    }
    private static void recenter(double u,double v,double w){
        centerU=Math.round(u/CELL)*(double)CELL;centerV=Math.round(v/CELL)*(double)CELL;centerW=Math.round(w/CELL)*(double)CELL;
        centerX=centerU*rx+centerV*ux+centerW*lx;centerY=centerU*ry+centerV*uy+centerW*ly;centerZ=centerU*rz+centerV*uz+centerW*lz;
        CASTER.set(rx/RADIUS,ux/RADIUS,-lx/DEPTH,0,ry/RADIUS,uy/RADIUS,-ly/DEPTH,0,rz/RADIUS,uz/RADIUS,-lz/DEPTH,0,0,0,0,1);
        baked=false;
    }
    private static void bakeStatic(){
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,staticBuffer);
        RenderSystem.clearDepth(1.0);GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        for(PhysicsPartEntity part:ClientEntities.parts()){
            if(!(part.clientShadow instanceof Caster c))continue;
            c.baked=!part.isRemoved()&&c.casts&&c.placed&&c.quiet>=HOLD&&inRange(c);
            if(c.baked)add(c);
        }
        bakedTerrain=com.roblocraft.client.terrain.TerrainClient.shapeVersion();
        com.roblocraft.client.terrain.TerrainRender.sections(PartShadows::terrain);
        flush();
        baked=true;lastBake=tick;
    }
    private static void terrain(int vbo,int vertices,double x,double y,double z){
        double half=com.roblocraft.terrain.TerrainMesher.CHUNK_STUDS*.18,dx=x+half-centerX,dy=y+half-centerY,dz=z+half-centerZ,reach=RADIUS+half*1.8;
        if(Math.abs(dx*rx+dy*ry+dz*rz)>=reach||Math.abs(dx*ux+dy*uy+dz*uz)>=reach)return;
        float scale=.36f/com.roblocraft.terrain.TerrainMesher.SCALE;
        put(new Geo(vbo,vertices,com.roblocraft.terrain.TerrainMesher.CORNER,GL11.GL_SHORT),(float)(x-centerX),(float)(y-centerY),(float)(z-centerZ),0,0,0,1,scale,scale,scale);
    }
    private static boolean inRange(Caster c){
        double dx=c.x-centerX,dy=c.y-centerY,dz=c.z-centerZ,reach=RADIUS+c.radius;
        return Math.abs(dx*rx+dy*ry+dz*rz)<reach&&Math.abs(dx*ux+dy*uy+dz*uz)<reach;
    }
    private static boolean refresh(PhysicsPartEntity part,Caster c,PhysicsPartRenderer renderer,ClientParts.Look look){
        var visual=renderer.instanceVisual(part);
        float bx=visual.sx,by=visual.sy,bz=visual.sz,transparency=visual.transparency;
        if(look!=null){
            if((look.mask&2)!=0){bx=look.sx;by=look.sy;bz=look.sz;}
            if((look.mask&8)!=0)transparency=look.transparency;
        }
        double dx=part.getX()-nearX,dy=part.getY()-nearY,dz=part.getZ()-nearZ,near=RADIUS*1.5;
        NpcClient.shadowShape(part,bx,by,bz,dx*dx+dy*dy+dz*dz<near*near,SHAPE);
        boolean casts=SHAPE.casts&&1-transparency>=CUTOFF;
        Geo geo=casts?geometry(SHAPE,transparency):null;
        float radius=.87f*Math.max(Math.abs(SHAPE.sizeX),Math.max(Math.abs(SHAPE.sizeY),Math.abs(SHAPE.sizeZ)))+Math.abs(SHAPE.ox)+Math.abs(SHAPE.oy)+Math.abs(SHAPE.oz);
        boolean changed=c.casts!=casts||c.geo!=geo||c.sx!=SHAPE.sx||c.sy!=SHAPE.sy||c.sz!=SHAPE.sz||c.ox!=SHAPE.ox||c.oy!=SHAPE.oy||c.oz!=SHAPE.oz;
        c.version=part.dataVersion;c.casts=casts;c.geo=geo;c.sx=SHAPE.sx;c.sy=SHAPE.sy;c.sz=SHAPE.sz;c.ox=SHAPE.ox;c.oy=SHAPE.oy;c.oz=SHAPE.oz;c.radius=radius;
        if(!changed)return false;
        boolean was=c.baked;c.baked=false;
        return was;
    }
    private static Geo geometry(NpcClient.ShadowShape shape,float transparency){
        if(shape.vertices!=null){
            Geo mesh=MESHES.get(shape.vertices);
            if(mesh==null&&geometryBytes+shape.vertices.length*4L<=MAX_GEOMETRY_BYTES){mesh=new Geo(shape.vertices,shape.stride);MESHES.put(shape.vertices,mesh);}
            if(mesh!=null){
                if(shape.texture==null||(transparency<=0&&!shape.holes)||shape.stride<5)return mesh;
                Geo base=mesh;
                return CUTOUTS.computeIfAbsent(new Holes(base,shape.texture,1-transparency),k->new Geo(base,k.texture(),k.keep()));
            }
            shape.sx=shape.sizeX;shape.sy=shape.sizeY;shape.sz=shape.sizeZ;shape.ox=shape.oy=shape.oz=0;
            return unit("Normal");
        }
        return unit(shape.shape);
    }
    private static Geo unit(String name){
        Geo known=SHAPES.get(name);
        if(known!=null)return known;
        var faces=com.roblocraft.f3x.F3xGeometry.faces(name);
        int count=0;
        for(var face:faces)count+=Math.max(0,face.points().length-2)*9;
        float[] data=new float[count];
        int at=0;
        for(var face:faces){
            float[][] p=face.points();
            for(int i=1;i+1<p.length;i++)for(float[] corner:new float[][]{p[0],p[i],p[i+1]}){data[at++]=corner[0];data[at++]=corner[1];data[at++]=corner[2];}
        }
        Geo created=new Geo(data,3);
        SHAPES.put(name,created);
        return created;
    }
    private static void add(Caster c){
        if(c.geo==null||!c.casts)return;
        float x=(float)(c.x-originX),y=(float)(c.y-originY),z=(float)(c.z-originZ);
        if(c.ox!=0||c.oy!=0||c.oz!=0){
            float tx=2*(c.qy*c.oz-c.qz*c.oy),ty=2*(c.qz*c.ox-c.qx*c.oz),tz=2*(c.qx*c.oy-c.qy*c.ox);
            x+=c.ox+c.qw*tx+c.qy*tz-c.qz*ty;y+=c.oy+c.qw*ty+c.qz*tx-c.qx*tz;z+=c.oz+c.qw*tz+c.qx*ty-c.qy*tx;
        }
        put(c.geo,x,y,z,c.qx,c.qy,c.qz,c.qw,c.sx,c.sy,c.sz);
    }
    private static void limb(BasePart part){
        float[] q=part.cframe.quaternion();
        put(unit("Normal"),(float)(part.cframe.x*.36-originX),(float)(part.cframe.y*.36-originY),(float)(part.cframe.z*.36-originZ),q[0],q[1],q[2],q[3],part.sx*.36f,part.sy*.36f,part.sz*.36f);
    }
    private static void put(Geo g,float x,float y,float z,float qx,float qy,float qz,float qw,float sx,float sy,float sz){
        if(g.filled==0)USED.add(g);
        if(g.filled+FLOATS>g.batch.length)g.batch=Arrays.copyOf(g.batch,g.batch.length*2);
        float[] b=g.batch;int i=g.filled;
        b[i]=x;b[i+1]=y;b[i+2]=z;b[i+3]=qx;b[i+4]=qy;b[i+5]=qz;b[i+6]=qw;b[i+7]=sx;b[i+8]=sy;b[i+9]=sz;
        g.filled=i+FLOATS;
    }
    private static void flush(){
        int total=0;
        for(Geo g:USED)total+=g.filled;
        if(stream.capacity()<total){MemoryUtil.memFree(stream);stream=MemoryUtil.memAllocFloat(total*2);}
        stream.clear();
        for(Geo g:USED)stream.put(g.batch,0,g.filled);
        stream.flip();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,instanceBuffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER,stream,GL15.GL_STREAM_DRAW);
        long offset=0;
        for(Geo g:USED){
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,g.vbo);
            GL20.glVertexAttribPointer(0,3,g.type,false,g.stride,0L);
            if(g.texture!=null){
                GL20.glEnableVertexAttribArray(4);
                GL20.glVertexAttribPointer(4,2,GL11.GL_FLOAT,false,g.stride,12L);
                int holes=Minecraft.getInstance().getTextureManager().getTexture(g.texture).getId();GL11.glBindTexture(GL11.GL_TEXTURE_2D,holes);
            }else GL20.glDisableVertexAttribArray(4);
            GL20.glUniform1f(keepLocation,g.keep);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,instanceBuffer);
            GL20.glVertexAttribPointer(1,3,GL11.GL_FLOAT,false,FLOATS*4,offset);
            GL20.glVertexAttribPointer(2,4,GL11.GL_FLOAT,false,FLOATS*4,offset+12);
            GL20.glVertexAttribPointer(3,3,GL11.GL_FLOAT,false,FLOATS*4,offset+28);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES,0,g.vertices,g.filled/FLOATS);
            offset+=g.filled*4L;
            g.filled=0;
        }
        USED.clear();
    }
    private static boolean setup(){
        if(!MovingParts.instancing()){failed=true;return false;}
        int vertex=compile(GL20.GL_VERTEX_SHADER,VERTEX),fragment=compile(GL20.GL_FRAGMENT_SHADER,FRAGMENT);
        if(vertex==0||fragment==0){failed=true;return false;}
        int linked=GL20.glCreateProgram();
        GL20.glAttachShader(linked,vertex);GL20.glAttachShader(linked,fragment);
        GL20.glBindAttribLocation(linked,0,"Position");GL20.glBindAttribLocation(linked,1,"InstancePosition");GL20.glBindAttribLocation(linked,2,"InstanceRotation");GL20.glBindAttribLocation(linked,3,"InstanceSize");GL20.glBindAttribLocation(linked,4,"Uv");
        GL20.glLinkProgram(linked);
        GL20.glDeleteShader(vertex);GL20.glDeleteShader(fragment);
        if(GL20.glGetProgrami(linked,GL20.GL_LINK_STATUS)==0){com.roblocraft.Roblocraft.LOGGER.warn("[PartShadows] link failed: {}",GL20.glGetProgramInfoLog(linked));GL20.glDeleteProgram(linked);failed=true;return false;}
        program=linked;
        matrixLocation=GL20.glGetUniformLocation(linked,"ShadowMatrix");
        keepLocation=GL20.glGetUniformLocation(linked,"Keep");
        int oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),oldArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        vao=GL30.glGenVertexArrays();
        GL30.glBindVertexArray(vao);
        for(int i=0;i<4;i++){GL20.glEnableVertexAttribArray(i);MovingParts.divisor(i,i==0?0:1);}
        instanceBuffer=GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,oldArray);GL30.glBindVertexArray(oldVao);
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        staticTexture=depthTexture();staticBuffer=depthBuffer(staticTexture);
        localTexture=depthTexture();localBuffer=depthBuffer(localTexture);
        frameTexture=depthTexture();frameBuffer=depthBuffer(frameTexture);
        boolean complete=GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER)==GL30.GL_FRAMEBUFFER_COMPLETE;
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        if(!complete){com.roblocraft.Roblocraft.LOGGER.warn("[PartShadows] framebuffer incomplete");failed=true;return false;}
        return true;
    }
    private static int compile(int type,String source){
        int shader=GL20.glCreateShader(type);
        GL20.glShaderSource(shader,source);GL20.glCompileShader(shader);
        if(GL20.glGetShaderi(shader,GL20.GL_COMPILE_STATUS)!=0)return shader;
        com.roblocraft.Roblocraft.LOGGER.warn("[PartShadows] compile failed: {}",GL20.glGetShaderInfoLog(shader));
        GL20.glDeleteShader(shader);
        return 0;
    }
    private static int depthTexture(){
        int id=GL11.glGenTextures();
        GlStateManager._bindTexture(id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D,0,GL14.GL_DEPTH_COMPONENT24,SIZE,SIZE,0,GL11.GL_DEPTH_COMPONENT,GL11.GL_UNSIGNED_INT,(ByteBuffer)null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL14.GL_TEXTURE_COMPARE_MODE,GL30.GL_COMPARE_REF_TO_TEXTURE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL14.GL_TEXTURE_COMPARE_FUNC,GL11.GL_LEQUAL);
        GlStateManager._bindTexture(0);
        return id;
    }
    private static int depthBuffer(int texture){
        int id=GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER,id);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,GL30.GL_DEPTH_ATTACHMENT,GL11.GL_TEXTURE_2D,texture,0);
        GL11.glDrawBuffer(GL11.GL_NONE);GL11.glReadBuffer(GL11.GL_NONE);
        return id;
    }
    private static void clear(){
        for(Geo g:SHAPES.values())GL15.glDeleteBuffers(g.vbo);
        for(Geo g:MESHES.values())GL15.glDeleteBuffers(g.vbo);
        SHAPES.clear();MESHES.clear();CUTOUTS.clear();USED.clear();DYNAMIC.clear();WATCHED.clear();STILL.clear();STILL_GRID.clear();NEARBY.clear();LIMB_POS.clear();stillDirty=true;
        geometryBytes=0;baked=false;ready=false;frameReady=false;visible=0;LightShadows.reset();
    }
}
