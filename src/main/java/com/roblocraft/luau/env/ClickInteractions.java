package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

final class ClickInteractions {
    final Interactions runtime;
    final RbxEnv env;
    Instance hover;
    final IdentityHashMap<Player,Instance> remoteHover=new IdentityHashMap<>();
    final IdentityHashMap<Instance,Instance> parents=new IdentityHashMap<>();
    final IdentityHashMap<Instance,LinkedHashSet<Instance>> owners=new IdentityHashMap<>();
    static final int CLICK=4, RIGHT=5, ENTER=6, LEAVE=7;
    ClickInteractions(Interactions runtime){this.runtime=runtime;env=runtime.env;}
    void membershipChanged(Instance detector,boolean present){
        Instance previous=parents.get(detector),next=present?detector.parent():null;
        if(previous==next)return;
        if(previous!=null){var detectors=owners.get(previous);detectors.remove(detector);if(detectors.isEmpty())owners.remove(previous);parents.remove(detector);}
        if(next!=null){parents.put(detector,next);owners.computeIfAbsent(next,k->new LinkedHashSet<>()).add(detector);}
    }
    BasePart pick(){
        Camera camera=env.currentCamera();
        if(camera==null)return null;
        RbxRay ray=camera.viewportRay(env.input.x,env.input.y);
        Mouse.Pick live=env.view==null?null:env.view.mouse();
        if(live!=null)return live.target instanceof BasePart b?b:null;
        Object character=env.localPlayer==null||env.localPlayer.character==null?null:env.localPlayer.character.userdata(env);
        RbxRaycastParams params=new RbxRaycastParams(new Object[]{character});
        LuaVector direction=new LuaVector(ray.direction.x*1000,ray.direction.y*1000,ray.direction.z*1000);
        var hit=env.queries.cast(QueryGeometry.point(ray.origin),direction,params,null,1000);
        return hit!=null&&Instance.from(hit.instance()) instanceof BasePart b?b:null;
    }
    boolean valid(Instance detector,Player p){
        if(detector==null||detector.destroyed()||!runtime.clickDetectors.contains(detector)||!detector.inWorld())return false;
        if(detector.isA("DragDetector")&&!Interactions.bool(detector,"Enabled"))return false;
        LuaVector pos=Interactions.playerPosition(p);
        if(pos==null)return false;
        Instance parent=detector.parent();
        double reach=Interactions.number(detector,"MaxActivationDistance");
        if(!(reach>=0))return false;
        if(parent instanceof BasePart b)return distanceSquared(b,pos)<=reach*reach;
        if(parent==null)return false;
        for(BasePart b:env.queries.candidates(new double[]{pos.x-reach,pos.y-reach,pos.z-reach,pos.x+reach,pos.y+reach,pos.z+reach}))
            if(b.isDescendantOf(parent)&&distanceSquared(b,pos)<=reach*reach)return true;
        return false;
    }
    static double distanceSquared(BasePart part,LuaVector pos){float[] local=part.cframe.pointToObject(pos.x,pos.y,pos.z);double x=Math.max(0,Math.abs(local[0])-part.sx*.5),y=Math.max(0,Math.abs(local[1])-part.sy*.5),z=Math.max(0,Math.abs(local[2])-part.sz*.5);return x*x+y*y+z*z;}
    Instance target(){
        if(runtime.clickDetectors.isEmpty())return null;
        if(GuiClasses.peekConsume(env,"MouseButton1","Begin",env.input.x,env.input.y))return null;
        BasePart picked=pick();
        for(Instance owner=picked;owner!=null&&owner!=env.workspace();owner=owner.parent()){
            var detectors=owners.get(owner);
            if(detectors!=null)for(Instance detector:detectors)if(valid(detector,env.localPlayer))return detector;
        }
        return null;
    }
    void step(){
        Instance next=target();
        if(next==hover)return;
        if(hover!=null)emit(hover,LEAVE);
        hover=next;
        if(next!=null)emit(next,ENTER);
    }
    void event(Instance target,int action,Player player){
        Interactions.fire(target,switch(action){case CLICK->"MouseClick";case RIGHT->"RightMouseClick";case ENTER->"MouseHoverEnter";default->"MouseHoverLeave";},player);
    }
    void emit(Instance target,int action){event(target,action,env.localPlayer);if(env.net!=null&&target.netId>0)env.net.interaction(target,action,new Object[0]);}
    boolean input(InputObject input,boolean processed){
        if(processed)return false;
        if(!"MouseButton1".equals(input.kind)&&!"MouseButton2".equals(input.kind))return false;
        if(!"Begin".equals(input.state))return hover!=null;
        step();
        if(hover==null)return false;
        emit(hover,"MouseButton1".equals(input.kind)?CLICK:RIGHT);
        return true;
    }
    boolean receive(Player player,Instance target,int action){
        if(action<CLICK||action>LEAVE||!target.isA("ClickDetector"))return false;
        if(action==LEAVE){if(remoteHover.remove(player)!=target)return false;}
        else if(!valid(target,player))return false;
        if(action==ENTER){if(remoteHover.get(player)==target)return false;remoteHover.put(player,target);}
        event(target,action,player);
        return true;
    }
    String cursor(){return hover==null?null:Interactions.text(hover,"CursorIcon");}
}
