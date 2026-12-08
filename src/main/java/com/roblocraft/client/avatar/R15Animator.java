package com.roblocraft.client.avatar;

import com.roblocraft.client.avatar.AnimationSets.Entry;
import com.roblocraft.humanoid.HumanoidController.State;
import com.roblocraft.humanoid.HumanoidEvents;
import com.roblocraft.humanoid.RobloxConstants;
import com.roblocraft.humanoid.StateSample;
import java.util.*;

/** The R15 Animate LocalScript (humanoidAnimateR15): Humanoid events pick animation slots, a 0.1 s loop handles timed transitions and the tool swing, tracks fade, and walk cross-blends with run by speed. */
public final class R15Animator implements HumanoidEvents.Listener {
    private static final float EMOTE_FADE=.1f,TOOL_FADE=.1f,JUMP_TIME=.31f,FALL_FADE=.2f,POLL=.1f,PENDING_LIMIT=8;
    private record Pending(String slot,Entry entry,float age) {}
    private final Random random;
    private final Map<String,List<Entry>> owned;
    private final AnimationSets.ClipSource clips;
    private final float heightScale;
    private final AnimationTracks tracks=new AnimationTracks();
    public void scriptPlayer(java.util.UUID id){tracks.scriptPlayer(id);}
    public void scripted(boolean value){tracks.scripted(value);}
    private final HumanoidEvents events=new HumanoidEvents().add(this);
    private static final Map<String,String> LIMBS=Map.of("Head","Head","Torso","UpperTorso","Right Arm","RightUpperArm","Left Arm","LeftUpperArm","Right Leg","RightUpperLeg","Left Leg","LeftUpperLeg");
    private AnimationTracks.Track main,partner,tool,gear;
    private String gearKey="";
    private String slot="",toolSlot="",pose="Standing",toolAnim="None",pendingToolAnim,pendingToolRequest="";
    /** The slot the last playAnimation call asked for while none of its clips had finished loading, with that call's fade. */
    private String waiting="";
    private float waitingFade;
    /** currentlyPlayingEmote: an equipped emote asset is playing (the default emotes are told apart by their slot name). */
    private boolean custom;
    private long toolId=-1;
    private float currentAnimSpeed=1,jumpAnimTime,toolAnimTime,clock,lastPoll,lastTick,pendingToolSeconds,gearSpeed=1,gearTime;
    private String gearClip;
    private boolean held;
    private Pending pending;
    private Map<String,R6Rig.Pose> current=Map.of();
    private Map<String,R6Rig.Pose> pinned;

    public R15Animator(long seed,Map<String,List<Entry>> owned,AnimationSets.ClipSource clips,float heightScale){
        this.random=new Random(seed);this.owned=owned==null?Map.of():owned;this.clips=clips;this.heightScale=Math.max(.1f,heightScale);
        // Ask for the locomotion and tool clips up front so they are loaded (and cached on disk) before the first jump or sword swing needs them.
        for(String name:PREFETCH)for(var entry:entries(name))clips.clip(entry.id());
        play("idle",.1f);
    }
    private static final List<String> PREFETCH=List.of("idle","walk","run","jump","fall","climb","swim","swimidle","sit","toolnone","toolslash","toollunge");
    private List<Entry> entries(String slot){return AnimationSets.usable(owned,slot,clips);}
    /** The slot's animations whose clips are loaded: Roblox yields until LoadAnimation finishes, so a roll never lands on a clip that cannot play yet. */
    private List<Entry> loaded(String slot){return entries(slot).stream().filter(e->clips.clip(e.id())!=null).toList();}
    public Map<String,R6Rig.Pose> current(){return current;}
    /** The slot the main track currently plays, "" when nothing plays. */
    public String slot(){return main==null||main.stopping?"":slot;}
    public boolean emoting(){return custom||AnimationSets.CHAT_EMOTES.containsKey(slot());}
    /** Whether the Animate pose is Standing, the only pose emotes play from. */
    public boolean standing(){return pose.equals("Standing");}
    /** The clip of the main track (null when none plays) and its time, which the face animator reads FACS curves from. */
    public RigClip mainClip(){return main==null||main.stopping?null:main.clip;}
    public float mainTime(){return main==null?0:main.time;}

