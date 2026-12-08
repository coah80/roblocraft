package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import java.util.*;

public final class GuiLayout {
    static float lastW=-1,lastH=-1;
    static int lastInset=-1;
    static boolean busy;
    static long lastSync,lastLayout;
    static RbxEnv lastSyncEnv;
    public static long debugLayouts;
    static final Set<String> OUTPUTS=Set.of("AbsolutePosition","AbsoluteSize","AbsoluteRotation","AbsoluteContentSize","AbsoluteCanvasSize","AbsoluteWindowSize","AbsoluteCellSize","AbsoluteCellCount","TextBounds","TextFits","ContentText","CurrentPage");

    private static boolean recent(RbxEnv e,long now){
        if(!e.guiDirty&&lastSyncEnv==e&&now-lastSync<4_000_000L)return true;
        lastSyncEnv=e;
        lastSync=now;
        return false;
    }

    public static void sync(RbxEnv e){
        if(busy||!e.client||e.view==null||e.localPlayer==null)return;
        long now=System.nanoTime();
        if(recent(e,now))return;
        GuiClasses.syncInsets(e);
        RbxVector2 vp=e.view.viewport();
        GuiWorld.update(e);
        boolean stale=now-lastLayout>=250_000_000L;
        if(!e.guiDirty&&!stale&&vp.x==lastW&&vp.y==lastH&&e.guiInset==lastInset)return;
        layout(e,vp);
    }

    public static void ensure(RbxEnv e,Instance s){
        if(busy||!e.client||e.view==null||e.localPlayer==null)return;
        if(recent(e,System.nanoTime()))return;
        GuiClasses.syncInsets(e);
        RbxVector2 vp=e.view.viewport();
        GuiWorld.update(e);
        if(!e.guiDirty&&vp.x==lastW&&vp.y==lastH&&e.guiInset==lastInset)return;
        layout(e,vp);
    }

    static void layout(RbxEnv e,RbxVector2 vp){
        debugLayouts++;
        boolean settling=e.guiSettling;
        e.guiSettling=false;
        e.guiOutputs=false;
        lastLayout=System.nanoTime();
        busy=true;
        try{
            e.guiDirty=false;
            lastW=vp.x;
            lastH=vp.y;
            lastInset=e.guiInset;
            GuiWorld.layout(e);
            Instance pg=e.localPlayer.findFirstChild("PlayerGui",false);
            if(pg==null)return;
            for(Instance c:new ArrayList<>(pg.children())){
                if(c instanceof GuiClasses.GuiInstance g&&g.isA("ScreenGui"))syncScreen(e,g,vp.x,vp.y);
            }
        }finally{
            busy=false;
            if(e.guiOutputs&&!settling&&!e.guiDirty){e.guiDirty=true;e.guiSettling=true;}
        }
    }

    static void syncScreen(RbxEnv e,GuiClasses.GuiInstance g,float vw,float vh){
        if(!g.bool("Enabled"))return;
        String mode=g.text("ScreenInsets");
        RbxRect area=mode.equals("TopbarSafeInsets")?GuiClasses.topbarInset(e):new RbxRect(0,mode.equals("CoreUISafeInsets")?e.guiInset:0,vw,vh);
        double x=area.min.x,y=area.min.y,w=Math.max(0,area.max.x-x),h=Math.max(0,area.max.y-y);
        setAbs(e,g,x,y,w,h,0);
        g.uiScale=1;
        padsOf(g);
        layoutChildren(e,g,x+g.padL,y+g.padT,w-g.padL-g.padR,h-g.padT-g.padB,0,0,0,1);
    }

    static GuiClasses.GuiInstance childOf(GuiClasses.GuiInstance g,String cls){
        for(Instance c:g.children())if(c instanceof GuiClasses.GuiInstance k&&k.isA(cls))return k;
        return null;
    }

    static GuiClasses.GuiInstance layoutOf(GuiClasses.GuiInstance g){
        return childOf(g,"UIGridStyleLayout");
    }

    static double uiScaleOf(GuiClasses.GuiInstance g){
        double s=1;
        for(Instance c:g.children())if(c instanceof GuiClasses.GuiInstance k&&k.isA("UIScale"))s*=k.number("Scale");
        return s;
    }

    static double udimPx(GuiClasses.GuiInstance inst,String name,double ref,double scale){
        Object v=inst.value(name);
        return v instanceof RbxUDim u?u.scale*ref+u.offset*scale:0;
    }

    static void padsOf(GuiClasses.GuiInstance g){
        g.padL=0;g.padT=0;g.padR=0;g.padB=0;
        for(Instance c:g.children()){
            if(!(c instanceof GuiClasses.GuiInstance p)||!p.isA("UIPadding"))continue;
            g.padL+=udimPx(p,"PaddingLeft",g.absW,g.uiScale);
            g.padR+=udimPx(p,"PaddingRight",g.absW,g.uiScale);
            g.padT+=udimPx(p,"PaddingTop",g.absH,g.uiScale);
            g.padB+=udimPx(p,"PaddingBottom",g.absH,g.uiScale);
        }
    }

    static boolean isText(GuiClasses.GuiInstance g){
        return g.isA("TextLabel")||g.isA("TextButton")||g.isA("TextBox");
    }

    static void constrain(GuiClasses.GuiInstance g,double[] wh){
        for(Instance c:g.children()){
            if(c instanceof GuiClasses.GuiInstance k&&k.isA("UISizeConstraint")){
                RbxVector2 mn=(RbxVector2)k.value("MinSize");
                RbxVector2 mx=(RbxVector2)k.value("MaxSize");
                if(wh[0]<mn.x)wh[0]=mn.x;
                if(wh[0]>mx.x)wh[0]=mx.x;
                if(wh[1]<mn.y)wh[1]=mn.y;
                if(wh[1]>mx.y)wh[1]=mx.y;
            }
        }
        GuiClasses.GuiInstance ar=childOf(g,"UIAspectRatioConstraint");
        if(ar!=null){
            double r=ar.number("AspectRatio");
            if(r>0&&!Double.isNaN(r)){
                if(ar.text("AspectType").equals("FitWithinMaxSize")){
                    if(wh[0]>wh[1]*r)wh[0]=wh[1]*r;
                    if(wh[1]>wh[0]/r)wh[1]=wh[0]/r;
                } else {
                    if(ar.text("DominantAxis").equals("Width"))wh[1]=wh[0]/r;
                    else wh[0]=wh[1]*r;
                }
            }
        }
    }

