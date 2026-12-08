package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayDeque;
import java.util.ArrayList;

public final class WorldEffects {
    final RbxEnv env;
    final ArrayDeque<Explosion> explosions=new ArrayDeque<>();
    WorldEffects(RbxEnv e){env=e;}
    public static boolean protectedCharacter(Instance model){if(!(model instanceof Model m))return false;for(Instance i:model.children)if(i instanceof ForceField&&!i.destroyed())return true;return false;}
    public static boolean visibleProtection(Instance model){if(model==null)return false;for(Instance i:model.children)if(i instanceof ForceField f&&f.visible&&!f.destroyed())return true;return false;}
    void step(){int count=Math.min(64,explosions.size());for(int i=0;i<count;i++){Explosion x=explosions.removeFirst();if(x.destroyed()||!x.inWorld())continue;detonate(x);}}
    void detonate(Explosion x){
        double[] bounds={x.position.x-x.radius,x.position.y-x.radius,x.position.z-x.radius,x.position.x+x.radius,x.position.y+x.radius,x.position.z+x.radius};
        for(BasePart b:env.queries.candidates(bounds)){
            if(b instanceof Terrain||b.destroyed())continue;
            double distance=QueryGeometry.distance(QueryGeometry.point(x.position),new QueryGeometry.Shape(b)).distance();
            if(distance>x.radius)continue;
            var signal=x.eventIfExists("Hit");if(signal!=null)signal.fire(b,distance);
            if(b.characterOwner!=null&&x.radius>0&&x.joints>0&&distance<=x.radius*x.joints&&!protectedCharacter(b.characterOwner.character)){
                Humanoid h=b.characterOwner.humanoid();if(h!=null)h.setHealth(0);
            }
        }
        env.host.explode(x.position,x.radius,x.pressure,x.joints,x.type,x.visible,x.timeScale);
        double lifetime=3-(x.radius>=1?1/x.radius:0);
        env.scheduler.addTimer(env.scheduler.gameTime()+lifetime,()->{if(!x.destroyed())x.setParent(null);});
    }
    static void register(RbxEnv env){
        ClassDesc inst=env.cls("Instance");
        ClassDesc ff=env.register(new ClassDesc("ForceField",inst,true,false,e->new ForceField(e,e.cls("ForceField"))));
        ff.property("Visible","bool",(e,s)->((ForceField)s).visible,(e,s,v)->{((ForceField)s).visible=(Boolean)v;s.changed("Visible");((ForceField)s).sync();},Conv.BOOL);
        ClassDesc ex=env.register(new ClassDesc("Explosion",inst,true,false,e->new Explosion(e,e.cls("Explosion"))));
        ex.property("Position","Vector3",(e,s)->((Explosion)s).position,(e,s,v)->{((Explosion)s).position=(LuaVector)v;s.changed("Position");},Conv.VECTOR3)
        .property("Visible","bool",(e,s)->((Explosion)s).visible,(e,s,v)->{((Explosion)s).visible=(Boolean)v;s.changed("Visible");},Conv.BOOL)
        .property("ExplosionType","ExplosionType",(e,s)->RbxEnumItem.get("ExplosionType",((Explosion)s).type).toLua(),(e,s,v)->{((Explosion)s).type=((RbxEnumItem)v).name;s.changed("ExplosionType");},PartClasses.enumConv("ExplosionType"))
        .event("Hit",s->s.event("Hit"));
        for(String p:new String[]{"BlastRadius","BlastPressure","DestroyJointRadiusPercent","TimeScale"})ex.property(p,"float",(e,s)->((Explosion)s).number(p),(e,s,v)->{((Explosion)s).number(p,(Double)v);s.changed(p);},Conv.FLOAT);
    }
}

final class ForceField extends Instance {
    boolean visible=true;
    ForceField(RbxEnv e,ClassDesc c){super(e,c);}
    @Override protected int memorySize(){return 512;}
    void sync(){if(parent instanceof Model m&&m.characterPlayer!=null&&m.characterPlayer.host!=null)m.characterPlayer.host.forceField(WorldEffects.protectedCharacter(m),WorldEffects.visibleProtection(m));}
    @Override public void setParent(Instance value){Instance old=parent;super.setParent(value);if(old instanceof Model m&&m.characterPlayer!=null&&m.characterPlayer.host!=null)m.characterPlayer.host.forceField(WorldEffects.protectedCharacter(m),WorldEffects.visibleProtection(m));sync();}
    @Override protected void onWorldChanged(boolean inWorld){sync();}
    @Override protected void onDestroyed(){sync();}
    @Override protected void copyPropertiesTo(Instance copy){((ForceField)copy).visible=visible;}
}

final class Explosion extends Instance {
    LuaVector position=new LuaVector(0,0,0);
    double radius=4,pressure=500000,joints=1,timeScale=1;
    String type="Craters";
    boolean visible=true,detonated;
    Explosion(RbxEnv e,ClassDesc c){super(e,c);}
    @Override protected int memorySize(){return 640;}
    @Override protected void onWorldChanged(boolean inWorld){if(inWorld&&!detonated){if(env.effects.explosions.size()>=4096)throw env.error("Too many pending explosions");detonated=true;env.effects.explosions.add(this);}}
    double number(String p){return switch(p){case "BlastRadius"->radius;case "BlastPressure"->pressure;case "DestroyJointRadiusPercent"->joints;default->timeScale;};}
    void number(String p,double v){switch(p){case "BlastRadius"->radius=Math.clamp(v,0,100);case "BlastPressure"->pressure=Math.max(0,v);case "DestroyJointRadiusPercent"->joints=Math.clamp(v,0,1);default->timeScale=Math.clamp(v,0,1);}}
    @Override protected void copyPropertiesTo(Instance copy){Explosion x=(Explosion)copy;x.position=position;x.radius=radius;x.pressure=pressure;x.joints=joints;x.timeScale=timeScale;x.type=type;x.visible=visible;}
}