    /** Resolves /e style names (and variants) to the key every client replays identically, e.g. "dance2#1" or "asset:123". Null when unknown. */
    public String emoteKey(String name){
        if(name.startsWith("asset:"))return name;
        int hash=name.indexOf('#');String base=hash<0?name:name.substring(0,hash);
        if(!AnimationSets.CHAT_EMOTES.containsKey(base))return null;
        var list=entries(base);if(list.isEmpty())return null;
        if(hash>=0)return base+"#"+Math.clamp(parse(name.substring(hash+1)),0,list.size()-1);
        return base+"#"+list.indexOf(AnimationSets.roll(list,random));
    }
    private static int parse(String s){try{return Integer.parseInt(s);}catch(NumberFormatException e){return 0;}}
    public boolean playEmote(String key){
        Entry entry;String name;
        if(key.startsWith("asset:")){try{entry=new Entry(Long.parseLong(key.substring(6)),10);}catch(NumberFormatException e){return false;}name="emote";}
        else{
            String resolved=emoteKey(key);if(resolved==null)return false;int hash=resolved.indexOf('#');name=resolved.substring(0,hash);
            {var list=entries(name);entry=list.get(Math.min(Integer.parseInt(resolved.substring(hash+1)),list.size()-1));}
        }
        pending=new Pending(name,entry,0);tryPending(0);return true;
    }
    private void tryPending(float dt){
        if(pending==null)return;
        var next=new Pending(pending.slot,pending.entry,pending.age+dt);
        if(next.age>(clips.failed(next.entry.id())?PENDING_LIMIT:30f)){pending=null;return;}
        var clip=clips.clip(next.entry.id());
        if(clip==null){pending=clips.failed(next.entry.id())?null:next;return;}
        pending=null;startMain(next.slot,next.entry,EMOTE_FADE);
    }
    /** The sword script's toolanim StringValue; the loop reads it on its next pass. */
    public void playToolAnim(String name){
        pendingToolSeconds=0;
        if(name!=null&&name.startsWith("gear_")){pendingToolRequest=name;return;}
        if(name!=null&&name.equalsIgnoreCase("None")){pendingToolRequest="None";return;}
        pendingToolRequest=name!=null&&name.equalsIgnoreCase("Lunge")?"Lunge":"Slash";
    }
    public void playToolClip(String key,float seconds,float speed){
        if(key==null||key.isEmpty()||seconds<=0){pendingToolRequest="None";pendingToolSeconds=0;gearClip=null;return;}
        pendingToolRequest="Clip";pendingToolSeconds=seconds;gearClip=key;gearSpeed=speed;
    }
    public void playImported(String key,boolean on){
        if(!on){if(key.equals(slot)){custom=false;play("idle",.1f);}return;}
        if(key.equals(slot))return;
        var clip=AnimationLibrary.TRACKS.get(key);if(clip==null)return;
        if(main!=null)AnimationTracks.stop(main,.1f);
        main=tracks.play(clip,key,0,clip.priority,.1f);slot=key;
    }

