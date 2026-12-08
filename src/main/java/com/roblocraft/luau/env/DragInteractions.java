package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;
import org.joml.Vector3d;

final class DragInteractions {
    static final int START=8, CONTINUE=9, END=10;
    final Interactions runtime;
    final RbxEnv env;
    Drag active;
    GuiDrag gui;
    boolean writing;
    final IdentityHashMap<Instance,Drag> remote=new IdentityHashMap<>();
    record Constraint(int priority,RbxSignal.Connection connection) {}
    final IdentityHashMap<Instance,ArrayList<Constraint>> constraints=new IdentityHashMap<>();
    static final class Drag {
        Instance detector;
        Player player;
        RbxCFrame initial,reference,view;
        Vector3d first,axis,normal;
        BasePart clicked;
        boolean mode;
        RbxCFrame desired;
    }
    static final class GuiDrag {
        Instance detector;
        GuiClasses.GuiInstance parent;
        RbxUDim2 initial;
        double x,y,rotation,angle;
    }
    DragInteractions(Interactions runtime){this.runtime=runtime;env=runtime.env;}
    static Object[] call(RbxEnv e,Object fn,Object... args){
        if(fn==null)return new Object[0];
        Object[][] result={new Object[0]};
        LuaState t=e.scheduler.newThread(null);t.pushvalueRaw(fn);
        for(Object arg:args)t.pushvalueRaw(arg instanceof Instance i?i.userdata(e):arg);
        e.scheduler.onComplete(t,(thread,status)->{if(status==Lua.LUA_OK){Object[] out=new Object[thread.lua_gettop()];for(int i=0;i<out.length;i++)out[i]=thread.luaA_toobject(i+1);result[0]=out;}});
        e.scheduler.resume(t,args.length);
        return result[0];
    }
    static void register(RbxEnv e){
        for(String cls:new String[]{"DragDetector","UIDragDetector"}){
            ClassDesc c=e.cls(cls);
            c.method("SetDragStyleFunction",(env,s,a)->{s.gen.put("$dragFunction",function(a,1));return 0;});
            c.method("AddConstraintFunction",(env,s,a)->{
                int priority=(int)a.number(1);Object fn=function(a,2);
                var list=env.interactions.drags.constraints.computeIfAbsent(s,k->new ArrayList<>());
                list.removeIf(x->!x.connection.connected());
                if(list.size()>=64)throw a.fail("Too many constraint functions");
                var connection=s.event("$dragConstraints").connect(fn,false);
                list.add(new Constraint(priority,connection));list.sort(Comparator.comparingInt(Constraint::priority));
                return a.push(connection.userdata());
            });
        }
        for(String property:new String[]{"DragFrame","DragUDim2","DragRotation"}){
            ClassDesc owner=e.cls(property.equals("DragFrame")?"DragDetector":"UIDragDetector");
            ClassDesc.Property original=(ClassDesc.Property)owner.member(property);
            owner.property(property,original.type,original.getter,(env,s,v)->{
                Object previous=Interactions.value(s,property);
                original.setter.set(env,s,v);
                if(!env.applying&&!env.interactions.drags.writing)env.interactions.drags.propertyMotion(s,property,previous,v);
            },original.converter);
        }
        e.cls("DragDetector").method("SetPermissionPolicyFunction",(env,s,a)->{s.gen.put("$dragPermission",function(a,1));return 0;})
            .method("GetReferenceFrame",(env,s,a)->a.push(reference(s).toLua()))
            .method("RestartDrag",(env,s,a)->{env.interactions.drags.restart(s);return 0;});
        e.cls("UIDragDetector").method("GetReferencePosition",(env,s,a)->{
            Instance ref=Interactions.ref(s,"ReferenceUIInstance");
            Object p=ref instanceof GuiClasses.GuiInstance g?g.value("Position"):s.gen.get("$uiBasePosition");
            if(!(p instanceof RbxUDim2)&&s.parent() instanceof GuiClasses.GuiInstance g)p=g.value("Position");
            return a.push((p instanceof RbxUDim2 u?u:RbxUDim2.ZERO).toLua());
        }).method("GetReferenceRotation",(env,s,a)->{Instance ref=Interactions.ref(s,"ReferenceUIInstance");return a.push(ref!=null?Interactions.number(ref,"Rotation"):s.gen.get("$uiBaseRotation") instanceof Double r?r:Interactions.number(s.parent(),"Rotation"));});
    }
    void propertyMotion(Instance detector,String property,Object previous,Object value){
        if(property.equals("DragFrame")&&value instanceof RbxCFrame cf){Drag drag=new Drag();drag.detector=detector;drag.reference=reference(detector);detector.gen.putIfAbsent("$dragBase",drag.reference);drag.desired=drag.reference.mul(cf);respond(drag);return;}
        if(!(detector.parent() instanceof GuiClasses.GuiInstance g)||Interactions.text(detector,"ResponseStyle").startsWith("Custom"))return;
        if(property.equals("DragUDim2")&&value instanceof RbxUDim2 u){RbxUDim2 current=(RbxUDim2)g.value("Position"),old=previous instanceof RbxUDim2 p?p:RbxUDim2.ZERO;RbxUDim2 base=detector.gen.get("$uiBasePosition") instanceof RbxUDim2 p?p:subtract(current,old);detector.gen.put("$uiBasePosition",base);g.set("Position",add(base,u));}
        if(property.equals("DragRotation")&&value instanceof Double r){double base=detector.gen.get("$uiBaseRotation") instanceof Double p?p:g.number("Rotation")-(previous instanceof Double p?p:0);detector.gen.put("$uiBaseRotation",base);g.set("Rotation",base+r);}
    }
    static RbxUDim2 add(RbxUDim2 a,RbxUDim2 b){return new RbxUDim2(a.x.scale+b.x.scale,a.x.offset+b.x.offset,a.y.scale+b.y.scale,a.y.offset+b.y.offset);}
    static RbxUDim2 subtract(RbxUDim2 a,RbxUDim2 b){return new RbxUDim2(a.x.scale-b.x.scale,a.x.offset-b.x.offset,a.y.scale-b.y.scale,a.y.offset-b.y.offset);}
    void setMotion(Instance detector,String property,Object value){writing=true;try{Interactions.set(detector,property,value);}finally{writing=false;}}
    static Object function(Args a,int n){Object fn=a.required(n);if(!(fn instanceof Closure))throw a.fail("Unable to cast value to function");return fn;}
    static RbxCFrame frame(Instance i){if(i instanceof BasePart b)return b.cframe;if(i instanceof Model m)return ModelMethods.pivot(m);if(i instanceof FxInstance f&&f.isA("Attachment"))return f.worldFrame();return RbxCFrame.IDENTITY;}
    static RbxCFrame reference(Instance detector){Instance ref=Interactions.ref(detector,"ReferenceInstance");return ref instanceof BasePart||ref instanceof Model||ref instanceof FxInstance f&&f.isA("Attachment")?frame(ref):detector.gen.get("$dragBase") instanceof RbxCFrame base?base:frame(detector.parent());}
    static Vector3d vector(LuaVector v){return new Vector3d(v.x,v.y,v.z);}
    static LuaVector lua(Vector3d v){return new LuaVector((float)v.x,(float)v.y,(float)v.z);}
    static Vector3d plane(RbxRay ray,Vector3d point,Vector3d normal){Vector3d dir=vector(ray.direction);double d=dir.dot(normal);if(Math.abs(d)<1e-7)return null;return vector(ray.origin).add(dir.mul(new Vector3d(point).sub(vector(ray.origin)).dot(normal)/d));}
    static Vector3d line(RbxRay ray,Vector3d point,Vector3d axis){Vector3d dir=vector(ray.direction).normalize(),w=vector(ray.origin).sub(point);double b=axis.dot(dir),d=axis.dot(w),e=dir.dot(w),den=1-b*b;return new Vector3d(point).add(new Vector3d(axis).mul(Math.abs(den)<1e-7?0:(d-b*e)/den));}
    RbxRay ray(){return env.currentCamera().viewportRay(env.input.x,env.input.y);}
    boolean mode(Instance d){return Boolean.TRUE.equals(env.input.keys.get(Interactions.text(d,"KeyboardModeSwitchKeyCode")));}
    boolean allowed(Instance d,Player p,BasePart clicked){
        String policy=Interactions.text(d,"PermissionPolicy");
        if("Nobody".equals(policy))return false;
        if("Scriptable".equals(policy)){Object[] result=call(env,d.gen.get("$dragPermission"),p,clicked);return result.length>0&&Boolean.TRUE.equals(result[0]);}
        return true;
    }
    Object[] data(Instance detector,boolean start){
        Camera camera=env.currentCamera();RbxRay r=ray();
        return start?new Object[]{r.origin,r.direction,camera.cframe.toLua(),frame(runtime.clicks.pick()).toLua(),runtime.clicks.pick(),mode(detector)}:
            new Object[]{r.origin,r.direction,camera.cframe.toLua(),mode(detector)};
    }
    void event(Instance detector,int action,Player player,Object[] data){
        if(action==END){Interactions.fire(detector,"DragEnd",player);return;}
        if(data.length<(action==START?6:4)||!(data[0] instanceof LuaVector origin)||!(data[1] instanceof LuaVector dir))return;
        Object ray=new RbxRay(origin,dir).toLua();
        if(action==START)Interactions.fire(detector,"DragStart",player,ray,data[2],data[3],data[4],null,data[5]);
        else Interactions.fire(detector,"DragContinue",player,ray,data[2],null,data[3]);
    }
    Drag start(Instance d,Player player,Object[] data){
        if(data.length<6||!(data[0] instanceof LuaVector o)||!(data[1] instanceof LuaVector direction))return null;
        BasePart clicked=data[4] instanceof Instance i&&i instanceof BasePart b?b:Instance.from(data[4]) instanceof BasePart b?b:null;
        if(clicked==null||clicked!=d.parent()&&!clicked.isDescendantOf(d.parent())||!allowed(d,player,clicked))return null;
        RbxCFrame view=RbxCFrame.from(data[2]);if(view==null)return null;
        Drag drag=new Drag();drag.detector=d;drag.player=player;drag.initial=frame(d.parent());d.gen.put("$dragBase",drag.initial);drag.reference=reference(d);drag.view=view;drag.clicked=clicked;
        Object av=Interactions.value(d,"Axis");LuaVector axis=av instanceof LuaVector v?v:new LuaVector(0,1,0);
        float[] axisValues=drag.reference.vectorToWorld(axis.x,axis.y,axis.z);LuaVector worldAxis=new LuaVector(axisValues[0],axisValues[1],axisValues[2]);
        drag.axis=vector(worldAxis);if(drag.axis.lengthSquared()<1e-9)drag.axis.set(0,1,0);drag.axis.normalize();
        drag.normal=vector(view.lookVector());drag.mode=Boolean.TRUE.equals(data[5]);
        RbxRay ray=new RbxRay(o,direction);drag.first=motionPoint(drag,ray);if(drag.first==null)drag.first=vector(drag.initial.position());
        setMotion(d,"DragFrame",drag.reference.inverse().mul(drag.initial).toLua());
        return drag;
    }
    static String style(Drag drag){
        String style=Interactions.text(drag.detector,"DragStyle");
        return switch(style){case "TranslatePlaneOrLine"->drag.mode?"TranslateLine":"TranslatePlane";case "TranslateLineOrPlane"->drag.mode?"TranslatePlane":"TranslateLine";case "BestForDevice"->"TranslateViewPlane";default->style;};
    }
    static Vector3d motionPoint(Drag drag,RbxRay ray){Vector3d pivot=vector(drag.initial.position());String style=style(drag);if(style.equals("TranslateLine"))return line(ray,pivot,drag.axis);Vector3d point=plane(ray,pivot,style.equals("TranslateViewPlane")||style.equals("RotateTrackball")?drag.normal:drag.axis);if(point!=null&&style.equals("RotateTrackball")){double[] size=Adornments.size(drag.detector.parent());double radius=Math.max(.1,Math.max(size[0],Math.max(size[1],size[2]))*.5);Vector3d delta=new Vector3d(point).sub(pivot);double pull=Math.max(0,Interactions.number(drag.detector,"TrackballRadialPullFactor"));point.add(new Vector3d(drag.normal).mul(Math.sqrt(Math.max(0,radius*radius-delta.lengthSquared()))*pull));}return point;}
    RbxCFrame constrain(Instance d,RbxCFrame proposed){
        ArrayList<Constraint> list=constraints.get(d);if(list==null)return proposed;
        for(Constraint c:new ArrayList<>(list))if(c.connection.connected()){
            Object[] result=call(env,c.connection.fn,proposed.toLua());if(result.length>0){RbxCFrame frame=RbxCFrame.from(result[0]);if(frame!=null)proposed=frame;}
        }
        return proposed;
    }
    void move(Drag drag,Object[] data){
        if(data.length<4||!(data[0] instanceof LuaVector origin)||!(data[1] instanceof LuaVector direction))return;
        if(!Float.isFinite(origin.x)||!Float.isFinite(direction.x)||!Float.isFinite(direction.y)||!Float.isFinite(direction.z))return;
        RbxRay ray=new RbxRay(origin,direction);drag.mode=Boolean.TRUE.equals(data[3]);
        String style=style(drag);Vector3d point=motionPoint(drag,ray);RbxCFrame proposed=null;
        if(style.equals("Scriptable")){
            Object[] result=call(env,drag.detector.gen.get("$dragFunction"),ray.toLua());if(result.length>0)proposed=RbxCFrame.from(result[0]);
        }else if(point!=null){
            if(style.startsWith("Rotate")){
                Vector3d a=new Vector3d(drag.first).sub(vector(drag.initial.position())),b=new Vector3d(point).sub(vector(drag.initial.position()));
                Vector3d axis=new Vector3d(drag.axis);double angle;
                if(style.equals("RotateTrackball")){axis=a.cross(b,new Vector3d());if(axis.lengthSquared()<1e-9)return;axis.normalize();angle=Math.acos(Math.clamp(a.normalize().dot(b.normalize()),-1,1))*Interactions.number(drag.detector,"TrackballRollFactor");}
                else angle=Math.atan2(axis.dot(a.cross(b,new Vector3d())),a.dot(b));
                double min=Interactions.number(drag.detector,"MinDragAngle"),max=Interactions.number(drag.detector,"MaxDragAngle");
                if(min<max)angle=Math.toRadians(Math.clamp(Math.toDegrees(angle),min,max));
                proposed=RbxCFrame.fromAxisAngle(lua(axis),(float)angle).mul(drag.initial.rotation()).withPosition(drag.initial.x,drag.initial.y,drag.initial.z);
            }else{
                Vector3d delta=new Vector3d(point).sub(drag.first);float[] local=drag.reference.rotation().inverse().vectorToWorld((float)delta.x,(float)delta.y,(float)delta.z);
                LuaVector min=(LuaVector)Interactions.value(drag.detector,"MinDragTranslation"),max=(LuaVector)Interactions.value(drag.detector,"MaxDragTranslation");
                double[] lo={min.x,min.y,min.z},hi={max.x,max.y,max.z};for(int i=0;i<3;i++)if(lo[i]<hi[i])local[i]=(float)Math.clamp(local[i],lo[i],hi[i]);
                float[] wd=drag.reference.vectorToWorld(local[0],local[1],local[2]);proposed=drag.initial.withPosition(drag.initial.x+wd[0],drag.initial.y+wd[1],drag.initial.z+wd[2]);
            }
        }
        if(proposed==null||!BasePart.finite(proposed))return;
        proposed=drag.reference.mul(constrain(drag.detector,drag.reference.inverse().mul(proposed)));
        setMotion(drag.detector,"DragFrame",drag.reference.inverse().mul(proposed).toLua());
        drag.desired=proposed;
        respond(drag);
    }
    void respond(Drag drag){
        String response=Interactions.text(drag.detector,"ResponseStyle");if(response.equals("Custom")||drag.desired==null)return;
        Instance owner=drag.detector.parent();BasePart part=Interactions.part(owner);
        if(response.equals("Physical")&&part!=null&&!part.anchored){
            double gain=Math.clamp(Interactions.number(drag.detector,"Responsiveness"),0,100),force=Math.max(0,Interactions.number(drag.detector,"MaxForce"));
            Vector3d velocity=vector(drag.desired.position()).sub(vector(part.cframe.position())).mul(gain);
            double mass=Math.max(.001,PartClasses.mass(part)),limit=force/mass*Scheduler.FRAME;
            Vector3d delta=velocity.sub(vector(part.velocity));if(delta.length()>limit)delta.normalize().mul(limit);
            part.velocity=lua(vector(part.velocity).add(delta));part.changed("AssemblyLinearVelocity");env.host.partChanged(part,"AssemblyLinearVelocity");
            Object[] rotation=drag.desired.rotation().mul(part.cframe.rotation().inverse()).toAxisAngle();
            Vector3d angular=vector((LuaVector)rotation[0]).mul(((Number)rotation[1]).doubleValue()*gain);
            double torque=Math.max(0,Interactions.number(drag.detector,"MaxTorque")),inertia=Math.max(.001,mass*(part.sx*part.sx+part.sy*part.sy+part.sz*part.sz)/12);
            Vector3d ad=angular.sub(vector(part.angularVelocity));double alimit=torque/inertia*Scheduler.FRAME;if(ad.length()>alimit)ad.normalize().mul(alimit);
            part.angularVelocity=lua(vector(part.angularVelocity).add(ad));part.changed("AssemblyAngularVelocity");env.host.partChanged(part,"AssemblyAngularVelocity");
            return;
        }
        if(owner instanceof BasePart p)p.setCFrame(drag.desired);else if(owner instanceof Model m)ModelMethods.pivotTo(m,drag.desired);
    }
    void restart(Instance detector){if(active!=null&&active.detector==detector)active=start(detector,env.localPlayer,data(detector,true));}
    void emit(int action,Object[] data){
        event(active.detector,action,env.localPlayer,data);
        if(Interactions.bool(active.detector,"RunLocally")||env.net==null){if(action==CONTINUE)move(active,data);}
        else if(active.detector.netId>0)env.net.interaction(active.detector,action,data);
    }
    void cancel(){
        if(active!=null){emit(END,new Object[0]);active=null;}
        if(gui!=null){Interactions.fire(gui.detector,"DragEnd",new RbxVector2((float)env.input.x,(float)env.input.y).toLua());gui=null;}
    }
    void step(){
        constraints.keySet().removeIf(Instance::destroyed);
        if(active!=null){if(!Interactions.bool(active.detector,"Enabled")||!runtime.clicks.valid(active.detector,env.localPlayer))cancel();else emit(CONTINUE,data(active.detector,false));}
        for(var en:new ArrayList<>(remote.entrySet())){Drag d=en.getValue();if(!runtime.clicks.valid(d.detector,d.player)){event(d.detector,END,d.player,new Object[0]);remote.remove(en.getKey());}else respond(d);}
    }
    boolean input(InputObject input,boolean processed){
        boolean down="Begin".equals(input.state),up="End".equals(input.state)||"Cancel".equals(input.state);
        if("MouseButton1".equals(input.kind)){
            if(up&&(active!=null||gui!=null)){cancel();return true;}
            if(down){
                for(var g:GuiClasses.underAll(env,input.position.x,input.position.y)){
                    for(Instance c:g.children())if(c.isA("UIDragDetector")&&Interactions.bool(c,"Enabled")){gui=new GuiDrag();gui.detector=c;gui.parent=g;gui.initial=(RbxUDim2)g.value("Position");gui.rotation=g.number("Rotation");c.gen.put("$uiBasePosition",gui.initial);c.gen.put("$uiBaseRotation",gui.rotation);gui.x=input.position.x;gui.y=input.position.y;gui.angle=Math.atan2(gui.y-g.absY-g.absH/2,gui.x-g.absX-g.absW/2);Interactions.fire(c,"DragStart",new RbxVector2((float)gui.x,(float)gui.y).toLua());return true;}
                    if(g.isA("GuiButton"))break;
                }
                if(!processed){runtime.clicks.step();Instance d=runtime.clicks.hover;if(d!=null&&d.isA("DragDetector")){Object[] args=data(d,true);active=start(d,env.localPlayer,args);if(active!=null){emit(START,args);return true;}}}
            }
        }
        if("MouseMovement".equals(input.kind)&&gui!=null){guiMove(input.position.x,input.position.y);return true;}
        return "MouseMovement".equals(input.kind)&&(active!=null||gui!=null);
    }
    void guiMove(double x,double y){
        GuiDrag d=gui;GuiClasses.GuiInstance g=d.parent;Instance det=d.detector;
        if(g.destroyed()||!Interactions.bool(det,"Enabled")){cancel();return;}
        double dx=x-d.x,dy=y-d.y,rotation=d.rotation;
        GuiClasses.GuiInstance parent=g.parent() instanceof GuiClasses.GuiInstance p?p:null;
        double parentRotation=parent==null?0:parent.absRot,angle=Math.toRadians(-parentRotation);
        double rx=dx*Math.cos(angle)-dy*Math.sin(angle),ry=dx*Math.sin(angle)+dy*Math.cos(angle);dx=rx/Math.max(.001,parent==null?1:parent.uiScale);dy=ry/Math.max(.001,parent==null?1:parent.uiScale);
        String style=Interactions.text(det,"DragStyle");
        if(style.equals("TranslateLine")){RbxVector2 axis=(RbxVector2)Interactions.value(det,"DragAxis");Instance ref=Interactions.ref(det,"ReferenceUIInstance");double ar=Math.toRadians((ref instanceof GuiClasses.GuiInstance r?r.absRot:g.absRot)-parentRotation),ax=axis.x*Math.cos(ar)-axis.y*Math.sin(ar),ay=axis.x*Math.sin(ar)+axis.y*Math.cos(ar),norm=ax*ax+ay*ay,dot=norm<1e-9?0:(dx*ax+dy*ay)/norm;dx=ax*dot;dy=ay*dot;}
        if(style.equals("Rotate")){rotation+=Math.toDegrees(Math.atan2(y-g.absY-g.absH/2,x-g.absX-g.absW/2)-d.angle);dx=0;dy=0;}
        String response=Interactions.text(det,"ResponseStyle");
        double pw=g.parent() instanceof GuiClasses.GuiInstance p?p.absW:env.view.viewport().x,ph=g.parent() instanceof GuiClasses.GuiInstance p?p.absH:env.view.viewport().y;
        RbxUDim2 proposed=response.endsWith("Scale")?new RbxUDim2(d.initial.x.scale+(float)(dx/Math.max(1,pw)),d.initial.x.offset,d.initial.y.scale+(float)(dy/Math.max(1,ph)),d.initial.y.offset):new RbxUDim2(d.initial.x.scale,d.initial.x.offset+(int)dx,d.initial.y.scale,d.initial.y.offset+(int)dy);
        if(style.equals("Scriptable")){Object[] result=call(env,det.gen.get("$dragFunction"),new RbxVector2((float)x,(float)y).toLua());if(result.length==0||RbxUDim2.from(result[0])==null)return;GuiMotion motion=callbackResult(d,result,rotation);proposed=motion.position;rotation=motion.rotation;}
        double minAngle=Interactions.number(det,"MinDragAngle"),maxAngle=Interactions.number(det,"MaxDragAngle");if(minAngle<maxAngle)rotation=Math.clamp(rotation,minAngle,maxAngle);
        RbxUDim2 min=(RbxUDim2)Interactions.value(det,"MinDragTranslation"),max=(RbxUDim2)Interactions.value(det,"MaxDragTranslation");
        proposed=new RbxUDim2((float)clamp(proposed.x.scale,min.x.scale,max.x.scale),(int)clamp(proposed.x.offset,min.x.offset,max.x.offset),(float)clamp(proposed.y.scale,min.y.scale,max.y.scale),(int)clamp(proposed.y.offset,min.y.offset,max.y.offset));
        var list=constraints.get(det);if(list!=null)for(Constraint c:new ArrayList<>(list))if(c.connection.connected()){GuiMotion input=callbackInput(d,proposed,rotation);Object[] result=call(env,c.connection.fn,input.position.toLua(),input.rotation);if(result.length>0&&RbxUDim2.from(result[0])!=null){GuiMotion motion=callbackResult(d,result,rotation);proposed=motion.position;rotation=motion.rotation;}}
        Instance bounds=Interactions.ref(det,"BoundingUI");
        if(bounds instanceof GuiClasses.GuiInstance b){boolean contained=g.absX>=b.absX&&g.absY>=b.absY&&g.absX+g.absW<=b.absX+b.absW&&g.absY+g.absH<=b.absY+b.absH;boolean hit=Interactions.text(det,"BoundingBehavior").equals("HitPoint")||Interactions.text(det,"BoundingBehavior").equals("Automatic")&&!contained;double px=pw*proposed.x.scale+proposed.x.offset,py=ph*proposed.y.scale+proposed.y.offset;double baseX=g.absX-(pw*d.initial.x.scale+d.initial.x.offset),baseY=g.absY-(ph*d.initial.y.scale+d.initial.y.offset),hx=hit?d.x-g.absX:0,hy=hit?d.y-g.absY:0;double bx=Math.clamp(baseX+px+hx,b.absX,Math.max(b.absX,b.absX+b.absW-(hit?0:g.absW)))-hx,by=Math.clamp(baseY+py+hy,b.absY,Math.max(b.absY,b.absY+b.absH-(hit?0:g.absH)))-hy;proposed=new RbxUDim2(proposed.x.scale,proposed.x.offset+(int)(bx-baseX-px),proposed.y.scale,proposed.y.offset+(int)(by-baseY-py));}
        setMotion(det,"DragUDim2",subtract(proposed,d.initial).toLua());setMotion(det,"DragRotation",rotation-d.rotation);
        if(!response.startsWith("Custom")){g.set("Position",proposed);g.set("Rotation",rotation);}
        Interactions.fire(det,"DragContinue",new RbxVector2((float)x,(float)y).toLua());
    }
    static double clamp(double v,double min,double max){return min<max?Math.clamp(v,min,max):v;}
    record GuiMotion(RbxUDim2 position,double rotation){}
    GuiClasses.GuiInstance space(GuiDrag d,String kind){
        GuiClasses.GuiInstance parent=d.parent.parent() instanceof GuiClasses.GuiInstance p?p:null;
        if(kind.equals("LayerCollector"))return GuiWorld.collectorOf(d.parent);
        if(kind.equals("Reference")){Instance ref=Interactions.ref(d.detector,"ReferenceUIInstance");return ref instanceof GuiClasses.GuiInstance g?g:d.parent;}
        return parent;
    }
    double[] box(GuiClasses.GuiInstance g){return g==null?new double[]{0,0,env.view.viewport().x,env.view.viewport().y,0}:new double[]{g.absX,g.absY,g.absW,g.absH,g.absRot};}
    double[] inSpace(GuiDrag d,RbxUDim2 position,String kind){
        double[] parent=box(d.parent.parent() instanceof GuiClasses.GuiInstance p?p:null),target=box(space(d,kind));
        double px=position.x.scale*parent[2]+position.x.offset,py=position.y.scale*parent[3]+position.y.offset;
        double angle=Math.toRadians(parent[4]-target[4]);
        return new double[]{px*Math.cos(angle)-py*Math.sin(angle)+parent[0]-target[0],px*Math.sin(angle)+py*Math.cos(angle)+parent[1]-target[1]};
    }
    GuiMotion callbackInput(GuiDrag d,RbxUDim2 proposed,double rotation){
        String kind=Interactions.text(d.detector,"DragSpace");double[] p=inSpace(d,proposed,kind),initial=inSpace(d,d.initial,kind),target=box(space(d,kind));
        boolean relative=Interactions.text(d.detector,"DragRelativity").equals("Relative"),scale=Interactions.text(d.detector,"ResponseStyle").endsWith("Scale");
        if(relative){p[0]-=initial[0];p[1]-=initial[1];rotation-=d.rotation;}
        else rotation+=box(d.parent.parent() instanceof GuiClasses.GuiInstance g?g:null)[4]-target[4];
        RbxUDim2 result=scale?new RbxUDim2((float)(p[0]/Math.max(1,target[2])),0,(float)(p[1]/Math.max(1,target[3])),0):PromptUi.offset(p[0],p[1]);
        return new GuiMotion(result,rotation);
    }
    GuiMotion callbackResult(GuiDrag d,Object[] result,double fallbackRotation){
        String kind=Interactions.text(d.detector,"DragSpace"),relativity=Interactions.text(d.detector,"DragRelativity");
        if(result.length>2){RbxEnumItem item=RbxEnumItem.from(result[2]);if(item!=null&&item.enumName.equals("UIDragDetectorDragRelativity"))relativity=item.name;}
        if(result.length>3){RbxEnumItem item=RbxEnumItem.from(result[3]);if(item!=null&&item.enumName.equals("UIDragDetectorDragSpace"))kind=item.name;}
        RbxUDim2 proposed=RbxUDim2.from(result[0]);double[] target=box(space(d,kind)),parent=box(d.parent.parent() instanceof GuiClasses.GuiInstance p?p:null);
        double x=proposed.x.scale*target[2]+proposed.x.offset,y=proposed.y.scale*target[3]+proposed.y.offset;
        double rotation=result.length>1&&result[1] instanceof Double r?r:fallbackRotation;
        if(relativity.equals("Relative")){double[] base=inSpace(d,d.initial,kind);x+=base[0];y+=base[1];rotation+=d.rotation;}
        else rotation+=target[4]-parent[4];
        double angle=Math.toRadians(target[4]-parent[4]),px=x*Math.cos(angle)-y*Math.sin(angle)+target[0]-parent[0],py=x*Math.sin(angle)+y*Math.cos(angle)+target[1]-parent[1];
        boolean scale=Interactions.text(d.detector,"ResponseStyle").endsWith("Scale");
        RbxUDim2 finalPosition=scale?new RbxUDim2((float)(px/Math.max(1,parent[2])),0,(float)(py/Math.max(1,parent[3])),0):PromptUi.offset(px,py);
        return new GuiMotion(finalPosition,rotation);
    }
    String cursor(){
        if(active!=null){String icon=Interactions.text(active.detector,"ActivatedCursorIcon");return icon.isEmpty()?"rbxasset://textures/DragCursor.png":icon;}
        if(gui!=null){String icon=Interactions.text(gui.detector,"ActivatedCursorIcon");return icon.isEmpty()?"rbxasset://textures/DragCursor.png":icon;}
        for(var g:GuiClasses.underAll(env,env.input.x,env.input.y)){for(Instance d:g.children())if(d.isA("UIDragDetector")&&Interactions.bool(d,"Enabled"))return Interactions.text(d,"CursorIcon");if(g.isA("GuiButton"))break;}
        return null;
    }
    boolean receive(Player p,Instance target,int action,Object[] data){
        if(!target.isA("DragDetector")||Interactions.bool(target,"RunLocally"))return false;
        Drag d=remote.get(target);
        if(action==START){if(d!=null||!runtime.clicks.valid(target,p)||remote.size()>=128)return false;d=start(target,p,data);if(d==null)return false;remote.put(target,d);}
        else if(d==null||d.player!=p)return false;
        if(action==CONTINUE){if(!runtime.clicks.valid(target,p))return false;move(d,data);}
        if(action==END)remote.remove(target);
        event(target,action,p,data);return true;
    }
}
