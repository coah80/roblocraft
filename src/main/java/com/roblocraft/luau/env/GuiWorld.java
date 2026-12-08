package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.LuaVector;
import java.util.*;

public final class GuiWorld {
    static RbxEnv cacheEnv;
    static int cacheRev=-1;
    static final ArrayList<GuiClasses.GuiInstance> CACHE=new ArrayList<>();

    public static boolean isWorld(GuiClasses.GuiInstance g){
        return g.isA("BillboardGui")||g.isA("SurfaceGuiBase");
    }

    public static GuiClasses.GuiInstance collectorOf(GuiClasses.GuiInstance g){
        for(Instance p=g;p!=null;p=p.parent())if(p instanceof GuiClasses.GuiInstance gi&&gi.isA("LayerCollector"))return gi;
        return null;
    }

    public static double insetOf(GuiClasses.GuiInstance g){
        GuiClasses.GuiInstance root=collectorOf(g);
        return root!=null&&root.isA("ScreenGui")&&root.inDataModel()?g.env.guiInset:0;
    }

    public static ArrayList<GuiClasses.GuiInstance> collectors(RbxEnv e){
        if(cacheEnv==e&&cacheRev==e.guiRevision)return CACHE;
        cacheEnv=e;
        cacheRev=e.guiRevision;
        CACHE.clear();
        if(e.localPlayer!=null){
            Instance pg=e.localPlayer.findFirstChild("PlayerGui",false);
            if(pg!=null)for(Instance c:pg.children())if(c instanceof GuiClasses.GuiInstance g&&isWorld(g))CACHE.add(g);
        }
        CACHE.addAll(e.worldGuis);
        return CACHE;
    }

    static final class Anchor {
        double px,py,pz;
        double ex,ey,ez;
        RbxCFrame frame;
        double ox,oy,oz;
    }

    static final Anchor ANCHOR=new Anchor();

    static Anchor adornee(GuiClasses.GuiInstance g){
        Object av=g.value("Adornee");
        Instance target=av instanceof Instance i?i:null;
        if(target==null)for(Instance p=g.parent();p!=null;p=p.parent())if(p instanceof BasePart||p instanceof FxInstance f&&f.isA("Attachment")||p instanceof Model){target=p;break;}
        Anchor a=ANCHOR;
        a.px=a.py=a.pz=a.ex=a.ey=a.ez=a.ox=a.oy=a.oz=0;
        a.frame=null;
        if(target instanceof BasePart b){
            a.px=b.cframe.x;a.py=b.cframe.y;a.pz=b.cframe.z;
            a.ex=b.sx*.5;a.ey=b.sy*.5;a.ez=b.sz*.5;
            a.ox=a.ex;a.oy=a.ey;a.oz=a.ez;
            a.frame=b.cframe;
            return a;
        }
        if(target instanceof FxInstance f&&f.isA("Attachment")){
            RbxCFrame cf=f.worldFrame();
            a.px=cf.x;a.py=cf.y;a.pz=cf.z;
            BasePart b=f.part();
            a.frame=b==null?cf:b.cframe;
            if(b!=null){a.ox=b.sx*.5;a.oy=b.sy*.5;a.oz=b.sz*.5;}
            return a;
        }
        if(target instanceof Model m){
            ArrayList<Instance> all=new ArrayList<>();
            all.add(m);
            m.descendants(all);
            boolean found=false;
            double mnx=0,mny=0,mnz=0,mxx=0,mxy=0,mxz=0;
            for(Instance i:all){
                if(!(i instanceof BasePart b))continue;
                double hx=b.sx*.5,hy=b.sy*.5,hz=b.sz*.5;
                for(int cx=-1;cx<=1;cx+=2)for(int cy=-1;cy<=1;cy+=2)for(int cz=-1;cz<=1;cz+=2){
                    float[] p=b.cframe.pointToWorld((float)(hx*cx),(float)(hy*cy),(float)(hz*cz));
                    if(!found){mnx=mxx=p[0];mny=mxy=p[1];mnz=mxz=p[2];found=true;}
                    else{mnx=Math.min(mnx,p[0]);mxx=Math.max(mxx,p[0]);mny=Math.min(mny,p[1]);mxy=Math.max(mxy,p[1]);mnz=Math.min(mnz,p[2]);mxz=Math.max(mxz,p[2]);}
                }
            }
            if(!found)return null;
            a.px=(mnx+mxx)*.5;a.py=(mny+mxy)*.5;a.pz=(mnz+mxz)*.5;
            a.ex=(mxx-mnx)*.5;a.ey=(mxy-mny)*.5;a.ez=(mxz-mnz)*.5;
            a.ox=a.ex;a.oy=a.ey;a.oz=a.ez;
            a.frame=RbxCFrame.IDENTITY.withPosition((float)a.px,(float)a.py,(float)a.pz);
            return a;
        }
        return null;
    }