    // ---- Humanoid events ----
    private boolean oneShot(){return emoting()&&main!=null&&(Boolean.FALSE.equals(AnimationSets.CHAT_EMOTES.get(slot()))||custom&&!main.clip.loop);}
    @Override public void running(float speed){
        if(oneShot()){pose=speed>.75f?"Running":"Standing";return;}
        boolean movedDuringEmote=custom&&!events.moving();
        float threshold=movedDuringEmote?(float)RobloxConstants.WALK_SPEED/heightScale:.75f;
        if(speed>threshold*heightScale){play("walk",.2f);speed(speed/16f);pose="Running";}
        else if(!AnimationSets.CHAT_EMOTES.containsKey(slot())&&!custom){play("idle",.2f);pose="Standing";}
    }
    @Override public void died(){pose="Dead";}
    @Override public void jumping(boolean active){if(oneShot())return;play("jump",.1f);jumpAnimTime=JUMP_TIME;pose="Jumping";}
    @Override public void climbing(float speed){play("climb",.1f);speed(speed/heightScale/5);pose="Climbing";}
    @Override public void gettingUp(boolean active){pose="GettingUp";}
    @Override public void freeFalling(boolean active){if(oneShot())return;if(jumpAnimTime<=0)play("fall",FALL_FADE);pose="FreeFall";}
    @Override public void fallingDown(boolean active){pose="FallingDown";}
    @Override public void seated(boolean active){pose="Seated";}
    @Override public void platformStanding(boolean active){pose="PlatformStanding";}
    @Override public void swimming(float speed){
        float s=speed/heightScale;
        if(s>1){play("swim",.4f);speed(s/10);pose="Swimming";}
        else{play("swimidle",.4f);pose="Standing";}
    }

