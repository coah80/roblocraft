package com.roblocraft.client.avatar;

import com.roblocraft.humanoid.HumanoidController.State;
import com.roblocraft.humanoid.HumanoidEvents;
import com.roblocraft.humanoid.StateSample;
import java.util.*;

/** The 2016 R6 Animate LocalScript (humanoidAnimateLocalKeyframe2): Humanoid events pick animations, a 0.1 s loop handles timed transitions and the tool swing. */
public final class AvatarAnimator implements HumanoidEvents.Listener {
    private record Entry(String key,RigClip clip,int weight) {}
    private static final float TOOL_TRANSITION=.1f,FALL_TRANSITION=.3f,JUMP_DURATION=.3f,POLL=.1f,WALK_SPEED_DIVISOR=14.5f,CLIMB_SPEED_DIVISOR=12;
    private static final String WALK_ID="_180426354";
    /** animNames: slot to {asset id, weight}, in the script's order. */
    private static final Map<String,List<Entry>> TABLE=table();
    /** emoteNames: the value says whether the emote loops. */
    private static final Map<String,Boolean> EMOTES=Map.of("wave",false,"point",false,"dance1",true,"dance2",true,"dance3",true,"laugh",false,"cheer",false);
    private static Map<String,List<Entry>> table() {
        Map<String,long[][]> ids=new LinkedHashMap<>();
        ids.put("idle",new long[][]{{180435571,9},{180435792,1}});ids.put("walk",new long[][]{{180426354,10}});
        ids.put("jump",new long[][]{{125750702,10}});ids.put("fall",new long[][]{{180436148,10}});ids.put("climb",new long[][]{{180436334,10}});ids.put("sit",new long[][]{{178130996,10}});
        ids.put("toolnone",new long[][]{{182393478,10}});ids.put("toolslash",new long[][]{{129967390,10}});ids.put("toollunge",new long[][]{{129967478,10}});
        ids.put("wave",new long[][]{{128777973,10}});ids.put("point",new long[][]{{128853357,10}});
        ids.put("dance1",new long[][]{{182435998,10},{182491037,10},{182491065,10}});ids.put("dance2",new long[][]{{182436842,10},{182491248,10},{182491277,10}});ids.put("dance3",new long[][]{{182436935,10},{182491368,10},{182491423,10}});
        ids.put("laugh",new long[][]{{129423131,10}});ids.put("cheer",new long[][]{{129423030,10}});
        Map<String,List<Entry>> out=new LinkedHashMap<>();
        ids.forEach((slot,list)->{List<Entry> entries=new ArrayList<>();for(long[] id:list){String key=AnimationLibrary.TRACKS.keySet().stream().filter(k->k.endsWith("_"+id[0])).findFirst().orElseThrow();entries.add(new Entry(key,AnimationLibrary.TRACKS.get(key),(int)id[1]));}out.put(slot,List.copyOf(entries));});
        return Collections.unmodifiableMap(out);
    }

    private final Random random;
    private final AnimationTracks tracks=new AnimationTracks();
    public void scriptPlayer(java.util.UUID id){tracks.scriptPlayer(id);}
    public void scripted(boolean value){tracks.scripted(value);}
    private final HumanoidEvents events=new HumanoidEvents().add(this);
    /** Clips played by name through the animation command, outside the script's table. */
    private final Map<String,List<Entry>> custom=new HashMap<>();
    private String pose="Standing",currentAnim="",toolAnim="None",pendingToolAnim,toolClip;
    private Entry currentInstance,toolInstance;
    private AnimationTracks.Track main,tool,gear;
    private String gearKey="";
    private float currentAnimSpeed=1,jumpAnimTime,toolAnimTime,clock,lastPoll,lastTick,pendingToolSeconds=.3f,toolClipSpeed=1;
    private boolean held,swaying;
    private Map<String,R6Rig.Pose> current=Map.of();
    private Map<String,R6Rig.Pose> pinned;

    public AvatarAnimator(long seed) {random=new Random(seed);playAnimation("idle",.1f);}

    // ---- Humanoid events ----
    @Override public void running(float speed) {
        if(oneShot()){pose=speed>.01f?"Running":"Standing";return;}
        if(speed>.01f) {
            playAnimation("walk",.1f);
            if(currentInstance!=null&&currentInstance.key.endsWith(WALK_ID))setAnimationSpeed(speed/WALK_SPEED_DIVISOR);
            pose="Running";
        } else {if(!emoting())playAnimation("idle",.1f);pose="Standing";}
    }
    @Override public void died() {pose="Dead";}
    @Override public void jumping(boolean active) {if(oneShot())return;playAnimation("jump",.1f);jumpAnimTime=JUMP_DURATION;pose="Jumping";}
    @Override public void climbing(float speed) {playAnimation("climb",.1f);setAnimationSpeed(speed/CLIMB_SPEED_DIVISOR);pose="Climbing";}
    @Override public void gettingUp(boolean active) {pose="GettingUp";}
    @Override public void freeFalling(boolean active) {if(oneShot())return;if(jumpAnimTime<=0)playAnimation("fall",FALL_TRANSITION);pose="FreeFall";}
    @Override public void fallingDown(boolean active) {pose="FallingDown";}
    @Override public void seated(boolean active) {pose="Seated";}
    @Override public void platformStanding(boolean active) {pose="PlatformStanding";}
    /** R6 has no swim animation: swimming only sets the pose, so the last animation keeps playing (walk once the character moves). */
    @Override public void swimming(float speed) {pose=speed>0?"Running":"Standing";}

