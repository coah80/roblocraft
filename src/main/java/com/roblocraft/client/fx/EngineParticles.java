package com.roblocraft.client.fx;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import java.util.*;

final class EngineParticles {
    private static final int[] CORNERS={0,1,3,2};
    private static final ByteBufferBuilder BUFFER=new ByteBufferBuilder(1<<20);
    private static final List<ParticleEmitter> ORDER=new ArrayList<>();
    private static final Matrix4f POSE=new Matrix4f(),VIEW=new Matrix4f(),PROJ=new Matrix4f();
    private static final Matrix3f NORMAL=new Matrix3f();
    private static final Vector3f CAM=new Vector3f(),LOOK=new Vector3f();
    private static final float[] FOG=new float[4];
    private static final PoseStack REPLAY=new PoseStack();
    private static com.mojang.blaze3d.pipeline.RenderTarget depthCopy;
    private static FogShape fogShape;
    private static float fogStart,fogEnd;
    private static boolean armed;
    static void prepareFrame(){armed=false;}
    static void capture(WorldRenderContext c){
        if(c.matrixStack()==null||ParticleRenderType.shader()==null)return;
        var pose=c.matrixStack().last();
        POSE.set(pose.pose());NORMAL.set(pose.normal());
        VIEW.set(RenderSystem.getModelViewMatrix());PROJ.set(RenderSystem.getProjectionMatrix());
        CAM.set(c.camera().getPosition().toVector3f());LOOK.set(c.camera().getLookVector());
        fogStart=RenderSystem.getShaderFogStart();fogEnd=RenderSystem.getShaderFogEnd();fogShape=RenderSystem.getShaderFogShape();
        System.arraycopy(RenderSystem.getShaderFogColor(),0,FOG,0,4);
        armed=true;
    }
    static void drawAfterIris(){
        if(!armed||com.roblocraft.client.avatar.VertexLighting.shadowPass()||!com.roblocraft.client.avatar.VertexLighting.shaderPackInUse())return;
        armed=false;
        var main=Minecraft.getInstance().getMainRenderTarget();
        RenderSystem.backupProjectionMatrix();
        var model=RenderSystem.getModelViewStack();model.pushMatrix();
        float start=RenderSystem.getShaderFogStart(),end=RenderSystem.getShaderFogEnd();
        var shape=RenderSystem.getShaderFogShape();
        var color=RenderSystem.getShaderFogColor();
        float cr=color[0],cg=color[1],cb=color[2],ca=color[3];
        boolean depthWrite=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        main.bindWrite(true);
        RenderSystem.viewport(0,0,main.viewWidth,main.viewHeight);
        model.set(VIEW);RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(PROJ,VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.setShaderFogStart(fogStart);RenderSystem.setShaderFogEnd(fogEnd);RenderSystem.setShaderFogColor(FOG[0],FOG[1],FOG[2],FOG[3]);RenderSystem.setShaderFogShape(fogShape);
        long startNs=System.nanoTime();
        if(com.roblocraft.client.ui.UiConfig.softParticles)bindSoftDepth();
        com.roblocraft.client.lighting.RbxRender.useOpaqueDepth(main);
        var replay=REPLAY.last();replay.pose().set(POSE);replay.normal().set(NORMAL);
        draw(replay,CAM,LOOK,FxSystem.emitters());
        FxSystem.frameMillis+=(System.nanoTime()-startNs)/1e6;
        RenderSystem.setShaderFogStart(start);RenderSystem.setShaderFogEnd(end);RenderSystem.setShaderFogColor(cr,cg,cb,ca);RenderSystem.setShaderFogShape(shape);
        model.popMatrix();RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        GL11.glDepthMask(depthWrite);
        main.bindWrite(true);
    }
    static void render(WorldRenderContext c,List<ParticleEmitter> emitters){
        long start=System.nanoTime();
        if(c.matrixStack()!=null&&ParticleRenderType.shader()!=null){
            if(com.roblocraft.client.ui.UiConfig.softParticles)bindSoftDepth();
            draw(c.matrixStack().last(),c.camera().getPosition().toVector3f(),c.camera().getLookVector(),emitters);
        }
        FxSystem.frameMillis+=(System.nanoTime()-start)/1e6;
    }
    private static void bindSoftDepth(){
        var main=Minecraft.getInstance().getMainRenderTarget();
        if(depthCopy==null||depthCopy.width!=main.width||depthCopy.height!=main.height){if(depthCopy!=null)depthCopy.destroyBuffers();depthCopy=new com.mojang.blaze3d.pipeline.TextureTarget(main.width,main.height,true,false);}
        depthCopy.copyDepthFrom(main);main.bindWrite(false);
        RenderSystem.setShaderTexture(3,depthCopy.getDepthTextureId());
    }
    private static void draw(PoseStack.Pose pose,Vector3f camera,Vector3f look,List<ParticleEmitter> emitters){
        FxGpuTimer.begin();
        ORDER.clear();ORDER.addAll(emitters);
        ORDER.sort(Comparator.comparingDouble((ParticleEmitter e)->depth(e,camera,look)).reversed());
        for(int i=0;i<ORDER.size();){
            var first=ORDER.get(i);
            if(!first.drawn||first.particles.isEmpty()){i++;continue;}
            int j=i+1;
            while(j<ORDER.size()&&ORDER.get(j).drawn&&!ORDER.get(j).particles.isEmpty()&&same(first,ORDER.get(j)))j++;
            var appearance=first.settings.appearance;
            float mul=first.emissionRateMul,t=first.settings.brightenOnThrottle;
            ParticleRenderType.modulate(lerp(appearance.r(),mul,t),lerp(appearance.g(),mul,t),lerp(appearance.b(),mul,t),lerp(appearance.a(),mul,t));
            var type=ParticleRenderType.type(appearance);
            var b=new BufferBuilder(BUFFER,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
            for(int k=i;k<j;k++){
                var particles=ORDER.get(k).particles;
                particles.sort(Comparator.comparingDouble((ParticleEmitter.Particle p)->p.zpos).reversed());
                for(var p:particles)vertex(b,pose,camera,p);
            }
            type.draw(b.buildOrThrow());
            i=j;
        }
        FxGpuTimer.end();FxSystem.gpuMillis=FxGpuTimer.millis;
    }
    private static boolean same(ParticleEmitter a,ParticleEmitter b){
        return a.settings.appearance.equals(b.settings.appearance)&&a.settings.brightenOnThrottle==b.settings.brightenOnThrottle&&a.emissionRateMul==b.emissionRateMul;
    }
    private static float depth(ParticleEmitter e,Vector3f camera,Vector3f look){
        var at=e.frame.getTranslation(new Vector3f());
        return (at.x-camera.x)*look.x+(at.y-camera.y)*look.y+(at.z-camera.z)*look.z+(-(0.1f+e.settings.zOffset))*ParticleEmitter.STUD;
    }
    private static float lerp(float value,float mul,float t){return value+(value/mul-value)*t;}
    private static void vertex(BufferBuilder b,PoseStack.Pose pose,Vector3f camera,ParticleEmitter.Particle p){
        int cline=p.cline&0xffff;
        float px=p.position.x-camera.x,py=p.position.y-camera.y,pz=p.position.z-camera.z;
        short sx=ParticleEmitter.quantizeSize(p.sx),sy=ParticleEmitter.quantizeSize(p.sy);
        short angle=ParticleEmitter.quantizeAngle(p.angle()),life=ParticleEmitter.quantizeLife(p.lifeSpan<=0?0:p.life/p.lifeSpan);
        for(int corner:CORNERS){
            b.addVertex(pose,px,py,pz).setColor(cline&255,(cline>>8)&255,255,255).setUv(corner&1,corner>>1).setUv1(sx,sy).setUv2(angle,life).setNormal(0,1,0);
        }
    }
}
