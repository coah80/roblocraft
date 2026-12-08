package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.luau.env.GuiClasses.GuiInstance;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.types.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

public final class GuiMods {
    private GuiMods(){}

    public static GuiInstance childOf(GuiInstance g,String cls){
        for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiInstance k&&k.isA(cls))return k;
        return null;
    }

    public static GuiInstance gradient(GuiInstance g){
        GuiInstance d=childOf(g,"UIGradient");
        return d!=null&&d.bool("Enabled")?d:null;
    }

    public static GuiInstance stroke(GuiInstance g){
        GuiInstance s=childOf(g,"UIStroke");
        return s!=null&&s.bool("Enabled")?s:null;
    }

    public static double[] radii(GuiInstance g){
        GuiInstance c=childOf(g,"UICorner");
        if(c==null)return null;
        double m=Math.min(g.absW,g.absH);
        double[] r=new double[4];
        String[] names={"TopLeftRadius","TopRightRadius","BottomRightRadius","BottomLeftRadius"};
        for(int i=0;i<4;i++){
            Object v=c.value(names[i]);
            if(v instanceof RbxUDim u)r[i]=Math.clamp(u.scale*m+u.offset*g.uiScale,0,m/2);
        }
        if(r[0]<=0&&r[1]<=0&&r[2]<=0&&r[3]<=0)return null;
        return r;
    }

    public static double[] sample(GuiInstance grad,double nx,double ny){
        double rot=Math.toRadians(grad.number("Rotation"));
        double cos=Math.cos(rot),sin=Math.sin(rot);
        RbxVector2 off=(RbxVector2)grad.value("Offset");
        double dx=nx-0.5-off.x,dy=ny-0.5-off.y;
        double t;
        if(grad.text("Type").equals("Radial")){
            t=2*Math.sqrt(dx*dx+dy*dy);
        } else {
            t=0.5+(dx*cos+dy*sin)/Math.max(1e-9,Math.abs(cos)+Math.abs(sin));
        }
        double sc=grad.number("Scale");
        if(sc>0)t=0.5+(t-0.5)/sc;
        t=tile(t,grad.text("TileMode"));
        Object cv=grad.value("Color");
        Object tv=grad.value("Transparency");
        double r=1,gg=1,b=1,a=1;
        if(cv instanceof RbxColorSequence cs){
            RbxColor3 c3=cs.evaluate((float)t);
            r=c3.r;gg=c3.g;b=c3.b;
        }
        if(tv instanceof RbxNumberSequence ns)a=1-ns.evaluate((float)t);
        return new double[]{r,gg,b,a};
    }

    static double tile(double t,String mode){
        if(mode.equals("Repeat")){t=t-Math.floor(t);}
        else if(mode.equals("Mirror")){t=Math.abs(((t%2)+2)%2-1);}
        else t=Math.clamp(t,0,1);
        return t;
    }

    public static double[] tintAt(GuiInstance gui,double nx,double ny){
        GuiInstance grad=gradient(gui);
        if(grad==null)return new double[]{1,1,1,1};
        return sample(grad,nx,ny);
    }

    static void vertex(BufferBuilder b,Matrix4f m,double x,double y,double[] tint){
        b.addVertex(m,(float)x,(float)y,0).setColor((float)tint[0],(float)tint[1],(float)tint[2],(float)tint[3]);
    }

    static void begin(){
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
    }

    static void end(GuiGraphics g){
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        g.flush();
    }

    static List<double[]> roundedRect(double x,double y,double w,double h,double[] r){
        return roundedRect(x,y,w,h,r,new int[]{steps(r[0]),steps(r[1]),steps(r[2]),steps(r[3])});
    }

    static List<double[]> roundedRect(double x,double y,double w,double h,double[] r,int[] n){
        ArrayList<double[]> pts=new ArrayList<>();
        double tl=r[0],tr=r[1],br=r[2],bl=r[3];
        corner(pts,x+w-tr,y+tr,tr,270,360,n[1]);
        corner(pts,x+w-br,y+h-br,br,0,90,n[2]);
        corner(pts,x+bl,y+h-bl,bl,90,180,n[3]);
        corner(pts,x+tl,y+tl,tl,180,270,n[0]);
        return pts;
    }

    static int steps(double r){return r<=0?1:Math.clamp((int)Math.ceil(r*0.8),2,16);}

    static void corner(List<double[]> pts,double cx,double cy,double r,double a0,double a1,int n){
        for(int i=0;i<=n;i++){
            double a=Math.toRadians(a0+(a1-a0)*i/n);
            pts.add(new double[]{cx+r*Math.cos(a),cy+r*Math.sin(a)});
        }
    }

    public static void fill(GuiGraphics g,GuiInstance gui,double x,double y,double w,double h,double[] radii,double br,double bg,double bb,double ba){
        if(ba<=0.003||w<=0||h<=0)return;
        GuiInstance grad=gradient(gui);
        if(radii==null&&grad==null){
            int color=((int)Math.round(Math.clamp(ba,0,1)*255)<<24)|((int)(Math.clamp(br,0,1)*255)<<16)|((int)(Math.clamp(bg,0,1)*255)<<8)|((int)(Math.clamp(bb,0,1)*255));
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(y),(int)Math.round(x+w),(int)Math.round(y+h),color);
            return;
        }
        if(radii==null)radii=new double[4];
        g.flush();
        begin();
        Matrix4f m=g.pose().last().pose();
        List<double[]> pts=roundedRect(x,y,w,h,radii);
        BufferBuilder buf=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);
        vertex(buf,m,x+w/2,y+h/2,tint(gui,grad,0.5,0.5,br,bg,bb,ba));
        for(double[] p:pts)vertex(buf,m,p[0],p[1],tint(gui,grad,(p[0]-x)/w,(p[1]-y)/h,br,bg,bb,ba));
        double[] p0=pts.get(0);
        vertex(buf,m,p0[0],p0[1],tint(gui,grad,(p0[0]-x)/w,(p0[1]-y)/h,br,bg,bb,ba));
        BufferUploader.drawWithShader(buf.buildOrThrow());
        end(g);
    }

    static double[] tint(GuiInstance gui,GuiInstance grad,double nx,double ny,double r,double g,double b,double a){
        if(grad==null)return new double[]{r,g,b,a};
        double[] s=sample(grad,nx,ny);
        return new double[]{r*s[0],g*s[1],b*s[2],a*s[3]};
    }

    public static void ring(GuiGraphics g,GuiInstance gui,double x,double y,double w,double h,double thick,double off,String join,double[] innerRadii,double br,double bg,double bb,double ba,GuiInstance grad){
        if(ba<=0.003||thick<=0||w<=0||h<=0)return;
        if(innerRadii==null)innerRadii=new double[4];
        double out=off+thick,in=off;
        double[] or=new double[4],ir=new double[4];
        for(int i=0;i<4;i++){
            or[i]=Math.clamp(innerRadii[i]+(join.equals("Round")?thick:0),0,Math.min(w,h)/2+Math.max(0,out));
            ir[i]=Math.clamp(innerRadii[i]+Math.min(0,in),0,Math.min(w,h)/2);
        }
        g.flush();
        begin();
        Matrix4f m=g.pose().last().pose();
        int[] steps=new int[4];
        for(int i=0;i<4;i++)steps[i]=Math.max(steps(or[i]),steps(ir[i]));
        List<double[]> outer=roundedRect(x-out,y-out,w+2*out,h+2*out,or,steps);
        List<double[]> inner=roundedRect(x-in,y-in,w+2*in,h+2*in,ir,steps);
        BufferBuilder buf=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        int n=Math.min(outer.size(),inner.size());
        for(int i=0;i<n;i++){
            double[] p=outer.get(i),q=inner.get(i);
            vertex(buf,m,p[0],p[1],tint(gui,grad,(p[0]-(x-out))/(w+2*out),(p[1]-(y-out))/(h+2*out),br,bg,bb,ba));
            vertex(buf,m,q[0],q[1],tint(gui,grad,(q[0]-(x-out))/(w+2*out),(q[1]-(y-out))/(h+2*out),br,bg,bb,ba));
        }
        for(int i=0;i<2;i++){
            double[] p=outer.get(0),q=inner.get(0);
            vertex(buf,m,p[0],p[1],tint(gui,grad,(p[0]-(x-out))/(w+2*out),(p[1]-(y-out))/(h+2*out),br,bg,bb,ba));
            vertex(buf,m,q[0],q[1],tint(gui,grad,(q[0]-(x-out))/(w+2*out),(q[1]-(y-out))/(h+2*out),br,bg,bb,ba));
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
        end(g);
    }

    public static void blitTex(GuiGraphics g,net.minecraft.resources.ResourceLocation loc,int texW,int texH,GuiInstance gui,double ex,double ey,double ew,double eh,double x,double y,double w,double h,double u0,double v0,double u1,double v1){
        if(w<=0||h<=0||u1-u0<=0||v1-v0<=0)return;
        GuiInstance grad=gradient(gui);
        if(grad==null){
            g.blit(loc,(int)Math.round(x),(int)Math.round(y),(int)Math.max(1,Math.round(w)),(int)Math.max(1,Math.round(h)),(float)u0,(float)v0,(int)Math.max(1,Math.round(u1-u0)),(int)Math.max(1,Math.round(v1-v0)),texW,texH);
            return;
        }
        double[][] cs=new double[4][];
        double[][] ns={{(x-ex)/ew,(y-ey)/eh},{(x-ex)/ew,(y+h-ey)/eh},{(x+w-ex)/ew,(y+h-ey)/eh},{(x+w-ex)/ew,(y-ey)/eh}};
        for(int i=0;i<4;i++)cs[i]=sample(grad,ns[i][0],ns[i][1]);
        double[][] xy={{x,y},{x,y+h},{x+w,y+h},{x+w,y}};
        double[][] uv={{u0/texW,v0/texH},{u0/texW,v1/texH},{u1/texW,v1/texH},{u1/texW,v0/texH}};
        g.flush();
        RenderSystem.setShaderTexture(0,loc);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        Matrix4f m=g.pose().last().pose();
        BufferBuilder buf=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        for(int i=0;i<4;i++){
            buf.addVertex(m,(float)xy[i][0],(float)xy[i][1],0).setUv((float)uv[i][0],(float)uv[i][1]).setColor((float)cs[i][0],(float)cs[i][1],(float)cs[i][2],(float)cs[i][3]);
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        g.flush();
    }
}