    // ---- Animate's functions ----
    private List<Entry> slot(String name) {List<Entry> list=TABLE.get(name);return list!=null?list:custom.get(name);}
    private Entry roll(String name) {
        var list=slot(name);int total=0;for(var e:list)total+=e.weight;
        int roll=1+random.nextInt(total),idx=0;
        while(roll>list.get(idx).weight){roll-=list.get(idx).weight;idx++;}
        return list.get(idx);
    }
    private void playAnimation(String name,float transition) {
        Entry entry=roll(name);
        if(entry==currentInstance)return;
        if(main!=null)AnimationTracks.stop(main,transition);
        currentAnimSpeed=1;
        main=tracks.play(entry.clip,name,0,EMOTES.containsKey(name)?RigClip.ACTION:entry.clip.priority,transition);
        currentAnim=name;currentInstance=entry;
    }
    private String stopAllAnimations() {
        String old=currentAnim;
        if(Boolean.FALSE.equals(EMOTES.get(old)))old="idle";
        currentAnim="";currentInstance=null;
        if(main!=null){AnimationTracks.stop(main,.1f);main=null;}
        return old;
    }
    private void setAnimationSpeed(float speed) {
        if(speed!=currentAnimSpeed){currentAnimSpeed=speed;if(main!=null)main.speed=speed;}
    }
    /** keyFrameReachedFunc("End"): one-shot emotes return to idle, everything else re-rolls its slot. */
    private void keyFrameEnd() {
        String repeat=currentAnim;
        if(Boolean.FALSE.equals(EMOTES.get(repeat)))repeat="idle";
        float animSpeed=currentAnimSpeed;
        playAnimation(repeat,0);
        setAnimationSpeed(animSpeed);
    }
    private void playToolAnimation(String name,float transition) {
        Entry entry=roll(name);
        if(entry==toolInstance)return;
        if(tool!=null){AnimationTracks.stop(tool,.1f);transition=0;}
        tool=tracks.play(entry.clip,name,0,entry.clip.priority,transition);
        toolInstance=entry;
    }
    private void stopToolAnimations() {
        toolInstance=null;
        if(tool!=null){AnimationTracks.stop(tool,.1f);tool=null;}
    }
    private void animateTool() {
        if(toolAnim.startsWith("gear_")){playGearTool(toolAnim);return;}
        switch(toolAnim) {
            case "Slash"->playToolAnimation("toolslash",0);
            case "Lunge"->playToolAnimation("toollunge",0);
            case "Clip"->playGearClip();
            default->playToolAnimation("toolnone",TOOL_TRANSITION);
        }
    }
    private void playGearTool(String key) {
        var clip=AnimationLibrary.TRACKS.get(key);if(clip==null)return;
        if(toolInstance!=null&&key.equals(toolInstance.key))return;
        if(tool!=null)AnimationTracks.stop(tool,.1f);
        tool=tracks.play(clip,key,0,clip.priority,0);
        toolInstance=new Entry(key,clip,10);
    }
    /** move(time): the script's 0.1 s loop. */
    private void move(float time) {
        float deltaTime=time-lastTick;lastTick=time;
        swaying=false;
        if(jumpAnimTime>0)jumpAnimTime-=deltaTime;
        if(pose.equals("FreeFall")&&jumpAnimTime<=0)playAnimation("fall",FALL_TRANSITION);
        else if(pose.equals("Seated")) {playAnimation("sit",.5f);return;}
        else if(pose.equals("Running")&&!oneShot())playAnimation("walk",.1f);
        else if(pose.equals("Dead")||pose.equals("GettingUp")||pose.equals("FallingDown")||pose.equals("PlatformStanding")) {stopAllAnimations();swaying=true;}
        if(held) {
            if(pendingToolAnim!=null){
                toolAnim=pendingToolAnim;pendingToolAnim=null;
                float hold=pendingToolSeconds>0?pendingToolSeconds:.3f;
                if(toolAnim.startsWith("gear_")){var clip=AnimationLibrary.TRACKS.get(toolAnim);if(clip!=null)hold=Math.max(.05f,clip.length);}
                else if(toolAnim.equals("None"))hold=0;
                toolAnimTime=time+hold;
                pendingToolSeconds=.3f;
            }
            if(time>toolAnimTime){toolAnimTime=0;toolAnim="None";}
            animateTool();
        } else {stopToolAnimations();toolAnim="None";toolAnimTime=0;pendingToolAnim=null;}
    }

