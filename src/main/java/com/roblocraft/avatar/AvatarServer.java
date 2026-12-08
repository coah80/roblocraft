package com.roblocraft.avatar;

import com.roblocraft.*;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.sounds.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class AvatarServer {
    private static final Map<UUID,AvatarStatePayload> STATES=new HashMap<>();
    private static final Map<UUID,Long> DEATHS=new HashMap<>();
    private static final Map<UUID,Long> LAST_PACKET=new HashMap<>();
    private static final Map<UUID,List<PhysicsPartEntity>> CORPSES=new HashMap<>();
    public static List<PhysicsPartEntity> corpse(UUID player){return CORPSES.getOrDefault(player,List.of());}
    private static final java.util.regex.Pattern EMOTE=java.util.regex.Pattern.compile("(wave|point|dance|dance[123]|laugh|cheer)(#[0-9])?|asset:[0-9]{1,18}");
    public static AvatarStatePayload state(UUID player){return STATES.get(player);}
    public static long lastPacket(UUID player){return LAST_PACKET.getOrDefault(player,Long.MAX_VALUE);}
    public static Float bodyYaw(UUID player){var state=STATES.get(player);return state==null?null:state.yaw();}
    public static void initialize() {
        AvatarSoundEvents.initialize();
        PayloadTypeRegistry.playC2S().register(AvatarStatePayload.TYPE,AvatarStatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AvatarStatePayload.TYPE,AvatarStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AvatarStatePayload.TYPE,(p,c)->{
            ServerPlayer player=c.player();if(!player.isAlive())return;
            long tick=player.serverLevel().getGameTime();UUID id=player.getUUID();
            if(LAST_PACKET.getOrDefault(id,Long.MIN_VALUE)==tick && p.emote().isEmpty())return;
            if(p.state()<0||p.state()>=com.roblocraft.humanoid.HumanoidController.State.values().length||!Float.isFinite(p.speed())||!Float.isFinite(p.vertical())||!Float.isFinite(p.vx())||!Float.isFinite(p.vz())||!Float.isFinite(p.yaw())||!Float.isFinite(p.pitch())||!Float.isFinite(p.tiltX()+p.tiltY()+p.tiltZ()+p.tiltW()))return;
            if(p.poses().length!=6*16&&p.poses().length!=R15Rig.PARTS*16)return;
            for(float f:p.poses())if(!Float.isFinite(f)||Math.abs(f)>16)return;
            LAST_PACKET.put(id,tick);
            String emote=EMOTE.matcher(p.emote()).matches()?p.emote():"";
            boolean flying=p.flying() && player.getAbilities().flying && !player.isSpectator() && !player.isFallFlying();
            int state=flying?com.roblocraft.humanoid.HumanoidController.State.PlatformStanding.ordinal():p.state()==com.roblocraft.humanoid.HumanoidController.State.PlatformStanding.ordinal()&&!com.roblocraft.luau.mc.LuauServer.platformStand(player)?com.roblocraft.humanoid.HumanoidController.State.Freefall.ordinal():p.state();
            AvatarStatePayload trusted=new AvatarStatePayload(id,state,Math.clamp(p.speed(),0,1000),Math.clamp(p.vertical(),-10000,10000),Math.clamp(p.vx(),-1000,1000),Math.clamp(p.vz(),-1000,1000),p.yaw(),0,emote,p.poses().clone(),flying,Math.clamp(p.pitch(),-90,90),p.tiltX(),p.tiltY(),p.tiltZ(),p.tiltW(),samples(p.samples(),flying||com.roblocraft.luau.mc.LuauServer.platformStand(player)));
            STATES.put(id,trusted);
            for(var viewer:PlayerLookup.tracking(player))if(ServerPlayNetworking.canSend(viewer,AvatarStatePayload.TYPE))ServerPlayNetworking.send(viewer,trusted);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h,s)->{UUID id=h.player.getUUID();STATES.remove(id);DEATHS.remove(id);LAST_PACKET.remove(id);CORPSES.remove(id);});
        ServerTickEvents.END_SERVER_TICK.register(server->{
            for(var player:List.copyOf(server.getPlayerList().getPlayers())) {
                Long died=DEATHS.get(player.getUUID());
                if(!com.roblocraft.luau.mc.LuauServer.lifecycleActive()&&died!=null && !player.isAlive() && System.nanoTime()-died>=5_000_000_000L) {
                    player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                    if(Boolean.getBoolean("roblocraft.autotest"))Roblocraft.LOGGER.info("[RoblocraftTest] avatar server respawn delay={}s",(System.nanoTime()-died)/1e9);
                    DEATHS.remove(player.getUUID());
                }
            }
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old,p,alive)->{DEATHS.remove(p.getUUID());CORPSES.remove(p.getUUID());});
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s->{STATES.clear();DEATHS.clear();LAST_PACKET.clear();CORPSES.clear();});
    }
    /** The humanoid step samples a client reports: state types in range, finite clamped speeds, and PlatformStanding only while the server agrees the player is flying. Anything malformed is dropped. */
    private static float[] samples(float[] raw,boolean flying) {
        int stride=AvatarStatePayload.SAMPLE_STRIDE;
        if(raw.length%stride!=0||raw.length>AvatarStatePayload.MAX_SAMPLES*stride)return new float[0];
        float[] out=raw.clone();
        for(int i=0;i<out.length;i+=stride) {
            for(int k=0;k<stride;k++)if(!Float.isFinite(out[i+k]))return new float[0];
            int type=Math.round(out[i]);if(type<0||type>=com.roblocraft.humanoid.StateType.ALL.length)return new float[0];
            if(type==com.roblocraft.humanoid.StateType.PLATFORM_STANDING.ordinal()&&!flying)type=com.roblocraft.humanoid.StateType.FREE_FALL.ordinal();
            out[i]=type;
            for(int k=1;k<=3;k++)out[i+k]=Math.clamp(out[i+k],0,10000);
            out[i+4]=Math.clamp(out[i+4],-10000,10000);out[i+5]=out[i+5]!=0?1:0;
        }
        return out;
    }
    public static void forget(UUID id) {STATES.remove(id);DEATHS.remove(id);LAST_PACKET.remove(id);CORPSES.remove(id);}
    public static boolean canRespawn(ServerPlayer p) {
        if(com.roblocraft.luau.mc.LuauServer.lifecycleActive())return com.roblocraft.luau.mc.LuauServer.canAutoRespawn(p);
        Long time=DEATHS.get(p.getUUID());return time==null||System.nanoTime()-time>=5_000_000_000L;
    }
    private static Vec3 scatter(ServerPlayer player,int part,Vector3f center){
        float speed=switch(part){
            case R15Rig.HEAD->26;
            case R15Rig.RIGHT_UPPER_ARM,R15Rig.LEFT_UPPER_ARM->18;
            case R15Rig.RIGHT_LOWER_ARM,R15Rig.LEFT_LOWER_ARM->10;
            case R15Rig.UPPER_TORSO->9;
            case R15Rig.LOWER_TORSO,R15Rig.RIGHT_HAND,R15Rig.LEFT_HAND->4;
            default->1.5f;
        };
        double angle=Math.atan2(center.z,center.x)+(player.getRandom().nextDouble()-.5)*1.6,up=part==R15Rig.HEAD||part==R15Rig.UPPER_TORSO?7:2;
        return new Vec3(Math.cos(angle)*speed,up,Math.sin(angle)*speed).scale(R6Rig.STUD);
    }
    public static void died(ServerPlayer player) {
        if(!RobloxServer.enabled(player)||DEATHS.containsKey(player.getUUID()))return;
        if(com.roblocraft.luau.mc.LuauServer.customBody(player.getUUID()))return;
        DEATHS.put(player.getUUID(),System.nanoTime());AvatarStatePayload state=STATES.get(player.getUUID());
        var rigState=com.roblocraft.roblox.UsernameServer.payload(player);boolean r15=rigState.rig()==1;
        int count=r15?R15Rig.PARTS:6;
        Matrix4f[] poses=r15?R15Rig.DEFAULT.pose(Map.of()):R6Rig.pose(Map.of());
        if(state!=null&&state.poses().length==count*16)for(int i=0;i<count;i++)poses[i]=new Matrix4f().set(Arrays.copyOfRange(state.poses(),i*16,i*16+16));
        float bodyScale=r15&&rigState.height()>0?rigState.height()/R15Rig.DEFAULT.height:1;
        float yaw=state==null?player.yBodyRot:state.yaw();Quaternionf facing=new Quaternionf().rotationY((float)Math.toRadians(180-yaw));
        boolean flying=state!=null&&state.flying();
        if(flying)facing.rotateX(-(float)Math.toRadians(state.pitch()));
        boolean tilted=!flying&&state!=null&&state.tiltW()<.9999f;
        if(tilted)facing.mul(new Quaternionf(state.tiltX(),state.tiltY(),state.tiltZ(),state.tiltW()).normalize());
        Vec3 velocity=state==null?player.getDeltaMovement().scale(20):new Vec3(state.vx(),state.vertical(),state.vz()).scale(.36);
        com.roblocraft.physics.RigidBox intact=null;
        boolean breakJoints=com.roblocraft.luau.mc.LuauServer.breakJoints(player);
        List<PhysicsPartEntity> corpse=new ArrayList<>(count);CORPSES.put(player.getUUID(),corpse);
        for(int i=0;i<count;i++) {
            Vector3f center=poses[i].getTranslation(new Vector3f());
            if(flying||tilted)center.y-=3;
            center.mul(R6Rig.STUD).rotate(facing);
            if(flying||tilted)center.y+=3*R6Rig.STUD;
            Quaternionf rotation=new Quaternionf(facing).mul(poses[i].getUnnormalizedRotation(new Quaternionf()));
            Vec3 spin=new Vec3((player.getRandom().nextDouble()-.5)*8,(player.getRandom().nextDouble()-.5)*8,(player.getRandom().nextDouble()-.5)*8);
            Vec3 scatter=r15&&breakJoints?scatter(player,i,center):Vec3.ZERO;
            PhysicsPartEntity part=PhysicsParts.spawnAvatarPart(player.serverLevel(),player.position().add(center.x,center.y,center.z),new Vector3f(r15?new Vector3f(R15Rig.defaultSize(i)).mul(bodyScale):R6Rig.SIZES[i]).mul(R6Rig.STUD),rotation,velocity.add(scatter),spin,0xcc8e69,100,player.getUUID(),state==null?0:state.avatar(),r15?PhysicsPartEntity.R15_PART+i:i);
            if(part==null)continue;
            if(!breakJoints&&part.body!=null){PhysicsParts.manager(player.serverLevel()).ownership().hold(part,Integer.MAX_VALUE/2);if(intact==null)intact=part.body;else PhysicsParts.manager(player.serverLevel()).world.weld(intact,part.body);}
            corpse.add(part);
        }
        if(!breakJoints&&intact!=null){intact.angularVelocity.set(.6,0,.4);intact.wake();}
        if(!com.roblocraft.luau.mc.LuauServer.scriptedSounds(player))player.serverLevel().playSound(null,player.getX(),player.getY()+1.62,player.getZ(),AvatarSoundEvents.get("uuhhh"),SoundSource.PLAYERS,.5f,1);
        if(Boolean.getBoolean("roblocraft.autotest"))Roblocraft.LOGGER.info("[RoblocraftTest] sound=uuhhh pitch=1.0 volume=0.5 avatar death parts="+count);
    }
}
