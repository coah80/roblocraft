package com.roblocraft.client.avatar;

import com.roblocraft.roblox.FacsRig;

/**
 * FaceControls of one avatar: the 50 FACS control values the dynamic head is posed with.
 * Follows AvatarMood: the avatar's mood animation (its idle face) plays at Core priority until an emote starts and resumes when the emote ends; while an emote plays, only the
 * emote's own FACS curves drive the face (an emote without any leaves it neutral). A locomotion animation that carries FACS curves is blended with the mood where it defines a control.
 * Values ease toward their targets so cuts between mood and emote fade the way Animator weights do.
 */
public final class FaceAnimator {
    /** R15MoodsV2's default mood (StevieStandard_Mood), the face of dynamic heads that equip no mood of their own. */
    public static final long DEFAULT_MOOD=14366558676L;
    private static final float FADE=.12f;
    /** Probe hook: control values that replace the animated face for the local player (null normally). */
    public static volatile float[] debugOverride;
    private final AnimationSets.ClipSource clips;
    private final long mood;
    private final float[] values=new float[FacsRig.UNITS.length],target=new float[FacsRig.UNITS.length];
    private float moodTime;
    private boolean any;

    public FaceAnimator(AnimationSets.ClipSource clips,long mood){this.clips=clips;this.mood=mood>0?mood:DEFAULT_MOOD;}

    /** The current control values in FacsActionUnit order. */
    public float[] values(){return values;}
    public boolean active(){return any;}

    /** @param main the clip of the main Animate track (null when none), {@code mainTime} its time, {@code emoting} whether that track is an emote. */
    public void update(float dt,RigClip main,float mainTime,boolean emoting){
        java.util.Arrays.fill(target,0);
        if(emoting){
            if(main!=null&&main.hasFace())sample(main,mainTime,target,false);
            moodTime=0;
        }else{
            moodTime+=dt;
            var moodClip=clips.clip(mood);
            if(moodClip!=null&&moodClip.hasFace())sample(moodClip,moodTime,target,false);
            if(main!=null&&main.hasFace())sample(main,mainTime,target,true);
        }
        float k=Math.min(1,dt/FADE);any=false;
        for(int i=0;i<values.length;i++){values[i]+=(target[i]-values[i])*k;if(Math.abs(target[i]-values[i])<.002f)values[i]=target[i];if(values[i]>1e-4f)any=true;}
    }
    private static void sample(RigClip clip,float time,float[] out,boolean blend){
        for(String control:clip.faceControls()){
            int unit=FacsRig.unit(control);if(unit<0)continue;
            float v=clip.faceValue(control,time);if(Float.isNaN(v))continue;
            out[unit]=blend?(out[unit]+v)*.5f:v;
        }
    }
}
