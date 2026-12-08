package com.roblocraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.parts.PhysicsPartEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;

public final class MovingParts {
    private static final boolean ENABLED=!Boolean.getBoolean("roblocraft.movingParts.disabled");
    private static final int STRIDE=80;
    private static final String[] SAMPLERS={"Sampler0","Sampler1","Sampler2","Sampler3","Sampler4","Sampler5","Sampler6","Sampler7","Sampler8","Sampler9","Sampler10","Sampler11"};
    private static final IdentityHashMap<RenderType,Batch[]> BATCHES=new IdentityHashMap<>();
    private static final ArrayList<Entity> RENDERED=new ArrayList<>();
    private static final Vector3d POSITION=new Vector3d();
    private static final Quaternionf ROTATION=new Quaternionf();
    private static final PoseStack POSES=new PoseStack();
    private static final float[][][] FACES={
        {{-.5f,.5f,.5f},{.5f,.5f,.5f},{.5f,.5f,-.5f},{-.5f,.5f,-.5f}},
        {{-.5f,-.5f,-.5f},{.5f,-.5f,-.5f},{.5f,-.5f,.5f},{-.5f,-.5f,.5f}},
        {{-.5f,-.5f,.5f},{.5f,-.5f,.5f},{.5f,.5f,.5f},{-.5f,.5f,.5f}},
        {{.5f,-.5f,-.5f},{-.5f,-.5f,-.5f},{-.5f,.5f,-.5f},{.5f,.5f,-.5f}},
        {{.5f,-.5f,.5f},{.5f,-.5f,-.5f},{.5f,.5f,-.5f},{.5f,.5f,.5f}},
        {{-.5f,-.5f,-.5f},{-.5f,-.5f,.5f},{-.5f,.5f,.5f},{-.5f,.5f,-.5f}}
    };
    private static final float[][] NORMALS={{0,1,0},{0,-1,0},{0,0,1},{0,0,-1},{1,0,0},{-1,0,0}};
    private static final int[] TRIANGLES={0,1,2,0,2,3};
    private static boolean active;
    private static boolean rendering;
    private static long frame;
    private static int drawn;
    private static Object level;
    private static int generation=-1;

    private static final class Batch {
        final RenderType type;
        final VertexBuffer mesh;
        final int vertices,instanceBuffer;
        ByteBuffer data=MemoryUtil.memAlloc(STRIDE*256);
        int count;
        int program=-1;
        final int[] attributes=new int[5];
        Batch(RenderType type,int group){
            this.type=type;
            var bytes=new ByteBufferBuilder(4096);
            var builder=new BufferBuilder(bytes,VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.NEW_ENTITY);
            int first=group==0?0:group==1?1:group==2?2:0,last=group<2?first+1:6;
            for(int side=first;side<last;side++)for(int corner:TRIANGLES){
                var p=FACES[side][corner];var n=NORMALS[side];
                builder.addVertex(p[0],p[1],p[2]).setColor(255,255,255,255).setUv(corner==1||corner==2?1:0,corner<2?1:0).setUv1(0,0).setUv2(0,0).setNormal(n[0],n[1],n[2]);
            }
            vertices=(last-first)*6;
            mesh=new VertexBuffer(VertexBuffer.Usage.STATIC);mesh.bind();mesh.upload(builder.buildOrThrow());VertexBuffer.unbind();bytes.close();
            instanceBuffer=GL15.glGenBuffers();
        }
        void add(PartVisual v,float r,float g,float b,int light,float x,float y,float z,Quaternionf q,boolean far){
            if(data.remaining()<STRIDE){var grown=MemoryUtil.memAlloc(data.capacity()*2);data.flip();grown.put(data);MemoryUtil.memFree(data);data=grown;}
            data.putFloat(x).putFloat(y).putFloat(z).putFloat(0);
            data.putFloat(q.x).putFloat(q.y).putFloat(q.z).putFloat(q.w);
            data.putFloat(v.sx).putFloat(v.sy).putFloat(v.sz).putFloat(0);
            data.putFloat(r).putFloat(g).putFloat(b).putFloat(1);
            data.putFloat(light&65535).putFloat(light>>>16).putFloat(far?1:0).putFloat(0);
            count++;
        }
        void close(){mesh.close();GL15.glDeleteBuffers(instanceBuffer);MemoryUtil.memFree(data);}
    }