    // ---- driving ----
    /** The animation command and /e: plays an emote slot by name (dance picks one of the three), or any single clip by key. The caller checks that the character is standing. */
    public boolean playEmote(String name) {
        if(name.equals("dance"))name="dance"+(1+random.nextInt(3));
        if(EMOTES.containsKey(name)){playAnimation(name,.1f);return true;}
        String key=AnimationLibrary.resolve(name);
        if(key==null)return false;
        custom.put(key,List.of(new Entry(key,AnimationLibrary.TRACKS.get(key),10)));
        playAnimation(key,.1f);return true;
    }
    /** Whether the Animate pose is Standing, the only pose /e emotes play from. */
    public boolean emoting(){return main!=null&&!main.stopping&&EMOTES.containsKey(currentAnim);}
    private boolean oneShot(){return emoting()&&Boolean.FALSE.equals(EMOTES.get(currentAnim));}
    public boolean standing() {return pose.equals("Standing");}
    /** The sword script's toolanim StringValue; the loop reads it on its next pass. */
    public void playToolAnim(String name) {
        pendingToolSeconds=.3f;
        if(name!=null&&name.startsWith("gear_")){pendingToolAnim=name;return;}
        if(name!=null&&name.equalsIgnoreCase("None")){pendingToolAnim="None";return;}
        pendingToolAnim=name!=null&&name.equalsIgnoreCase("Lunge")?"Lunge":name!=null&&name.equalsIgnoreCase("Slash")?"Slash":"None";
    }
    public void playToolClip(String key,float seconds,float speed){
        if(key==null||key.isEmpty()||seconds<=0){pendingToolAnim="None";pendingToolSeconds=.3f;toolClip=null;return;}
        pendingToolAnim="Clip";pendingToolSeconds=seconds;toolClip=key;toolClipSpeed=speed;
    }
    private void playGearClip(){
        var clip=toolClip==null?null:AnimationLibrary.TRACKS.get(toolClip);
        if(clip==null){playToolAnimation("toolnone",TOOL_TRANSITION);return;}
        if(tool!=null&&tool.clip==clip){tool.speed=toolClipSpeed;return;}
        if(tool!=null)AnimationTracks.stop(tool,.1f);
        tool=tracks.play(clip,"clip",0,clip.priority,0);tool.speed=toolClipSpeed;toolInstance=null;
    }

    /** A single polled state (vanilla players, previews, the server's sword pose): fed through the events the engine would have raised. */
    public Map<String,R6Rig.Pose> update(State state,float speed,boolean held,float dt) {
        events.feed(StateSample.of(state,speed,0));
        return step(held,dt);
    }
    /** The humanoid steps since the last call, then {@code dt} seconds of animation. */
    public Map<String,R6Rig.Pose> update(List<StateSample> samples,boolean held,float dt) {
        events.feed(samples);
        return step(held,dt);
    }
    private Map<String,R6Rig.Pose> step(boolean held,float dt) {
        this.held=held;clock+=dt;
        if(clock-lastPoll>=POLL-1e-3f){lastPoll=clock;move(clock);}
        if(tracks.advance(dt,main!=null&&!main.stopping?main:null))keyFrameEnd();
        Map<String,R6Rig.Pose> result=new HashMap<>();
        if(swaying) {
            float sway=.1f*(float)Math.sin(clock);
            for(String part:List.of("Right Arm","Left Arm","Right Leg","Left Leg")) result.put(part,new R6Rig.Pose(new org.joml.Vector3f(),new org.joml.Quaternionf().rotationX(part.endsWith("Arm")?sway:-sway),1));
        }
        result.putAll(tracks.blend());
        if(pinned!=null){result.clear();result.putAll(pinned);}
        return current=Map.copyOf(result);
    }
    public void pinPoses(Map<String,R6Rig.Pose> poses){pinned=poses;}
    public Map<String,R6Rig.Pose> current() {return current;}
    public void gearClip(String key){
        if(key==null||key.isEmpty()){if(gear!=null)AnimationTracks.stop(gear,.1f);gear=null;gearKey="";return;}
        var clip=AnimationLibrary.TRACKS.get(key);if(clip==null)return;
        if(gear!=null&&key.equals(gearKey)&&!gear.stopping)return;
        if(gear!=null)AnimationTracks.stop(gear,.1f);
        gear=tracks.play(clip,"gear",0,clip.priority,.1f);gearKey=key;
    }
}
