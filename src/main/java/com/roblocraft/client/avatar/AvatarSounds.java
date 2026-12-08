package com.roblocraft.client.avatar;

import com.roblocraft.Roblocraft;
import com.roblocraft.avatar.SoundRules;
import com.roblocraft.humanoid.HumanoidEvents;
import com.roblocraft.humanoid.StateSample;
import com.roblocraft.humanoid.StateType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import java.util.*;

/** The 2016 character LocalSound script: Humanoid events start and stop the nine Sounds (all Volume 0.5 unless the script sets one), and Pitch follows speed. */
public final class AvatarSounds implements HumanoidEvents.Listener {
    private enum Prev {NONE, RUN, SWIM, CLIMB, JUMP, GET_UP, FREE_FALL}
    private static final EnumSet<StateType> KEEPS_LOOPS=EnumSet.of(StateType.DEAD,StateType.RUNNING,StateType.RUNNING_NO_PHYS,StateType.SWIMMING,StateType.JUMPING,StateType.GETTING_UP,StateType.FREE_FALL,StateType.FALLING_DWN);
    private final AbstractClientPlayer owner;
    private final HumanoidEvents events=new HumanoidEvents().add(this);
    private final Sound gettingUp=new Sound("action_get_up",false),freeFalling=new Sound("action_falling",false),jumping=new Sound("action_jump",false),landing=new Sound("action_jump_land",false),splash=new Sound("impact_water",false);
    private final Sound running=new Sound("action_footsteps_plastic",true),swimming=new Sound("action_swim",true),climbing=new Sound("action_footsteps_plastic",true);
    private Prev prevState=Prev.NONE;
    private int fallCount,rampFall,rampStep;
    private float fallSpeed,rampWait;
    private boolean ramping;

    public AvatarSounds(AbstractClientPlayer owner){this.owner=owner;}
    private static ResourceLocation id(String name){return ResourceLocation.fromNamespaceAndPath("roblocraft",name);}
    static void log(String sound,float pitch,float volume,String event,String player) {
        if(Boolean.getBoolean("roblocraft.autotest"))Roblocraft.LOGGER.info("[RoblocraftTest] sound={} pitch={} volume={} event={} player={}",sound,pitch,volume,event,player);
    }

    /** One Sound instance of the character's head: Volume and Pitch live on it, Play restarts one-shots but leaves a playing loop alone, Stop ends it. */
    private final class Sound {
        final String name;final boolean looped;float volume=.5f,pitch=1;Voice voice;
        Sound(String name,boolean looped){this.name=name;this.looped=looped;}
        boolean playing(){return voice!=null&&Minecraft.getInstance().getSoundManager().isActive(voice);}
        void play() {
            if(looped&&playing()){log(name,pitch,volume,"keep",owner.getGameProfile().getName());return;}
            stop();
            voice=new Voice(owner,name,looped,volume,pitch);
            Minecraft.getInstance().getSoundManager().play(voice);
            log(name,pitch,volume,"play",owner.getGameProfile().getName());
        }
        void stop() {
            if(voice==null)return;
            if(playing())log(name,pitch,volume,"stop",owner.getGameProfile().getName());
            voice.finish();voice=null;
        }
        void volume(float value){volume=value;if(voice!=null)voice.set(value,pitch);}
        void pitch(float value){
            if(value!=pitch&&playing())log(name,value,volume,"pitch",owner.getGameProfile().getName());
            pitch=value;if(voice!=null)voice.set(volume,value);
        }
    }

    // ---- Humanoid events ----
    private void stopLoopedSounds(){running.stop();climbing.stop();swimming.stop();}
    /** Died plays on the server for everyone (AvatarServer.died); here it only silences the loops. */
    @Override public void died(){stopLoopedSounds();}
    private void onStateFall(boolean state,Sound sound) {
        fallCount++;
        if(state) {
            sound.volume(0);sound.play();
            ramping=true;rampFall=fallCount;rampStep=0;rampWait=0;
        } else sound.stop();
        fallSpeed=Math.max(fallSpeed,Math.abs(events.headVelocityY()));
    }
    @Override public void running(float speed) {
        climbing.stop();swimming.stop();
        if(prevState==Prev.FREE_FALL&&fallSpeed>.1f) {
            landing.volume(SoundRules.landing(fallSpeed));landing.play();
            fallSpeed=0;
        }
        if(speed>.5f) {running.pitch(SoundRules.running(speed));running.play();}
        else running.stop();
        prevState=Prev.RUN;
    }
    @Override public void swimming(float speed) {
        if(prevState!=Prev.SWIM&&speed>.1f) {
            splash.volume(SoundRules.splash(speed));splash.play();
            prevState=Prev.SWIM;
        }
        climbing.stop();running.stop();
        swimming.pitch(1.6f);swimming.play();
    }
    @Override public void climbing(float speed) {
        running.stop();swimming.stop();
        if(speed>.01f) {climbing.pitch(SoundRules.climbing(speed));climbing.play();}
        else climbing.stop();
        prevState=Prev.CLIMB;
    }
    @Override public void jumping(boolean active) {if(active)jumping.play();prevState=Prev.JUMP;}
    @Override public void gettingUp(boolean active) {stopLoopedSounds();if(active)gettingUp.play();prevState=Prev.GET_UP;}
    @Override public void freeFalling(boolean active) {stopLoopedSounds();onStateFall(active,freeFalling);prevState=Prev.FREE_FALL;}
    @Override public void fallingDown(boolean active) {stopLoopedSounds();}
    @Override public void stateChanged(StateType old,StateType now) {if(!KEEPS_LOOPS.contains(now))stopLoopedSounds();}

    /** The falling sound's volume ramp: the script's Spawn()ed loop sets Volume to max(t-0.3,0) every 0.1 s for t from 0 to 1.4, unless another fall starts. */
    private void ramp(float dt) {
        if(!ramping)return;
        rampWait-=dt;
        while(ramping&&rampWait<=1e-4f) {
            if(rampStep<15&&rampFall==fallCount) {freeFalling.volume(SoundRules.falling(rampStep*.1f));rampStep++;rampWait+=.1f;}
            else ramping=false;
        }
    }
    /** The humanoid steps since the last call. */
    public void update(List<StateSample> samples) {events.feed(samples);ramp(.05f);}
    /** A single polled state, for players with no humanoid of their own to sample. */
    public void update(StateSample sample) {events.feed(sample);ramp(.05f);}
    public void stop(){stopLoopedSounds();for(var s:List.of(gettingUp,freeFalling,jumping,landing,splash))s.stop();}

    private static final class Voice extends AbstractTickableSoundInstance {
        private final AbstractClientPlayer player;
        Voice(AbstractClientPlayer owner,String name,boolean repeat,float volume,float pitch){super(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id(name)),SoundSource.PLAYERS,RandomSource.create());player=owner;looping=repeat;delay=0;this.volume=volume;this.pitch=pitch;x=owner.getX();y=owner.getY()+1.62;z=owner.getZ();}
        void set(float volume,float pitch){this.volume=volume;this.pitch=pitch;}
        void finish(){stop();Minecraft.getInstance().getSoundManager().stop(this);}
        @Override public boolean canStartSilent(){return true;}
        @Override public void tick(){if(player.isRemoved())stop();else{x=player.getX();y=player.getY()+1.62;z=player.getZ();}}
    }
}
