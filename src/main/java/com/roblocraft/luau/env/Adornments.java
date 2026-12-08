package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

public final class Adornments {
    public record Visual(String kind,RbxCFrame frame,double x,double y,double z,RbxColor3 fill,double alpha,RbxColor3 outline,double outlineAlpha,double width,boolean top,String image,List<double[]> lines){}
    public record TextVisual(RbxCFrame frame,String text,double size,RbxColor3 color,boolean top){}
    static final String WIRE_STATE="$WireframeState";
    static final ClassDesc.Property WIRE_PROPERTY=new ClassDesc.Property(WIRE_STATE,"Table",(e,s)->s.gen.get(WIRE_STATE),(e,s,v)->{s.gen.put(WIRE_STATE,v);s.changed(WIRE_STATE);},null,false,true);
    final RbxEnv env;
    Instance hover,pressed;
    int hoverAxis,pressedAxis;
    double startValue,startRadius;
    Adornments(RbxEnv env){this.env=env;}
    static void register(RbxEnv e){
        ClassDesc base=e.cls("GuiBase3d");
        ApiCompat.property(e,base,"Visible","Primitive:bool","true",true,false);
        ApiCompat.property(e,base,"Transparency","Primitive:float","0",true,false);
        ApiCompat.property(e,base,"Color3","DataType:Color3","0.0509804, 0.411765, 0.67451",true,false);
        ClassDesc handle=e.cls("HandleAdornment");
        ApiCompat.property(e,handle,"CFrame","DataType:CFrame","0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1",true,false);
        ApiCompat.property(e,handle,"AlwaysOnTop","Primitive:bool","false",true,false);
        ApiCompat.property(e,handle,"SizeRelativeOffset","DataType:Vector3","0, 0, 0",true,false);
        ApiCompat.property(e,handle,"ZIndex","Primitive:int","-1",true,false);
        ApiCompat.property(e,e.cls("Handles"),"Faces","DataType:Faces","63",true,false);
        ApiCompat.property(e,e.cls("ArcHandles"),"Axes","DataType:Axes","7",true,false);
        ClassDesc wire=e.cls("WireframeHandleAdornment");
        wire.method("Clear",(env,s,a)->{s.gen.remove(WIRE_STATE);s.changed(WIRE_STATE);return 0;});
        wire.method("AddLine",(env,s,a)->{env.interactions.adornments.addLine(s,vec(a,1),vec(a,2));return 0;});
        for(String method:new String[]{"AddLines","AddPath"})wire.method(method,(env,s,a)->{
            if(!(a.required(1) instanceof LuaTable t))throw a.fail("Unable to cast value to Array");
            if(t.getn()>8192)throw a.fail("Too many wireframe points");
            for(int n=1;n<t.getn();n+=method.equals("AddLines")?2:1){Object av=t.getnum(n),bv=t.getnum(n+1);if(!(av instanceof LuaVector x)||!(bv instanceof LuaVector y))throw a.fail("Unable to cast value to Vector3");env.interactions.adornments.addLine(s,x,y);}
            return 0;
        });
        wire.method("AddText",(env,s,a)->{
            LuaVector p=vec(a,1);String text=a.string(2);double size=a.optNumber(3,14);
            LuaTable state=state(s),entry=new LuaTable(env.L,0,4);entry.setnum(env.L,1,p);entry.setnum(env.L,2,text);entry.setnum(env.L,3,size);entry.setnum(env.L,4,a.has(4)?a.get(4):color(s,"Color3").toLua());
            if(state.getn()>=2048)throw a.fail("Too many wireframe primitives");state.setnum(env.L,state.getn()+1,entry);s.changed(WIRE_STATE);return 0;
        });
    }
    static LuaVector vec(Args a,int n){Object v=a.required(n);if(!(v instanceof LuaVector p))throw a.fail("Unable to cast value to Vector3");return p;}
    static LuaTable state(Instance i){LuaTable t=new LuaTable(i.env.L,0,0);if(i.gen.get(WIRE_STATE) instanceof LuaTable old)for(int n=1;n<=old.getn();n++)t.setnum(i.env.L,n,old.getnum(n));i.gen.put(WIRE_STATE,t);return t;}
    void addLine(Instance i,LuaVector a,LuaVector b){LuaTable state=state(i);if(state.getn()>=2048)throw env.error("Too many wireframe primitives");LuaTable line=new LuaTable(env.L,0,2);line.setnum(env.L,1,a);line.setnum(env.L,2,b);state.setnum(env.L,state.getn()+1,line);i.changed(WIRE_STATE);}
    static RbxColor3 color(Instance i,String property){Object v=Interactions.value(i,property);return v instanceof RbxColor3 c?c:new RbxColor3(1,1,1);}
    static List<BasePart> parts(Instance target){ArrayList<BasePart> out=new ArrayList<>();if(target instanceof BasePart b)out.add(b);else if(target!=null){ArrayList<Instance> all=new ArrayList<>();target.descendants(all);for(Instance i:all)if(i instanceof BasePart b)out.add(b);}return out;}
    static Instance target(Instance i){return Interactions.ref(i,"Adornee");}
    static double[] size(Instance target){if(target instanceof BasePart b)return new double[]{b.sx,b.sy,b.sz};float[] bounds=target==null?null:ModelMethods.bounds(target);return bounds==null?new double[]{0,0,0}:new double[]{bounds[3]-bounds[0],bounds[4]-bounds[1],bounds[5]-bounds[2]};}
    static RbxCFrame frame(Instance i){Instance target=target(i);RbxCFrame f=DragInteractions.frame(target);if(i.isA("HandleAdornment")){Object offset=Interactions.value(i,"SizeRelativeOffset");double[] size=size(target);if(offset instanceof LuaVector v)f=f.mul(new RbxCFrame((float)(v.x*size[0]),(float)(v.y*size[1]),(float)(v.z*size[2])));Object cf=Interactions.value(i,"CFrame");if(cf instanceof RbxCFrame c)f=f.mul(c);}return f;}
    boolean local(Instance i){Instance pg=env.localPlayer==null?null:env.localPlayer.findFirstChild("PlayerGui",false);Instance core=env.game.findService("CoreGui");return pg!=null&&i.isDescendantOf(pg)||core!=null&&i.isDescendantOf(core);}
    boolean rendered(Instance i){return i.isDescendantOf(env.workspace())||local(i);}
    Visual visual(Instance i,String kind,RbxCFrame frame,double x,double y,double z,RbxColor3 fill,double alpha,RbxColor3 outline,double outlineAlpha,double width,List<double[]> lines){return new Visual(kind,frame,x,y,z,fill,alpha,outline,outlineAlpha,width,Interactions.bool(i,"AlwaysOnTop"),Interactions.text(i,"Image"),lines);}
    public List<Visual> visuals(){
        ArrayList<Visual> out=new ArrayList<>();ArrayList<Instance> all=new ArrayList<>(env.interactions.adornmentInstances);int highlights=0;
        for(Instance i:all){
            if(!rendered(i))continue;
            if(i.isA("Highlight")){
                if(highlights++>=31||!Interactions.bool(i,"Enabled"))continue;
                Instance target=Interactions.ref(i,"Adornee");if(target==null)target=i.parent();
                for(BasePart b:parts(target))if(b.isDescendantOf(env.workspace())&&b.transparency<1)out.add(new Visual(b.shape,b.cframe,b.sx,b.sy,b.sz,color(i,"FillColor"),1-Interactions.number(i,"FillTransparency"),color(i,"OutlineColor"),1-Interactions.number(i,"OutlineTransparency"),.035,"AlwaysOnTop".equals(Interactions.text(i,"DepthMode")),"",List.of()));
                continue;
            }
            if(!i.isA("GuiBase3d")||!Interactions.bool(i,"Visible")||target(i)==null||!target(i).isDescendantOf(env.workspace()))continue;
            RbxCFrame f=frame(i);double[] size=size(target(i));RbxColor3 color=color(i,"Color3");double alpha=1-Interactions.number(i,"Transparency");
            if(i.isA("SelectionBox")||i.isA("SelectionSphere")){if(i.isA("SelectionSphere")){double diameter=Math.max(size[0],Math.max(size[1],size[2]));size=new double[]{diameter,diameter,diameter};}out.add(visual(i,i.isA("SelectionBox")?"Block":"Ball",f,size[0],size[1],size[2],color(i,"SurfaceColor3"),1-Interactions.number(i,"SurfaceTransparency"),color,alpha,Math.max(.015,Interactions.number(i,"LineThickness")),List.of()));continue;}
            if(i.isA("Handles")||i.isA("ArcHandles")){handles(i,out);continue;}
            if(!i.isA("HandleAdornment"))continue;
            switch(i.className()){
                case "BoxHandleAdornment"->{LuaVector s=(LuaVector)Interactions.value(i,"Size");out.add(visual(i,"Block",f,s.x,s.y,s.z,color,alpha,color,0,.02,List.of()));}
                case "SphereHandleAdornment"->{double r=Interactions.number(i,"Radius")*2;out.add(visual(i,"Ball",f,r,r,r,color,alpha,color,0,.02,List.of()));}
                case "CylinderHandleAdornment","ConeHandleAdornment"->{double r=Interactions.number(i,"Radius");out.add(visual(i,i.isA("ConeHandleAdornment")?"Cone":"CylinderZ",f,r*2,r*2,Interactions.number(i,"Height"),color,alpha,color,0,Interactions.number(i,"Angle"),List.of()));}
                case "PyramidHandleAdornment"->out.add(visual(i,"Pyramid",f,Interactions.number(i,"Size"),Interactions.number(i,"Size"),Interactions.number(i,"Height"),color,alpha,color,0,Math.clamp(Interactions.number(i,"Sides"),3,64),List.of()));
                case "LineHandleAdornment"->out.add(visual(i,"Lines",f,0,0,0,color,0,color,alpha,Math.max(.01,Interactions.number(i,"Thickness")*.02),List.of(new double[]{0,0,0,0,0,-Interactions.number(i,"Length")})));
                case "ImageHandleAdornment"->{RbxVector2 s=(RbxVector2)Interactions.value(i,"Size");out.add(visual(i,"Image",f,s.x,s.y,0,color,alpha,color,0,.02,List.of()));}
                case "WireframeHandleAdornment"->{if(i.gen.get(WIRE_STATE) instanceof LuaTable t){ArrayList<double[]> lines=new ArrayList<>();LuaVector scale=(LuaVector)Interactions.value(i,"Scale");for(int n=1;n<=t.getn();n++)if(t.getnum(n) instanceof LuaTable l&&l.getnum(1) instanceof LuaVector a&&l.getnum(2) instanceof LuaVector b)lines.add(new double[]{a.x*scale.x,a.y*scale.y,a.z*scale.z,b.x*scale.x,b.y*scale.y,b.z*scale.z});out.add(visual(i,"Lines",f,0,0,0,color,0,color,alpha,Math.max(.01,Interactions.number(i,"Thickness")*.02),lines));}}
            }
        }
        return out;
    }
    public List<TextVisual> texts(){
        ArrayList<TextVisual> out=new ArrayList<>();ArrayList<Instance> all=new ArrayList<>(env.interactions.wireframes);
        for(Instance i:all)if(i.isA("WireframeHandleAdornment")&&rendered(i)&&Interactions.bool(i,"Visible")&&target(i)!=null&&i.gen.get(WIRE_STATE) instanceof LuaTable table){
            LuaVector scale=(LuaVector)Interactions.value(i,"Scale");
            for(int n=1;n<=table.getn();n++)if(table.getnum(n) instanceof LuaTable entry&&entry.getnum(1) instanceof LuaVector p&&entry.getnum(2) instanceof String text){Object raw=Wire.unwrap(entry.getnum(4));RbxColor3 color=raw instanceof RbxColor3 c?c:color(i,"Color3");double size=entry.getnum(3) instanceof Double d?d:14;out.add(new TextVisual(frame(i).mul(new RbxCFrame(p.x*scale.x,p.y*scale.y,p.z*scale.z)),text,size,color,Interactions.bool(i,"AlwaysOnTop")));}
        }
        return out;
    }
    static final String[] FACES={"Right","Top","Back","Left","Bottom","Front"},AXES={"X","Y","Z"};
    static final RbxColor3[] AXIS_COLORS={new RbxColor3(1,.2f,.2f),new RbxColor3(.2f,1,.2f),new RbxColor3(.2f,.4f,1)};
    static double[] handlePoint(Instance i,int face){double[] size=size(target(i));int axis=face%3;double sign=face<3?1:-1;double[] p={0,0,0};p[axis]=sign*(size[axis]*.5+.6);return p;}
    static double ringRadius(Instance i){double[] size=size(target(i));return Math.max(Math.max(size[0],size[1]),size[2])*.65+.6;}
    static int flags(Instance i,String property){Object v=Interactions.value(i,property);return RbxTypes.flagBits(v);}
    void handles(Instance i,List<Visual> out){
        boolean arc=i.isA("ArcHandles");int bits=flags(i,arc?"Axes":"Faces");RbxCFrame f=frame(i);
        for(int n=0;n<(arc?3:6);n++)if((bits&(1<<n))!=0){
            if(arc){ArrayList<double[]> lines=new ArrayList<>();double radius=ringRadius(i);for(int j=0;j<64;j++){double a=j*Math.PI*2/64,b=(j+1)*Math.PI*2/64;double[] p=ring(n,a,radius),q=ring(n,b,radius);lines.add(new double[]{p[0],p[1],p[2],q[0],q[1],q[2]});}out.add(visual(i,"Lines",f,0,0,0,AXIS_COLORS[n],0,AXIS_COLORS[n],1,.07,lines));}
            else{double[] p=handlePoint(i,n);RbxCFrame hf=f.mul(new RbxCFrame((float)p[0],(float)p[1],(float)p[2]));boolean movement=Interactions.text(i,"Style").equals("Movement");if(movement){LuaVector direction=new LuaVector((float)(n%3==0?(n<3?1:-1):0),(float)(n%3==1?(n<3?1:-1):0),(float)(n%3==2?(n<3?1:-1):0));hf=f.mul(RbxCFrame.lookAt(new LuaVector((float)p[0],(float)p[1],(float)p[2]),new LuaVector((float)p[0]+direction.x,(float)p[1]+direction.y,(float)p[2]+direction.z),n%3==1?new LuaVector(1,0,0):new LuaVector(0,1,0)));out.add(visual(i,"Lines",f,0,0,0,color(i,"Color3"),0,color(i,"Color3"),1,.07,List.of(new double[]{0,0,0,p[0],p[1],p[2]})));}out.add(visual(i,movement?"Cone":"Ball",hf,.4,.4,movement?.65:.4,color(i,"Color3"),1-Interactions.number(i,"Transparency"),color(i,"Color3"),0,.03,List.of()));}
        }
    }
    static double[] ring(int axis,double angle,double radius){double[] p=new double[3];p[(axis+1)%3]=Math.cos(angle)*radius;p[(axis+2)%3]=Math.sin(angle)*radius;return p;}
    void step(){
        if(env.interactions.steppingAdornments.isEmpty()&&hover==null&&pressed==null)return;
        if(env.currentCamera()==null)return;
        Instance next=null;int axis=0;double best=144;
        if(!GuiClasses.peekConsume(env,"MouseButton1","Begin",env.input.x,env.input.y)){
            ArrayList<Instance> all=new ArrayList<>(env.interactions.steppingAdornments);
            for(Instance i:all)if((i.isA("Handles")||i.isA("ArcHandles")||i.isA("HandleAdornment"))&&local(i)&&Interactions.bool(i,"Visible")&&target(i)!=null){
                boolean arc=i.isA("ArcHandles"),handles=i.isA("Handles");int bits=handles||arc?flags(i,arc?"Axes":"Faces"):1;
                for(int n=0;n<(arc?3:handles?6:1);n++)if((bits&(1<<n))!=0)for(int j=0;j<(arc?64:1);j++){
                    double[] p=arc?ring(n,j*Math.PI*2/64,ringRadius(i)):handles?handlePoint(i,n):new double[]{0,0,0};
                    var f=frame(i);float[] w=f.pointToWorld((float)p[0],(float)p[1],(float)p[2]);double[] screen=env.currentCamera().project(new LuaVector(w[0],w[1],w[2]));
                    double distance=(screen[0]-env.input.x)*(screen[0]-env.input.x)+(screen[1]-env.input.y)*(screen[1]-env.input.y);
                    if(screen[3]!=0&&distance<best){best=distance;next=i;axis=n;}
                }
            }
        }
        if(next!=hover||axis!=hoverAxis){if(hover!=null)event(hover,"MouseLeave",hoverAxis);hover=next;hoverAxis=axis;if(hover!=null)event(hover,"MouseEnter",axis);}
        if(pressed!=null){if(!env.interactions.steppingAdornments.contains(pressed)||!local(pressed)||pressed.destroyed()||!Interactions.bool(pressed,"Visible")){pressed=null;return;}drag();}
    }
    void event(Instance i,String name,int axis,Object... extra){if(i.isA("HandleAdornment")){Interactions.fire(i,name);return;}Object[] args=new Object[extra.length+1];args[0]=RbxEnumItem.get(i.isA("ArcHandles")?"Axis":"NormalId",i.isA("ArcHandles")?AXES[axis]:FACES[axis]).toLua();System.arraycopy(extra,0,args,1,extra.length);Interactions.fire(i,name,args);}
    double[] dragValue(Instance i,int axis){
        RbxCFrame f=frame(i);RbxRay r=env.currentCamera().viewportRay(env.input.x,env.input.y);float[] localOrigin=f.pointToObject(r.origin.x,r.origin.y,r.origin.z),localDirection=f.vectorToObject(r.direction.x,r.direction.y,r.direction.z);
        if(i.isA("ArcHandles")){double t=Math.abs(localDirection[axis])<1e-8?0:-localOrigin[axis]/localDirection[axis];double x=localOrigin[(axis+1)%3]+localDirection[(axis+1)%3]*t,y=localOrigin[(axis+2)%3]+localDirection[(axis+2)%3]*t;return new double[]{Math.atan2(y,x),Math.hypot(x,y)};}
        org.joml.Vector3d dir=new org.joml.Vector3d();dir.setComponent(axis%3,axis<3?1:-1);org.joml.Vector3d point=DragInteractions.line(new RbxRay(new LuaVector(localOrigin[0],localOrigin[1],localOrigin[2]),new LuaVector(localDirection[0],localDirection[1],localDirection[2])),new org.joml.Vector3d(),dir);return new double[]{point.dot(dir),0};
    }
    void drag(){if(pressed.isA("HandleAdornment"))return;double[] value=dragValue(pressed,pressedAxis);if(pressed.isA("ArcHandles")){double angle=Math.atan2(Math.sin(value[0]-startValue),Math.cos(value[0]-startValue));event(pressed,"MouseDrag",pressedAxis,angle,value[1]-startRadius);}else event(pressed,"MouseDrag",pressedAxis,value[0]-startValue);}
    void cancel(){if(pressed!=null){event(pressed,"MouseButton1Up",pressedAxis);pressed=null;}if(hover!=null){event(hover,"MouseLeave",hoverAxis);hover=null;}}
    boolean input(InputObject input,boolean processed){if(!"MouseButton1".equals(input.kind))return false;if("Begin".equals(input.state)&&!processed){step();if(hover!=null){pressed=hover;pressedAxis=hoverAxis;double[] value=dragValue(pressed,pressedAxis);startValue=value[0];startRadius=value[1];event(pressed,"MouseButton1Down",pressedAxis);return true;}}if(("End".equals(input.state)||"Cancel".equals(input.state))&&pressed!=null){event(pressed,"MouseButton1Up",pressedAxis);pressed=null;return true;}return pressed!=null;}
}