    // ---- Animate's functions ----
    /** playAnimation: rolls the slot's weighted list and switches only when that picks a different animation. */
    private void play(String name,float fade){
        var entry=AnimationSets.roll(loaded(name),random);
        if(entry==null){
            // Roblox's playAnimation yields until LoadAnimation finishes, so a slot whose clips are still downloading starts the moment they arrive.
            if(!entries(name).isEmpty()){waiting=name;waitingFade=fade;}
            return;
        }
        waiting="";
        if(main!=null&&!main.stopping&&main.id==entry.id()&&slot.equals(name)){custom=false;return;}
        startMain(name,entry,fade);
    }
    private boolean startMain(String name,Entry entry,float fade){
        var clip=clips.clip(entry.id());if(clip==null)return false;
        waiting="";AnimationTracks.stop(main,fade);AnimationTracks.stop(partner,fade);partner=null;
        main=tracks.play(clip,name,entry.id(),name.equals("emote")||AnimationSets.CHAT_EMOTES.containsKey(name)?RigClip.ACTION:RigClip.CORE,fade);slot=name;currentAnimSpeed=1;custom=name.equals("emote");
        if(name.equals("walk"))startPartner(fade);
        return true;
    }
    private void startPartner(float fade){
        var entry=AnimationSets.roll(entries("run"),random);if(entry==null)return;var clip=clips.clip(entry.id());if(clip==null)return;
        partner=tracks.play(clip,"run",entry.id(),RigClip.CORE,fade);partner.time=main==null?0:main.time/Math.max(.01f,main.clip.length)*clip.length;
    }
    /** setAnimationSpeed: the walk slot cross-blends the walk and run tracks by speed (setRunSpeed), other slots just time-warp. */
    private void speed(float s){
        if(main==null)return;
        if(slot.equals("walk")){
            float run=s*1.25f/heightScale,walkWeight=.0001f,runWeight=.0001f,warp=1;
            if(run<=.5f){walkWeight=1;warp=run/.5f;}
            else if(run<1){float fade=(run-.5f)/.5f;walkWeight=1-fade;runWeight=fade;}
            else{warp=run;runWeight=1;}
            main.target=partner==null?1:walkWeight;main.rate=10;main.speed=warp;if(partner!=null){partner.target=runWeight;partner.rate=10;partner.speed=warp;}
            currentAnimSpeed=s;
        }else if(s!=currentAnimSpeed){currentAnimSpeed=s;main.speed=s;}
    }
    private String stopAllAnimations(){
        String old=slot;
        AnimationTracks.stop(main,.1f);AnimationTracks.stop(partner,.1f);main=partner=null;slot="";custom=false;waiting="";
        return old;
    }
    /** keyFrameReachedFunc("End"): one-shot emotes return to idle, everything else re-rolls its slot. */
    private void onEnd(){
        if(slot.equals("walk"))return;
        String repeat=slot;
        if(Boolean.FALSE.equals(AnimationSets.CHAT_EMOTES.get(repeat)))repeat="idle";
        if(custom){if(main.clip.loop)return;repeat="idle";custom=false;}
        float animSpeed=currentAnimSpeed;
        play(repeat,.15f);speed(animSpeed);
    }
    private void playToolAnimation(String name,float fade,int priority){
        var entry=AnimationSets.roll(entries(name),random);
        if(entry==null||entry.id()==toolId)return;
        var clip=clips.clip(entry.id());if(clip==null)return;
        if(tool!=null){AnimationTracks.stop(tool,.1f);fade=0;}
        tool=tracks.play(clip,name,entry.id(),priority,fade);toolSlot=name;toolId=entry.id();
    }
    private void stopToolAnimations(){
        toolSlot="";toolId=-1;
        if(tool!=null){AnimationTracks.stop(tool,.1f);tool=null;}
    }
    private void animateTool(){
        if(toolAnim.startsWith("gear_")){playGearTool(toolAnim);return;}
        switch(toolAnim){
            case "Slash"->playToolAnimation("toolslash",0,RigClip.ACTION);
            case "Lunge"->playToolAnimation("toollunge",0,RigClip.ACTION);
            case "Clip"->{if(!toolSlot.isEmpty())stopToolAnimations();}
            default->playToolAnimation("toolnone",TOOL_FADE,RigClip.IDLE);
        }
    }
    private void playGearTool(String key){
        var clip=retarget(key);if(clip==null)return;
        if(tool!=null&&key.equals(toolSlot))return;
        if(tool!=null)AnimationTracks.stop(tool,.1f);
        tool=tracks.play(clip,key,0,clip.priority,0);toolSlot=key;toolId=0;
    }
    private static final Map<String,RigClip> RETARGET=new HashMap<>();
    private static RigClip retarget(String key){
        var hit=RETARGET.get(key);if(hit!=null)return hit;
        var src=AnimationLibrary.TRACKS.get(key);if(src==null)return null;
        int steps=Math.max(2,(int)Math.ceil(src.length/0.05f));
        float[] times=new float[steps+1];
        String[] from={"Head","Torso","Right Arm","Left Arm","Right Leg","Left Leg"};
        String[] to={"Head","UpperTorso","RightUpperArm","LeftUpperArm","RightUpperLeg","LeftUpperLeg"};
        Map<String,R6Rig.Pose[]> poses=new LinkedHashMap<>();
        for(String name:to)poses.put(name,new R6Rig.Pose[steps+1]);
        for(int i=0;i<=steps;i++){
            float t=src.length*i/steps;times[i]=t;var sample=src.sample(t);
            for(int p=0;p<from.length;p++){var pose=sample.get(from[p]);poses.get(to[p])[i]=pose==null?R6Rig.Pose.IDENTITY:pose;}
        }
        var clip=RigClip.of(key,src.loop,Math.max(src.priority,RigClip.ACTION),times,poses);
        RETARGET.put(key,clip);return clip;
    }
    /** stepAnimate(currentTime): the script's 0.1 s loop. */
    private void move(float time){
        float deltaTime=time-lastTick;lastTick=time;
        if(jumpAnimTime>0)jumpAnimTime-=deltaTime;
        if(pose.equals("FreeFall")&&jumpAnimTime<=0)play("fall",FALL_FADE);
        else if(pose.equals("Seated")){play("sit",.5f);return;}
        else if(pose.equals("Running")&&!oneShot())play("walk",.2f);
        else if(pose.equals("Dead")||pose.equals("GettingUp")||pose.equals("FallingDown")||pose.equals("PlatformStanding"))stopAllAnimations();
        if(held){
            if(!pendingToolRequest.isEmpty()){
                toolAnim=pendingToolRequest;pendingToolRequest="";
                float hold=pendingToolSeconds>0?pendingToolSeconds:.3f;
                if(toolAnim.startsWith("gear_")){var clip=retarget(toolAnim);if(clip!=null)hold=Math.max(.05f,clip.length);}
                else if(toolAnim.equals("None"))hold=0;
                if("Clip".equals(toolAnim))gearTime=0;
                toolAnimTime=time+hold;
                pendingToolSeconds=0;
            }
            if(time>toolAnimTime){toolAnimTime=0;toolAnim="None";}
            animateTool();
        }else{stopToolAnimations();toolAnim="None";toolAnimTime=0;pendingToolRequest="";}
    }

