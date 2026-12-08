package com.roblocraft.client.avatar;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class AnimationTracks {
    public static final class Track {
        public final RigClip clip;public final String slot;public final long id;public final int priority;
        public float time,speed=1,weight,target=1,rate;public boolean stopping,finished;public int loops;public boolean looping;
        Track(RigClip clip,String slot,long id,int priority){this.clip=clip;this.slot=slot;this.id=id;this.priority=priority;this.looping=clip.loop;}
    }
    final List<Track> tracks=new ArrayList<>();
    private java.util.UUID scriptPlayer;
    private boolean scripted,remoteScripted;
    private final Map<Integer,Track> scriptTracks=new HashMap<>();
    public void scriptPlayer(java.util.UUID player){scriptPlayer=player;}
    public void scripted(boolean value){scripted=value;}
    private final Map<Integer,Track> npcTracks=new HashMap<>();
    public void syncNpc(java.util.List<com.google.gson.JsonObject> states){syncFrom(states,npcTracks);}
    private void syncScripts(){
        if(scriptPlayer==null)return;
        syncFrom(com.roblocraft.client.LuauFxClient.animationStates(scriptPlayer),scriptTracks);
    }
    private void syncFrom(java.util.List<com.google.gson.JsonObject> states,Map<Integer,Track> byId){
        Set<Integer> seen=new HashSet<>();boolean remotePresent=false;
        for(var s:states){
            var p=s.getAsJsonObject("props");int id=s.get("id").getAsInt();float weight=(float)com.roblocraft.client.LuauFxClient.num(p,"WeightCurrent",0);
            if(weight<=0&&!com.roblocraft.client.LuauFxClient.bool(p,"IsPlaying",false))continue;
            seen.add(id);long asset=s.get("asset").getAsLong();var clip=com.roblocraft.client.LuauFxClient.clip(s);if(clip==null)continue;
            int priority=(int)com.roblocraft.client.LuauFxClient.num(p,"Priority",1000);if(priority==1000)priority=-1;
            Track t=byId.get(id);boolean fresh=t==null;
            if(t==null||t.clip!=clip||t.priority!=priority){if(t!=null)tracks.remove(t);t=new Track(clip,"luau",asset,priority);byId.put(id,t);tracks.add(t);}
            double reported=com.roblocraft.client.LuauFxClient.num(p,"TimePosition",0);
            if(id>0){
                if(s.has("mirror")&&s.get("mirror").getAsBoolean())remotePresent=true;
                double speed=Math.clamp(com.roblocraft.client.LuauFxClient.num(p,"Speed",1),-8,8);
                if(fresh)t.time=(float)reported;
                else{float error=(float)(reported-t.time);if(Math.abs(error)>.25f)t.time=(float)reported;else t.time+=error*.35f;}
                t.speed=(float)speed;
                if(p.has("Looped"))t.looping=com.roblocraft.client.LuauFxClient.bool(p,"Looped",clip.loop);
            }else{
                t.time=(float)reported;t.speed=0;
            }
            t.weight=weight;t.target=weight;t.rate=0;
        }
        for(int id:new ArrayList<>(byId.keySet()))if(!seen.contains(id))tracks.remove(byId.remove(id));
        remoteScripted=remotePresent;
    }

    public Track play(RigClip clip,String slot,long id,int priority,float fade){
        var t=new Track(clip,slot,id,priority);fadeIn(t,fade);tracks.add(t);return t;
    }
    public Track add(RigClip clip,String slot,long id,int priority){var t=new Track(clip,slot,id,priority);t.weight=1;tracks.add(t);return t;}
    public void clear(){tracks.clear();}
    public static void fadeIn(Track t,float fade){t.weight=fade<=0?1:0;t.target=1;t.rate=fade<=0?1e9f:1/fade;}
    public static void stop(Track t,float fade){if(t==null||t.stopping)return;t.stopping=true;t.target=0;t.rate=fade<=0?1e9f:1/fade;}

    public boolean advance(float dt,Track watch){
        boolean ended=false;
        for(var t:tracks){
            t.time+=dt*t.speed;
            if(t.clip.length>0&&t.time>=t.clip.length){
                if(t.looping){t.time%=t.clip.length;t.loops++;if(t==watch)ended=true;}
                else{t.time=t.clip.length;if(!t.finished&&t==watch)ended=true;t.finished=true;}
            }else if(t.looping&&t.time<0&&t.clip.length>0)t.time=(t.time%t.clip.length+t.clip.length)%t.clip.length;
            float delta=t.rate*dt;t.weight=t.weight<t.target?Math.min(t.target,t.weight+delta):Math.max(t.target,t.weight-delta);
        }
        tracks.removeIf(t->t.stopping&&t.weight<=0);
        return ended;
    }

    private record Contribution(int priority,float weight,R6Rig.Pose pose) {}
    public Map<String,R6Rig.Pose> blend(){
        syncScripts();
        java.util.Collection<Track> active=tracks;
        if((scripted||remoteScripted)&&!scriptTracks.isEmpty()){boolean any=false;for(var t:scriptTracks.values())if(t.weight>0){any=true;break;}if(any)active=scriptTracks.values();}
        Set<String> parts=new HashSet<>();for(var t:active)if(t.weight>0)parts.addAll(t.clip.parts());
        Map<String,R6Rig.Pose> out=new HashMap<>();
        for(String part:parts){
            List<Contribution> list=new ArrayList<>(4);
            for(var t:active){if(t.weight<=0)continue;var pose=t.clip.sample(part,t.time);if(pose==null)continue;float w=t.weight*Math.clamp(pose.weight(),0,1);if(w>0)list.add(new Contribution(t.priority,w,pose));}
            if(list.isEmpty())continue;
            list.sort((a,b)->Integer.compare(b.priority,a.priority));
            float remaining=1;Vector3f position=new Vector3f();Quaternionf rotation=new Quaternionf(0,0,0,0);boolean any=false;
            for(int i=0;i<list.size()&&remaining>1e-5f;){
                int j=i;float total=0;while(j<list.size()&&list.get(j).priority==list.get(i).priority){total+=list.get(j).weight;j++;}
                float take=Math.min(remaining,total);var groupPosition=new Vector3f();var groupRotation=new Quaternionf(0,0,0,0);
                for(int k=i;k<j;k++){var c=list.get(k);float share=c.weight/total;groupPosition.fma(share,c.pose.offset());add(groupRotation,c.pose.rotation(),share);}
                position.fma(take,groupPosition);add(rotation,groupRotation.normalize(),take);remaining-=take;any=true;i=j;
            }
            if(!any)continue;
            if(remaining>1e-5f)add(rotation,new Quaternionf(),remaining);
            out.put(part,new R6Rig.Pose(position,rotation.normalize(),1));
        }
        return out;
    }
    private static void add(Quaternionf sum,Quaternionf q,float w){
        float dot=sum.x*q.x+sum.y*q.y+sum.z*q.z+sum.w*q.w;float s=dot<0?-w:w;
        sum.x+=q.x*s;sum.y+=q.y*s;sum.z+=q.z*s;sum.w+=q.w*s;
    }
}