    static double[] rawSize(GuiClasses.GuiInstance g,double pbw,double pbh,double scale){
        RbxUDim2 size=(RbxUDim2)g.value("Size");
        String sc=g.text("SizeConstraint");
        double xRef=sc.equals("RelativeYY")?pbh:pbw;
        double yRef=sc.equals("RelativeXX")?pbw:pbh;
        double w=(xRef*size.x.scale+size.x.offset*scale)*uiScaleOf(g);
        double h=(yRef*size.y.scale+size.y.offset*scale)*uiScaleOf(g);
        double[] wh={Math.max(0,w),Math.max(0,h)};
        constrain(g,wh);
        return wh;
    }

    static double[] capsOf(GuiClasses.GuiInstance g,double bw,double bh){
        if(!g.isA("GuiObject")||g.isA("ScrollingFrame"))return new double[]{bw,bh};
        String auto=g.text("AutomaticSize");
        return new double[]{auto.equals("X")||auto.equals("XY")?Math.max(bw,g.autoCapW-g.padL-g.padR):bw,auto.equals("Y")||auto.equals("XY")?Math.max(bh,g.autoCapH-g.padT-g.padB):bh};
    }

    static void childBox(RbxEnv e,GuiClasses.GuiInstance g,double pbx,double pby,double pbw,double pbh,double prot,double pcx,double pcy,double scale,double capW,double capH){
        if(!g.isA("GuiObject"))return;
        RbxUDim2 pos=(RbxUDim2)g.value("Position");
        double[] wh=rawSize(g,pbw,pbh,scale);
        double apx=pbx+pbw*pos.x.scale+pos.x.offset*scale;
        double apy=pby+pbh*pos.y.scale+pos.y.offset*scale;
        finishBox(e,g,apx,apy,wh[0],wh[1],prot,pcx,pcy,scale,capW,capH,false,false);
    }

    static void placedBox(RbxEnv e,GuiClasses.GuiInstance g,double apx,double apy,double w,double h,double prot,double pcx,double pcy,double scale,double capW,double capH){
        finishBox(e,g,apx,apy,w,h,prot,pcx,pcy,scale,capW,capH,true,false);
    }

    static void placeBox(RbxEnv e,GuiClasses.GuiInstance g,RbxVector2 anchor,double apx,double apy,double w,double h,double prot,double pcx,double pcy,double rot,double[] at){
        double x=apx-anchor.x*w,y=apy-anchor.y*h;
        if(prot!=0){
            double t=Math.toRadians(prot),c=Math.cos(t),sn=Math.sin(t);
            double dx=x+w/2-pcx,dy=y+h/2-pcy;
            x=pcx+dx*c-dy*sn-w/2;
            y=pcy+dx*sn+dy*c-h/2;
        }
        setAbs(e,g,x,y,w,h,rot);
        at[0]=x;at[1]=y;
    }

    static boolean probing(GuiClasses.GuiInstance g,String axis){
        if(!g.autoProbe||!g.isA("GuiObject"))return false;
        String auto=g.text("AutomaticSize");
        return auto.equals(axis)||auto.equals("XY");
    }

    static void finishBox(RbxEnv e,GuiClasses.GuiInstance g,double apx,double apy,double wRaw,double hRaw,double prot,double pcx,double pcy,double scale,double capW,double capH,boolean managed,boolean frozen){
        RbxVector2 anchor=managed?new RbxVector2(0,0):(RbxVector2)g.value("AnchorPoint");
        double w=Math.max(0,wRaw),h=Math.max(0,hRaw);
        double rot=prot+((Double)g.value("Rotation"));
        String auto=frozen?"None":g.text("AutomaticSize");
        boolean autoX=auto.equals("X")||auto.equals("XY"),autoY=auto.equals("Y")||auto.equals("XY");
        double padX=0,padY=0;
        double[] at=new double[2];
        for(int pass=0;pass<2;pass++){
            placeBox(e,g,anchor,apx,apy,w,h,prot,pcx,pcy,rot,at);
            double x=at[0],y=at[1];
            g.uiScale=scale*uiScaleOf(g);
            g.autoCapW=capW;
            g.autoCapH=capH;
            g.autoProbe=pass==0&&(autoX||autoY);
            g.probeHit=false;
            padsOf(g);
            if(pass==0){padX=g.padL+g.padR;padY=g.padT+g.padB;}
            double cbx=x+g.padL,cby=y+g.padT;
            double mx=cbx,my=cby;
            double cbw=Math.max(0,w-g.padL-g.padR),cbh=Math.max(0,h-g.padT-g.padB);
            if(g.isA("ScrollingFrame")){
                String sc=g.text("SizeConstraint");
                RbxUDim2 cs=(RbxUDim2)g.value("CanvasSize");
                RbxVector2 cp=(RbxVector2)g.value("CanvasPosition");
                double refW=cbw,refH=cbh;
                if(g.parent() instanceof GuiClasses.GuiInstance par){refW=Math.max(0,par.absW-par.padL-par.padR);refH=Math.max(0,par.absH-par.padT-par.padB);}
                double cxRef=sc.equals("RelativeYY")?refH:refW;
                double cyRef=sc.equals("RelativeXX")?refW:refH;
                double rawW=Math.max(0,cxRef*cs.x.scale+cs.x.offset*g.uiScale);
                double rawH=Math.max(0,cyRef*cs.y.scale+cs.y.offset*g.uiScale);
                double pw=g.padL+g.padR,ph=g.padT+g.padB;
                String acs=g.text("AutomaticCanvasSize");
                boolean ax=acs.equals("X")||acs.equals("XY"),ay=acs.equals("Y")||acs.equals("XY");
                double[] cv=canvasSizes(g,w,h,rawW,rawH);
                double ox=cbx-cp.x+g.insetLeft,oy=cby-cp.y;
                layoutChildren(e,g,ox,oy,Math.max(0,cv[0]-pw),Math.max(0,cv[1]-ph),rot,x+w/2,y+h/2,g.uiScale);
                boolean redo=false;
                if(ax||ay){
                    double[] ext=contentExtent(g,ox,oy);
                    double nw=ax?Math.max(rawW,ext[0]+pw):rawW,nh=ay?Math.max(rawH,ext[1]+ph):rawH;
                    if(nw!=rawW||nh!=rawH){
                        double[] was=cv;
                        cv=canvasSizes(g,w,h,nw,nh);
                        redo=was[0]!=cv[0]||was[1]!=cv[1];
                    }
                }
                double px=Math.min(cp.x,g.maxX),py=Math.min(cp.y,g.maxY);
                if(px!=cp.x||py!=cp.y){
                    g.set("CanvasPosition",new RbxVector2((float)px,(float)py));
                    redo=true;
                }
                double nox=cbx-px+g.insetLeft,noy=cby-py;
                if(nox!=ox||noy!=oy)redo=true;
                ox=nox;oy=noy;
                if(redo)layoutChildren(e,g,ox,oy,Math.max(0,cv[0]-pw),Math.max(0,cv[1]-ph),rot,x+w/2,y+h/2,g.uiScale);
                mx=ox;my=oy;
                setWinCan(e,g,cv[2],cv[3],cv[0],cv[1]);
            } else {
                layoutChildren(e,g,cbx,cby,cbw,cbh,rot,x+w/2,y+h/2,g.uiScale);
            }
            if(isText(g))e.host.shapeGui(g);
            if(!autoX&&!autoY)break;
            double[] need=autoNeed(g,mx,my);
            double nw=autoX?Math.max(w,need[0]+padX):w;
            double nh=autoY?Math.max(h,need[1]+padY):h;
            if(nw==w&&nh==h&&!g.probeHit)break;
            w=nw;h=nh;
            if(pass==1)placeBox(e,g,anchor,apx,apy,w,h,prot,pcx,pcy,rot,at);
        }
        g.autoProbe=false;
    }