    static LuaVector vec3(Object v){
        if(v instanceof LuaVector l)return l;
        if(v instanceof com.roblocraft.luau.vm.Userdata u&&u.data instanceof LuaVector l)return l;
        return null;
    }

    public static void update(RbxEnv e){
        ArrayList<GuiClasses.GuiInstance> list=collectors(e);
        for(int i=0,n=list.size();i<n;i++){
            GuiClasses.GuiInstance g=list.get(i);
            if(g.destroyed())continue;
            if(!g.bool("Enabled")){g.wVisible=false;continue;}
            if(g.isA("BillboardGui"))billboard(e,g);
            else if(g.isA("SurfaceGuiBase"))surface(e,g);
        }
    }

    static void dirty(GuiClasses.GuiInstance g,double w,double h){
        if(Math.abs(g.absW-w)>.5||Math.abs(g.absH-h)>.5)g.env.guiDirty=true;
    }

    static void billboard(RbxEnv e,GuiClasses.GuiInstance g){
        g.wVisible=false;
        Camera cam=e.currentCamera();
        if(cam==null)return;
        Anchor a=adornee(g);
        if(a==null)return;
        if(g.value("PlayerToHideFrom")instanceof Instance h&&h==e.localPlayer)return;
        double mnx=Double.MAX_VALUE,mny=mnx,mnz=mnx,mxx=-mnx,mxy=-mnx,mxz=-mnx;
        for(int cx=-1;cx<=1;cx+=2)for(int cy=-1;cy<=1;cy+=2)for(int cz=-1;cz<=1;cz+=2){
            float[] p=cam.cframe.pointToObject((float)(a.px+a.ex*cx),(float)(a.py+a.ey*cy),(float)(a.pz+a.ez*cz));
            mnx=Math.min(mnx,p[0]);mxx=Math.max(mxx,p[0]);mny=Math.min(mny,p[1]);mxy=Math.max(mxy,p[1]);mnz=Math.min(mnz,p[2]);mxz=Math.max(mxz,p[2]);
        }
        double aCx=(mnx+mxx)*.5,aCy=(mny+mxy)*.5,aCz=(mnz+mxz)*.5;
        double cEx=Math.max(0,(mxx-mnx)*.5),cEy=Math.max(0,(mxy-mny)*.5),cEz=Math.max(0,(mxz-mnz)*.5);
        LuaVector eo=vec3(g.value("ExtentsOffset"));
        if(eo!=null){aCx+=eo.x*cEx;aCy+=eo.y*cEy;aCz+=eo.z*cEz;}
        LuaVector so=vec3(g.value("StudsOffset"));
        if(so!=null){aCx+=so.x;aCy+=so.y;aCz+=so.z;}
        float[] w=cam.cframe.vectorToWorld((float)aCx,(float)aCy,(float)aCz);
        double ax=cam.cframe.x+w[0],ay=cam.cframe.y+w[1],az=cam.cframe.z+w[2];
        LuaVector ew=vec3(g.value("ExtentsOffsetWorldSpace"));
        if(ew!=null){ax+=ew.x*a.ex;ay+=ew.y*a.ey;az+=ew.z*a.ez;}
        LuaVector sw=vec3(g.value("StudsOffsetWorldSpace"));
        if(sw!=null){ax+=sw.x;ay+=sw.y;az+=sw.z;}
        double ddx=ax-cam.cframe.x,ddy=ay-cam.cframe.y,ddz=az-cam.cframe.z;
        double dist=Math.sqrt(ddx*ddx+ddy*ddy+ddz*ddz);
        double maxDist=g.number("MaxDistance");
        if(maxDist>=0&&dist>maxDist)return;
        double eff=dist;
        double lower=g.number("DistanceLowerLimit");
        if(lower>0&&eff<lower)eff=lower;
        double upper=g.number("DistanceUpperLimit");
        if(upper>=0&&eff>upper)eff=upper;
        double step=g.number("DistanceStep");
        if(step>0)eff=Math.max(1e-4,Math.round(eff/step)*step);
        double[] pr=cam.project(new LuaVector((float)ax,(float)ay,(float)az));
        if(pr[2]<=0)return;
        RbxVector2 vp=e.view.viewport();
        double tan=Math.tan(Math.toRadians(cam.fov)*.5);
        double pxStud=vp.y/(2*tan*pr[2]*eff/Math.max(dist,1e-4));
        RbxUDim2 size=(RbxUDim2)g.value("Size");
        RbxVector2 sof=(RbxVector2)g.value("SizeOffset");
        double cw=size.x.scale*pxStud+size.x.offset;
        double ch=size.y.scale*pxStud+size.y.offset;
        if(!(cw>0&&ch>0))return;
        g.wX=ax;g.wY=ay;g.wZ=az;
        g.wSX=pr[0];g.wSY=pr[1];
        g.wD=dist;
        g.wPxStud=pxStud;
        g.wW=cw;g.wH=ch;
        g.wLX=pr[0]-(0.5-sof.x)*cw;
        g.wTY=pr[1]-(0.5+sof.y)*ch;
        g.wCX=sof.x*cw;
        g.wCY=sof.y*ch;
        dirty(g,cw,ch);
        g.wVisible=true;
    }

