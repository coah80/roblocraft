package com.roblocraft.luau.env;

import java.util.*;

public final class FxRuntime {
    boolean soundLimitWarned;
    public record Cue(double time,String name,String value,boolean marker) {}
    final RbxEnv env;
    int sequence;
    public final Set<FxInstance> instances=Collections.newSetFromMap(new WeakHashMap<>());
    public final Set<FxInstance> tracks=Collections.newSetFromMap(new WeakHashMap<>()),sounds=Collections.newSetFromMap(new WeakHashMap<>()),lights=Collections.newSetFromMap(new WeakHashMap<>());
    final Set<FxInstance> watchedAttachments=Collections.newSetFromMap(new WeakHashMap<>());
    private static final String[] WORLD_PROPS={"WorldCFrame","WorldPosition","WorldOrientation","WorldAxis","WorldSecondaryAxis"};
    int version;
    private List<FxInstance> ordered=List.of();
    private int orderedVersion=-1,orderedSize=-1;
    FxRuntime(RbxEnv e){env=e;}
    void watchAttachment(FxInstance f){if(f.attachmentKind&&!f.destroyed)watchedAttachments.add(f);}
    public List<FxInstance> ordered(){
        if(orderedVersion!=version||orderedSize!=instances.size()){List<FxInstance> list=new ArrayList<>(instances);list.sort(Comparator.comparingInt(f->f.fxId));ordered=list;orderedVersion=version;orderedSize=list.size();}
        return ordered;
    }
    public int playingSounds(){int n=0;for(FxInstance f:sounds)if(f.playing)n++;return n;}
    void roots(Collection<Object> out){for(FxInstance f:instances)if(f.playing||f.stopping)out.add(f.userdata(env));}
    void step(){
        if(!watchedAttachments.isEmpty()){
            for(FxInstance f:new ArrayList<>(watchedAttachments)){
                if(f.destroyed){watchedAttachments.remove(f);continue;}
                BasePart base=f.parent instanceof BasePart b?b:null;
                if(base==null||base.cframe!=f.lastBase||f.frame!=f.lastLocal||f.lastWorld==null){
                    var world=f.worldFrame();
                    if(f.lastWorld!=null&&!f.lastWorld.equals(world))for(String n:WORLD_PROPS)f.changed(n);
                    f.lastWorld=world;f.lastBase=base==null?null:base.cframe;f.lastLocal=f.frame;
                }
            }
        }
        if(!sounds.isEmpty()){
            for(FxInstance f:new ArrayList<>(sounds)){
                if(f.destroyed||!f.playing||!f.loaded||AudioGraph.ownsClock(f))continue;
                f.time+=Scheduler.FRAME*Math.max(0,f.number("PlaybackSpeed"));
                f.changed("TimePosition");
                if(f.length>0&&f.time>=f.length){
                    if(f.bool("Looped")){f.time%=f.length;f.loops++;f.event("DidLoop").fire(f.text("SoundId"),(double)f.loops);}
                    else{f.playing=false;f.time=0;f.changed("Playing");f.changed("IsPlaying");f.event("Ended").fire();}
                }
            }
        }
        if(!tracks.isEmpty()){
            for(FxInstance f:new ArrayList<>(tracks)){
                if(f.destroyed)continue;
                if(f.playing||f.stopping){
                    double delta=f.fadeRate*Scheduler.FRAME;
                    double oldWeight=f.weight;f.weight=f.weight<f.targetWeight?Math.min(f.targetWeight,f.weight+delta):Math.max(f.targetWeight,f.weight-delta);if(oldWeight!=f.weight)f.changed("WeightCurrent");
                    if(f.stopping&&f.weight<=0){f.stopping=false;f.event("Ended").fire();}
                }
                if(!f.playing||!f.loaded||f.length<=0)continue;
                double old=f.time,next=old+Scheduler.FRAME*f.number("Speed");
                if(next>=f.length){
                    fireCues(f,old,f.length);
                    if(f.bool("Looped")){f.time=next%f.length;f.event("DidLoop").fire();fireCues(f,-1e-9,f.time);}
                    else{f.time=f.length;f.stopTrack(.1);}
                }else if(next<0){
                    if(f.bool("Looped")){f.time=(next%f.length+f.length)%f.length;f.event("DidLoop").fire();}
                    else{f.time=0;f.stopTrack(.1);}
                }else{f.time=next;fireCues(f,old,next);}
                if(old!=f.time)f.changed("TimePosition");
            }
        }
        Visuals.step(env);
        AudioGraph.step(env);
    }
    void fireCues(FxInstance f,double old,double next){
        for(Cue c:f.cues)if(c.time()>old&&c.time()<=next){
            if(c.marker()){RbxSignal s=f.markers.get(c.name());if(s!=null)s.fire(c.value());}
            else f.event("KeyframeReached").fire(c.name());
        }
    }
}