    // ---- driving ----
    /** A single polled state (vanilla players, previews): fed through the events the engine would have raised. */
    public Map<String,R6Rig.Pose> update(State state,float speed,boolean held,float dt){
        events.feed(StateSample.of(state,speed,0));
        return step(held,dt);
    }
    /** The humanoid steps since the last call, then {@code dt} seconds of animation. */
    public Map<String,R6Rig.Pose> update(List<StateSample> samples,boolean held,float dt){
        events.feed(samples);
        return step(held,dt);
    }
    private Map<String,R6Rig.Pose> step(boolean held,float dt){
        this.held=held;clock+=dt;
        tryPending(dt);
        if(!waiting.isEmpty())play(waiting,waitingFade);
        if(clock-lastPoll>=POLL-1e-3f){lastPoll=clock;move(clock);}
        if(slot.equals("walk")&&partner==null&&main!=null)startPartner(.2f);
        if(tracks.advance(dt,main!=null&&!main.stopping?main:null))onEnd();
        var blended=tracks.blend();
        Map<String,R6Rig.Pose> result=blended;
        if(pinned==null&&"Clip".equals(toolAnim)&&gearClip!=null){
            gearTime+=dt*gearSpeed;
            var clip=AnimationLibrary.TRACKS.get(gearClip);
            if(clip!=null){
                var out=new HashMap<>(blended);
                lay(out,clip,"Right Arm","RightUpperArm","RightLowerArm","RightHand");
                lay(out,clip,"Left Arm","LeftUpperArm","LeftLowerArm","LeftHand");
                lay(out,clip,"Right Leg","RightUpperLeg","RightLowerLeg","RightFoot");
                lay(out,clip,"Left Leg","LeftUpperLeg","LeftLowerLeg","LeftFoot");
                var torso=clip.sample("Torso",gearTime);if(torso!=null){out.put("UpperTorso",torso);out.put("LowerTorso",torso);}
                var head=clip.sample("Head",gearTime);if(head!=null)out.put("Head",head);
                result=out;
            }
        }
        return current=pinned!=null?pinned:result;
    }
    private void lay(Map<String,R6Rig.Pose> out,RigClip clip,String from,String upper,String lower,String tip){
        var pose=clip.sample(from,gearTime);if(pose==null)return;
        out.put(upper,pose);out.put(lower,R6Rig.Pose.IDENTITY);out.put(tip,R6Rig.Pose.IDENTITY);
    }
    public void gearClip(String key){
        if(key==null||key.isEmpty()){if(gear!=null)AnimationTracks.stop(gear,.1f);gear=null;gearKey="";return;}
        var clip=AnimationLibrary.TRACKS.get(key);if(clip==null)return;
        if(gear!=null&&key.equals(gearKey)&&!gear.stopping)return;
        if(gear!=null)AnimationTracks.stop(gear,.1f);
        gear=tracks.play(clip.rename(LIMBS),"gear",0,clip.priority,.1f);gearKey=key;
    }
    public void pinPoses(Map<String,R6Rig.Pose> poses){pinned=poses;}
}