    static final int[][] FACES={
        {0,0,-1,-1,0,0,0,-1,0},
        {0,0,1,1,0,0,0,-1,0},
        {-1,0,0,0,0,1,0,-1,0},
        {1,0,0,0,0,-1,0,-1,0},
        {0,1,0,1,0,0,0,0,1},
        {0,-1,0,-1,0,0,0,0,1}
    };
    static final String[] FACE_NAMES={"Front","Back","Left","Right","Top","Bottom"};

    static int faceIndex(String face){
        for(int i=0;i<FACE_NAMES.length;i++)if(FACE_NAMES[i].equals(face))return i;
        return 0;
    }

    static void surface(RbxEnv e,GuiClasses.GuiInstance g){
        g.wVisible=false;
        Camera cam=e.currentCamera();
        if(cam==null)return;
        Anchor a=adornee(g);
        if(a==null||a.frame==null)return;
        RbxCFrame cf=a.frame;
        if(g.surfFrame!=cf||g.surfRev!=g.canvasRev||g.surfOx!=a.ox||g.surfOy!=a.oy||g.surfOz!=a.oz){
            int[] f=FACES[faceIndex(g.text("Face"))];
            double nx=f[0],ny=f[1],nz=f[2],rx=f[3],ry=f[4],rz=f[5],dx=f[6],dy=f[7],dz=f[8];
            double halfW=Math.abs(rx)>0?a.ox:Math.abs(rz)>0?a.oz:a.ox;
            double halfH=Math.abs(dy)>0?a.oy:a.oz;
            double halfN=Math.abs(nx)>0?a.ox:Math.abs(ny)>0?a.oy:a.oz;
            double zoff=g.number("ZOffset")+0.01;
            double tlx=nx*(halfN+zoff)-rx*halfW-dx*halfH,tly=ny*(halfN+zoff)-ry*halfW-dy*halfH,tlz=nz*(halfN+zoff)-rz*halfW-dz*halfH;
            double ux=rx*halfW*2,uy=ry*halfW*2,uz=rz*halfW*2;
            double vx=dx*halfH*2,vy=dy*halfH*2,vz=dz*halfH*2;
            g.sTL[0]=cf.x+cf.r00*tlx+cf.r01*tly+cf.r02*tlz;g.sTL[1]=cf.y+cf.r10*tlx+cf.r11*tly+cf.r12*tlz;g.sTL[2]=cf.z+cf.r20*tlx+cf.r21*tly+cf.r22*tlz;
            g.sU[0]=cf.r00*ux+cf.r01*uy+cf.r02*uz;g.sU[1]=cf.r10*ux+cf.r11*uy+cf.r12*uz;g.sU[2]=cf.r20*ux+cf.r21*uy+cf.r22*uz;
            g.sV[0]=cf.r00*vx+cf.r01*vy+cf.r02*vz;g.sV[1]=cf.r10*vx+cf.r11*vy+cf.r12*vz;g.sV[2]=cf.r20*vx+cf.r21*vy+cf.r22*vz;
            g.sN[0]=cf.r00*nx+cf.r01*ny+cf.r02*nz;g.sN[1]=cf.r10*nx+cf.r11*ny+cf.r12*nz;g.sN[2]=cf.r20*nx+cf.r21*ny+cf.r22*nz;
            g.wX=a.px;g.wY=a.py;g.wZ=a.pz;
            g.surfMaxDist=g.number("MaxDistance");
            double cw,ch;
            if(g.text("SizingMode").equals("PixelsPerStud")){
                double pps=Math.max(1e-3,g.number("PixelsPerStud"));
                cw=halfW*2*pps;
                ch=halfH*2*pps;
            } else {
                RbxVector2 cs=(RbxVector2)g.value("CanvasSize");
                cw=cs.x;
                ch=cs.y;
            }
            g.surfCW=cw;g.surfCH=ch;
            g.surfFrame=cf;g.surfRev=g.canvasRev;g.surfOx=a.ox;g.surfOy=a.oy;g.surfOz=a.oz;
        }
        double ddx=g.wX-cam.cframe.x,ddy=g.wY-cam.cframe.y,ddz=g.wZ-cam.cframe.z;
        g.wD=Math.sqrt(ddx*ddx+ddy*ddy+ddz*ddz);
        if(g.surfMaxDist>0&&g.wD>g.surfMaxDist)return;
        if(!(g.surfCW>0&&g.surfCH>0))return;
        g.wW=g.surfCW;g.wH=g.surfCH;
        dirty(g,g.surfCW,g.surfCH);
        g.wVisible=true;
    }

