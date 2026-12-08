package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

final class FxClasses {
    static final Map<String,Map<String,Object>> defaults=new HashMap<>();
    static final RbxColor3 WHITE=new RbxColor3(1,1,1);
    static ClassDesc add(RbxEnv e,String name,String parent,boolean creatable){return e.register(new ClassDesc(name,e.cls(parent),creatable,false,x->new FxInstance(x,x.cls(name))));}
    static FxInstance fx(Instance s){return (FxInstance)s;}
    static Object lua(Object v){
        if(v instanceof RbxCFrame x)return x.toLua();if(v instanceof RbxColor3 x)return x.toLua();if(v instanceof RbxVector2 x)return x.toLua();if(v instanceof RbxNumberRange x)return x.toLua();if(v instanceof RbxNumberSequence x)return x.toLua();if(v instanceof RbxColorSequence x)return x.toLua();if(v instanceof RbxEnumItem x)return x.toLua();return v;
    }
    static void prop(ClassDesc c,String name,String type,Object def,ClassDesc.Converter convert){
        defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>()).put(name,def);
        c.property(name,type,(e,s)->{Object v=fx(s).value(name);return v instanceof Instance i?i.userdata(e):lua(v);},(e,s,v)->fx(s).set(name,v),convert);
    }
    static void num(ClassDesc c,String name,double def,double min,double max){prop(c,name,"float",def,(e,p,v)->Math.clamp((Double)Conv.FLOAT.convert(e,p,v),min,max));}
    static void num(ClassDesc c,String name,double def){num(c,name,def,-Double.MAX_VALUE,Double.MAX_VALUE);}
    static void bool(ClassDesc c,String name,boolean def){prop(c,name,"bool",def,Conv.BOOL);}
    static void str(ClassDesc c,String name,String def){prop(c,name,"string",def,(e,p,v)->{String s=(String)Conv.STRING.convert(e,p,v);if(s.length()>1024)throw e.error("Unable to assign property %s. Content string is too long",p);return s;});}
    static void color(ClassDesc c,String name,RbxColor3 def){prop(c,name,"Color3",def,PartClasses.COLOR3);}
    static void en(ClassDesc c,String name,String type,String def){prop(c,name,type,RbxEnumItem.get(type,def),PartClasses.enumConv(type));}
    static ClassDesc.Converter typed(String name,java.util.function.Function<Object,Object> from){return(e,p,v)->{Object x=from.apply(v);if(x==null)throw Conv.bad(e,p,name,v);return x;};}
    static void range(ClassDesc c,String name,float min,float max){prop(c,name,"NumberRange",new RbxNumberRange(min,max),typed("NumberRange",RbxNumberRange::from));}
    static void sequence(ClassDesc c,String name,float def){prop(c,name,"NumberSequence",new RbxNumberSequence(def),typed("NumberSequence",RbxNumberSequence::from));}
    static void events(ClassDesc c,String... names){for(String n:names)c.event(n,s->s.event(n));}
    static void inheritDefaults(ClassDesc c){Map<String,Object> own=defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>());for(ClassDesc p=c.superclass;p!=null;p=p.superclass)defaults.getOrDefault(p.name,Map.of()).forEach(own::putIfAbsent);}

    static void register(RbxEnv e){
        attachment(e);
        ClassDesc sound=add(e,"Sound","Instance",true);
        str(sound,"SoundId","");num(sound,"Volume",.5,0,10);num(sound,"PlaybackSpeed",1,0,20);sound.alias("Pitch","PlaybackSpeed");bool(sound,"Looped",false);bool(sound,"PlayOnRemove",false);
        en(sound,"RollOffMode","RollOffMode","Inverse");num(sound,"RollOffMinDistance",10,0,Double.MAX_VALUE);num(sound,"RollOffMaxDistance",10000,0,Double.MAX_VALUE);sound.alias("EmitterSize","RollOffMinDistance").alias("MaxDistance","RollOffMaxDistance");
        prop(sound,"SoundGroup","SoundGroup",null,Conv.instance("SoundGroup"));
        sound.property("Playing","bool",(x,s)->fx(s).playing,(x,s,v)->{if((Boolean)v==fx(s).playing)return;if((Boolean)v)fx(s).playSound(false);else fx(s).stopSound(false);},Conv.BOOL)
            .readonly("IsPlaying","bool",(x,s)->fx(s).playing).readonly("IsPaused","bool",(x,s)->!fx(s).playing).readonly("IsLoaded","bool",(x,s)->fx(s).loaded)
            .readonly("TimeLength","double",(x,s)->fx(s).length).readonly("PlaybackLoudness","double",(x,s)->0.0)
            .property("TimePosition","double",(x,s)->fx(s).time,(x,s,v)->{fx(s).time=(Double)v;fx(s).revision++;s.changed("TimePosition");},Conv.NUMBER)
            .method("Play",(x,s,a)->{fx(s).playSound(false);return 0;}).method("Stop",(x,s,a)->{fx(s).stopSound(false);return 0;})
            .method("Pause",(x,s,a)->{fx(s).stopSound(true);return 0;}).method("Resume",(x,s,a)->{fx(s).playSound(true);return 0;});
        events(sound,"Played","Stopped","Paused","Resumed","Ended","Loaded","DidLoop");
        ClassDesc group=add(e,"SoundGroup","Instance",true);num(group,"Volume",.5,0,10);
        ClassDesc svc=e.register(new ClassDesc("SoundService",e.cls("Instance"),false,true,x->new FxInstance(x,x.cls("SoundService"))));
        svc.method("PlayLocalSound",(x,s,a)->{Instance i=a.instance(1);if(!i.isA("Sound"))throw a.fail("Unable to cast Instance to Sound");if(!x.client)throw a.fail("SoundService:PlayLocalSound only works on a client.");fx(i).playSound(false);return 0;})
            .method("SetListener",(x,s,a)->{a.need(1);RbxEnumItem t=RbxEnumItem.resolve(com.roblocraft.luau.env.types.RbxEnum.get("ListenerType"),a.get(1));if(t==null)throw a.fail("Unable to cast %s to ListenerType",RbxEnv.typeName(a.L,a.get(1)));if(!t.name.equals("Camera")&&a.get(2)==null)throw a.fail("SoundService:SetListener called with an incorrect argument.");s.gen.put("_ListenerType",t);s.gen.put("_ListenerValue",a.get(2));return 0;})
            .method("GetListener",(x,s,a)->{a.L.pushvalueRaw((s.gen.get("_ListenerType") instanceof RbxEnumItem t?t:RbxEnumItem.get("ListenerType","Camera")).toLua());a.L.pushvalueRaw(s.gen.get("_ListenerValue"));return 2;});
        bool(svc,"RespectFilteringEnabled",false);en(svc,"AmbientReverb","ReverbType","NoReverb");
        animations(e);
        ClassDesc decal=add(e,"Decal","Instance",true);str(decal,"Texture","");en(decal,"Face","NormalId","Front");color(decal,"Color3",WHITE);num(decal,"Transparency",0,0,1);prop(decal,"ZIndex","int",1.0,Conv.INT);
        ClassDesc texture=add(e,"Texture","Decal",true);num(texture,"StudsPerTileU",2,.001,Double.MAX_VALUE);num(texture,"StudsPerTileV",2,.001,Double.MAX_VALUE);num(texture,"OffsetStudsU",0);num(texture,"OffsetStudsV",0);inheritDefaults(texture);
        ClassDesc emitter=add(e,"ParticleEmitter","Instance",true);bool(emitter,"Enabled",true);str(emitter,"Texture","rbxasset://textures/particles/sparkles_main.dds");num(emitter,"Rate",20,0,10000);range(emitter,"Lifetime",5,10);range(emitter,"Speed",5,5);
        prop(emitter,"SpreadAngle","Vector2",RbxVector2.ZERO,typed("Vector2",RbxVector2::from));range(emitter,"Rotation",0,0);range(emitter,"RotSpeed",0,0);prop(emitter,"Acceleration","Vector3",new LuaVector(0,0,0),Conv.VECTOR3);num(emitter,"Drag",0,0,Double.MAX_VALUE);
        en(emitter,"EmissionDirection","NormalId","Top");en(emitter,"Shape","ParticleEmitterShape","Box");en(emitter,"ShapeInOut","ParticleEmitterShapeInOut","Outward");en(emitter,"ShapeStyle","ParticleEmitterShapeStyle","Volume");
        prop(emitter,"Color","ColorSequence",new RbxColorSequence(WHITE),typed("ColorSequence",RbxColorSequence::from));sequence(emitter,"Size",1);sequence(emitter,"Transparency",0);num(emitter,"ZOffset",0);num(emitter,"LightEmission",0,0,1);num(emitter,"LightInfluence",0,0,1);bool(emitter,"LockedToPart",false);num(emitter,"VelocityInheritance",0);
        en(emitter,"Orientation","ParticleOrientation","FacingCamera");num(emitter,"TimeScale",1,0,1);sequence(emitter,"Squash",0);en(emitter,"FlipbookLayout","ParticleFlipbookLayout","None");en(emitter,"FlipbookMode","ParticleFlipbookMode","Loop");range(emitter,"FlipbookFramerate",1,1);num(emitter,"Brightness",1,0,10000);
        emitter.method("Emit",(x,s,a)->{fx(s).burst=Math.min(10000,fx(s).burst+Math.clamp((int)a.optNumber(1,16),0,10000));return 0;}).method("Clear",(x,s,a)->{fx(s).clearSerial++;fx(s).burst=0;return 0;});
        emitter.property("VelocitySpread","float",(x,s)->{Object v=s.gen.get("VelocitySpread");return v==null?0.0:ApiCompat.single(v);},(x,s,v)->{s.gen.put("VelocitySpread",v);s.changed("VelocitySpread");},Conv.NUMBER);
        ClassDesc fire=add(e,"Fire","Instance",true);num(fire,"Size",5,0,30);num(fire,"Heat",9,-25,25);color(fire,"Color",new RbxColor3(236/255f,139/255f,70/255f));color(fire,"SecondaryColor",new RbxColor3(139/255f,80/255f,55/255f));bool(fire,"Enabled",true);num(fire,"TimeScale",1,0,1);
        ClassDesc smoke=add(e,"Smoke","Instance",true);color(smoke,"Color",WHITE);num(smoke,"Opacity",.5,0,1);num(smoke,"RiseVelocity",1,-25,25);num(smoke,"Size",1,.1,100);bool(smoke,"Enabled",true);num(smoke,"TimeScale",1,0,1);
        ClassDesc sparkles=add(e,"Sparkles","Instance",true);color(sparkles,"SparkleColor",new RbxColor3(144/255f,25/255f,1));bool(sparkles,"Enabled",true);num(sparkles,"TimeScale",1,0,1);
        ClassDesc light=add(e,"Light","Instance",false);num(light,"Brightness",1,0,10000);color(light,"Color",WHITE);num(light,"Range",8,0,60);bool(light,"Shadows",false);bool(light,"Enabled",true);
        for(String name:new String[]{"PointLight","SpotLight","SurfaceLight"}){ClassDesc c=add(e,name,"Light",true);if(!name.equals("PointLight")){num(c,"Angle",90,0,180);en(c,"Face","NormalId","Front");}defaults.computeIfAbsent(c.name,k->new LinkedHashMap<>()).put("Range",name.equals("PointLight")?8.0:16.0);inheritDefaults(c);}
    }

    static void attachment(RbxEnv e){
        ClassDesc c=add(e,"Attachment","Instance",true);bool(c,"Visible",false);
        c.property("CFrame","CFrame",(x,s)->fx(s).frame.toLua(),(x,s,v)->frame(fx(s),(RbxCFrame)v),PartClasses.CFRAME)
            .property("Position","Vector3",(x,s)->new LuaVector(fx(s).frame.x,fx(s).frame.y,fx(s).frame.z),(x,s,v)->{LuaVector p=(LuaVector)v;frame(fx(s),PartClasses.withPosition(fx(s).frame,p.x,p.y,p.z));},Conv.VECTOR3)
            .property("Orientation","Vector3",(x,s)->orientation(fx(s).frame),(x,s,v)->{LuaVector o=(LuaVector)v;RbxCFrame f=fx(s).frame;frame(fx(s),PartClasses.fromOrientation(f.x,f.y,f.z,o.x,o.y,o.z));},Conv.VECTOR3)
            .property("Axis","Vector3",(x,s)->axis(fx(s).frame,false),(x,s,v)->axes(fx(s),(LuaVector)v,null),Conv.VECTOR3)
            .property("SecondaryAxis","Vector3",(x,s)->axis(fx(s).frame,true),(x,s,v)->axes(fx(s),null,(LuaVector)v),Conv.VECTOR3)
            .derived("WorldCFrame","CFrame",(x,s)->fx(s).worldFrame().toLua(),(x,s,v)->{BasePart b=fx(s).part();frame(fx(s),b==null?(RbxCFrame)v:b.cframe.inverse().mul((RbxCFrame)v));},PartClasses.CFRAME)
            .derived("WorldPosition","Vector3",(x,s)->{RbxCFrame f=fx(s).worldFrame();return new LuaVector(f.x,f.y,f.z);},(x,s,v)->{LuaVector p=(LuaVector)v;RbxCFrame w=PartClasses.withPosition(fx(s).worldFrame(),p.x,p.y,p.z);BasePart b=fx(s).part();frame(fx(s),b==null?w:b.cframe.inverse().mul(w));},Conv.VECTOR3)
            .derived("WorldOrientation","Vector3",(x,s)->orientation(fx(s).worldFrame()),(x,s,v)->{LuaVector o=(LuaVector)v;RbxCFrame w=fx(s).worldFrame();worldFrame(fx(s),PartClasses.fromOrientation(w.x,w.y,w.z,o.x,o.y,o.z));},Conv.VECTOR3)
            .derived("WorldAxis","Vector3",(x,s)->axis(fx(s).worldFrame(),false),(x,s,v)->axes(fx(s),localAxis(fx(s),(LuaVector)v),null),Conv.VECTOR3)
            .derived("WorldSecondaryAxis","Vector3",(x,s)->axis(fx(s).worldFrame(),true),(x,s,v)->axes(fx(s),null,localAxis(fx(s),(LuaVector)v)),Conv.VECTOR3)
            .property("Rotation","Vector3",(x,s)->{float[] o=PartClasses.toEulerXYZ(fx(s).frame);return new LuaVector(o[0],o[1],o[2]);},(x,s,v)->{LuaVector o=(LuaVector)v;RbxCFrame f=fx(s).frame;frame(fx(s),PartClasses.fromEulerXYZ(f.x,f.y,f.z,o.x,o.y,o.z));},Conv.VECTOR3)
            .readonly("WorldRotation","Vector3",(x,s)->{float[] o=PartClasses.toEulerXYZ(fx(s).worldFrame());return new LuaVector(o[0],o[1],o[2]);})
            .method("GetAxis",(x,s,a)->a.push(axis(fx(s).frame,false)))
            .method("GetSecondaryAxis",(x,s,a)->a.push(axis(fx(s).frame,true)))
            .method("SetAxis",(x,s,a)->{axes(fx(s),(LuaVector)Conv.VECTOR3.convert(x,"axis",a.get(1)),null);return 0;})
            .method("SetSecondaryAxis",(x,s,a)->{axes(fx(s),null,(LuaVector)Conv.VECTOR3.convert(x,"axis",a.get(1)));return 0;});
    }
    static void worldFrame(FxInstance f,RbxCFrame w){BasePart b=f.part();frame(f,b==null?w:b.cframe.inverse().mul(w));}
    static LuaVector localAxis(FxInstance f,LuaVector world){BasePart b=f.part();if(b==null)return world;float[] o=b.cframe.vectorToObject(world.x,world.y,world.z);return new LuaVector(o[0],o[1],o[2]);}
    static Object orientation(RbxCFrame c){float[] o=PartClasses.toOrientation(c);return new LuaVector(o[0],o[1],o[2]);}
    static LuaVector axis(RbxCFrame c,boolean secondary){return secondary?new LuaVector(c.r01,c.r11,c.r21):new LuaVector(c.r00,c.r10,c.r20);}
    static void frame(FxInstance f,RbxCFrame c){if(!BasePart.finite(c))return;f.frame=c;f.revision++;for(String n:new String[]{"CFrame","Position","Orientation","Axis","SecondaryAxis","WorldCFrame","WorldPosition","WorldOrientation","WorldAxis","WorldSecondaryAxis"})f.changed(n);}
    static void axes(FxInstance f,LuaVector first,LuaVector second){
        LuaVector a=first==null?axis(f.frame,false):first,b=second==null?axis(f.frame,true):second;
        var x=new org.joml.Vector3f(a.x,a.y,a.z);var y=new org.joml.Vector3f(b.x,b.y,b.z);if(x.lengthSquared()<1e-9||y.lengthSquared()<1e-9)return;x.normalize();y.fma(-x.dot(y),x);if(y.lengthSquared()<1e-9)y.set(Math.abs(x.y)<.9?new org.joml.Vector3f(0,1,0):new org.joml.Vector3f(0,0,1)).fma(-x.dot(y),x);y.normalize();var z=new org.joml.Vector3f(x).cross(y);RbxCFrame c=f.frame;frame(f,new RbxCFrame(c.x,c.y,c.z,x.x,y.x,z.x,x.y,y.y,z.y,x.z,y.z,z.z));
    }

    static FxInstance animator(Instance s){
        for(Instance c:s.children)if(c.isA("Animator"))return fx(c);
        FxInstance f=(FxInstance)s.env.create("Animator");f.setParent(s);return f;
    }
    static int load(RbxEnv e,Instance s,Args a){
        Instance i=a.instance(1);if(!i.isA("Animation"))throw a.fail("Unable to cast Instance to Animation");if(fx(i).text("AnimationId").isEmpty())throw a.fail("LoadAnimation requires the asset id to not be empty");FxInstance animator=s.isA("Animator")?fx(s):animator(s);
        if(animator.tracks.size()>=256){e.output.warn("AnimationTrack limit of 256 tracks for one animator exceeded, new animations will not be played.",e.currentScript());return a.pushInstance(null);}
        FxInstance t=(FxInstance)e.create("AnimationTrack");t.name=i.name();t.animation=fx(i);t.animator=animator;animator.tracks.add(t);EmbeddedAnimations.load(t);e.host.loadAnimation(t);return a.pushInstance(t);
    }
    static int playing(RbxEnv e,Instance s,Args a){FxInstance f=s.isA("Animator")?fx(s):animator(s);ArrayList<Instance> out=new ArrayList<>();for(FxInstance t:f.tracks)if(t.playing)out.add(t);return Classes.pushList(e,a,out);}
    static void animations(RbxEnv e){
        ClassDesc animation=add(e,"Animation","Instance",true);str(animation,"AnimationId","");
        ClassDesc animator=add(e,"Animator","Instance",true);animator.method("LoadAnimation",FxClasses::load).method("GetPlayingAnimationTracks",FxClasses::playing).method("ApplyJointVelocities",(x,s,a)->0);events(animator,"AnimationPlayed");
        add(e,"AnimationController","Instance",true).method("LoadAnimation",FxClasses::load).method("GetPlayingAnimationTracks",FxClasses::playing);
        e.cls("Humanoid").method("LoadAnimation",FxClasses::load).method("GetPlayingAnimationTracks",FxClasses::playing);
        ClassDesc t=add(e,"AnimationTrack","Instance",false);bool(t,"Looped",false);en(t,"Priority","AnimationPriority","Core");defaults.get("AnimationTrack").put("Speed",1.0);
        t.readonly("Animation","Animation",(x,s)->Classes.ud(x,fx(s).animation)).readonly("IsPlaying","bool",(x,s)->fx(s).playing).readonly("Length","float",(x,s)->fx(s).length)
            .readonly("Speed","float",(x,s)->fx(s).values.getOrDefault("Speed",1.0)).readonly("WeightCurrent","float",(x,s)->fx(s).weight).readonly("WeightTarget","float",(x,s)->fx(s).targetWeight)
            .property("TimePosition","float",(x,s)->fx(s).time,(x,s,v)->{fx(s).time=Math.max(0,(Double)v);fx(s).revision++;s.changed("TimePosition");},Conv.FLOAT)
            .method("Play",(x,s,a)->{fx(s).playTrack(a.optNumber(1,.1),a.optNumber(2,1),a.optNumber(3,1));return 0;})
            .method("Stop",(x,s,a)->{fx(s).stopTrack(a.optNumber(1,.1));return 0;})
            .method("AdjustSpeed",(x,s,a)->{fx(s).set("Speed",a.optNumber(1,1));return 0;})
            .method("AdjustWeight",(x,s,a)->{FxInstance f=fx(s);f.targetWeight=Math.max(0,a.optNumber(1,1));double fade=a.optNumber(2,.1);f.fadeRate=fade<=0?Double.POSITIVE_INFINITY:Math.abs(f.targetWeight-f.weight)/fade;f.revision++;s.changed("WeightTarget");return 0;})
            .method("GetMarkerReachedSignal",(x,s,a)->a.push(fx(s).markers.computeIfAbsent(a.string(1),n->new RbxSignal(x,n)).userdata()))
            .method("GetTimeOfKeyframe",(x,s,a)->{String n=a.string(1);for(FxRuntime.Cue c:fx(s).cues)if(!c.marker()&&c.name().equals(n))return a.push(c.time());throw a.fail("Keyframe '%s' not found in Animation.",n);});events(t,"Stopped","Ended","DidLoop","KeyframeReached");
    }
}
