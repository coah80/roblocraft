package com.roblocraft.client.fx;

import com.roblocraft.fire.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.joml.*;
import java.util.*;
import java.lang.Math;

public final class FirecraftFx {
    private record BlockEffect(BlockState state,List<ParticleEmitter> emitters) {}
    private static final Set<BlockPos> POSITIONS = new HashSet<>();
    private static final Map<BlockPos,BlockEffect> BLOCKS = new HashMap<>();
    private static final Map<UUID,List<ParticleEmitter>> BURNING = new HashMap<>();
    public static void initialize() {
        ClientChunkEvents.CHUNK_LOAD.register((level,chunk)->load(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level,chunk)->POSITIONS.removeIf(p->p.getX()>>4==chunk.getPos().x && p.getZ()>>4==chunk.getPos().z));
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((mc,level)->{ clear(); });
    }
    public static void clear() {
        for(var e:BLOCKS.values())FxSystem.stop(e.emitters);
        for(var e:BURNING.values())FxSystem.stop(e);
        BLOCKS.clear();BURNING.clear();POSITIONS.clear();
    }
    public static void resetEmitters() { BLOCKS.clear();BURNING.clear(); }
    public static void changed(BlockPos pos,BlockState state) {
        if(state.is(Firecraft.FIRE)||state.is(Firecraft.CAMPFIRE))POSITIONS.add(pos.immutable());else POSITIONS.remove(pos);
    }
    private static void load(LevelChunk chunk) {
        var sections=chunk.getSections();
        for(int i=0;i<sections.length;i++) {
            var section=sections[i];
            if(!section.maybeHas(s->s.is(Firecraft.FIRE)||s.is(Firecraft.CAMPFIRE)))continue;
            int y0=chunk.getSectionYFromSectionIndex(i)<<4;
            for(int x=0;x<16;x++)for(int y=0;y<16;y++)for(int z=0;z<16;z++) {
                var state=section.getBlockState(x,y,z);
                if(state.is(Firecraft.FIRE)||state.is(Firecraft.CAMPFIRE))changed(new BlockPos(chunk.getPos().getMinBlockX()+x,y0+y,chunk.getPos().getMinBlockZ()+z),state);
            }
        }
    }
    public static List<EmitterSettings> blockFire(int age) {
        float scale=1-.25f*Math.clamp(age,0,15)/15f;
        var settings=EffectDefinitions.fire(4*scale,7,0xec8b46,0x8b5037);
        for(var s:settings)s.rate*=1-.3f*Math.clamp(age,0,15)/15f;
        return settings;
    }
    public static List<EmitterSettings> campfire(boolean signal) {
        var settings=new ArrayList<>(EffectDefinitions.fire(3,4,0xec8b46,0x8b5037));
        var smoke=EffectDefinitions.smoke(signal?2:1,signal?8:3,.5f,0xffffff);
        for(var s:smoke)s.offset.y+=2;
        settings.addAll(smoke);
        return settings;
    }
    public static List<ParticleEmitter> fireMainsWithin(Vector3f camera,float blocks){
        var flames=new ArrayList<ParticleEmitter>();
        for(var entry:BLOCKS.entrySet())if(entry.getKey().distToCenterSqr(camera.x,camera.y,camera.z)<=blocks*blocks)
            for(var emitter:entry.getValue().emitters)if(emitter.settings.name.equals("fire.main"))flames.add(emitter);
        return flames;
    }
    private static boolean avatar(net.minecraft.world.entity.Entity entity) {
        return entity instanceof net.minecraft.client.player.AbstractClientPlayer player && com.roblocraft.RobloxServer.visual(player);
    }
    private static List<EmitterSettings> burning(net.minecraft.world.entity.Entity entity){
        var all=new ArrayList<EmitterSettings>();
        if(avatar(entity)){
            for(int part=0;part<6;part++){
                var settings=EffectDefinitions.fire(part==1?4:3,part==0?3:5,0xec8b46,0x8b5037);
                for(var s:settings){s.rate=part==1?40:25;s.locked=true;s.offset.y=part==0?-.3f:-.8f;s.z(.25f);}
                all.addAll(settings);
            }
        }else{
            var settings=EffectDefinitions.fire(Math.clamp(entity.getBbWidth()/.36f*3.5f,4,30),7,0xec8b46,0x8b5037);
            for(var s:settings){s.locked=true;s.birthExtents=new Vector3f(entity.getBbWidth(),entity.getBbHeight(),entity.getBbWidth()).mul(.5f/.36f);s.offset.zero();s.z(.25f);}
            all.addAll(settings);
        }
        return all;
    }
    public static void render(WorldRenderContext c) {
        var camera=c.camera().getPosition();
        var active=new HashSet<BlockPos>();
        for(var pos:POSITIONS) {
            var state=c.world().getBlockState(pos);
            if(!state.is(Firecraft.FIRE) && !(state.is(Firecraft.CAMPFIRE)&&state.getValue(CampfireBlock.LIT)))continue;
            active.add(pos);var old=BLOCKS.get(pos);
            if(old==null || !old.state.equals(state)) {
                if(old!=null)FxSystem.stop(old.emitters);
                var settings=state.is(Firecraft.FIRE)?blockFire(state.getValue(FireBlock.AGE)):campfire(state.getValue(CampfireBlock.SIGNAL_FIRE));
                var frame=new Matrix4f().translation(pos.getX()+.5f,pos.getY()+(state.is(Firecraft.CAMPFIRE)?.4375f:0),pos.getZ()+.5f);
                BLOCKS.put(pos,new BlockEffect(state,FxSystem.attach(settings,frame)));
            }
        }
        for(var it=BLOCKS.entrySet().iterator();it.hasNext();) {
            var e=it.next();if(!active.contains(e.getKey())){FxSystem.stop(e.getValue().emitters);it.remove();}
        }
        var visible=new HashSet<UUID>();float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);
        for(var entity:com.roblocraft.client.ClientEntities.others()) {
            if(!RobloxBurning.active(entity))continue;
            visible.add(entity.getUUID());
            Matrix4f frame;
            boolean parts=avatar(entity);
            if(parts)frame=FxSystem.torso((net.minecraft.client.player.AbstractClientPlayer)entity,partial);
            else {var pos=entity.getPosition(partial);frame=new Matrix4f().translation((float)pos.x,(float)pos.y+entity.getBbHeight()/2,(float)pos.z);}
            var emitters=BURNING.computeIfAbsent(entity.getUUID(),id->FxSystem.attach(burning(entity),frame));
            if(parts){
                var player=(net.minecraft.client.player.AbstractClientPlayer)entity;
                boolean first=player==net.minecraft.client.Minecraft.getInstance().player&&com.roblocraft.client.camera.RobloxCamera.INSTANCE.firstPerson();
                var pos=player.getPosition(partial);var root=new Matrix4f().translation((float)pos.x,(float)pos.y,(float)pos.z).scale(.36f).mul(com.roblocraft.client.avatar.VanillaAvatarPose.root(player,partial));
                var pose=com.roblocraft.client.avatar.AvatarClient.poses(player,partial);
                for(int i=0;i<emitters.size();i++){
                    var e=emitters.get(i);int part=i/2;boolean show=!first||part==2||part==3;
                    e.emitting=show;
                    if(!show)e.particles.clear();
                    else{e.frame.set(root).mul(pose[part]).scale(1/.36f).translate(new Vector3f(e.settings.offset).mul(.36f));FxSystem.inherit(e,player);}
                }
            }else for(var e:emitters){e.emitting=true;e.frame.set(frame).translate(new Vector3f(e.settings.offset).mul(ParticleEmitter.STUD));FxSystem.inherit(e,entity);}
        }
        for(var it=BURNING.entrySet().iterator();it.hasNext();) {
            var e=it.next();if(!visible.contains(e.getKey())){FxSystem.stop(e.getValue());it.remove();}
        }
    }
}