    public static void layout(RbxEnv e){
        ArrayList<GuiClasses.GuiInstance> list=collectors(e);
        for(int i=0,n=list.size();i<n;i++){
            GuiClasses.GuiInstance g=list.get(i);
            if(g.destroyed()||!g.bool("Enabled")||!g.wVisible)continue;
            if(g.laidOut&&g.layoutRev==g.canvasRev&&g.layoutW==g.wW&&g.layoutH==g.wH)continue;
            GuiLayout.setAbs(e,g,0,0,g.wW,g.wH,0);
            g.uiScale=1;
            GuiLayout.padsOf(g);
            GuiLayout.layoutChildren(e,g,g.padL,g.padT,Math.max(0,g.wW-g.padL-g.padR),Math.max(0,g.wH-g.padT-g.padB),0,0,0,1);
            g.layoutRev=g.canvasRev;g.layoutW=g.wW;g.layoutH=g.wH;
        }
    }

    static RbxEnv orderEnv;
    static int orderRev=-1;
    static final IdentityHashMap<GuiClasses.GuiInstance,ArrayList<GuiClasses.GuiInstance>> ORDER=new IdentityHashMap<>();

    static void forget(RbxEnv e){
        if(cacheEnv==e){cacheEnv=null;cacheRev=-1;CACHE.clear();}
        if(orderEnv==e){orderEnv=null;orderRev=-1;ORDER.clear();}
    }

