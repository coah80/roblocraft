package com.roblocraft.client.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.*;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class GuiWorldRender {
    static final Map<GuiClasses.GuiInstance,Canvas> CANVASES=new IdentityHashMap<>();
    static int frame;
    static GuiGraphics graphics;

    static final class Canvas {
        TextureTarget fbo;
        int w,h,rev=-1,used,shared,drawn,query,probeFrame;
        boolean live,queryPending,occluded;
    }

    private static int shared,occProgram,occMvpLoc,occVao,occVbo,occQueryTarget;
    private static boolean live,occFailed;
    private static final float[] OCC_MAT=new float[16];
    private static java.nio.FloatBuffer occBuf;
    public static long debugRenders,debugShown;

    public static void live(){live=true;}

    public static void initialize(){
        WorldRenderEvents.AFTER_TRANSLUCENT.register(GuiWorldRender::capture);
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->clear());
    }

    private static final Matrix4f VIEW=new Matrix4f(),PROJECTION=new Matrix4f();
    private static final PoseStack IDENTITY=new PoseStack();
    private static final float GUI_DEPTH=-11000,NO_FOG=1e9f;
    private static boolean framed,overlayDrawn;
    private static TextureTarget overlay;
    private static final ArrayList<GuiClasses.GuiInstance> TOP=new ArrayList<>();
    private static final ArrayList<Canvas> TOP_CANVASES=new ArrayList<>();
    private static final ArrayList<float[]> TOP_CORNERS=new ArrayList<>();
    private static final Matrix4f CLIP=new Matrix4f();
    private static final org.joml.Vector4f POINT=new org.joml.Vector4f();

    static void capture(WorldRenderContext context){
        if(com.roblocraft.client.avatar.VertexLighting.shadowPass())return;
        VIEW.set(context.positionMatrix());PROJECTION.set(context.projectionMatrix());framed=true;
    }

    public static int overlayTexture(){return overlayDrawn?overlay.getColorTextureId():0;}

    private static TextureTarget overlay(com.mojang.blaze3d.pipeline.RenderTarget main){
        if(overlay==null||overlay.width!=main.width||overlay.height!=main.height){if(overlay!=null)overlay.destroyBuffers();overlay=new TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);overlay.setFilterMode(9728);}
        overlay.setClearColor(0,0,0,0);overlay.clear(Minecraft.ON_OSX);
        if(com.roblocraft.client.lighting.RbxRender.writeOpaqueDepth(overlay.frameBufferId,overlay.width,overlay.height))return overlay;
        org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,main.frameBufferId);org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,overlay.frameBufferId);
        org.lwjgl.opengl.GL30.glBlitFramebuffer(0,0,main.width,main.height,0,0,overlay.width,overlay.height,org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,org.lwjgl.opengl.GL11.GL_NEAREST);
        return overlay;
    }

    static void clear(){
        for(var c:CANVASES.values()){
            if(c.fbo!=null)c.fbo.destroyBuffers();
            if(c.query!=0)org.lwjgl.opengl.GL15.glDeleteQueries(c.query);
        }
        CANVASES.clear();
    }

    static void purge(){
        var it=CANVASES.entrySet().iterator();
        while(it.hasNext()){
            var en=it.next();
            if(en.getKey().destroyed()||frame-en.getValue().used>120){
                if(en.getValue().fbo!=null)en.getValue().fbo.destroyBuffers();
                if(en.getValue().query!=0)org.lwjgl.opengl.GL15.glDeleteQueries(en.getValue().query);
                it.remove();
            }
        }
    }

    private static boolean ensureOcclusion(){
        if(occProgram!=0)return true;
        if(occFailed)return false;
        var caps=org.lwjgl.opengl.GL.getCapabilities();
        occQueryTarget=caps.OpenGL33?org.lwjgl.opengl.GL33.GL_ANY_SAMPLES_PASSED:org.lwjgl.opengl.GL15.GL_SAMPLES_PASSED;
        int vs=org.lwjgl.opengl.GL20.glCreateShader(org.lwjgl.opengl.GL20.GL_VERTEX_SHADER);
        org.lwjgl.opengl.GL20.glShaderSource(vs,"#version 150\nin vec3 Pos;uniform mat4 Mvp;void main(){gl_Position=Mvp*vec4(Pos,1.0);}");
        org.lwjgl.opengl.GL20.glCompileShader(vs);
        int fs=org.lwjgl.opengl.GL20.glCreateShader(org.lwjgl.opengl.GL20.GL_FRAGMENT_SHADER);
        org.lwjgl.opengl.GL20.glShaderSource(fs,"#version 150\nvoid main(){}");
        org.lwjgl.opengl.GL20.glCompileShader(fs);
        if(org.lwjgl.opengl.GL20.glGetShaderi(vs,org.lwjgl.opengl.GL20.GL_COMPILE_STATUS)==0||org.lwjgl.opengl.GL20.glGetShaderi(fs,org.lwjgl.opengl.GL20.GL_COMPILE_STATUS)==0){
            org.lwjgl.opengl.GL20.glDeleteShader(vs);org.lwjgl.opengl.GL20.glDeleteShader(fs);occFailed=true;return false;
        }
        int p=org.lwjgl.opengl.GL20.glCreateProgram();
        org.lwjgl.opengl.GL20.glAttachShader(p,vs);org.lwjgl.opengl.GL20.glAttachShader(p,fs);
        org.lwjgl.opengl.GL20.glBindAttribLocation(p,0,"Pos");
        org.lwjgl.opengl.GL20.glLinkProgram(p);
        org.lwjgl.opengl.GL20.glDeleteShader(vs);org.lwjgl.opengl.GL20.glDeleteShader(fs);
        if(org.lwjgl.opengl.GL20.glGetProgrami(p,org.lwjgl.opengl.GL20.GL_LINK_STATUS)==0){org.lwjgl.opengl.GL20.glDeleteProgram(p);occFailed=true;return false;}
        occProgram=p;
        occMvpLoc=org.lwjgl.opengl.GL20.glGetUniformLocation(p,"Mvp");
        int oldVao=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING);
        int oldVbo=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER_BINDING);
        occVao=org.lwjgl.opengl.GL30.glGenVertexArrays();
        occVbo=org.lwjgl.opengl.GL15.glGenBuffers();
        org.lwjgl.opengl.GL30.glBindVertexArray(occVao);
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER,occVbo);
        org.lwjgl.opengl.GL20.glEnableVertexAttribArray(0);
        org.lwjgl.opengl.GL20.glVertexAttribPointer(0,3,org.lwjgl.opengl.GL11.GL_FLOAT,false,12,0L);
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER,oldVbo);
        org.lwjgl.opengl.GL30.glBindVertexArray(oldVao);
        return true;
    }

    private static void probeOcclusion(ArrayList<GuiClasses.GuiInstance> guis,IdentityHashMap<GuiClasses.GuiInstance,float[]> shape){
        if(!ensureOcclusion())return;
        int n=guis.size();
        int count=0;
        for(int i=0;i<n;i++){
            var g=guis.get(i);
            if(g.bool("AlwaysOnTop"))continue;
            Canvas cv=CANVASES.get(g);
            if(cv==null){cv=new Canvas();CANVASES.put(g,cv);}
            cv.used=frame;
            if(cv.query!=0&&cv.queryPending&&org.lwjgl.opengl.GL15.glGetQueryObjecti(cv.query,org.lwjgl.opengl.GL15.GL_QUERY_RESULT_AVAILABLE)!=0){
                cv.queryPending=false;
                cv.occluded=org.lwjgl.opengl.GL15.glGetQueryObjecti(cv.query,org.lwjgl.opengl.GL15.GL_QUERY_RESULT)==0;
            }
            if(!cv.queryPending&&(cv.occluded||frame-cv.probeFrame>=4))count++;
        }
        if(count==0)return;
        int floats=count*12;
        if(occBuf==null||occBuf.capacity()<floats){
            if(occBuf!=null)org.lwjgl.system.MemoryUtil.memFree(occBuf);
            occBuf=org.lwjgl.system.MemoryUtil.memAllocFloat(Math.max(floats*2,1024));
        }
        occBuf.clear();
        ArrayList<Canvas> probed=new ArrayList<>(count);
        for(int i=0;i<n;i++){
            var g=guis.get(i);
            if(g.bool("AlwaysOnTop"))continue;
            Canvas cv=CANVASES.get(g);
            if(cv.queryPending||(!cv.occluded&&frame-cv.probeFrame<4))continue;
            float[] c=shape.get(g);
            float cx=c[12],cy=c[13],cz=c[14];
            float len=(float)Math.sqrt(cx*cx+cy*cy+cz*cz);
            float lift=len>1e-4f?Math.min(.04f,len*.02f)/len:0f;
            float lx=-cx*lift,ly=-cy*lift,lz=-cz*lift;
            for(int v=0;v<4;v++){
                float px=c[v*3],py=c[v*3+1],pz=c[v*3+2];
                occBuf.put(cx+(px-cx)*1.04f+lx).put(cy+(py-cy)*1.04f+ly).put(cz+(pz-cz)*1.04f+lz);
            }
            probed.add(cv);
        }
        occBuf.flip();
        int oldProg=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM);
        int oldVao=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING);
        int oldVbo=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER_BINDING);
        boolean oldDepth=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        boolean oldCull=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_CULL_FACE);
        boolean oldMask=org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
        int oldFunc=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC);
        org.lwjgl.opengl.GL11.glColorMask(false,false,false,false);
        org.lwjgl.opengl.GL11.glDepthMask(false);
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        org.lwjgl.opengl.GL11.glDepthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_CULL_FACE);
        org.lwjgl.opengl.GL20.glUseProgram(occProgram);
        CLIP.get(OCC_MAT);
        org.lwjgl.opengl.GL20.glUniformMatrix4fv(occMvpLoc,false,OCC_MAT);
        org.lwjgl.opengl.GL30.glBindVertexArray(occVao);
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER,occVbo);
        org.lwjgl.opengl.GL15.glBufferData(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER,occBuf,org.lwjgl.opengl.GL15.GL_STREAM_DRAW);
        for(int i=0,m=probed.size();i<m;i++){
            Canvas cv=probed.get(i);
            if(cv.query==0)cv.query=org.lwjgl.opengl.GL15.glGenQueries();
            org.lwjgl.opengl.GL15.glBeginQuery(occQueryTarget,cv.query);
            org.lwjgl.opengl.GL11.glDrawArrays(org.lwjgl.opengl.GL11.GL_TRIANGLE_FAN,i*4,4);
            org.lwjgl.opengl.GL15.glEndQuery(occQueryTarget);
            cv.queryPending=true;
            cv.probeFrame=frame;
        }
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER,oldVbo);
        org.lwjgl.opengl.GL30.glBindVertexArray(oldVao);
        org.lwjgl.opengl.GL20.glUseProgram(oldProg);
        org.lwjgl.opengl.GL11.glDepthFunc(oldFunc);
        org.lwjgl.opengl.GL11.glDepthMask(oldMask);
        if(!oldDepth)org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        if(oldCull)org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_CULL_FACE);
        org.lwjgl.opengl.GL11.glColorMask(true,true,true,true);
    }

    static GuiGraphics graphics(){
        if(graphics==null)graphics=new GuiGraphics(Minecraft.getInstance(),Minecraft.getInstance().renderBuffers().bufferSource());
        return graphics;
    }

    static int bucket(double v){
        if(Math.abs(v-Math.rint(v))<1e-6)return Math.clamp((long)Math.rint(v),1,4096);
        return Math.min(4096,Math.max(64,(int)Math.ceil(v/32.0)*32));
    }

    public static void drawLate(){
        overlayDrawn=false;
        if(!framed)return;
        framed=false;
        RbxEnv env=ClientHost.env();
        frame++;
        purge();
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||env==null||env.localPlayer==null||env.view==null)return;
        GuiLayout.sync(env);
        ArrayList<GuiClasses.GuiInstance> guis=new ArrayList<>();
        IdentityHashMap<GuiClasses.GuiInstance,float[]> shape=new IdentityHashMap<>();
        Vec3 camPos=mc.gameRenderer.getMainCamera().getPosition();
        CLIP.set(PROJECTION).mul(VIEW);
        for(GuiClasses.GuiInstance g:GuiWorld.collectors(env)){
            if(g.destroyed()||!g.bool("Enabled")||!g.wVisible)continue;
            float[] corners=corners(g,camPos);
            if(corners!=null&&onScreen(corners)){guis.add(g);shape.put(g,corners);continue;}
            Canvas kept=CANVASES.get(g);
            if(kept!=null)kept.used=frame;
        }
        if(guis.isEmpty())return;
        guis.sort((a,b)->Double.compare(b.wD,a.wD));
        var main=mc.getMainRenderTarget();
        var target=com.roblocraft.luau.client.VisualLighting.postRuns()?overlay(main):main;
        var model=RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        model.pushMatrix();
        float fogStart=RenderSystem.getShaderFogStart(),fogEnd=RenderSystem.getShaderFogEnd();
        try{
            target.bindWrite(true);
            if(target==main)com.roblocraft.client.lighting.RbxRender.useOpaqueDepth(main);
            probeOcclusion(guis,shape);
            ArrayList<GuiClasses.GuiInstance> visible=new ArrayList<>(guis.size());
            for(int i=0;i<guis.size();i++){
                var g=guis.get(i);
                Canvas cv=CANVASES.get(g);
                if(cv!=null&&cv.occluded&&!g.bool("AlwaysOnTop"))continue;
                visible.add(g);
            }
            if(visible.isEmpty()){overlayDrawn=false;return;}
            model.translation(0,0,GUI_DEPTH);RenderSystem.applyModelViewMatrix();
            ArrayList<Canvas> canvases=new ArrayList<>(visible.size());
            shared=GuiClasses.buttonState(env)*31+System.identityHashCode(GuiTextBox.focused())+RobloxFonts.epoch();
            for(int i=0;i<visible.size();i++)canvases.add(canvas(env,visible.get(i)));
            debugShown+=visible.size();
            target.bindWrite(true);
            if(target==main)com.roblocraft.client.lighting.RbxRender.useOpaqueDepth(main);
            model.set(VIEW);RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(PROJECTION,VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShaderFogStart(NO_FOG);RenderSystem.setShaderFogEnd(NO_FOG*2);
            for(int i=0;i<visible.size();i++){
                if(target!=main&&visible.get(i).bool("AlwaysOnTop")){TOP.add(visible.get(i));TOP_CANVASES.add(canvases.get(i));TOP_CORNERS.add(shape.get(visible.get(i)));}
                else quad(visible.get(i),canvases.get(i),camPos,shape.get(visible.get(i)));
            }
            overlayDrawn=target!=main;
        }catch(RuntimeException ex){
            com.roblocraft.Roblocraft.LOGGER.warn("World gui render failed",ex);
        }finally{
            RenderSystem.setShaderFogStart(fogStart);RenderSystem.setShaderFogEnd(fogEnd);
            model.popMatrix();RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            while(!LuauGui.CLIP.isEmpty())LuauGui.CLIP.pop();
            RenderSystem.disableScissor();
            main.bindWrite(true);
        }
    }

    public static void drawTop(){
        if(TOP.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        var main=mc.getMainRenderTarget();
        var model=RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        model.pushMatrix();
        float fogStart=RenderSystem.getShaderFogStart(),fogEnd=RenderSystem.getShaderFogEnd();
        try{
            main.bindWrite(true);
            model.set(VIEW);RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(PROJECTION,VertexSorting.DISTANCE_TO_ORIGIN);
            RenderSystem.setShaderFogStart(NO_FOG);RenderSystem.setShaderFogEnd(NO_FOG*2);
            Vec3 camPos=mc.gameRenderer.getMainCamera().getPosition();
            for(int i=0;i<TOP.size();i++)quad(TOP.get(i),TOP_CANVASES.get(i),camPos,TOP_CORNERS.get(i));
        }catch(RuntimeException ex){
            com.roblocraft.Roblocraft.LOGGER.warn("World gui render failed",ex);
        }finally{
            TOP.clear();TOP_CANVASES.clear();TOP_CORNERS.clear();
            RenderSystem.setShaderFogStart(fogStart);RenderSystem.setShaderFogEnd(fogEnd);
            model.popMatrix();RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            main.bindWrite(true);
        }
    }

    static Canvas canvas(RbxEnv env,GuiClasses.GuiInstance g){
        int bw=bucket(g.wW),bh=bucket(g.wH);
        Canvas cv=CANVASES.get(g);
        if(cv==null){cv=new Canvas();CANVASES.put(g,cv);}
        cv.used=frame;
        if(cv.fbo==null){cv.fbo=new TextureTarget(bw,bh,false,Minecraft.ON_OSX);cv.fbo.setFilterMode(9729);}
        else if(cv.fbo.width!=bw||cv.fbo.height!=bh)cv.fbo.resize(bw,bh,Minecraft.ON_OSX);
        if(cv.live||cv.rev!=g.canvasRev||cv.shared!=shared||cv.w!=bw||cv.h!=bh)paint(env,g,cv,bw,bh);
        return cv;
    }

    private static void paint(RbxEnv env,GuiClasses.GuiInstance g,Canvas cv,int bw,int bh){
        live=false;
        renderCanvas(env,g,cv,bw,bh);
        cv.live=live;
        cv.rev=g.canvasRev;
        cv.shared=shared;
        cv.drawn=frame;
        cv.w=bw;
        cv.h=bh;
        debugRenders++;
    }

    static void renderCanvas(RbxEnv env,GuiClasses.GuiInstance gui,Canvas cv,int bw,int bh){
        Minecraft mc=Minecraft.getInstance();
        GuiGraphics g=graphics();
        g.flush();
        cv.fbo.setClearColor(0,0,0,0);
        cv.fbo.clear(Minecraft.ON_OSX);
        cv.fbo.bindWrite(true);
        Matrix4f projection=new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting sorting=RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,bw,bh,0,1000,21000),VertexSorting.ORTHOGRAPHIC_Z);
        double sx=bw/gui.wW,sy=bh/gui.wH;
        g.pose().pushPose();
        g.pose().scale((float)sx,(float)sy,1);
        LuauGui.fboSX=sx;
        LuauGui.fboSY=sy;
        LuauGui.fboH=bh;
        try{
            RobloxFonts.sync(g);
            LuauGui.drawCollector(g,gui);
        }finally{
            LuauGui.fboH=-1;
            while(!LuauGui.CLIP.isEmpty())LuauGui.CLIP.pop();
            RenderSystem.disableScissor();
            g.pose().popPose();
            g.flush();
            RenderSystem.setProjectionMatrix(projection,sorting);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    static final double STUD=0.36;

    static float[] corners(GuiClasses.GuiInstance g,Vec3 camPos){
        if(g.isA("BillboardGui")){
            Camera cam=g.env.currentCamera();
            double pxStud=g.wPxStud;
            if(cam==null||!(pxStud>0))return null;
            double wS=g.wW/pxStud,hS=g.wH/pxStud;
            double ox=g.wCX/pxStud,oy=g.wCY/pxStud;
            double rx=cam.cframe.r00,ry=cam.cframe.r10,rz=cam.cframe.r20;
            double ux=cam.cframe.r01,uy=cam.cframe.r11,uz=cam.cframe.r21;
            double left=g.wSX+g.wCX-g.wW*.5,top=g.wSY-g.wCY-g.wH*.5;
            ox+=(Math.round(left)-left)/pxStud;
            oy-=(Math.round(top)-top)/pxStud;
            double cx=(g.wX+rx*ox+ux*oy)*STUD;
            double cy=(g.wY+ry*ox+uy*oy)*STUD;
            double cz=(g.wZ+rz*ox+uz*oy)*STUD;
            float bx=(float)(cx-camPos.x),by=(float)(cy-camPos.y),bz=(float)(cz-camPos.z);
            float hw=(float)(wS*STUD*.5),hh=(float)(hS*STUD*.5);
            float rxB=(float)(rx*hw),ryB=(float)(ry*hw),rzB=(float)(rz*hw);
            float uxB=(float)(ux*hh),uyB=(float)(uy*hh),uzB=(float)(uz*hh);
            return new float[]{
                bx-rxB+uxB,by-ryB+uyB,bz-rzB+uzB,
                bx+rxB+uxB,by+ryB+uyB,bz+rzB+uzB,
                bx+rxB-uxB,by+ryB-uyB,bz+rzB-uzB,
                bx-rxB-uxB,by-ryB-uyB,bz-rzB-uzB,
                bx,by,bz
            };
        }
        if(!g.isA("SurfaceGuiBase"))return null;
        double cx=g.sTL[0]+g.sU[0]*.5+g.sV[0]*.5,cy=g.sTL[1]+g.sU[1]*.5+g.sV[1]*.5,cz=g.sTL[2]+g.sU[2]*.5+g.sV[2]*.5;
        return new float[]{
            (float)(g.sTL[0]*STUD-camPos.x),(float)(g.sTL[1]*STUD-camPos.y),(float)(g.sTL[2]*STUD-camPos.z),
            (float)((g.sTL[0]+g.sU[0])*STUD-camPos.x),(float)((g.sTL[1]+g.sU[1])*STUD-camPos.y),(float)((g.sTL[2]+g.sU[2])*STUD-camPos.z),
            (float)((g.sTL[0]+g.sU[0]+g.sV[0])*STUD-camPos.x),(float)((g.sTL[1]+g.sU[1]+g.sV[1])*STUD-camPos.y),(float)((g.sTL[2]+g.sU[2]+g.sV[2])*STUD-camPos.z),
            (float)((g.sTL[0]+g.sV[0])*STUD-camPos.x),(float)((g.sTL[1]+g.sV[1])*STUD-camPos.y),(float)((g.sTL[2]+g.sV[2])*STUD-camPos.z),
            (float)(cx*STUD-camPos.x),(float)(cy*STUD-camPos.y),(float)(cz*STUD-camPos.z)
        };
    }

    static boolean onScreen(float[] corners){
        int outside=31;
        for(int i=0;i<4;i++){
            POINT.set(corners[i*3],corners[i*3+1],corners[i*3+2],1).mul(CLIP);
            int flags=0;
            if(POINT.x<-POINT.w)flags|=1;
            if(POINT.x>POINT.w)flags|=2;
            if(POINT.y<-POINT.w)flags|=4;
            if(POINT.y>POINT.w)flags|=8;
            if(POINT.z<-POINT.w)flags|=16;
            outside&=flags;
        }
        return outside==0;
    }

    static void quad(GuiClasses.GuiInstance g,Canvas cv,Vec3 camPos,float[] corners){
        Minecraft mc=Minecraft.getInstance();
        MultiBufferSource.BufferSource buffers=mc.renderBuffers().bufferSource();
        boolean onTop=g.bool("AlwaysOnTop");
        RenderType type=onTop?GuiCanvasType.TOP:GuiCanvasType.WORLD;
        RenderSystem.setShaderTexture(0,cv.fbo.getColorTextureId());
        double brightness=Math.clamp(g.number("Brightness"),0,1000);
        double influence=onTop?0:Math.clamp(g.number("LightInfluence"),0,1);
        int light=onTop?0xF000F0:lightAt(camPos,camPos.x+corners[12],camPos.y+corners[13],camPos.z+corners[14],influence);
        draw(IDENTITY,buffers,type,corners,UV,light,(float)Math.clamp(brightness,0,1));
    }

    private static final double[][] UV={{0,1},{1,1},{1,0},{0,0}};

    static int lightAt(Vec3 camPos,double x,double y,double z,double influence){
        if(influence<=0||com.roblocraft.luau.client.VisualLighting.placeMaterials())return 0xF000F0;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return 0xF000F0;
        int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(x,y,z));
        int block=light&0xFFFF,sky=light>>>16;
        block=(int)Math.round(block+(240-block)*(1-influence));
        sky=(int)Math.round(sky+(240-sky)*(1-influence));
        return sky<<16|Math.min(240,block);
    }

    static void draw(PoseStack stack,MultiBufferSource.BufferSource buffers,RenderType type,float[] corners,double[][] uv,int light,float shade){
        VertexConsumer out=buffers.getBuffer(type);
        Matrix4f m=stack.last().pose();
        int r=(int)Math.round(Math.clamp(shade,0,1)*255);
        for(int i=0;i<4;i++){
            out.addVertex(m,corners[i*3],corners[i*3+1],corners[i*3+2])
                .setColor(r,r,r,255)
                .setUv((float)uv[i][0],(float)uv[i][1])
                .setUv1(0,10)
                .setUv2(light&0xFFFF,light>>>16)
                .setNormal(0,1,0);
        }
        buffers.endBatch(type);
    }
}
