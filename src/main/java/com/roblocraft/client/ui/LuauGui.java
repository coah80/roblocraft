package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.GuiLayout;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class LuauGui {
    static final class Box {
        double x0;
        double y0;
        double x1;
        double y1;
        boolean empty=true;
    }

    static final Deque<Box> CLIP=new ArrayDeque<>();

    public static void frame(){
        RbxEnv env=ClientHost.env();
        if(env==null)return;
        env.guiInset=CoreGui.active()?CoreGui.inset():0;
    }

    public static void render(GuiGraphics g){
        RbxEnv env=ClientHost.env();
        if(Minecraft.getInstance().level==null||env==null||env.localPlayer==null||env.view==null)return;
        Instance pg=env.localPlayer.findFirstChild("PlayerGui",false);
        if(pg==null)return;
        GuiLayout.sync(env);
        ArrayList<GuiClasses.GuiInstance> screens=new ArrayList<>();
        ArrayList<Instance> kids=new ArrayList<>(pg.children());
        for(int i=0;i<kids.size();i++){
            Instance c=kids.get(i);
            if(c instanceof GuiClasses.GuiInstance gi&&gi.isA("ScreenGui"))screens.add(gi);
        }
        screens.sort((a,b)->{
            int d=Double.compare(((Double)a.value("DisplayOrder")),((Double)b.value("DisplayOrder")));
            if(d!=0)return d;
            return Integer.compare(kids.indexOf(a),kids.indexOf(b));
        });
        for(GuiClasses.GuiInstance s:screens)drawCollector(g,s);
        while(!CLIP.isEmpty()){
            CLIP.pop();
            g.disableScissor();
        }
    }

    static void drawCollector(GuiGraphics g,GuiClasses.GuiInstance root){
        if(!root.bool("Enabled"))return;
        String behavior=root.text("ZIndexBehavior");
        if(behavior.equals("Sibling")){
            drawGui(g,root,null,1,1,1,1);
            return;
        }
        ArrayList<GuiClasses.GuiInstance> all=new ArrayList<>();
        ArrayList<Integer> order=new ArrayList<>();
        collectVisible(root,all,order);
        Integer[] idx=new Integer[all.size()];
        for(int i=0;i<idx.length;i++)idx[i]=i;
        Arrays.sort(idx,(a,b)->{
            int d=Double.compare(zIndex(all.get(a)),zIndex(all.get(b)));
            if(d!=0)return d;
            return Integer.compare(order.get(a),order.get(b));
        });
        for(int i:idx){
            GuiClasses.GuiInstance item=all.get(i);
            if(item.isA("Path2D"))strokePath(g,item,null,1,1,1,1);
            else drawOne(g,item,null,1,1,1,1);
        }
    }

    static void collectVisible(GuiClasses.GuiInstance g,ArrayList<GuiClasses.GuiInstance> all,ArrayList<Integer> order){
        if(g.isA("Path2D")){
            if(pathVisible(g)){
                order.add(all.size());
                all.add(g);
            }
        } else if(g.isA("GuiObject")){
            if(!g.bool("Visible"))return;
            order.add(all.size());
            all.add(g);
        }
        for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiClasses.GuiInstance k)collectVisible(k,all,order);
    }

    static void drawGui(GuiGraphics g,GuiClasses.GuiInstance gui,Box clip,double alphaMul,double cr,double cg,double cb){
        if(gui.isA("GuiObject")&&!gui.bool("Visible"))return;
        double[] mul=multiply(gui,alphaMul,cr,cg,cb);
        drawOne(g,gui,clipFor(gui,clip),mul[0],mul[1],mul[2],mul[3]);
        Box childClip=clipForChildren(gui,clip);
        ArrayList<GuiClasses.GuiInstance> kids=new ArrayList<>();
        for(Instance c:new ArrayList<>(gui.children()))if(c instanceof GuiClasses.GuiInstance k&&(k.isA("GuiObject")||k.isA("Path2D")))kids.add(k);
        kids.sort((a,b)->{
            int d=Double.compare(zIndex(a),zIndex(b));
            if(d!=0)return d;
            return Integer.compare(gui.children().indexOf(a),gui.children().indexOf(b));
        });
        for(GuiClasses.GuiInstance k:kids){
            if(k.isA("Path2D"))strokePath(g,k,childClip,mul[0],mul[1],mul[2],mul[3]);
            else drawGui(g,k,childClip,mul[0],mul[1],mul[2],mul[3]);
        }
    }

    static double zIndex(GuiClasses.GuiInstance gui){
        if(gui.isA("GuiObject"))return ((Double)gui.value("ZIndex"));
        Object member=gui.cls.member("ZIndex");
        if(member instanceof com.roblocraft.luau.env.ClassDesc.Property p){
            Object v=p.getter.get(gui.env,gui);
            if(v instanceof Number n)return n.doubleValue();
        }
        return 1;
    }

    static boolean pathVisible(GuiClasses.GuiInstance path){
        Object member=path.cls.member("Visible");
        if(member instanceof com.roblocraft.luau.env.ClassDesc.Property p)return !Boolean.FALSE.equals(p.getter.get(path.env,path));
        return true;
    }

    static void strokePath(GuiGraphics g,GuiClasses.GuiInstance path,Box clip,double alphaMul,double cr,double cg,double cb){
        GuiWorldRender.live();
        com.roblocraft.luau.env.EditableAssets.Stroke stroke=com.roblocraft.luau.env.EditableAssets.stroke(path);
        if(stroke==null||!stroke.visible||stroke.thickness<=0||stroke.xy.length<4)return;
        Instance parent=path.parent();
        if(!(parent instanceof GuiClasses.GuiInstance gui))return;
        double alpha=(1-stroke.transparency)*alphaMul;
        if(alpha<=0.003)return;
        int rgb=((int)(Math.clamp(stroke.r*cr,0,1)*255)<<16)|((int)(Math.clamp(stroke.g*cg,0,1)*255)<<8)|(int)(Math.clamp(stroke.b*cb,0,1)*255);
        int argb=((int)(Math.clamp(alpha,0,1)*255)<<24)|rgb;
        boolean pushed=false;
        Box use=clipFor(path,clip);
        if(use!=null&&use.empty)return;
        try{
            if(use!=null&&!use.empty){pushClip(g,use);pushed=true;}
            double cx=gui.absX+gui.absW/2,cy=gui.absY+gui.absH/2;
            double rot=Math.toRadians(gui.absRot),c=Math.cos(rot),sn=Math.sin(rot);
            float[] xy=stroke.xy;
            for(int i=0;i+3<xy.length;i+=2){
                double x0=gui.absX+xy[i],y0=gui.absY+xy[i+1],x1=gui.absX+xy[i+2],y1=gui.absY+xy[i+3];
                if(gui.absRot!=0){
                    double dx=x0-cx,dy=y0-cy;
                    double nx=cx+dx*c-dy*sn,ny=cy+dx*sn+dy*c;
                    dx=x1-cx;dy=y1-cy;
                    x1=cx+dx*c-dy*sn;y1=cy+dx*sn+dy*c;
                    x0=nx;y0=ny;
                }
                drawSeg(g,x0,y0,x1,y1,(float)stroke.thickness,argb);
            }
        } finally{if(pushed)popClip(g);}
    }

    static void drawSeg(GuiGraphics g,double x0,double y0,double x1,double y1,float thick,int argb){
        double dx=x1-x0,dy=y1-y0,len=Math.hypot(dx,dy);
        if(len<0.01)return;
        g.pose().pushPose();
        g.pose().translate((float)x0,(float)y0,0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float)Math.toDegrees(Math.atan2(dy,dx))));
        int t=Math.max(1,Math.round(thick));
        g.fill(0,-t/2,(int)Math.ceil(len),t-t/2,argb);
        g.pose().popPose();
    }

    static double[] multiply(GuiClasses.GuiInstance gui,double a,double r,double gg,double b){
        if(gui.isA("CanvasGroup")){
            double ga=1-((Double)gui.value("GroupTransparency"));
            com.roblocraft.luau.env.types.RbxColor3 gc=(com.roblocraft.luau.env.types.RbxColor3)gui.value("GroupColor3");
            return new double[]{a*ga,r*gc.r,gg*gc.g,b*gc.b};
        }
        return new double[]{a,r,gg,b};
    }

    static Box clipFor(GuiClasses.GuiInstance gui,Box incoming){
        Box clip=incoming;
        GuiClasses.GuiInstance p=parentGui(gui);
        while(p!=null&&!p.isA("LayerCollector")){
            if(p.isA("GuiObject")&&p.bool("ClipsDescendants")&&p.absRot==0)clip=intersect(clip,rectOf(p));
            if(p.isA("ScrollingFrame")&&p.absRot==0)clip=intersect(clip,rectOf(p));
            if(!p.isA("GuiObject"))break;
            p=parentGui(p);
        }
        return clip;
    }

    static Box clipForChildren(GuiClasses.GuiInstance gui,Box incoming){
        boolean clips=gui.bool("ClipsDescendants")&&gui.absRot==0;
        boolean scroll=gui.isA("ScrollingFrame")&&gui.absRot==0;
        if(!clips&&!scroll)return incoming;
        return intersect(incoming,rectOf(gui));
    }

    static GuiClasses.GuiInstance parentGui(GuiClasses.GuiInstance gui){
        Instance p=gui.parent();
        while(p!=null&&!(p instanceof GuiClasses.GuiInstance))p=p.parent();
        return (GuiClasses.GuiInstance)p;
    }

    static Box rectOf(GuiClasses.GuiInstance gui){
        Box b=new Box();
        b.empty=gui.absW<=0||gui.absH<=0;
        b.x0=gui.absX;
        b.y0=gui.absY;
        b.x1=gui.absX+gui.absW;
        b.y1=gui.absY+gui.absH;
        return b;
    }

    static Box intersect(Box a,Box b){
        if(a==null)return b;
        if(b==null)return a;
        if(a.empty||b.empty)return new Box();
        Box out=new Box();
        out.empty=false;
        out.x0=Math.max(a.x0,b.x0);
        out.y0=Math.max(a.y0,b.y0);
        out.x1=Math.min(a.x1,b.x1);
        out.y1=Math.min(a.y1,b.y1);
        if(out.x1<=out.x0||out.y1<=out.y0)out.empty=true;
        return out;
    }

    static void drawOne(GuiGraphics g,GuiClasses.GuiInstance gui,Box clip,double alphaMul,double cr,double cg,double cb){
        if(!gui.bool("Visible"))return;
        if(!gui.isA("GuiObject"))return;
        Box use=clipFor(gui,clip);
        if(use!=null&&use.empty)return;
        double x=gui.absX;
        double y=gui.absY;
        double w=gui.absW;
        double h=gui.absH;
        double rot=gui.absRot;
        boolean rotated=rot!=0;
        if(rotated){
            g.pose().pushPose();
            g.pose().translate((float)(x+w/2),(float)(y+h/2),0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float)rot));
            g.pose().translate((float)(-(x+w/2)),(float)(-(y+h/2)),0);
        }
        boolean pushed=false;
        try{
            if(use!=null&&!use.empty){
                pushClip(g,use);
                pushed=true;
            }
            if(w>0&&h>0){
                drawBackground(g,gui,x,y,w,h,alphaMul,cr,cg,cb);
                drawBorder(g,gui,x,y,w,h,alphaMul,cr,cg,cb);
                drawStroke(g,gui,x,y,w,h,alphaMul,cr,cg,cb);
                if(gui.isA("TextLabel")||gui.isA("TextButton")||gui.isA("TextBox"))drawText(g,gui,clip,alphaMul,cr,cg,cb);
                else if(gui.isA("ImageLabel")||gui.isA("ImageButton"))GuiImages.draw(g,gui,x,y,w,h,alphaMul,cr,cg,cb);
                else if(gui.isA("ScrollingFrame"))drawScrollbar(g,gui,alphaMul,cr,cg,cb);
            } else {
                if(gui.isA("TextLabel")||gui.isA("TextButton")||gui.isA("TextBox"))drawText(g,gui,clip,alphaMul,cr,cg,cb);
            }
        } finally{
            if(pushed)popClip(g);
            if(rotated)g.pose().popPose();
        }
    }

    static double autoFactor(GuiClasses.GuiInstance gui){
        if(!gui.isA("GuiButton"))return 1;
        if(!gui.bool("AutoButtonColor"))return 1;
        if(GuiClasses.isPressed(gui.env,gui))return 0.5;
        if(GuiClasses.isHovered(gui.env,gui))return 0.7;
        return 1;
    }

    static void drawBackground(GuiGraphics g,GuiClasses.GuiInstance gui,double x,double y,double w,double h,double alphaMul,double cr,double cg,double cb){
        double t=1-((Double)gui.value("BackgroundTransparency"));
        double a=t*alphaMul;
        if(a<=0.003)return;
        com.roblocraft.luau.env.types.RbxColor3 c=(com.roblocraft.luau.env.types.RbxColor3)gui.value("BackgroundColor3");
        double f=autoFactor(gui);
        GuiMods.fill(g,gui,x,y,w,h,GuiMods.radii(gui),Math.clamp(c.r*cr*f,0,1),Math.clamp(c.g*cg*f,0,1),Math.clamp(c.b*cb*f,0,1),a);
        String style=null;
        if(gui.isA("Frame"))style=gui.text("Style");
        else if(gui.isA("GuiButton"))style=gui.text("Style");
        if(style!=null&&!style.equals("Custom")){
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(y),(int)Math.round(x+w),(int)Math.round(y+2),0x1EFFFFFF);
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(y+h-2),(int)Math.round(x+w),(int)Math.round(y+h),0x30000000);
        }
    }

    static void drawBorder(GuiGraphics g,GuiClasses.GuiInstance gui,double x,double y,double w,double h,double alphaMul,double cr,double cg,double cb){
        double bsp=((Double)gui.value("BorderSizePixel"))*gui.uiScale;
        if(bsp<=0)return;
        double t=1-((Double)gui.value("BackgroundTransparency"));
        double a=t*alphaMul;
        if(a<=0.003)return;
        com.roblocraft.luau.env.types.RbxColor3 c=(com.roblocraft.luau.env.types.RbxColor3)gui.value("BorderColor3");
        String mode=gui.text("BorderMode");
        double[] radii=GuiMods.radii(gui);
        if(radii!=null){
            double off=mode.equals("Outline")?0:mode.equals("Middle")?-bsp/2.0:-bsp;
            GuiMods.ring(g,gui,x,y,w,h,bsp,off,"Round",radii,Math.clamp(c.r*cr,0,1),Math.clamp(c.g*cg,0,1),Math.clamp(c.b*cb,0,1),a,GuiMods.gradient(gui));
            return;
        }
        int color=((int)Math.round(Math.clamp(a,0,1)*255)<<24)|((int)(Math.clamp(c.r*cr,0,1)*255)<<16)|((int)(Math.clamp(c.g*cg,0,1)*255)<<8)|((int)(Math.clamp(c.b*cb,0,1)*255));
        double o=mode.equals("Outline")?bsp:mode.equals("Middle")?bsp/2.0:0;
        double ix0=Math.round(x-o);
        double iy0=Math.round(y-o);
        double ix1=Math.round(x+w+o);
        double iy1=Math.round(y+h+o);
        double it=mode.equals("Inset")?Math.round(bsp):Math.round(bsp);
        UiDraw.fill(g,(int)ix0,(int)iy0,(int)ix1,(int)(iy0+it),color);
        UiDraw.fill(g,(int)ix0,(int)(iy1-it),(int)ix1,(int)iy1,color);
        UiDraw.fill(g,(int)ix0,(int)(iy0+it),(int)(ix0+it),(int)(iy1-it),color);
        UiDraw.fill(g,(int)(ix1-it),(int)(iy0+it),(int)ix1,(int)(iy1-it),color);
    }

    static void drawStroke(GuiGraphics g,GuiClasses.GuiInstance gui,double x,double y,double w,double h,double alphaMul,double cr,double cg,double cb){
        GuiClasses.GuiInstance s=GuiMods.stroke(gui);
        if(s==null)return;
        if(s.text("ApplyStrokeMode").equals("Contextual")&&(gui.isA("TextLabel")||gui.isA("TextButton")||gui.isA("TextBox")))return;
        double th=s.number("Thickness")*gui.uiScale;
        if(s.text("StrokeSizingMode").equals("ScaledSize"))th*=Math.min(w,h)/100.0;
        double a=(1-s.number("Transparency"))*alphaMul;
        if(a<=0.003||th<=0)return;
        com.roblocraft.luau.env.types.RbxColor3 c=(com.roblocraft.luau.env.types.RbxColor3)s.value("Color");
        String pos=s.text("BorderStrokePosition");
        double m=Math.min(w,h);
        Object bo=s.value("BorderOffset");
        double boOff=bo instanceof com.roblocraft.luau.env.types.RbxUDim u?u.scale*m+u.offset*gui.uiScale:0;
        double out=pos.equals("Inner")?-(boOff+th):pos.equals("Center")?boOff-th/2:boOff;
        double[] radii=GuiMods.radii(gui);
        GuiClasses.GuiInstance grad=GuiMods.gradient(s);
        if(grad==null)grad=GuiMods.gradient(gui);
        GuiMods.ring(g,gui,x,y,w,h,th,out,s.text("LineJoinMode"),radii,Math.clamp(c.r*cr,0,1),Math.clamp(c.g*cg,0,1),Math.clamp(c.b*cb,0,1),a,grad);
    }

    static void caret(GuiGraphics g,GuiClasses.GuiInstance gui){
        if(GuiTextBox.focused()==gui)GuiWorldRender.live();
        try{GuiTextBox.drawCaret(g,gui);}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui caret draw failed",ex);}
    }

    static void drawText(GuiGraphics g,GuiClasses.GuiInstance gui,Box clip,double alphaMul,double cr,double cg,double cb){
        String text=(String)gui.value("Text");
        if(gui.isA("TextBox")&&(text==null||text.isEmpty())){
            String ph=(String)gui.value("PlaceholderText");
            if(ph==null||ph.isEmpty()){
                caret(g,gui);
                return;
            }
            GuiText.drawPlaceholder(g,gui,alphaMul,cr,cg,cb);
            caret(g,gui);
            return;
        }
        if(text==null||text.isEmpty())return;
        GuiText.draw(g,gui,GuiText.shaped(gui),alphaMul,cr,cg,cb);
        if(gui.isA("TextBox")){
            caret(g,gui);
        }
    }

    static void drawScrollbar(GuiGraphics g,GuiClasses.GuiInstance gui,double alphaMul,double cr,double cg,double cb){
        if(!gui.bool("ScrollingEnabled"))return;
        com.roblocraft.luau.env.types.RbxVector2 cp=(com.roblocraft.luau.env.types.RbxVector2)gui.value("CanvasPosition");
        com.roblocraft.luau.env.types.RbxColor3 c=(com.roblocraft.luau.env.types.RbxColor3)gui.value("ScrollBarImageColor3");
        double a=(1-((Double)gui.value("ScrollBarImageTransparency")))*alphaMul;
        if(a<=0.003)return;
        int color=((int)Math.round(Math.clamp(a,0,1)*255)<<24)|((int)(Math.clamp(c.r*cr,0,1)*255)<<16)|((int)(Math.clamp(c.g*cg,0,1)*255)<<8)|((int)(Math.clamp(c.b*cb,0,1)*255));
        double th=((Double)gui.value("ScrollBarThickness"));
        if(gui.barV&&gui.winH>0){
            double hh=Math.clamp(gui.winH*gui.winH/gui.canH,25,gui.winH);
            double max=Math.max(1,gui.maxY);
            double yy=gui.absY+(gui.winH-hh)*Math.clamp(cp.y/max,0,1);
            String pos=gui.text("VerticalScrollBarPosition");
            double xx=pos.equals("Left")?gui.absX:gui.absX+gui.winH*0+gui.absW-th;
            UiDraw.fill(g,(int)Math.round(xx),(int)Math.round(yy),(int)Math.round(xx+th),(int)Math.round(yy+hh),color);
        }
        if(gui.barH&&gui.winW>0){
            double ww=Math.clamp(gui.winW*gui.winW/gui.canW,25,gui.winW);
            double max=Math.max(1,gui.maxX);
            double xx=gui.absX+(gui.winW-ww)*Math.clamp(cp.x/max,0,1);
            double yy=gui.absY+gui.absH-th;
            UiDraw.fill(g,(int)Math.round(xx),(int)Math.round(yy),(int)Math.round(xx+ww),(int)Math.round(yy+th),color);
        }
    }

    static void pushClip(GuiGraphics g,Box clip){
        Box top=CLIP.peek();
        Box next=intersect(top,clip);
        CLIP.push(next);
        applyCurrent(g);
    }

    static void popClip(GuiGraphics g){
        CLIP.pop();
        applyCurrent(g);
    }

    static double fboSX,fboSY,fboH=-1;

    static void applyCurrent(GuiGraphics g){
        Box cur=CLIP.peek();
        g.flush();
        if(fboH>=0){
            if(cur==null||cur.empty)RenderSystem.disableScissor();
            else RenderSystem.enableScissor((int)Math.round(cur.x0*fboSX),(int)Math.round(fboH-cur.y1*fboSY),(int)Math.max(0,Math.round((cur.x1-cur.x0)*fboSX)),(int)Math.max(0,Math.round((cur.y1-cur.y0)*fboSY)));
            return;
        }
        if(cur==null||cur.empty)g.disableScissor();
        else {
            var mc=Minecraft.getInstance();
            double scale=UiConfig.scale()/mc.getWindow().getGuiScale();
            g.enableScissor((int)Math.round(cur.x0*scale),(int)Math.round(cur.y0*scale),(int)Math.round(cur.x1*scale),(int)Math.round(cur.y1*scale));
        }
    }
}