    static ArrayList<GuiClasses.GuiInstance> orderOf(GuiClasses.GuiInstance root){
        RbxEnv e=root.env;
        if(orderEnv!=e||orderRev!=e.guiRevision){
            orderEnv=e;
            orderRev=e.guiRevision;
            ORDER.clear();
        }
        return ORDER.computeIfAbsent(root,r->{
            ArrayList<GuiClasses.GuiInstance> out=new ArrayList<>();
            if(r.text("ZIndexBehavior").equals("Sibling")){
                GuiLayout.collectSibling(r,out);
                return out;
            }
            ArrayList<GuiClasses.GuiInstance> all=new ArrayList<>();
            ArrayList<Integer> ord=new ArrayList<>();
            for(Instance c:new ArrayList<>(r.children()))if(c instanceof GuiClasses.GuiInstance k)GuiLayout.collectDraw(k,all,ord);
            Integer[] idx=new Integer[all.size()];
            for(int i=0;i<idx.length;i++)idx[i]=i;
            Arrays.sort(idx,(p,q)->{
                int d=Double.compare(((Double)all.get(p).value("ZIndex")),((Double)all.get(q).value("ZIndex")));
                if(d!=0)return d;
                return Integer.compare(ord.get(p),ord.get(q));
            });
            for(int i:idx)out.add(all.get(i));
            return out;
        });
    }

    static double[] billboardPoint(GuiClasses.GuiInstance g,double fx,double fy){
        return new double[]{fx-g.wLX,fy-g.wTY};
    }

    static double[] surfacePoint(RbxEnv e,GuiClasses.GuiInstance g,double fx,double fy){
        Camera cam=e.currentCamera();
        if(cam==null)return null;
        RbxRay ray=cam.viewportRay(fx,fy);
        double nx=g.sN[0],ny=g.sN[1],nz=g.sN[2];
        double den=ray.direction.x*nx+ray.direction.y*ny+ray.direction.z*nz;
        if(Math.abs(den)<1e-9)return null;
        double t=((g.sTL[0]-ray.origin.x)*nx+(g.sTL[1]-ray.origin.y)*ny+(g.sTL[2]-ray.origin.z)*nz)/den;
        if(t<0)return null;
        double punch=g.number("ToolPunchThroughDistance");
        if(punch>0&&t>punch)return null;
        double hx=ray.origin.x+ray.direction.x*t-g.sTL[0];
        double hy=ray.origin.y+ray.direction.y*t-g.sTL[1];
        double hz=ray.origin.z+ray.direction.z*t-g.sTL[2];
        double uu=g.sU[0]*g.sU[0]+g.sU[1]*g.sU[1]+g.sU[2]*g.sU[2];
        double vv=g.sV[0]*g.sV[0]+g.sV[1]*g.sV[1]+g.sV[2]*g.sV[2];
        if(uu<1e-12||vv<1e-12)return null;
        double u=(hx*g.sU[0]+hy*g.sU[1]+hz*g.sU[2])/uu;
        double v=(hx*g.sV[0]+hy*g.sV[1]+hz*g.sV[2])/vv;
        return new double[]{u*g.wW,v*g.wH,t};
    }

    public static double[] canvasPoint(RbxEnv e,GuiClasses.GuiInstance collector,double fx,double fy){
        if(!collector.wVisible)return null;
        if(collector.isA("BillboardGui")){
            double[] p=billboardPoint(collector,fx,fy);
            return p;
        }
        double[] p=surfacePoint(e,collector,fx,fy);
        if(p==null)return null;
        return new double[]{p[0],p[1]};
    }

