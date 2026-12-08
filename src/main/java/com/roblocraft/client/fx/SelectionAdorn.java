package com.roblocraft.client.fx;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draw::selectionBox: SELECT_NORMAL is the blue 0.1,0.6,1.0 box, SELECT_LIMIT orange; edges are 0.02 stud beams up close and thin lines beyond 1500*0.02 studs. */
public final class SelectionAdorn {
    private static final double STUD=.36,THICKNESS=.02*STUD,LINE_DISTANCE=1500*.02*STUD;
    public static void render(Matrix4f frame,Vector3f size,boolean limit,WorldRenderContext c) {
        render(frame,size,limit?1:.1f,limit?.5f:.6f,limit?0:1,1,THICKNESS,c);
    }
    public static void render(Matrix4f frame,Vector3f size,float r,float g,float b,float alpha,double thickness,WorldRenderContext c) {
        var stack=c.matrixStack();if(stack==null||c.consumers()==null)return;
        var camera=c.camera().getPosition();Vector3f centre=frame.getTranslation(new Vector3f());
        double dx=centre.x-camera.x,dy=centre.y-camera.y,dz=centre.z-camera.z,longest=Math.max(size.x,Math.max(size.y,size.z));
        stack.pushPose();stack.translate(-camera.x,-camera.y,-camera.z);stack.mulPose(frame);
        if(dx*dx+dy*dy+dz*dz-longest*longest>LINE_DISTANCE*LINE_DISTANCE)LevelRenderer.renderLineBox(stack,c.consumers().getBuffer(RenderType.lines()),-size.x/2,-size.y/2,-size.z/2,size.x/2,size.y/2,size.z/2,r,g,b,alpha);
        else{
            double[] half={size.x/2,size.y/2,size.z/2};
            for(int c1=0;c1<3;c1++){
                int c2=(c1+1)%3,c3=(c1+2)%3;
                for(int d2=-1;d2<2;d2+=2)for(int d3=-1;d3<2;d3+=2){
                    double[] p0=new double[3],p1=new double[3];
                    p0[c1]=-half[c1]-(c1==0?thickness:-thickness);p0[c2]=d2*half[c2]-thickness;p0[c3]=d3*half[c3]-thickness;
                    p1[c1]=half[c1]+(c1==0?thickness:-thickness);p1[c2]=d2*half[c2]+thickness;p1[c3]=d3*half[c3]+thickness;
                    if(p0[0]<=p1[0]&&p0[1]<=p1[1]&&p0[2]<=p1[2])DebugRenderer.renderFilledBox(stack,c.consumers(),p0[0],p0[1],p0[2],p1[0],p1[1],p1[2],r,g,b,alpha);
                }
            }
        }
        stack.popPose();
    }
}