    static double[] autoNeed(GuiClasses.GuiInstance g,double cbx,double cby){
        double ex=0,ey=0;
        GuiClasses.GuiInstance lay=layoutOf(g);
        if(lay!=null){
            ex=lay.contentW;
            ey=lay.contentH;
        } else for(Instance c:g.children()){
            if(!(c instanceof GuiClasses.GuiInstance k)||!k.isA("GuiObject")||!k.bool("Visible"))continue;
            ex=Math.max(ex,k.absX+k.absW-cbx);
            ey=Math.max(ey,k.absY+k.absH-cby);
        }
        if(isText(g)){ex=Math.max(ex,g.textW);ey=Math.max(ey,g.textH);}
        return new double[]{ex,ey};
    }

    static double[] canvasSizes(GuiClasses.GuiInstance g,double fw,double fh,double rawW,double rawH){
        String dir=g.text("ScrollingDirection");
        boolean canX=!dir.equals("Y"),canY=!dir.equals("X");
        double t=(((Double)g.value("ScrollBarThickness"))+1)*g.uiScale;
        boolean v=canY&&rawH>fh,h=canX&&rawW>fw;
        if(v&&!h&&canX&&rawW>=fw-t)h=true;
        if(h&&!v&&canY&&rawH>=fh-t)v=true;
        double winW=Math.max(0,fw-(v?t:0)),winH=Math.max(0,fh-(h?t:0));
        String iv=g.text("VerticalScrollBarInset"),ih=g.text("HorizontalScrollBarInset");
        double insetV=iv.equals("Always")||iv.equals("ScrollBar")&&v?t:0,insetH=ih.equals("Always")||ih.equals("ScrollBar")&&h?t:0;
        double canW=Math.max(rawW,fw-insetV),canH=Math.max(rawH,fh-insetH);
        g.barV=v;g.barH=h;
        g.maxX=rawW>=winW?Math.max(0,canW-winW):0;
        g.maxY=rawH>=winH?Math.max(0,canH-winH):0;
        g.insetLeft=g.text("VerticalScrollBarPosition").equals("Left")?insetV:0;
        return new double[]{canW,canH,winW,winH};
    }

    static double[] contentExtent(GuiClasses.GuiInstance g,double ox,double oy){
        GuiClasses.GuiInstance lay=layoutOf(g);
        if(lay!=null)return new double[]{lay.contentW,lay.contentH};
        double ex=0,ey=0;
        for(Instance c:g.children()){
            if(!(c instanceof GuiClasses.GuiInstance k)||!k.isA("GuiObject"))continue;
            ex=Math.max(ex,k.absX+k.absW-ox);
            ey=Math.max(ey,k.absY+k.absH-oy);
        }
        return new double[]{ex,ey};
    }