    static boolean inCanvas(GuiClasses.GuiInstance g,double[] cv){
        return cv!=null&&cv[0]>=0&&cv[0]<g.wW&&cv[1]>=0&&cv[1]<g.wH;
    }

    static ArrayList<GuiClasses.GuiInstance> hitCollectors(RbxEnv e,double fx,double fy){
        ArrayList<GuiClasses.GuiInstance> hits=new ArrayList<>();
        for(GuiClasses.GuiInstance g:collectors(e)){
            if(g.destroyed()||!g.bool("Enabled")||!g.bool("Active")||!g.wVisible)continue;
            double[] cv=canvasPoint(e,g,fx,fy);
            if(inCanvas(g,cv))hits.add(g);
        }
        hits.sort((p,q)->Double.compare(p.wD,q.wD));
        return hits;
    }

    public static void under(RbxEnv e,double fx,double fy,ArrayList<GuiClasses.GuiInstance> out){
        for(GuiClasses.GuiInstance c:hitCollectors(e,fx,fy)){
            double[] cv=canvasPoint(e,c,fx,fy);
            e.guiActiveCanvas=true;
            ArrayList<GuiClasses.GuiInstance> order=orderOf(c);
            for(int i=order.size()-1;i>=0;i--){
                GuiClasses.GuiInstance g=order.get(i);
                if(!g.bool("Interactable"))continue;
                if(!GuiLayout.chainVisible(g))continue;
                if(GuiLayout.clippedOut(g,cv[0],cv[1]))continue;
                if(GuiLayout.contains(g,cv[0],cv[1])){out.add(g);e.guiCanvas.put(g,cv);}
            }
        }
    }

    public static void at(RbxEnv e,double fx,double fy,ArrayList<GuiClasses.GuiInstance> out){
        for(GuiClasses.GuiInstance c:hitCollectors(e,fx,fy)){
            double[] cv=canvasPoint(e,c,fx,fy);
            ArrayList<GuiClasses.GuiInstance> order=orderOf(c);
            for(int i=order.size()-1;i>=0;i--){
                GuiClasses.GuiInstance g=order.get(i);
                if(!GuiLayout.chainVisible(g))continue;
                if(GuiLayout.clippedOut(g,cv[0],cv[1]))continue;
                if(GuiLayout.contains(g,cv[0],cv[1])){out.add(g);e.guiCanvas.put(g,cv);}
            }
        }
    }

    public static GuiClasses.GuiInstance topInput(RbxEnv e,double fx,double fy,boolean wheel){
        for(GuiClasses.GuiInstance c:hitCollectors(e,fx,fy)){
            double[] cv=canvasPoint(e,c,fx,fy);
            ArrayList<GuiClasses.GuiInstance> order=orderOf(c);
            for(int i=order.size()-1;i>=0;i--){
                GuiClasses.GuiInstance g=order.get(i);
                if(!GuiLayout.chainVisible(g))continue;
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
                if(GuiLayout.clippedOut(g,cv[0],cv[1]))continue;
                if(GuiLayout.contains(g,cv[0],cv[1])){e.guiCanvas.put(g,cv);return g;}
            }
        }
        return null;
    }

    public static void canvasAt(RbxEnv e,GuiClasses.GuiInstance root,double cx,double cy,ArrayList<GuiClasses.GuiInstance> out){
        ArrayList<GuiClasses.GuiInstance> order=orderOf(root);
        for(int i=order.size()-1;i>=0;i--){
            GuiClasses.GuiInstance g=order.get(i);
            if(!GuiLayout.chainVisible(g))continue;
            if(GuiLayout.clippedOut(g,cx,cy))continue;
            if(GuiLayout.contains(g,cx,cy))out.add(g);
        }
    }
}
