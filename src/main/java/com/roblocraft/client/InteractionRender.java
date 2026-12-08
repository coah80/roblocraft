package com.roblocraft.client;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.Adornments;
import com.roblocraft.luau.env.types.*;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3d;

public final class InteractionRender {
    private InteractionRender(){}
    static final class Types extends RenderType {
        private Types(){super("interaction",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,1536,false,true,()->{},()->{});}
        static RenderType make(boolean top){return create("interaction"+(top?"_top":""),DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,1536,false,true,CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setDepthTestState(top?NO_DEPTH_TEST:LEQUAL_DEPTH_TEST).createCompositeState(false));}
        static final RenderType WORLD=make(false),TOP=make(true);
        static RenderType image(net.minecraft.resources.ResourceLocation texture,boolean top){return create("interaction_image",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,1536,false,true,CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER).setTextureState(new TextureStateShard(texture,false,false)).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).setDepthTestState(top?NO_DEPTH_TEST:LEQUAL_DEPTH_TEST).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).createCompositeState(false));}
    }
    public static void initialize(){WorldRenderEvents.AFTER_TRANSLUCENT.register(InteractionRender::render);}
    static void render(WorldRenderContext c){
        var env=ClientHost.env();if(env==null||c.matrixStack()==null||c.consumers()==null)return;
        var stack=c.matrixStack();var cam=c.camera().getPosition();stack.pushPose();stack.translate(-cam.x,-cam.y,-cam.z);
        for(var v:env.interactions.adornments.visuals()){
            if(v.kind().equals("Image")){image(c,v);continue;}
            var out=c.consumers().getBuffer(v.top()?Types.TOP:Types.WORLD);
            shape(out,stack.last().pose(),v);
        }
        for(var t:env.interactions.adornments.texts()){
            stack.pushPose();stack.translate(t.frame().x*.36,t.frame().y*.36,t.frame().z*.36);stack.mulPose(c.camera().rotation());float scale=(float)(.025*t.size()/14);stack.scale(scale,-scale,scale);
            int color=0xff000000|((int)(t.color().r*255)<<16)|((int)(t.color().g*255)<<8)|(int)(t.color().b*255);
            Minecraft.getInstance().font.drawInBatch(t.text(),0,0,color,false,stack.last().pose(),c.consumers(),t.top()?net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH:net.minecraft.client.gui.Font.DisplayMode.NORMAL,0,0xF000F0);stack.popPose();
        }
        stack.popPose();
        if(c.consumers() instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource b){b.endBatch(Types.WORLD);b.endBatch(Types.TOP);}
    }
    static double[] point(RbxCFrame f,double x,double y,double z){float[] p=f.pointToWorld((float)x,(float)y,(float)z);return new double[]{p[0]*.36,p[1]*.36,p[2]*.36};}
    static void vertex(VertexConsumer out,Matrix4f pose,double[] p,RbxColor3 color,double alpha){out.addVertex(pose,(float)p[0],(float)p[1],(float)p[2]).setColor(color.r,color.g,color.b,(float)Math.clamp(alpha,0,1));}
    static void tri(VertexConsumer out,Matrix4f pose,double[] a,double[] b,double[] c,RbxColor3 color,double alpha){if(alpha<=0)return;vertex(out,pose,a,color,alpha);vertex(out,pose,b,color,alpha);vertex(out,pose,c,color,alpha);}
    static void quad(VertexConsumer out,Matrix4f pose,double[] a,double[] b,double[] c,double[] d,RbxColor3 color,double alpha){tri(out,pose,a,b,c,color,alpha);tri(out,pose,a,c,d,color,alpha);}
    static void line(VertexConsumer out,Matrix4f pose,double[] a,double[] b,RbxColor3 color,double alpha,double width){
        Vector3d delta=new Vector3d(b).sub(new Vector3d(a));if(delta.lengthSquared()<1e-14)return;
        var cam=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();Vector3d toward=new Vector3d(cam.x-a[0],cam.y-a[1],cam.z-a[2]);Vector3d side=delta.cross(toward,new Vector3d());if(side.lengthSquared()<1e-12)side.set(1,0,0);side.normalize().mul(width*.18);
        quad(out,pose,new double[]{a[0]+side.x,a[1]+side.y,a[2]+side.z},new double[]{b[0]+side.x,b[1]+side.y,b[2]+side.z},new double[]{b[0]-side.x,b[1]-side.y,b[2]-side.z},new double[]{a[0]-side.x,a[1]-side.y,a[2]-side.z},color,alpha);
    }
    static void shape(VertexConsumer out,Matrix4f pose,Adornments.Visual v){
        if(v.kind().equals("Ball")){sphere(out,pose,v);return;}
        if(v.kind().equals("Lines")){for(double[] p:v.lines())line(out,pose,point(v.frame(),p[0],p[1],p[2]),point(v.frame(),p[3],p[4],p[5]),v.outline(),v.outlineAlpha(),v.width());return;}
        if(v.kind().equals("CylinderZ")||v.kind().equals("Cone")||v.kind().equals("Cylinder")||v.kind().equals("Pyramid")){cylinder(out,pose,v);return;}
        if(v.kind().equals("Wedge")||v.kind().equals("CornerWedge")){wedge(out,pose,v);return;}
        double[][] p=new double[8][];for(int i=0;i<8;i++)p[i]=point(v.frame(),((i&1)==0?-1:1)*v.x()*.5,((i&2)==0?-1:1)*v.y()*.5,((i&4)==0?-1:1)*v.z()*.5);
        int[][] faces={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
        for(int[] f:faces)quad(out,pose,p[f[0]],p[f[1]],p[f[2]],p[f[3]],v.fill(),v.alpha());
        for(int i=0;i<8;i++)for(int axis=1;axis<=4;axis*=2)if((i&axis)==0)line(out,pose,p[i],p[i|axis],v.outline(),v.outlineAlpha(),v.width());
    }
    static void sphere(VertexConsumer out,Matrix4f pose,Adornments.Visual v){
        for(int y=0;y<12;y++)for(int x=0;x<24;x++){
            double a=x*Math.PI*2/24,b=(x+1)*Math.PI*2/24,c=y*Math.PI/12-Math.PI/2,d=(y+1)*Math.PI/12-Math.PI/2;
            double[] p0=spherePoint(v,a,c),p1=spherePoint(v,b,c),p2=spherePoint(v,b,d),p3=spherePoint(v,a,d);
            quad(out,pose,p0,p1,p2,p3,v.fill(),v.alpha());
            if(y==6||x==0||x==6)line(out,pose,p0,p1,v.outline(),v.outlineAlpha(),v.width());
            if(x==0||x==6)line(out,pose,p0,p3,v.outline(),v.outlineAlpha(),v.width());
        }
    }
    static double[] spherePoint(Adornments.Visual v,double az,double el){return point(v.frame(),Math.cos(az)*Math.cos(el)*v.x()*.5,Math.sin(el)*v.y()*.5,Math.sin(az)*Math.cos(el)*v.z()*.5);}
    static void cylinder(VertexConsumer out,Matrix4f pose,Adornments.Visual v){
        boolean cone=v.kind().equals("Cone")||v.kind().equals("Pyramid"),alongX=v.kind().equals("Cylinder");
        int sides=v.kind().equals("Pyramid")?(int)v.width():32;double range=v.kind().equals("CylinderZ")&&v.width()>0?Math.toRadians(v.width()):Math.PI*2;
        for(int n=0;n<sides;n++){
            double a=n*range/sides,b=(n+1)*range/sides;
            double[] p0=cylPoint(v,a,-1,cone?0:1,alongX),p1=cylPoint(v,b,-1,cone?0:1,alongX),p2=cylPoint(v,b,1,1,alongX),p3=cylPoint(v,a,1,1,alongX);
            double[] bottom=cylPoint(v,0,-1,0,alongX),top=cylPoint(v,0,1,0,alongX);
            quad(out,pose,p0,p1,p2,p3,v.fill(),v.alpha());if(!cone)tri(out,pose,bottom,p1,p0,v.fill(),v.alpha());tri(out,pose,top,p3,p2,v.fill(),v.alpha());
            line(out,pose,p0,p1,v.outline(),v.outlineAlpha(),.035);line(out,pose,p3,p2,v.outline(),v.outlineAlpha(),.035);if(n%8==0)line(out,pose,p0,p3,v.outline(),v.outlineAlpha(),.035);
        }
    }
    static double[] cylPoint(Adornments.Visual v,double angle,double end,double radius,boolean x){return x?point(v.frame(),end*v.x()*.5,Math.cos(angle)*radius*v.y()*.5,Math.sin(angle)*radius*v.z()*.5):point(v.frame(),Math.cos(angle)*radius*v.x()*.5,Math.sin(angle)*radius*v.y()*.5,end*v.z()*.5);}
    static void wedge(VertexConsumer out,Matrix4f pose,Adornments.Visual v){
        double[][] p={point(v.frame(),-v.x()/2,-v.y()/2,-v.z()/2),point(v.frame(),v.x()/2,-v.y()/2,-v.z()/2),point(v.frame(),-v.x()/2,-v.y()/2,v.z()/2),point(v.frame(),v.x()/2,-v.y()/2,v.z()/2),point(v.frame(),-v.x()/2,v.y()/2,v.z()/2),point(v.frame(),v.x()/2,v.y()/2,v.z()/2),point(v.frame(),v.x()/2,v.y()/2,-v.z()/2)};
        int[][] triangles=v.kind().equals("CornerWedge")?new int[][]{{0,1,3},{0,3,2},{0,2,6},{0,6,1},{1,6,3},{2,3,6}}:new int[][]{{0,1,3},{0,3,2},{0,2,4},{1,5,3},{2,3,5},{2,5,4},{0,4,5},{0,5,1}};
        Set<String> edges=new HashSet<>();
        for(int[] face:triangles){tri(out,pose,p[face[0]],p[face[1]],p[face[2]],v.fill(),v.alpha());for(int n=0;n<3;n++){int a=face[n],b=face[(n+1)%3];String key=Math.min(a,b)+":"+Math.max(a,b);if(edges.add(key))line(out,pose,p[a],p[b],v.outline(),v.outlineAlpha(),v.width());}}
    }
    static void image(WorldRenderContext c,Adornments.Visual v){
        if(com.roblocraft.roblox.ContentPaths.normalize(v.image()).equals("rbxasset://textures/surfacesdefault.png")){
            var out=c.consumers().getBuffer(v.top()?Types.TOP:Types.WORLD);var pose=c.matrixStack().last().pose();
            quad(out,pose,point(v.frame(),-v.x()/2,v.y()/2,0),point(v.frame(),v.x()/2,v.y()/2,0),point(v.frame(),v.x()/2,-v.y()/2,0),point(v.frame(),-v.x()/2,-v.y()/2,0),v.fill(),v.alpha());return;
        }
        var texture=LuauFxClient.texture(v.image());if(texture==null)return;
        RenderType type=Types.image(texture,v.top());var out=c.consumers().getBuffer(type);var pose=c.matrixStack().last().pose();
        double[][] points={point(v.frame(),-v.x()/2,v.y()/2,0),point(v.frame(),v.x()/2,v.y()/2,0),point(v.frame(),v.x()/2,-v.y()/2,0),point(v.frame(),-v.x()/2,-v.y()/2,0)};
        float[][] uv={{0,0},{1,0},{1,1},{0,1}};
        for(int n=0;n<4;n++)out.addVertex(pose,(float)points[n][0],(float)points[n][1],(float)points[n][2]).setColor(v.fill().r,v.fill().g,v.fill().b,(float)v.alpha()).setUv(uv[n][0],uv[n][1]).setOverlay(0).setLight(0xF000F0).setNormal(0,0,1);
        if(c.consumers() instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource b)b.endBatch(type);
    }
}
