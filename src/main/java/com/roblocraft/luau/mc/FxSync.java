package com.roblocraft.luau.mc;

import com.google.gson.*;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.client.avatar.R6Rig;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

final class FxSync {
    final McHost host;
    final FxAssets assets;
    final FxLights lights;
    final long epoch=System.nanoTime();
    final Map<Integer,String> previous=new HashMap<>();
    final Map<Integer,UUID> owners=new HashMap<>();
    final Set<Integer> mirrors=new HashSet<>();
    final Map<Integer,Object[]> shapes=new HashMap<>();
    final ConcurrentLinkedQueue<Runnable> completed=new ConcurrentLinkedQueue<>();
    final Set<String> loadingSounds=new HashSet<>();
    final Map<Integer,JsonObject> detached=new HashMap<>();
    final Map<Integer,Double> detachedDue=new HashMap<>();
    final Map<FxInstance,RigClip> clips=Collections.synchronizedMap(new WeakHashMap<>());
    final Set<Humanoid> posedNpcs=Collections.newSetFromMap(new WeakHashMap<>());
    final Set<ServerPlayer> synced=new HashSet<>();
    final IdentityHashMap<ClassDesc,Integer> kinds=new IdentityHashMap<>();

    FxSync(McHost host){this.host=host;assets=new FxAssets(host.level.getServer().getServerDirectory());lights=FxLights.get(host.level);lights.clean(host.level);}
    void loadSound(FxInstance f){
        String id=f.text("SoundId");if(id.isEmpty()||!loadingSounds.add(f.fxId+":"+id))return;
        try{assets.sound(id).thenApplyAsync(data->{try{return FxAssets.duration(data);}catch(java.io.IOException e){throw new java.util.concurrent.CompletionException(e);}},FxAssets.EXECUTOR).whenComplete((seconds,error)->completed.add(()->{
            loadingSounds.remove(f.fxId+":"+id);if(host.env.closed||f.destroyed())return;
            if(error==null)f.soundLoaded(id,seconds);else{f.playing=false;host.env.output.warn(com.roblocraft.roblox.AssetFailures.message("sound",id,error), null);}
        }));}catch(RuntimeException ex){loadingSounds.remove(f.fxId+":"+id);host.env.output.warn("Sound asset queue is full",null);}
    }
    void loadAnimation(FxInstance f){
        if(f.embeddedClip!=null){clips.put(f,f.embeddedClip);return;}
        String id=f.animation.text("AnimationId");
        try{assets.animation(id).whenComplete((data,error)->completed.add(()->{
            if(host.env.closed||f.destroyed())return;
            if(error!=null){f.playing=false;host.env.output.warn(com.roblocraft.roblox.AssetFailures.message("animation",id,error),null);return;}
            clips.put(f,data.clip());
            f.poseClip=data.clip();
            if(!f.timeline(data.clip().length,data.cues()))return;
            if(!f.values.containsKey("Looped"))f.set("Looped",data.clip().loop);
            if(!f.values.containsKey("Priority"))f.set("Priority",RbxEnumItem.byValue("AnimationPriority",data.clip().priority<0?1000:data.clip().priority));
        }));}catch(RuntimeException ex){host.env.output.warn("Animation asset queue is full",null);}
    }
    void playOnRemove(FxInstance f){if(detached.size()+host.env.fx.playingSounds()>=256)return;JsonObject s=state(f);int id=-f.fxId;s.addProperty("id",id);s.addProperty("entity",-1);s.addProperty("playSerial",f.playSerial+1);s.getAsJsonObject("props").addProperty("Playing",true);s.getAsJsonObject("props").addProperty("Looped",false);detached.put(id,s);detachedDue.put(id,host.env.scheduler.gameTime()+Math.min(600,f.length>0?Math.max(0,f.length-f.time)/Math.max(.01,f.number("PlaybackSpeed")):30));}
    static JsonArray array(float... values){JsonArray a=new JsonArray();for(float v:values)a.add(v);return a;}
    static JsonElement json(Object v){
        if(v instanceof Userdata u)v=u.data;
        if(v==null)return JsonNull.INSTANCE;
        if(v instanceof Boolean b)return new JsonPrimitive(b);if(v instanceof Number n)return new JsonPrimitive(n);if(v instanceof String s)return new JsonPrimitive(s);if(v instanceof RbxEnumItem i)return new JsonPrimitive(i.value);
        if(v instanceof LuaVector x)return array(x.x,x.y,x.z);if(v instanceof RbxVector2 x)return array(x.x,x.y);if(v instanceof RbxColor3 x)return array(x.r,x.g,x.b);if(v instanceof RbxNumberRange x)return array(x.min,x.max);
        if(v instanceof RbxNumberSequence x){JsonArray a=new JsonArray();for(var k:x.keypoints()){a.add(k.time);a.add(k.value);a.add(k.envelope);}return a;}
        if(v instanceof RbxColorSequence x){JsonArray a=new JsonArray();for(var k:x.keypoints()){a.add(k.time);a.add(k.value.r);a.add(k.value.g);a.add(k.value.b);a.add(0);}return a;}
        return JsonNull.INSTANCE;
    }
    JsonObject state(FxInstance f){
        JsonObject o=new JsonObject();o.addProperty("id",f.fxId);o.addProperty("kind",f.className());o.addProperty("revision",f.revision);
        JsonObject props=new JsonObject();for(ClassDesc c=f.cls;c!=null&&!c.name.equals("Instance");c=c.superclass)for(var en:c.ownMembers().entrySet())if(en.getValue() instanceof ClassDesc.Property p&&!props.has(en.getKey())&&!List.of("Parent","Animation","SoundGroup").contains(en.getKey())){JsonElement j=json(p.getter.get(host.env,f));if(!j.isJsonNull())props.add(en.getKey(),j);}
        o.add("props",props);var frame=f.worldFrame();o.add("position",array(frame.x*.36f,frame.y*.36f,frame.z*.36f));o.add("rotation",array(frame.quaternion()));
        if(f.embeddedClip!=null)o.add("embedded",new Gson().toJsonTree(f.embeddedClip.raw()));
        BasePart part=f.part();int entity=-1;if(part!=null&&part.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity p)entity=p.getId();o.addProperty("entity",entity);
        if(part!=null){o.add("size",array(part.sx,part.sy,part.sz));o.add("velocity",array(part.velocity.x*.36f,part.velocity.y*.36f,part.velocity.z*.36f));}
        FxInstance attachment=f.isA("Attachment")?f:f.parent() instanceof FxInstance a&&a.isA("Attachment")?a:null;
        if(attachment!=null){o.add("offset",array(attachment.frame.x*.36f,attachment.frame.y*.36f,attachment.frame.z*.36f));o.add("localRotation",array(attachment.frame.quaternion()));o.addProperty("attachment",true);}
        o.addProperty("positional",part!=null);o.addProperty("playSerial",f.playSerial);o.addProperty("burst",f.burst);o.addProperty("clear",f.clearSerial);
        if(f.isA("Sound")&&f.value("SoundGroup") instanceof FxInstance g)props.addProperty("GroupVolume",g.number("Volume"));
        if(f.isA("Sound"))AudioGraph.decorate(f,props);
        if(f.mirrored)o.addProperty("mirror",true);
        if(f.isA("AnimationTrack")){if(f.animator!=null&&f.animator.parent() instanceof Humanoid h){Player p=h.player;if(p!=null&&p.host instanceof McPlayerHost m)o.addProperty("player",m.player.getUUID().toString());}o.addProperty("asset",f.animation==null?0:FxAssets.id(f.animation.text("AnimationId")));if(f.animator!=null&&f.animator.parent() instanceof Humanoid nh&&(nh.player==null||com.roblocraft.luau.env.Players.customBody(nh.parent()))){BasePart nr=nh.rootPart();if(nr!=null){o.addProperty("npc",true);var ne=host.entities.get(nr);if(ne!=null)o.addProperty("npcRoot",ne.getId());}}}
        return o;
    }
    void step(){
        for(Runnable r;(r=completed.poll())!=null;)r.run();
        poseNpcs();
        List<FxInstance> all=host.env.fx.ordered();
        List<FxInstance> lightList=new ArrayList<>();List<Integer> changes=new ArrayList<>();Set<Integer> seen=new HashSet<>();int decals=0,emitters=0;
        boolean refreshTick=host.level.getGameTime()%20==0;
        for(FxInstance f:all){if(f.destroyed())continue;
            Integer known=kinds.get(f.cls);
            if(known==null){known=(f.isA("Sound")?1:0)|(f.isA("AnimationTrack")?2:0)|(f.isA("Decal")?4:0)|(List.of("ParticleEmitter","Fire","Smoke","Sparkles").contains(f.className())?8:0)|(f.isA("Attachment")?16:0)|(f.isA("Light")?32:0);kinds.put(f.cls,known);}
            int kind=known;
            if((kind&32)!=0){lightList.add(f);continue;}
            boolean sound=(kind&1)!=0,track=(kind&2)!=0,decal=(kind&4)!=0,emitter=(kind&8)!=0,attachment=(kind&16)!=0&&f.bool("Visible"),refresh=refreshTick&&(sound||track);
            if(!sound&&!track&&!decal&&!emitter&&!attachment)continue;
            if(!sound&&!track&&!f.inWorld())continue;
            if(sound&&f.parent()==null&&!f.playing)continue;
            if(decal&&++decals>8192||emitter&&++emitters>512)continue;
            seen.add(f.fxId);Object[] key=shapeKey(f);Object[] prev=shapes.get(f.fxId);
            if(refresh||prev==null||!Arrays.equals(key,prev)){JsonObject state=state(f);String wire=state.toString();if(refresh||f.burst>0||!wire.equals(previous.get(f.fxId))){changes.add(f.fxId);previous.put(f.fxId,wire);remember(f);}shapes.put(f.fxId,key);}
            else if(f.burst>0){if(previous.get(f.fxId)!=null)changes.add(f.fxId);}
            f.burst=0;
        }
        host.env.tweens.eachTarget(target->{
            if(!(target instanceof BasePart part))return;
            var partEntity=host.entities.get(part);if(partEntity==null)return;
            int entity=partEntity.getId(),id=Integer.MIN_VALUE+entity;seen.add(id);JsonObject state=new JsonObject();state.addProperty("id",id);state.addProperty("entity",entity);state.addProperty("kind","TweenPart");state.add("size",array(part.sx*.36f,part.sy*.36f,part.sz*.36f));state.add("color",array(part.color.r,part.color.g,part.color.b));state.addProperty("transparency",part.transparency);String wire=state.toString();if(refreshTick||!wire.equals(previous.get(id))){changes.add(id);previous.put(id,wire);}
        });
        List<Integer> removed=new ArrayList<>();for(int id:new ArrayList<>(previous.keySet()))if(!seen.contains(id)&&!detached.containsKey(id)){previous.remove(id);shapes.remove(id);owners.remove(id);mirrors.remove(id);removed.add(id);}
        for(int id:new ArrayList<>(detached.keySet())){if(host.env.scheduler.gameTime()>=detachedDue.get(id)){detached.remove(id);detachedDue.remove(id);previous.remove(id);removed.add(id);}else if(!previous.containsKey(id)){String wire=detached.get(id).toString();previous.put(id,wire);changes.add(id);}}
        if(com.roblocraft.luau.client.VisualLighting.scripted(host.env)){if(!lights.unused())lights.clean(host.level);}
        else lights.step(host.level,lightList);
        List<ServerPlayer> players=host.level.getServer().getPlayerList().getPlayers();
        if(synced.size()>players.size())synced.retainAll(players);
        for(ServerPlayer p:players){if(!ServerPlayNetworking.canSend(p,FxStatePayload.TYPE))continue;send(p,synced.add(p)?new ArrayList<>(previous.keySet()):changes,removed);}
    }
    void remember(FxInstance f){
        UUID owner=null;
        if(f.isA("AnimationTrack")&&f.animator!=null&&f.animator.parent() instanceof Humanoid h&&h.player!=null&&h.player.host instanceof McPlayerHost m)owner=m.player.getUUID();
        if(owner!=null)owners.put(f.fxId,owner);else owners.remove(f.fxId);
        if(f.mirrored)mirrors.add(f.fxId);else mirrors.remove(f.fxId);
    }
    private record Contribution(int priority,float weight,R6Rig.Pose pose) {}
    static RbxCFrame frameOf(R6Rig.Pose pose){
        Quaternionf q=pose.rotation();Vector3f o=pose.offset();
        float xx=q.x*q.x,yy=q.y*q.y,zz=q.z*q.z,xy=q.x*q.y,xz=q.x*q.z,yz=q.y*q.z,wx=q.w*q.x,wy=q.w*q.y,wz=q.w*q.z;
        return new RbxCFrame(o.x,o.y,o.z,1-2*(yy+zz),2*(xy-wz),2*(xz+wy),2*(xy+wz),1-2*(xx+zz),2*(yz-wx),2*(xz-wy),2*(yz+wx),1-2*(xx+yy));
    }
    static void addQuat(Quaternionf sum,Quaternionf q,float w){float dot=sum.x*q.x+sum.y*q.y+sum.z*q.z+sum.w*q.w;float s=dot<0?-w:w;sum.x+=q.x*s;sum.y+=q.y*s;sum.z+=q.z*s;sum.w+=q.w*s;}
    void poseNpcs(){
        HashMap<Humanoid,List<FxInstance>> byHumanoid=new HashMap<>();
        for(FxInstance f:new ArrayList<>(host.env.fx.tracks)){
            if(f.destroyed()||!f.isA("AnimationTrack")||f.animator==null||!f.loaded)continue;
            if((!f.playing&&!f.stopping)||f.weight<=0)continue;
            if(!(f.animator.parent() instanceof Humanoid h)||h.player!=null&&!com.roblocraft.luau.env.Players.customBody(h.parent())||h.dead||h.parent()==null||h.destroyed())continue;
            if(clips.get(f)==null)continue;
            byHumanoid.computeIfAbsent(h,k->new ArrayList<>()).add(f);
        }
        for(Humanoid h:new ArrayList<>(posedNpcs))if(!byHumanoid.containsKey(h)){posedNpcs.remove(h);if(!h.dead&&!h.destroyed()&&h.parent()!=null)poseNpc(h,Map.of());}
        for(var e:byHumanoid.entrySet()){
            HashMap<String,List<Contribution>> contrib=new HashMap<>();
            for(FxInstance f:e.getValue()){
                RigClip clip=clips.get(f);if(clip==null)continue;
                Object pv=f.value("Priority");int pr=pv instanceof RbxEnumItem i?i.value:1000;if(pr==1000)pr=-1;
                for(String part:clip.parts()){
                    R6Rig.Pose pose=clip.sample(part,(float)f.time);if(pose==null)continue;
                    float w=(float)f.weight*Math.clamp(pose.weight(),0f,1f);if(w<=0)continue;
                    contrib.computeIfAbsent(part,k->new ArrayList<>()).add(new Contribution(pr,w,pose));
                }
            }
            HashMap<String,RbxCFrame> blended=new HashMap<>();
            for(var en:contrib.entrySet()){
                List<Contribution> list=en.getValue();list.sort((a,b)->Integer.compare(b.priority(),a.priority()));
                float remaining=1;Vector3f position=new Vector3f();Quaternionf rotation=new Quaternionf(0,0,0,0);boolean any=false;
                for(int i=0;i<list.size()&&remaining>1e-5f;){
                    int j=i;float total=0;while(j<list.size()&&list.get(j).priority()==list.get(i).priority()){total+=list.get(j).weight();j++;}
                    float take=Math.min(remaining,total);Vector3f gp=new Vector3f();Quaternionf gr=new Quaternionf(0,0,0,0);
                    for(int k=i;k<j;k++){Contribution c=list.get(k);float share=c.weight()/total;gp.fma(share,c.pose().offset());addQuat(gr,c.pose().rotation(),share);}
                    position.fma(take,gp);addQuat(rotation,gr.normalize(),take);remaining-=take;any=true;i=j;
                }
                if(!any)continue;
                if(remaining>1e-5f)addQuat(rotation,new Quaternionf(),remaining);
                blended.put(en.getKey(),frameOf(new R6Rig.Pose(position,rotation.normalize(),1)));
            }
            posedNpcs.add(e.getKey());
            poseNpc(e.getKey(),blended);
        }
    }
    void poseNpc(Humanoid h,Map<String,RbxCFrame> blended){
        BasePart root=h.rootPart();if(root==null||h.parent()==null)return;
        ArrayList<Instance> modelAll=new ArrayList<>();h.parent().descendants(modelAll);
        HashMap<BasePart,Joints.Motor6D> joints=new HashMap<>();
        for(Instance mi:modelAll)if(mi instanceof Joints.Motor6D m&&m.part1()!=null)joints.put(m.part1(),m);
        HashMap<String,RbxCFrame> worlds=new HashMap<>();worlds.put(root.name(),root.cframe);
        boolean progressed=true;int guard=0;
        while(progressed&&guard++<8){
            progressed=false;
            for(var entry:joints.entrySet()){
                BasePart limb=entry.getKey();if(worlds.containsKey(limb.name()))continue;
                Joints.Motor6D joint=entry.getValue();BasePart parentPart=joint.part0();if(parentPart==null)continue;
                RbxCFrame parentWorld=worlds.get(parentPart.name());if(parentWorld==null)continue;
                RbxCFrame transform=blended.getOrDefault(limb.name(),RbxCFrame.IDENTITY);
                joint.setTransformFrame(transform);
                worlds.put(limb.name(),parentWorld.mul(joint.c0Frame()).mul(transform).mul(joint.c1Frame().inverse()));
                progressed=true;
            }
        }
        for(var entry:joints.entrySet()){
            RbxCFrame cf=worlds.get(entry.getKey().name());if(cf==null||entry.getKey()==root)continue;
            entry.getKey().setCFrameInternal(cf,true);
        }
    }
    Object[] shapeKey(FxInstance f){
        var frame=f.worldFrame();float[] q=frame.quaternion();
        BasePart part=f.part();int entity=-1;if(part!=null&&part.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity p)entity=p.getId();
        FxInstance attachment=f.isA("Attachment")?f:f.parent() instanceof FxInstance a&&a.isA("Attachment")?a:null;
        float[] aq=attachment==null?null:attachment.frame.quaternion();
        Object group=f.isA("Sound")&&f.value("SoundGroup") instanceof FxInstance g?g.number("Volume"):null;
        Object owner=null;int npcRoot=-1;
        if(f.isA("AnimationTrack")&&f.animator!=null&&f.animator.parent() instanceof Humanoid h){owner=h.player;if(h.player==null||com.roblocraft.luau.env.Players.customBody(h.parent())){BasePart nr=h.rootPart();if(nr!=null){var ne=host.entities.get(nr);if(ne!=null)npcRoot=ne.getId();}}}
        return new Object[]{f.revision,f.playSerial,f.clearSerial,f.burst,f.playing,f.paused,f.loaded,f.stopping,f.length,f.targetWeight,
            frame.x,frame.y,frame.z,q[0],q[1],q[2],q[3],entity,part==null?0f:part.sx,part==null?0f:part.sy,part==null?0f:part.sz,
            part==null?0f:part.velocity.x,part==null?0f:part.velocity.y,part==null?0f:part.velocity.z,
            attachment,attachment==null?0f:attachment.frame.x,attachment==null?0f:attachment.frame.y,attachment==null?0f:attachment.frame.z,
            attachment==null?0f:aq[0],attachment==null?0f:aq[1],attachment==null?0f:aq[2],attachment==null?0f:aq[3],
            group,f.animation,f.animator,f.animator==null?null:f.animator.parent(),owner,npcRoot,f.animation==null?0:f.animation.revision};
    }
    void join(ServerPlayer p){synced.remove(p);}
    void send(ServerPlayer p,List<Integer> ids,List<Integer> removed){
        if(!ServerPlayNetworking.canSend(p,FxStatePayload.TYPE))return;
        ArrayList<String> batch=new ArrayList<>();int bytes=0;boolean first=true;
        for(int id:ids){
            if(mirrors.contains(id)&&p.getUUID().equals(owners.get(id)))continue;
            String state=previous.get(id);if(state==null)continue;
            int size=state.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;if(!batch.isEmpty()&&(bytes+size>700000||batch.size()>=32)){ServerPlayNetworking.send(p,new FxStatePayload(epoch,List.copyOf(batch),first?removed:List.of()));batch.clear();bytes=0;first=false;}batch.add(state);bytes+=size;
        }
        if(!batch.isEmpty())ServerPlayNetworking.send(p,new FxStatePayload(epoch,batch,first?removed:List.of()));
        else if(first&&!removed.isEmpty())ServerPlayNetworking.send(p,new FxStatePayload(epoch,List.of(),removed));
    }
    void close(){lights.clean(host.level);for(ServerPlayer p:host.level.getServer().getPlayerList().getPlayers())if(ServerPlayNetworking.canSend(p,FxStatePayload.TYPE))ServerPlayNetworking.send(p,new FxStatePayload(epoch+1,List.of(),List.of()));previous.clear();owners.clear();mirrors.clear();shapes.clear();}
}
