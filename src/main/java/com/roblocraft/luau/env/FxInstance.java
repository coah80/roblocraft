package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

public class FxInstance extends Instance {
    public final int fxId;
    public final Map<String,Object> values=new LinkedHashMap<>();
    public RbxCFrame frame=RbxCFrame.IDENTITY;
    public boolean playing,paused,loaded,stopping;
    public double time,length,weight,targetWeight=1,fadeRate;
    public int loops,revision,burst,clearSerial,playSerial;
    public FxInstance animation,animator;
    public boolean mirrored;
    public com.roblocraft.client.avatar.RigClip embeddedClip;
    public com.roblocraft.client.avatar.RigClip poseClip;
    public final List<FxInstance> tracks=new ArrayList<>();
    public List<FxRuntime.Cue> cues=List.of();
    RbxCFrame lastWorld,lastBase,lastLocal;
    public Object drawn;
    public int drawnRevision=-1;
    final Map<String,RbxSignal> markers=new HashMap<>();

    public final boolean attachmentKind,soundKind,trackKind;
    FxInstance(RbxEnv e,ClassDesc c){super(e,c);if(e.fx.instances.size()>=262144)throw e.error("Too many effect instances");attachmentKind=isA("Attachment");soundKind=isA("Sound");trackKind=isA("AnimationTrack");fxId=++e.fx.sequence;e.fx.instances.add(this);e.fx.version++;if(trackKind)e.fx.tracks.add(this);else if(soundKind)e.fx.sounds.add(this);else if(c.name.equals("PointLight")||c.name.equals("SpotLight")||c.name.equals("SurfaceLight"))e.fx.lights.add(this);}
    @Override protected int memorySize(){return 1536+(cues==null?0:cues.size()*96)+(tracks==null?0:tracks.size()*16);}
    public boolean timeline(double length,List<FxRuntime.Cue> cues){int extra=cues.size()*96;if(env.L.global.totalbytes+extra>RbxEnv.INSTANCE_LIMIT_BYTES){env.output.warn("Animation timeline memory limit reached",null);return false;}env.L.global.charge(extra);this.length=length;this.cues=cues;loaded=true;if(ud!=null)ud.len=memorySize();changed("Length");return true;}
    public Object value(String name){
        Object v=values.get(name);
        if(v!=null)return v;
        for(ClassDesc c=cls;c!=null;c=c.superclass){
            Map<String,Object> m=FxClasses.defaults.get(c.name);
            if(m!=null&&m.containsKey(name))return m.get(name);
        }
        return null;
    }
    public double number(String name){Object v=value(name);return v instanceof Number n?n.doubleValue():0;}
    public boolean bool(String name){return Boolean.TRUE.equals(value(name));}
    public String text(String name){Object v=value(name);return v instanceof RbxEnumItem i?i.name:v instanceof String s?s:"";}
    public void set(String name,Object v){Object old=value(name);values.put(name,v);if(Objects.equals(old,v))return;revision++;changed(name);if(isA("Sound")){if(name.equals("PlaybackSpeed"))changed("Pitch");if(name.equals("RollOffMinDistance"))changed("EmitterSize");if(name.equals("RollOffMaxDistance"))changed("MaxDistance");}if(name.equals("SoundId")){loaded=false;length=0;changed("IsLoaded");changed("TimeLength");env.host.loadSound(this);} }
    public BasePart part(){Instance p=parent;int depth=0;while(p instanceof FxInstance f&&f.attachmentKind&&depth++<128)p=f.parent;return p instanceof BasePart b?b:null;}
    public RbxCFrame worldFrame(){
        Instance p=parent;
        if(attachmentKind){
            RbxCFrame base;
            if(p instanceof BasePart b)base=b.cframe;
            else if(p instanceof FxInstance f&&f.attachmentKind)base=f.worldFrame();
            else {BasePart b=part();if(b==null)return frame;base=b.cframe;}
            if(lastWorld!=null&&lastBase==base&&lastLocal==frame)return lastWorld;
            lastBase=base;lastLocal=frame;return lastWorld=base.mul(frame);
        }
        if(p instanceof BasePart b)return b.cframe;
        if(p instanceof FxInstance f&&f.attachmentKind)return f.worldFrame();
        BasePart b=part();
        return b==null?RbxCFrame.IDENTITY:b.cframe;
    }
    public void soundLoaded(String id,double seconds){if(destroyed||!text("SoundId").equals(id)||!Double.isFinite(seconds)||seconds<=0)return;loaded=true;length=seconds;changed("IsLoaded");changed("TimeLength");event("Loaded").fire();}
    public void playSound(boolean resume){
        if(!playing&&env.fx.playingSounds()>=256){if(!env.fx.soundLimitWarned){env.fx.soundLimitWarned=true;com.roblocraft.Roblocraft.LOGGER.warn("Too many sounds playing");}return;}
        if(!resume){playSerial++;loops=0;}
        playing=true;paused=false;revision++;changed("Playing");changed("IsPlaying");changed("IsPaused");if(inDataModel())event(resume?"Resumed":"Played").fire();
        if(!loaded)env.host.loadSound(this);
    }
    public void stopSound(boolean pause){
        playing=false;paused=pause;if(!pause)time=0;revision++;changed("Playing");changed("IsPlaying");changed("IsPaused");changed("TimePosition");if(inDataModel())event(pause?"Paused":"Stopped").fire();
    }
    public void playTrack(double fade,double weight,double speed){
        playing=true;stopping=false;time=0;playSerial++;set("Speed",speed);targetWeight=Math.max(0,weight);this.weight=fade<=0?targetWeight:0;fadeRate=fade<=0?Double.POSITIVE_INFINITY:Math.abs(targetWeight-this.weight)/fade;revision++;
        changed("IsPlaying");changed("TimePosition");changed("WeightTarget");if(animator!=null)animator.event("AnimationPlayed").fire(this);
    }
    public void stopTrack(double fade){if(!playing&&!stopping)return;playing=false;stopping=true;targetWeight=0;fadeRate=fade<=0?Double.POSITIVE_INFINITY:weight/fade;revision++;changed("IsPlaying");changed("WeightTarget");event("Stopped").fire();if(fade<=0){weight=0;stopping=false;event("Ended").fire();}}
    @Override protected void copyPropertiesTo(Instance i){FxInstance f=(FxInstance)i;f.values.putAll(values);f.frame=frame;f.animation=animation;f.animator=animator;f.length=length;f.loaded=loaded;f.cues=cues;f.time=time;f.weight=weight;f.targetWeight=targetWeight;f.embeddedClip=embeddedClip;f.poseClip=poseClip;}
    @Override protected void remapReferences(Map<Instance,Instance> map){for(var en:new ArrayList<>(values.entrySet()))if(en.getValue() instanceof Instance i)values.put(en.getKey(),map.getOrDefault(i,i));}
    @Override protected void traceExtra(java.util.function.Consumer<Object> m){for(Object v:values.values())m.accept(v instanceof Instance i?i.userdata(env):v);if(animation!=null)m.accept(animation.userdata(env));if(animator!=null)m.accept(animator.userdata(env));for(FxInstance t:tracks)m.accept(t.userdata(env));for(RbxSignal s:markers.values())s.trace(m);}
    @Override public void setParent(Instance p){
        if(p!=null&&isA("Attachment")&&!env.muteSignals&&!env.applying&&!p.isA("BasePart")&&!p.isA("Terrain")&&!p.isA("Attachment"))throw env.error("Attachment must be parented to a BasePart or Attachment");
        if(p!=null&&isA("Decal")&&!env.muteSignals&&!env.applying&&!p.isA("BasePart"))throw env.error("%s must be parented to a BasePart",className());
        if(p!=null&&(isA("Light")||isA("Fire")||isA("Smoke")||isA("Sparkles"))&&!env.muteSignals&&!env.applying&&!p.isA("BasePart")&&!p.isA("Attachment"))throw env.error("%s must be parented to a BasePart or Attachment",className());
        if(p!=null&&isA("Animator")&&!env.muteSignals&&!env.applying&&!p.isA("Humanoid")&&!p.isA("AnimationController"))throw env.error("Animator must be parented to a Humanoid or AnimationController");
        if(p==null&&parent!=null&&isA("Sound")&&bool("PlayOnRemove"))env.host.playOnRemove(this);
        super.setParent(p);
    }
    @Override protected void onDestroyed(){playing=false;env.fx.instances.remove(this);env.fx.tracks.remove(this);env.fx.sounds.remove(this);env.fx.lights.remove(this);env.fx.version++;if(animator!=null)animator.tracks.remove(this);for(FxInstance t:new ArrayList<>(tracks))t.destroy();env.host.fxRemoved(this);}
}