    private MovingParts(){}
    public static void initialize(){
        WorldRenderEvents.START.register(c->{
            var mc=Minecraft.getInstance();
            if(level!=mc.level||generation!=RbxRender.generation){clear();level=mc.level;generation=RbxRender.generation;}
            active=ENABLED&&mc.level!=null&&RbxRender.ready()&&(!com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()||RbxRender.packNative()&&NativePartContext.available());
            frame=System.nanoTime();drawn=0;
        });
        WorldRenderEvents.AFTER_ENTITIES.register(MovingParts::render);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->clear());
    }
    private static final int PLAIN_FRAMES=12;
    public static boolean owns(PhysicsPartEntity part){
        if(!active||part.clientStatic!=null&&StaticParts.drawing()||part.avatarPart()>=0)return false;
        if(com.roblocraft.client.avatar.VertexLighting.shadowPass())return false;
        int now=PhysicsPartRenderer.frameIndex();
        if(part.clientPlainVersion==part.dataVersion&&now<part.clientPlainUntil)return part.clientPlain;
        var renderer=PhysicsPartRenderer.instance();
        if(renderer==null)return false;
        var v=renderer.instanceVisual(part);
        part.clientPlainVersion=part.dataVersion;
        part.clientPlainUntil=now+PLAIN_FRAMES+(part.getId()&7);
        return part.clientPlain=v.mode!=PhysicsPartEntity.RenderMode.AVATAR_PART&&renderer.movingEligible(part,v)&&!v.named&&v.reflectance==0&&!(v.placeMaterial&&v.maps!=null);
    }
    public static Iterable<Entity> renderEntities(Iterable<Entity> original){
        if(!ENABLED)return original;
        RENDERED.clear();
        if(StaticParts.drawing()&&ClientEntities.synced(Minecraft.getInstance().level)){
            RENDERED.addAll(ClientEntities.others());
            boolean mesh=StaticParts.meshMode();
            var dyn=ClientEntities.dynamicParts();
            for(int i=0,n=dyn.size();i<n;i++){
                var p=dyn.get(i);
                if(p.clientStatic!=null||owns(p)||mesh&&p.clientFlow!=null&&!p.netown.owned&&!p.netown.streamed)continue;
                RENDERED.add(p);
            }
            return RENDERED;
        }
        for(var entity:original){
            if(entity instanceof PhysicsPartEntity p&&(owns(p)||p.clientStatic!=null&&StaticParts.drawing()))continue;
            RENDERED.add(entity);
        }
        return RENDERED;
    }
    private static Batch batch(RenderType type,int group){
        var groups=BATCHES.get(type);
        if(groups==null){groups=new Batch[4];BATCHES.put(type,groups);}
        if(groups[group]==null)groups[group]=new Batch(type,group);
        return groups[group];
    }
    private static void render(WorldRenderContext context){
        if(!active||com.roblocraft.client.avatar.VertexLighting.shadowPass())return;
        long started=PartsBench.renderBegin();
        rendering=true;
        boolean nativePass=com.roblocraft.client.avatar.VertexLighting.shaderPackInUse();
        if(nativePass)NativePartContext.begin();
        try{
            var renderer=PhysicsPartRenderer.instance();if(renderer==null)return;
            frame=PhysicsPartRenderer.frameStamp();
            var camera=context.camera().getPosition();var frustum=context.frustum();
            float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
            var buffers=context.consumers();if(buffers==null)buffers=Minecraft.getInstance().renderBuffers().bufferSource();
            RbxRender.refresh();
            for(var part:StaticParts.drawing()?ClientEntities.dynamicParts():ClientEntities.parts()){
                if(!owns(part)||part.isRemoved())continue;
                double dx=part.getX()-camera.x,dy=part.getY()-camera.y,dz=part.getZ()-camera.z;
                double distance=dx*dx+dy*dy+dz*dz;
                if(!part.shouldRenderAtSqrDistance(distance)||frustum!=null&&!frustum.isVisible(part.getBoundingBox()))continue;
                var v=renderer.instanceVisual(part);
                int light=renderer.instanceLight(part);
                if(nativePass||!instancing()||v.mode==PhysicsPartEntity.RenderMode.BLOCKSTATE||com.roblocraft.luau.client.NpcClient.customShape(part)||renderer.facedInstance(v)){
                    POSES.setIdentity();
                    POSES.translate(net.minecraft.util.Mth.lerp(partial,part.xo,part.getX())-camera.x,net.minecraft.util.Mth.lerp(partial,part.yo,part.getY())-camera.y,net.minecraft.util.Mth.lerp(partial,part.zo,part.getZ())-camera.z);
                    renderer.render(part,0,partial,POSES,buffers,light);drawn++;continue;
                }
                renderer.instanceTypes(v);
                light=renderer.instanceShade(part,light);
                part.interpolate(partial,frame,POSITION,ROTATION);
                float x=(float)(POSITION.x-camera.x),y=(float)(POSITION.y-camera.y),z=(float)(POSITION.z-camera.z);
                boolean far=distance>48*48;
                var look=ClientParts.of(part);
                float r=look==null?v.r:look.r,g=look==null?v.g:look.g,b=look==null?v.b:look.b;
                if(v.material==com.roblocraft.physics.Material.Plastic){batch(v.top,0).add(v,r,g,b,light,x,y,z,ROTATION,far);batch(v.bottom,1).add(v,r,g,b,light,x,y,z,ROTATION,far);batch(v.side,2).add(v,r,g,b,light,x,y,z,ROTATION,far);}
                else batch(v.side,3).add(v,r,g,b,light,x,y,z,ROTATION,far);
                drawn++;
            }
            for(var groups:BATCHES.values())for(var b:groups)if(b!=null&&b.count>0)draw(b);
        }finally{
            for(var groups:BATCHES.values())for(var b:groups)if(b!=null){b.data.clear();b.count=0;}
            PartsBench.renderEnd(started,drawn);
            rendering=false;
            if(nativePass)NativePartContext.end();
        }
    }
    static boolean instancing(){var caps=GL.getCapabilities();return caps.OpenGL33||caps.GL_ARB_instanced_arrays;}
    static void divisor(int attribute,int value){if(GL.getCapabilities().OpenGL33)GL33C.glVertexAttribDivisor(attribute,value);else ARBInstancedArrays.glVertexAttribDivisorARB(attribute,value);}
    private static void draw(Batch b){
        b.type.setupRenderState();
        var shader=RenderSystem.getShader();
        if(shader==null){b.type.clearRenderState();return;}
        b.mesh.bind();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,b.instanceBuffer);
        b.data.flip();GL15.glBufferData(GL15.GL_ARRAY_BUFFER,b.data,GL15.GL_STREAM_DRAW);
        int[] attributes=b.attributes;
        if(b.program!=shader.getId()){b.program=shader.getId();attributes[0]=GL20.glGetAttribLocation(b.program,"InstancePosition");attributes[1]=GL20.glGetAttribLocation(b.program,"InstanceRotation");attributes[2]=GL20.glGetAttribLocation(b.program,"InstanceSize");attributes[3]=GL20.glGetAttribLocation(b.program,"InstanceColor");attributes[4]=GL20.glGetAttribLocation(b.program,"InstanceLight");}
        for(int i=0;i<attributes.length;i++)if(attributes[i]>=0){GL20.glEnableVertexAttribArray(attributes[i]);GL20.glVertexAttribPointer(attributes[i],4,GL11.GL_FLOAT,false,STRIDE,i*16L);divisor(attributes[i],1);}
        try{
            shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES,RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),Minecraft.getInstance().getWindow());
            for(int i=0;i<12;i++)shader.setSampler(SAMPLERS[i],RenderSystem.getShaderTexture(i));
            shader.safeGetUniform("RbxInstanced").set(1);
            shader.safeGetUniform("RbxOrigin").set(0f,0f,0f);
            shader.apply();GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES,0,b.vertices,b.count);shader.clear();
        }finally{
            shader.safeGetUniform("RbxInstanced").set(0);
            for(int attribute:attributes)if(attribute>=0){divisor(attribute,0);GL20.glDisableVertexAttribArray(attribute);}
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,0);VertexBuffer.unbind();b.type.clearRenderState();
        }
    }
    private static void clear(){for(var groups:BATCHES.values())for(var b:groups)if(b!=null)b.close();BATCHES.clear();RENDERED.clear();active=false;}
    public static int partsDrawn(){return drawn;}
    static boolean rendering(){return rendering;}
}