    static void layoutChildren(RbxEnv e,GuiClasses.GuiInstance g,double bx,double by,double bw,double bh,double rot,double pcx,double pcy,double scale){
        if(g.tableRow)return;
        GuiClasses.GuiInstance lay=layoutOf(g);
        double[] cap=capsOf(g,bw,bh);
        if(lay==null){
            for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiClasses.GuiInstance k)childBox(e,k,bx,by,bw,bh,rot,pcx,pcy,scale,cap[0],cap[1]);
            return;
        }
        if(lay.isA("UIListLayout"))listLayout(e,g,lay,bx,by,bw,bh,rot,pcx,pcy,scale);
        else if(lay.isA("UIGridLayout"))gridLayout(e,g,lay,bx,by,bw,bh,rot,pcx,pcy,scale);
        else if(lay.isA("UIPageLayout"))pageLayout(e,g,lay,bx,by,bw,bh,rot,pcx,pcy,scale);
        else if(lay.isA("UITableLayout"))tableLayout(e,g,lay,bx,by,bw,bh,rot,pcx,pcy,scale);
        else for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiClasses.GuiInstance k)childBox(e,k,bx,by,bw,bh,rot,pcx,pcy,scale,cap[0],cap[1]);
    }

    static ArrayList<GuiClasses.GuiInstance> sortedKids(GuiClasses.GuiInstance g,GuiClasses.GuiInstance lay,boolean skipHidden){
        ArrayList<GuiClasses.GuiInstance> kids=new ArrayList<>();
        Map<Instance,Integer> idx=childIndex(g);
        for(Instance c:g.children())if(c instanceof GuiClasses.GuiInstance k&&k.isA("GuiObject")&&(!skipHidden||k.bool("Visible")))kids.add(k);
        String so=lay.text("SortOrder");
        if(so.equals("Name"))kids.sort((a,b)->{int d=a.name().compareTo(b.name());return d!=0?d:Integer.compare(idx.getOrDefault(a,-1),idx.getOrDefault(b,-1));});
        else kids.sort((a,b)->{int d=Double.compare(((Double)a.value("LayoutOrder")),((Double)b.value("LayoutOrder")));return d!=0?d:Integer.compare(idx.getOrDefault(a,-1),idx.getOrDefault(b,-1));});
        return kids;
    }

    static String crossAlign(GuiClasses.GuiInstance item,GuiClasses.GuiInstance lay,String fallback){
        GuiClasses.GuiInstance fx=childOf(item,"UIFlexItem");
        String a=fx!=null?fx.text("ItemLineAlignment"):lay.text("ItemLineAlignment");
        if(a.equals("Automatic")||a.isEmpty())return fallback;
        return a;
    }

    static double alignShift(String al,double total,double content){
        if(al.equals("Center"))return Math.max(0,(total-content)/2);
        if(al.equals("Right")||al.equals("Bottom"))return Math.max(0,total-content);
        return 0;
    }

    static void listLayout(RbxEnv e,GuiClasses.GuiInstance g,GuiClasses.GuiInstance lay,double bx,double by,double bw,double bh,double rot,double pcx,double pcy,double scale){
        boolean vert=lay.text("FillDirection").equals("Vertical");
        boolean wraps=lay.bool("Wraps");
        double pad=udimPx(lay,"Padding",vert?bh:bw,scale);
        ArrayList<GuiClasses.GuiInstance> kids=sortedKids(g,lay,true);
        int n=kids.size();
        if(n==0){contentSize(lay,0,0);return;}
        double totalMain=vert?bh:bw,totalCross=vert?bw:bh;
        double[] cap=capsOf(g,bw,bh);
        double limitMain=vert?cap[1]:cap[0];
        String flex=vert?lay.text("VerticalFlex"):lay.text("HorizontalFlex");
        boolean crossFill=(vert?lay.text("HorizontalFlex"):lay.text("VerticalFlex")).equals("Fill");
        String mainAl=vert?lay.text("VerticalAlignment"):lay.text("HorizontalAlignment");
        String crossAl=vert?lay.text("HorizontalAlignment"):lay.text("VerticalAlignment");
        double[][] wh=new double[n][];
        boolean probeX=probing(g,"X"),probeY=probing(g,"Y");
        for(int i=0;i<n;i++){
            GuiClasses.GuiInstance k=kids.get(i);
            wh[i]=rawSize(k,probeX?cap[0]:bw,probeY?cap[1]:bh,scale);
            RbxUDim2 s=(RbxUDim2)k.value("Size");
            if(probeX&&s.x.scale!=0||probeY&&s.y.scale!=0)g.probeHit=true;
        }
        for(int pass=0;pass<2;pass++){
            if(pass==1){
                boolean grew=false;
                for(int i=0;i<n;i++){GuiClasses.GuiInstance k=kids.get(i);if(k.absW>wh[i][0]||k.absH>wh[i][1])grew=true;wh[i][0]=Math.max(wh[i][0],k.absW);wh[i][1]=Math.max(wh[i][1],k.absH);}
                if(!grew)break;
            }
            ArrayList<int[]> lines=new ArrayList<>();
            ArrayList<Integer> cur=new ArrayList<>();
            double acc=0;
            for(int i=0;i<n;i++){
                double m=vert?wh[i][1]:wh[i][0];
                if(wraps&&!cur.isEmpty()&&acc+m>limitMain+0.01){
                    int[] a=new int[cur.size()];
                    for(int j=0;j<a.length;j++)a[j]=cur.get(j);
                    lines.add(a);
                    cur=new ArrayList<>();
                    acc=0;
                }
                cur.add(i);
                acc+=m+pad;
            }
            if(!cur.isEmpty()){
                int[] a=new int[cur.size()];
                for(int j=0;j<a.length;j++)a[j]=cur.get(j);
                lines.add(a);
            }
            double contentMain=0,contentCross=0;
            ArrayList<double[]> itemPos=new ArrayList<>();
            double crossBase=0;
            for(int[] line:lines){
                double lineMain=pad*(line.length-1);
                for(int i:line)lineMain+=vert?wh[i][1]:wh[i][0];
                double extra=Math.max(0,totalMain-lineMain);
                double lead=0,gap=pad;
                boolean itemFlex=false;
                for(int i:line){GuiClasses.GuiInstance fx=childOf(kids.get(i),"UIFlexItem");if(fx!=null&&!fx.text("FlexMode").equals("None"))itemFlex=true;}
                if(flex.equals("SpaceBetween")&&line.length>1)gap=pad+extra/(line.length-1);
                else if(flex.equals("SpaceAround")){lead=extra/(2*line.length);gap=pad+extra/line.length;}
                else if(flex.equals("SpaceEvenly")){lead=extra/(line.length+1);gap=pad+lead;}
                else if((flex.equals("Fill")||itemFlex)&&extra>0){
                    double tw=0;
                    double[] gw=new double[line.length];
                    for(int j=0;j<line.length;j++){
                        GuiClasses.GuiInstance fx=childOf(kids.get(line[j]),"UIFlexItem");
                        String fm=fx==null?(flex.equals("Fill")?"Fill":"None"):fx.text("FlexMode");
                        double r=(fm.equals("Fill")||fm.equals("Grow"))?(fx==null?1:Math.max(0,fx.number("GrowRatio"))):fm.equals("Custom")?Math.max(0,fx.number("GrowRatio")):0;
                        if(r<=0&&(fm.equals("Fill")||fm.equals("Grow")))r=1;
                        gw[j]=r;
                        tw+=r;
                    }
                    if(tw>0)for(int j=0;j<line.length;j++)wh[line[j]][vert?1:0]+=extra*gw[j]/tw;
                    lineMain=totalMain;
                }
                double over=lineMain-limitMain;
                if(over>0){
                    double tw=0;
                    double[] sw=new double[line.length];
                    for(int j=0;j<line.length;j++){
                        GuiClasses.GuiInstance fx=childOf(kids.get(line[j]),"UIFlexItem");
                        if(fx==null)continue;
                        String fm=fx.text("FlexMode");
                        if(fm.equals("Shrink")||fm.equals("Fill")||fm.equals("Custom")){
                            sw[j]=fx.number("ShrinkRatio");
                            if(sw[j]<=0&&fm.equals("Shrink"))sw[j]=1;
                            tw+=sw[j];
                        }
                    }
                    if(tw>0){
                        for(int j=0;j<line.length;j++){
                            int i=line[j];
                            wh[i][vert?1:0]=Math.max(0,wh[i][vert?1:0]-over*sw[j]/tw);
                        }
                        lineMain=pad*(line.length-1);
                        for(int i:line)lineMain+=vert?wh[i][1]:wh[i][0];
                    }
                }
                double lineCross=0;
                for(int i:line)lineCross=Math.max(lineCross,vert?wh[i][0]:wh[i][1]);
                double start=alignShift(mainAl,totalMain,lineMain)+lead;
                for(int i:line){
                    itemPos.add(new double[]{start,crossBase});
                    double m=vert?wh[i][1]:wh[i][0];
                    start+=m+gap;
                }
                contentMain=Math.max(contentMain,start-gap-lead-alignShift(mainAl,totalMain,lineMain));
                crossBase+=lineCross+pad;
            }
            contentCross=crossBase-pad;
            double crossShift=wraps?alignShift(crossAl,totalCross,contentCross):0;
            double runCross=0;
            int idx=0;
            for(int[] line:lines){
                double lineCross=0;
                for(int i:line)lineCross=Math.max(lineCross,vert?wh[i][0]:wh[i][1]);
                double crossExtent=wraps?lineCross:totalCross;
                for(int i:line){
                    double[] p=itemPos.get(idx++);
                    GuiClasses.GuiInstance k=kids.get(i);
                    String ca=crossAlign(k,lay,crossAl);
                    double crossOff=0;
                    if(ca.equals("Center"))crossOff=Math.max(0,(crossExtent-(vert?wh[i][0]:wh[i][1]))/2);
                    else if(ca.equals("Right")||ca.equals("Bottom")||ca.equals("End"))crossOff=Math.max(0,crossExtent-(vert?wh[i][0]:wh[i][1]));
                    double iw=wh[i][0],ih=wh[i][1];
                    if(ca.equals("Stretch")||crossFill){if(vert)iw=crossExtent;else ih=crossExtent;}
                    double sx=vert?bx+crossShift+runCross+crossOff:bx+p[0];
                    double sy=vert?by+p[0]:by+crossShift+runCross+crossOff;
                    finishBox(e,k,sx,sy,iw,ih,rot,pcx,pcy,scale,cap[0],cap[1],true,pass==1);
                }
                runCross+=lineCross+pad;
            }
            contentSize(lay,vert?contentCross:contentMain,vert?contentMain:contentCross);
        }
    }

    static void contentSize(GuiClasses.GuiInstance lay,double w,double h){
        if(lay.contentW!=w||lay.contentH!=h){
            lay.contentW=w;
            lay.contentH=h;
            lay.changed("AbsoluteContentSize",false);
        }
    }

    static void gridLayout(RbxEnv e,GuiClasses.GuiInstance g,GuiClasses.GuiInstance lay,double bx,double by,double bw,double bh,double rot,double pcx,double pcy,double scale){
        ArrayList<GuiClasses.GuiInstance> kids=sortedKids(g,lay,true);
        RbxUDim2 cell=(RbxUDim2)lay.value("CellSize");
        RbxUDim2 cp=(RbxUDim2)lay.value("CellPadding");
        double[] cap=capsOf(g,bw,bh);
        boolean probeX=probing(g,"X"),probeY=probing(g,"Y");
        if(probeX&&cell.x.scale!=0||probeY&&cell.y.scale!=0)g.probeHit=true;
        double cw=Math.max(0,(probeX?cap[0]:bw)*cell.x.scale+cell.x.offset*scale);
        double ch=Math.max(0,(probeY?cap[1]:bh)*cell.y.scale+cell.y.offset*scale);
        double padX=bw*cp.x.scale+cp.x.offset*scale;
        double padY=bh*cp.y.scale+cp.y.offset*scale;
        boolean vert=lay.text("FillDirection").equals("Vertical");
        int maxCells=((Double)lay.value("FillDirectionMaxCells")).intValue();
        double span=vert?cap[1]:cap[0];
        double cellLen=vert?ch:cw;
        double pad=vert?padY:padX;
        int fit=cellLen+pad<=0?kids.size():Math.max(1,(int)Math.floor((span+pad)/(cellLen+pad)));
        int perLine=maxCells>0?Math.min(maxCells,fit):fit;
        String corner=lay.text("StartCorner");
        boolean flipX=corner.equals("TopRight")||corner.equals("BottomRight");
        boolean flipY=corner.equals("BottomLeft")||corner.equals("BottomRight");
        int cols=vert?(kids.isEmpty()?0:(kids.size()+perLine-1)/perLine):Math.min(perLine,kids.size());
        int rows=vert?Math.min(perLine,kids.size()):(kids.isEmpty()?0:(kids.size()+perLine-1)/perLine);
        double gridW=cols>0?cols*cw+(cols-1)*padX:0;
        double gridH=rows>0?rows*ch+(rows-1)*padY:0;
        String hAl=lay.text("HorizontalAlignment"),vAl=lay.text("VerticalAlignment");
        double ox=hAl.equals("Center")?(bw-gridW)/2:hAl.equals("Right")?bw-gridW:0;
        double oy=vAl.equals("Center")?(bh-gridH)/2:vAl.equals("Bottom")?bh-gridH:0;
        for(int i=0;i<kids.size();i++){
            int c=vert?i/perLine:i%perLine;
            int r=vert?i%perLine:i/perLine;
            if(flipX)c=cols-1-c;
            if(flipY)r=rows-1-r;
            double own=uiScaleOf(kids.get(i));
            placedBox(e,kids.get(i),bx+ox+c*(cw+padX),by+oy+r*(ch+padY),cw*own,ch*own,rot,pcx,pcy,scale,cw,ch);
        }
        if(lay.cellW!=cw||lay.cellH!=ch){lay.cellW=cw;lay.cellH=ch;lay.changed("AbsoluteCellSize",false);}
        if(lay.cellCols!=cols||lay.cellRows!=rows){lay.cellCols=cols;lay.cellRows=rows;lay.changed("AbsoluteCellCount",false);}
        contentSize(lay,gridW,gridH);
    }

    static void pageLayout(RbxEnv e,GuiClasses.GuiInstance g,GuiClasses.GuiInstance lay,double bx,double by,double bw,double bh,double rot,double pcx,double pcy,double scale){
        ArrayList<GuiClasses.GuiInstance> kids=sortedKids(g,lay,false);
        boolean vert=lay.text("FillDirection").equals("Vertical");
        double pad=udimPx(lay,"Padding",vert?bh:bw,scale);
        double span=(vert?bh:bw)+pad;
        if(lay.pageCurrent==null||!kids.contains(lay.pageCurrent)){
            lay.pageCurrent=kids.isEmpty()?null:kids.get(0);
            lay.pagePos=0;lay.pageTo=0;
        }
        if(lay.pagePos!=lay.pageTo){
            double now=e.scheduler.gameTime();
            double t=lay.pageDur<=0?1:(now-lay.pageT0)/lay.pageDur;
            if(t>=1){
                lay.pagePos=lay.pageTo;
                GuiClasses.GuiInstance cur=pageAt(lay,kids);
                if(cur!=null){firePage(lay,"PageEnter",cur);firePage(lay,"Stopped",cur);}
            } else {
                lay.pagePos=lay.pageFrom+(lay.pageTo-lay.pageFrom)*Tweens.value(t,lay.text("EasingStyle"),lay.text("EasingDirection"));
                e.guiDirty=true;
            }
        }
        GuiClasses.GuiInstance cur=pageAt(lay,kids);
        if(cur!=lay.pageCurrent){lay.pageCurrent=cur;lay.changed("CurrentPage",false);}
        for(int i=0;i<kids.size();i++){
            double off=(i-lay.pagePos)*span;
            double sx=vert?bx:bx+off,sy=vert?by+off:by;
            double own=uiScaleOf(kids.get(i));
            placedBox(e,kids.get(i),sx,sy,bw*own,bh*own,rot,pcx,pcy,scale,bw,bh);
        }
        double pages=Math.max(0,span*kids.size()-pad);
        contentSize(lay,vert?bw:pages,vert?pages:bh);
    }

    static GuiClasses.GuiInstance pageAt(GuiClasses.GuiInstance lay,ArrayList<GuiClasses.GuiInstance> kids){
        if(kids.isEmpty())return null;
        int i=(int)Math.round(lay.pageTo);
        if(i<0)i=0;
        if(i>=kids.size())i=kids.size()-1;
        return kids.get(i);
    }

    static void firePage(GuiClasses.GuiInstance lay,String name,GuiClasses.GuiInstance page){
        RbxSignal ev=lay.eventIfExists(name);
        if(ev!=null)ev.fire(page.userdata(lay.env));
    }

    static ArrayList<GuiClasses.GuiInstance> pageKids(RbxEnv e,GuiClasses.GuiInstance lay){
        Instance p=lay.parent();
        if(!(p instanceof GuiClasses.GuiInstance g))return new ArrayList<>();
        return sortedKids(g,lay,false);
    }

    public static void pageStep(RbxEnv e,GuiClasses.GuiInstance lay,int dir){
        ArrayList<GuiClasses.GuiInstance> kids=pageKids(e,lay);
        if(kids.isEmpty())return;
        int cur=kids.indexOf(lay.pageCurrent);
        int next=cur<0?0:cur+dir;
        if(lay.bool("Circular"))next=((next%kids.size())+kids.size())%kids.size();
        else next=Math.clamp(next,0,kids.size()-1);
        pageGo(e,lay,kids,next);
    }

    public static void pageJump(RbxEnv e,GuiClasses.GuiInstance lay,Instance page){
        if(page==null)return;
        ArrayList<GuiClasses.GuiInstance> kids=pageKids(e,lay);
        int i=kids.indexOf(page);
        if(i<0)return;
        pageGo(e,lay,kids,i);
    }

    public static void pageJumpIndex(RbxEnv e,GuiClasses.GuiInstance lay,int index){
        ArrayList<GuiClasses.GuiInstance> kids=pageKids(e,lay);
        if(kids.isEmpty())return;
        pageGo(e,lay,kids,Math.clamp(index,0,kids.size()-1));
    }

    static void pageGo(RbxEnv e,GuiClasses.GuiInstance lay,ArrayList<GuiClasses.GuiInstance> kids,int target){
        if(target==Math.round(lay.pageTo)&&lay.pagePos==lay.pageTo)return;
        GuiClasses.GuiInstance old=pageAt(lay,kids);
        lay.pageFrom=lay.pagePos;
        lay.pageTo=target;
        lay.pageCurrent=kids.get(target);
        lay.changed("CurrentPage",false);
        lay.pageT0=e.scheduler.gameTime();
        lay.pageDur=lay.bool("Animated")?Math.max(0,((Double)lay.value("TweenTime"))):0;
        if(old!=null)firePage(lay,"PageLeave",old);
        e.guiDirty=true;
        if(lay.pageDur<=0){
            lay.pagePos=lay.pageTo;
            GuiClasses.GuiInstance cur=pageAt(lay,kids);
            if(cur!=null&&cur!=old){firePage(lay,"PageEnter",cur);firePage(lay,"Stopped",cur);}
        }
    }

    static void tableLayout(RbxEnv e,GuiClasses.GuiInstance g,GuiClasses.GuiInstance lay,double bx,double by,double bw,double bh,double rot,double pcx,double pcy,double scale){
        ArrayList<GuiClasses.GuiInstance> majors=sortedKids(g,lay,true);
        boolean colMajor=lay.text("MajorAxis").equals("ColumnMajor");
        RbxUDim2 pad=(RbxUDim2)lay.value("Padding");
        double padX=bw*pad.x.scale+pad.x.offset*scale;
        double padY=bh*pad.y.scale+pad.y.offset*scale;
        int n=majors.size(),m=0;
        ArrayList<ArrayList<GuiClasses.GuiInstance>> cells=new ArrayList<>();
        for(GuiClasses.GuiInstance major:majors){
            ArrayList<GuiClasses.GuiInstance> line=sortedKids(major,lay,true);
            cells.add(line);
            m=Math.max(m,line.size());
        }
        double[] along=new double[n],across=new double[m];
        for(int i=0;i<n;i++){
            ArrayList<GuiClasses.GuiInstance> line=cells.get(i);
            for(int j=0;j<line.size();j++){
                double[] wh=rawSize(line.get(j),bw,bh,scale);
                along[i]=Math.max(along[i],colMajor?wh[0]:wh[1]);
                across[j]=Math.max(across[j],colMajor?wh[1]:wh[0]);
            }
        }
        double[] widths=colMajor?along:across,heights=colMajor?across:along;
        if(lay.bool("FillEmptySpaceColumns"))fillTrack(widths,bw-padX*Math.max(0,widths.length-1));
        if(lay.bool("FillEmptySpaceRows"))fillTrack(heights,bh-padY*Math.max(0,heights.length-1));
        double[] xs=trackStarts(widths,padX),ys=trackStarts(heights,padY);
        double contentW=trackSpan(xs,widths),contentH=trackSpan(ys,heights);
        double ox=bx+alignShift(lay.text("HorizontalAlignment"),bw,contentW);
        double oy=by+alignShift(lay.text("VerticalAlignment"),bh,contentH);
        for(int i=0;i<n;i++){
            GuiClasses.GuiInstance major=majors.get(i);
            major.tableRow=true;
            try{
                if(colMajor)placedBox(e,major,ox+xs[i],oy,widths[i],contentH,rot,pcx,pcy,scale,widths[i],contentH);
                else placedBox(e,major,ox,oy+ys[i],contentW,heights[i],rot,pcx,pcy,scale,contentW,heights[i]);
            }finally{
                major.tableRow=false;
            }
            ArrayList<GuiClasses.GuiInstance> line=cells.get(i);
            for(int j=0;j<line.size();j++){
                int col=colMajor?i:j,row=colMajor?j:i;
                placedBox(e,line.get(j),ox+xs[col],oy+ys[row],widths[col],heights[row],rot,pcx,pcy,scale,widths[col],heights[row]);
            }
        }
        contentSize(lay,contentW,contentH);
    }

    static void fillTrack(double[] sizes,double total){
        double sum=0;
        for(double s:sizes)sum+=s;
        if(sum<=0||total<=sum)return;
        for(int i=0;i<sizes.length;i++)sizes[i]*=total/sum;
    }

    static double[] trackStarts(double[] sizes,double pad){
        double[] out=new double[sizes.length];
        double at=0;
        for(int i=0;i<sizes.length;i++){out[i]=at;at+=sizes[i]+pad;}
        return out;
    }

    static double trackSpan(double[] starts,double[] sizes){
        return sizes.length==0?0:starts[sizes.length-1]+sizes[sizes.length-1];
    }

    static void setAbs(RbxEnv e,GuiClasses.GuiInstance g,double x,double y,double w,double h,double rot){
        if(g.absX!=x||g.absY!=y){
            g.absX=x;
            g.absY=y;
            g.changed("AbsolutePosition",false);
        }
        if(g.absW!=w||g.absH!=h){
            g.absW=w;
            g.absH=h;
            g.changed("AbsoluteSize",false);
        }
        if(g.absRot!=rot){
            g.absRot=rot;
            g.changed("AbsoluteRotation",false);
        }
    }

    static void setWinCan(RbxEnv e,GuiClasses.GuiInstance g,double ww,double wh,double cw,double ch){
        if(g.winW!=ww||g.winH!=wh){
            g.winW=ww;
            g.winH=wh;
            g.changed("AbsoluteWindowSize",false);
        }
        if(g.canW!=cw||g.canH!=ch){
            g.canW=cw;
            g.canH=ch;
            g.changed("AbsoluteCanvasSize",false);
        }
    }

    static Map<Instance,Integer> childIndex(GuiClasses.GuiInstance g){
        Map<Instance,Integer> m=new IdentityHashMap<>();
        List<Instance> c=g.children();
        for(int i=0;i<c.size();i++)m.put(c.get(i),i);
        return m;
    }

    static Map<Instance,Integer> childIndex(Instance p,List<Instance> kids){
        Map<Instance,Integer> m=new IdentityHashMap<>();
        for(int i=0;i<kids.size();i++)m.put(kids.get(i),i);
        return m;
    }

    public static ArrayList<GuiClasses.GuiInstance> screens(RbxEnv e){
        ArrayList<GuiClasses.GuiInstance> out=new ArrayList<>();
        if(e.localPlayer==null)return out;
        Instance pg=e.localPlayer.findFirstChild("PlayerGui",false);
        if(pg==null)return out;
        ArrayList<Instance> kids=new ArrayList<>(pg.children());
        Map<Instance,Integer> idx=childIndex(pg,kids);
        for(Instance c:kids)if(c instanceof GuiClasses.GuiInstance gi&&gi.isA("ScreenGui"))out.add(gi);
        out.sort((a,b)->{
            int d=Double.compare(((Double)a.value("DisplayOrder")),((Double)b.value("DisplayOrder")));
            if(d!=0)return d;
            return Integer.compare(idx.getOrDefault(a,-1),idx.getOrDefault(b,-1));
        });
        return out;
    }

    static void collectDraw(GuiClasses.GuiInstance g,ArrayList<GuiClasses.GuiInstance> all,ArrayList<Integer> order){
        if(g.isA("GuiObject")){
            if(!g.bool("Visible"))return;
            order.add(all.size());
            all.add(g);
        }
        for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiClasses.GuiInstance k)collectDraw(k,all,order);
    }

    static void collectSibling(GuiClasses.GuiInstance g,ArrayList<GuiClasses.GuiInstance> out){
        if(g.isA("GuiObject")){
            if(!g.bool("Visible"))return;
            out.add(g);
        }
        ArrayList<GuiClasses.GuiInstance> kids=new ArrayList<>();
        for(Instance c:new ArrayList<>(g.children()))if(c instanceof GuiClasses.GuiInstance k&&k.isA("GuiObject"))kids.add(k);
        Map<Instance,Integer> idx=childIndex(g);
        kids.sort((a,b)->{
            int d=Double.compare(((Double)a.value("ZIndex")),((Double)b.value("ZIndex")));
            if(d!=0)return d;
            return Integer.compare(idx.getOrDefault(a,-1),idx.getOrDefault(b,-1));
        });
        for(GuiClasses.GuiInstance k:kids)collectSibling(k,out);
    }

    static RbxEnv orderEnv;
    static int orderRev=-1;
    static ArrayList<GuiClasses.GuiInstance> orderCache;

    static void forget(RbxEnv e){
        if(orderEnv!=e)return;
        orderEnv=null;orderRev=-1;orderCache=null;
    }

    public static ArrayList<GuiClasses.GuiInstance> drawOrder(RbxEnv e){
        sync(e);
        if(orderCache!=null&&orderEnv==e&&orderRev==e.guiRevision)return orderCache;
        ArrayList<GuiClasses.GuiInstance> out=new ArrayList<>();
        for(GuiClasses.GuiInstance s:screens(e)){
            if(!s.bool("Enabled"))continue;
            String behavior=s.text("ZIndexBehavior");
            if(behavior.equals("Sibling")){
                ArrayList<GuiClasses.GuiInstance> one=new ArrayList<>();
                collectSibling(s,one);
                out.addAll(one);
            } else {
                ArrayList<GuiClasses.GuiInstance> all=new ArrayList<>();
                ArrayList<Integer> order=new ArrayList<>();
                for(Instance c:new ArrayList<>(s.children()))if(c instanceof GuiClasses.GuiInstance k)collectDraw(k,all,order);
                Integer[] idx=new Integer[all.size()];
                for(int i=0;i<idx.length;i++)idx[i]=i;
                Arrays.sort(idx,(a,b)->{
                    int d=Double.compare(((Double)all.get(a).value("ZIndex")),((Double)all.get(b).value("ZIndex")));
                    if(d!=0)return d;
                    return Integer.compare(order.get(a),order.get(b));
                });
                for(int i:idx)out.add(all.get(i));
            }
        }
        orderEnv=e;
        orderRev=e.guiRevision;
        orderCache=out;
        return out;
    }

    public static boolean contains(GuiClasses.GuiInstance g,double x,double y){
        double w=g.absW;
        double h=g.absH;
        if(w<=0||h<=0)return false;
        double rot=g.absRot;
        if(rot==0)return x>=g.absX&&y>=g.absY&&x<g.absX+w&&y<g.absY+h;
        double cx=g.absX+w/2;
        double cy=g.absY+h/2;
        double rad=Math.toRadians(-rot);
        double dx=x-cx;
        double dy=y-cy;
        double cos=Math.cos(rad);
        double sin=Math.sin(rad);
        double lx=dx*cos-dy*sin;
        double ly=dx*sin+dy*cos;
        return lx>=-w/2&&lx<w/2&&ly>=-h/2&&ly<h/2;
    }

    static GuiClasses.GuiInstance parentGui(GuiClasses.GuiInstance g){
        Instance p=g.parent();
        while(p!=null&&!(p instanceof GuiClasses.GuiInstance))p=p.parent();
        return (GuiClasses.GuiInstance)p;
    }

    public static boolean clippedOut(GuiClasses.GuiInstance g,double x,double y){
        GuiClasses.GuiInstance p=parentGui(g);
        while(p!=null&&!p.isA("LayerCollector")){
            if(p.isA("GuiObject")){
                boolean clips=p.bool("ClipsDescendants")&&p.absRot==0;
                boolean scroll=p.isA("ScrollingFrame")&&p.absRot==0;
                if(clips||scroll){
                    if(!(x>=p.absX&&y>=p.absY&&x<p.absX+p.absW&&y<p.absY+p.absH))return true;
                }
            } else break;
            p=parentGui(p);
        }
        return false;
    }

    public static boolean chainVisible(GuiClasses.GuiInstance g){
        GuiClasses.GuiInstance root=g;
        while(root!=null&&!root.isA("LayerCollector"))root=parentGui(root);
        if(root==null||!root.bool("Enabled"))return false;
        for(GuiClasses.GuiInstance p=g;p!=null&&!p.isA("LayerCollector");p=parentGui(p)){
            if(p.isA("GuiObject")&&!p.bool("Visible"))return false;
            if(p.isA("LayerCollector"))break;
            if(!p.isA("GuiObject"))return false;
        }
        return true;
    }

    public static ArrayList<GuiClasses.GuiInstance> at(RbxEnv e,double fx,double fy){
        ArrayList<GuiClasses.GuiInstance> ordered=drawOrder(e);
        ArrayList<GuiClasses.GuiInstance> out=new ArrayList<>();
        for(int i=ordered.size()-1;i>=0;i--){
            GuiClasses.GuiInstance g=ordered.get(i);
            if(!chainVisible(g))continue;
            if(clippedOut(g,fx,fy))continue;
            if(contains(g,fx,fy))out.add(g);
        }
        return out;
    }

    public static ArrayList<GuiClasses.GuiInstance> under(RbxEnv e,double fx,double fy){
        ArrayList<GuiClasses.GuiInstance> ordered=drawOrder(e);
        ArrayList<GuiClasses.GuiInstance> out=new ArrayList<>();
        for(int i=ordered.size()-1;i>=0;i--){
            GuiClasses.GuiInstance g=ordered.get(i);
            if(!g.bool("Interactable"))continue;
            if(!chainVisible(g))continue;
            if(clippedOut(g,fx,fy))continue;
            if(contains(g,fx,fy))out.add(g);
        }
        return out;
    }

    public static GuiClasses.GuiInstance topInput(RbxEnv e,double fx,double fy,boolean wheel){
        ArrayList<GuiClasses.GuiInstance> ordered=drawOrder(e);
        for(int i=ordered.size()-1;i>=0;i--){
            GuiClasses.GuiInstance g=ordered.get(i);
            if(!chainVisible(g))continue;
            if(!g.bool("Interactable"))continue;
            boolean button=g.isA("GuiButton");
            boolean box=g.isA("TextBox");
            boolean scroll=g.isA("ScrollingFrame");
            boolean active=g.bool("Active");
            if(wheel){
                if(!scroll)continue;
            } else {
                if(!(button||box||scroll||active))continue;
            }
            if(clippedOut(g,fx,fy))continue;
            if(contains(g,fx,fy))return g;
        }
        return null;
    }
}
