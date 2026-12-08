package com.roblocraft.client.avatar;

import com.roblocraft.Roblocraft;
import com.roblocraft.avatar.AvatarStatePayload;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.humanoid.HumanoidController.State;
import com.roblocraft.humanoid.StateSample;
import com.roblocraft.humanoid.StateType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.command.v2.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.chat.Component;
import com.mojang.brigadier.arguments.StringArgumentType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.*;

public final class AvatarClient {
    public record Motion(State state,float speed,float vertical) {}
    public static final class PlayerData {
        final AbstractClientPlayer owner;
        final AvatarAnimator animator;
        Map<String,R6Rig.Pose> previous=Map.of(),current=Map.of();
        AvatarStatePayload synced;long received;
        final AvatarSounds sounds;
        /** Humanoid step samples received from this player and not yet replayed, and (for the local player) not yet sent. */
        List<StateSample> incoming=new ArrayList<>(),outgoing=new ArrayList<>();
        final RenderInterpolation.TickAngle bodyYaw=new RenderInterpolation.TickAngle(),flyPitch=new RenderInterpolation.TickAngle();
        float previousGrip,currentGrip;
        final org.joml.Quaternionf previousTilt=new org.joml.Quaternionf(),currentTilt=new org.joml.Quaternionf();
        R15Animator r15Animator;com.roblocraft.roblox.R15Data r15Source;boolean r15Ready;FaceAnimator face;
        int lastTick=Integer.MIN_VALUE,advances;
        String gearKey="";
        PlayerData(AbstractClientPlayer owner){this.owner=owner;sounds=new AvatarSounds(owner);animator=new AvatarAnimator(owner.getUUID().getLeastSignificantBits());bodyYaw.tick(owner.yBodyRot);}
    }
    private static final Map<UUID,PlayerData> PLAYERS=new HashMap<>();
    private static int ticks;
    private static long death;
    private static boolean requested,inventoryDraw;
    private static String pendingEmote="";
    public static boolean inventoryDraw(){return inventoryDraw;}
    public static void inventoryDraw(boolean on){inventoryDraw=on;}
    public static PlayerData data(AbstractClientPlayer p){
        var d=PLAYERS.get(p.getUUID());
        if(d==null||d.owner!=p){if(d!=null)d.sounds.stop();d=new PlayerData(p);PLAYERS.put(p.getUUID(),d);}
        return d;
    }
    public static AvatarAnimator animator(AbstractClientPlayer p){return data(p).animator;}
    /** Which rig this player is drawn with: R15 when that player (or the local setting) chose it. */
    public static boolean r15(AbstractClientPlayer p){var scripted=com.roblocraft.luau.client.DescriptionAvatars.definition(p.getUUID());return scripted==null?com.roblocraft.client.roblox.UsernameClient.rig(p.getUUID()):scripted.isR15();}
    /** The R15 animator for a player, rebuilt when a different avatar (and so a different animation package) arrives. */
    public static R15Animator r15Animator(AbstractClientPlayer p){
        var d=data(p);var definition=definition(p);var source=definition.r15();
        if(d.r15Animator==null||d.r15Source!=source||!d.r15Ready){
            d.r15Source=source;d.r15Ready=true;
            d.r15Animator=new R15Animator(p.getUUID().getLeastSignificantBits(),source==null?Map.of():source.animations(),com.roblocraft.client.roblox.AnimationStore.INSTANCE,definition.layout().heightScale);
            d.face=new FaceAnimator(com.roblocraft.client.roblox.AnimationStore.INSTANCE,source==null?0:source.mood());
            if(source!=null)for(var emote:source.emotes())com.roblocraft.client.roblox.AnimationStore.INSTANCE.clip(emote.assetId());
            if(!d.gearKey.isEmpty())d.r15Animator.gearClip(d.gearKey);
        }
        return d.r15Animator;
    }
    /** FACS control values of a player's face, in FacsActionUnit order, or null when the player is not drawn with the R15 rig. */
    public static float[] faceValues(AbstractClientPlayer p){if(!r15(p))return null;var d=data(p);if(p==Minecraft.getInstance().player&&FaceAnimator.debugOverride!=null)return FaceAnimator.debugOverride;return d.face!=null&&d.face.active()?d.face.values():null;}
    /** Both rigs listen for gear animations so a rig switch never drops a lunge. */
    public static void playToolAnim(AbstractClientPlayer p,String name){data(p).animator.playToolAnim(name);if(r15(p))r15Animator(p).playToolAnim(name);}
    public static void gearClip(AbstractClientPlayer p,String key){var d=data(p);d.gearKey=key==null?"":key;d.animator.gearClip(d.gearKey);if(d.r15Animator!=null)d.r15Animator.gearClip(d.gearKey);else if(r15(p))r15Animator(p).gearClip(d.gearKey);}
    public static void playToolClip(AbstractClientPlayer p,String key,float seconds,float speed){data(p).animator.playToolClip(key,seconds,speed);if(r15(p))r15Animator(p).playToolClip(key,seconds,speed);}
    /** Height of the HumanoidRootPart centre above the feet, in studs. */
    public static float rootHeight(AbstractClientPlayer p){float body=com.roblocraft.luau.client.ClientHost.bodyHeight(p);if(body>0)return body;return r15(p)?definition(p).layout().rootHeight:3;}
    /** Height of the head centre above the feet, in studs. */
    public static float headCenter(AbstractClientPlayer p){return r15(p)?definition(p).layout().headCenter:4.5f;}
    public static float cameraHeight(AbstractClientPlayer p){float body=com.roblocraft.luau.client.ClientHost.bodyHeight(p);if(body>0)return body+1.5f;return r15(p)?definition(p).layout().cameraHeight:4.5f;}
    /** Hip joint above the feet, in studs. R6 legs pivot two studs up; R15 reads the rig's hip. */
    public static float hipHeight(AbstractClientPlayer p){return r15(p)?definition(p).layout().hipHeight:2;}
    public static Motion motion(AbstractClientPlayer p) {
        if(!p.isAlive())return new Motion(State.Dead,0,0);
        if(p.isPassenger())return new Motion(State.Seated,0,0);
        if(p.getPose()==net.minecraft.world.entity.Pose.SLEEPING)return new Motion(State.Running,0,0);
        if(p.getPose()==net.minecraft.world.entity.Pose.SWIMMING){var v=p.getDeltaMovement();return new Motion(State.Swimming,(float)((p.isInWater()?v.length():v.horizontalDistance())*20/.36),0);}
        if(p==Minecraft.getInstance().player && RobloxPlayerState.INSTANCE.controls(Minecraft.getInstance().player)) {
            if (RobloxPlayerState.INSTANCE.flying()) { var fly=RobloxPlayerState.INSTANCE.flyController(); return new Motion(State.PlatformStanding,(float)fly.velocity().length(),(float)fly.velocity().y()); }
            var c=RobloxPlayerState.INSTANCE.getController();float speed=(float)c.getVelocity().length();
            if(c.getState()==State.Running||c.getState()==State.Landed) speed=(float)Math.hypot(c.getVelocity().x(),c.getVelocity().z());
            return new Motion(RobloxPlayerState.INSTANCE.animationState(),(float)c.getSpeed(),(float)c.getVelocity().y());
        }
        var d=data(p);
        if(d.synced!=null && p.level().getGameTime()-d.received<10) return new Motion(State.values()[d.synced.state()],d.synced.speed(),d.synced.vertical());
        var v=p.getDeltaMovement().scale(20/.36);float speed=(float)v.length();
        State state=p.isInWater()?State.Swimming:p.onClimbable()?State.Climbing:p.onGround()?State.Running:v.y>0?State.Jumping:State.Freefall;
        return new Motion(state,state==State.Running?(float)Math.hypot(v.x,v.z):speed,(float)v.y);
    }
    /** The humanoid steps this tick, oldest first: the local character's own, a remote player's as it reported them, or one derived from the vanilla state when nothing better exists. */
    private static List<StateSample> samples(AbstractClientPlayer p,Motion m) {
        if(!p.isAlive())return List.of(StateSample.of(State.Dead,0,0));
        var d=data(p);
        if(p==Minecraft.getInstance().player) {
            var drained=RobloxPlayerState.INSTANCE.drainSamples();
            if(!drained.isEmpty())return drained;
            return RobloxPlayerState.INSTANCE.controls(Minecraft.getInstance().player)||p.isPassenger()?List.of():List.of(StateSample.of(m.state(),m.speed(),m.vertical()));
        }
        if(d.synced!=null&&p.level().getGameTime()-d.received<10) {var list=d.incoming;d.incoming=new ArrayList<>();return list;}
        return List.of(StateSample.of(m.state(),m.speed(),m.vertical()));
    }
    /** Keeps the samples the next state packet carries: a step that repeats the previous one's state and speeds raises no new event, so it is dropped. */
    private static void queue(PlayerData d,List<StateSample> samples) {
        for(var s:samples) {
            if(!d.outgoing.isEmpty()) {
                var last=d.outgoing.getLast();
                if(last.type()==s.type()&&last.moving()==s.moving()&&near(last.run(),s.run())&&near(last.climb(),s.climb())&&near(last.swim(),s.swim()))continue;
            }
            if(d.outgoing.size()>=AvatarStatePayload.MAX_SAMPLES)d.outgoing.removeFirst();
            d.outgoing.add(s);
        }
    }
    private static boolean near(float a,float b){return Math.abs(a-b)<=.01f*Math.max(Math.abs(a),Math.abs(b))+.01f;}
    private static float[] encode(List<StateSample> samples) {
        float[] out=new float[samples.size()*AvatarStatePayload.SAMPLE_STRIDE];int i=0;
        for(var s:samples){out[i++]=s.type().ordinal();out[i++]=s.run();out[i++]=s.climb();out[i++]=s.swim();out[i++]=s.headVy();out[i++]=s.moving()?1:0;}
        return out;
    }
    private static List<StateSample> decode(float[] raw) {
        List<StateSample> out=new ArrayList<>();
        for(int i=0;i+AvatarStatePayload.SAMPLE_STRIDE<=raw.length;i+=AvatarStatePayload.SAMPLE_STRIDE) {
            int type=Math.round(raw[i]);if(type<0||type>=StateType.ALL.length)continue;
            out.add(new StateSample(StateType.ALL[type],raw[i+1],raw[i+2],raw[i+3],raw[i+4],raw[i+5]!=0));
        }
        return out;
    }
    public static boolean flying(AbstractClientPlayer p) {
        if (p == Minecraft.getInstance().player) return RobloxPlayerState.INSTANCE.flying();
        var d=data(p); return p.isAlive() && d.synced!=null && d.synced.flying() && p.level().getGameTime()-d.received<10;
    }
    public static boolean syncedRecently(AbstractClientPlayer p) {
        var d=PLAYERS.get(p.getUUID());
        return d!=null && d.owner==p && d.synced!=null && p.level().getGameTime()-d.received<10;
    }
    public static boolean velocity(AbstractClientPlayer p,float[] out) {
        var d=PLAYERS.get(p.getUUID());
        if(d==null||d.owner!=p||d.synced==null||p.level().getGameTime()-d.received>=10)return false;
        out[0]=d.synced.vx();out[1]=d.synced.vertical();out[2]=d.synced.vz();
        return true;
    }
    public static boolean cameraFacing(AbstractClientPlayer p){
        if(inventoryDraw||p!=Minecraft.getInstance().player||p.isPassenger()||!RobloxPlayerState.INSTANCE.controls(Minecraft.getInstance().player)||RobloxPlayerState.INSTANCE.flying()||!com.roblocraft.client.camera.RobloxCamera.INSTANCE.cameraRelative())return false;
        var h=RobloxPlayerState.INSTANCE.getController().humanoid();
        return h.autorotate&&h.stateType()!=StateType.SWIMMING&&!h.state().kinematicHold();
    }
    public static float bodyYaw(AbstractClientPlayer p,float partial){
        if(inventoryDraw)return p.yBodyRot;
        if(cameraFacing(p))return com.roblocraft.client.camera.RobloxCamera.INSTANCE.getYaw();
        if(p.isPassenger()&&p.getVehicle() instanceof net.minecraft.world.entity.LivingEntity mount){
            float head=net.minecraft.util.Mth.rotLerp(partial,p.yHeadRotO,p.yHeadRot);
            float body=net.minecraft.util.Mth.rotLerp(partial,mount.yBodyRotO,mount.yBodyRot);
            float turn=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(head-body),-85,85);
            body=head-turn;if(turn*turn>2500)body+=turn*.2f;return body;
        }
        return data(p).bodyYaw.sample(partial);
    }
    /** The simulated torso's tilt away from a character standing at its heading, interpolated between ticks. */
    public static org.joml.Quaternionf tilt(AbstractClientPlayer p,float partial){var d=data(p);return d.previousTilt.nlerp(d.currentTilt,partial,new org.joml.Quaternionf());}
    public static float flyPitch(AbstractClientPlayer p,float partial){
        if(inventoryDraw)return flyPitch(p);
        return data(p).flyPitch.sample(partial);
    }
    public static float flyYaw(AbstractClientPlayer p,float partial){
        return bodyYaw(p,partial);
    }
    /** Inventory mouse look: yaw and pitch are the live values vanilla just wrote, spun around the neck. */
    public static void aimHead(Matrix4f head,AbstractClientPlayer p,float neck){
        if(!inventoryDraw)return;
        float yaw=net.minecraft.util.Mth.wrapDegrees(p.yHeadRot-p.yBodyRot),pitch=p.getXRot();
        Vector3f c=head.getTranslation(new Vector3f());
        head.mulLocal(new Matrix4f().translate(c.x,c.y-neck,c.z).rotateX((float)Math.toRadians(-pitch)).rotateY((float)Math.toRadians(-yaw)).translate(-c.x,-(c.y-neck),-c.z));
    }
    public static Matrix4f gearGrip(AbstractClientPlayer p,com.roblocraft.gear.GearKind kind,float partial){
        var custom=com.roblocraft.client.gear.GearClientBehaviors.get(kind);
        if(custom!=null){var own=custom.heldGrip(p,partial);if(own!=null)return own;}
        if(kind!=com.roblocraft.gear.GearKind.SWORD&&!com.roblocraft.gear.impl.ClassicSwordGear.family(kind))return kind.grip(custom!=null&&custom.altGrip(p.getId())).invert();
        var d=data(p);float blend=net.minecraft.util.Mth.lerp(partial,d.previousGrip,d.currentGrip);
        return RenderInterpolation.transform(kind.grip(false).invert(),kind.grip(true).invert(),blend);
    }
    public static int advances(AbstractClientPlayer p){return data(p).advances;}
    public static float flyPitch(AbstractClientPlayer p) {
        return p==Minecraft.getInstance().player ? (float)Math.toDegrees(RobloxPlayerState.INSTANCE.flyController().pitch()) : data(p).synced==null ? 0 : data(p).synced.pitch();
    }
    public static float flyYaw(AbstractClientPlayer p) { return p==Minecraft.getInstance().player ? p.yBodyRot : data(p).synced==null ? p.yBodyRot : data(p).synced.yaw(); }
    public static AvatarDefinition definition(AbstractClientPlayer player) {
        var scripted = com.roblocraft.luau.client.DescriptionAvatars.definition(player.getUUID());
        if (scripted != null) return scripted;
        boolean r15=r15(player);
        if(com.roblocraft.luau.client.DescriptionAvatars.described(player.getUUID()))return com.roblocraft.client.roblox.UsernameClient.classic(r15);
        var fetched=com.roblocraft.client.roblox.UsernameClient.definition(player.getUUID());if(fetched!=null&&fetched.isR15()==r15)return fetched;
        if(r15)return com.roblocraft.client.roblox.UsernameClient.classic(true);
        var p=data(player);return player==Minecraft.getInstance().player?AvatarConfig.definition():p.synced==null?AvatarConfig.definition():AvatarDefinition.byId(p.synced.avatar());
    }
    /** World matrices of the 16 R15 parts (see {@link R15Rig}), interpolated between ticks. */
    public static Matrix4f[] poses15(AbstractClientPlayer player,float partial) {
        var d=data(player);Map<String,R6Rig.Pose> interpolated=new HashMap<>();
        for(int i=0;i<R15Rig.PARTS;i++){String part=R15Rig.NAMES[i];interpolated.put(part,R6Rig.Pose.interpolate(d.previous.getOrDefault(part,R6Rig.Pose.IDENTITY),d.current.getOrDefault(part,R6Rig.Pose.IDENTITY),partial));}
        return definition(player).layout().pose(VanillaAvatarPose.actions15(player,interpolated,partial));
    }
    /** Six logical slots (head, torso, right arm, left arm, right leg, left leg) for either rig, so effects and nametags attach the same way. */
    public static Matrix4f[] poses(AbstractClientPlayer player,float partial) {
        if(r15(player))return definition(player).layout().compat(poses15(player,partial));
        var d=data(player);Map<String,R6Rig.Pose> interpolated=new HashMap<>();
        for(String part:R6Rig.PARTS)interpolated.put(part,R6Rig.Pose.interpolate(d.previous.getOrDefault(part,R6Rig.Pose.IDENTITY),d.current.getOrDefault(part,R6Rig.Pose.IDENTITY),partial));
        return R6Rig.pose(VanillaAvatarPose.actions(player,interpolated,partial));
    }
    public static boolean emote(String name) {
        var mc=Minecraft.getInstance();if(mc.player==null||!mc.player.isAlive())return false;
        name=name.trim().toLowerCase(Locale.ROOT);
        if(!(r15(mc.player)?r15Animator(mc.player).standing():animator(mc.player).standing()))return false;
        if(r15(mc.player)){
            var animator=r15Animator(mc.player);String key=r15EmoteKey(mc.player,name);
            if(key==null||failed(key)||!animator.playEmote(key))return false;
            pendingEmote=key;send(mc.player);return true;
        }
        if(name.equals("dance"))name="dance"+(1+mc.player.getRandom().nextInt(3));
        if(!Set.of("wave","point","dance1","dance2","dance3","laugh","cheer").contains(name))return false;
        if(!animator(mc.player).playEmote(name))return false;
        pendingEmote=name;send(mc.player);return true;
    }
    /** The replay key of a /e name or wheel key: a default emote of the Animate script, "asset:ID", or (PlayEmote.lua) an equipped emote by name or slot number. Null when nothing matches. */
    private static String r15EmoteKey(AbstractClientPlayer player,String name){
        var animator=r15Animator(player);String lower=name.trim().toLowerCase(java.util.Locale.ROOT);
        String key=animator.emoteKey(lower.startsWith("asset:")?lower:lower.equals("dance1")?"dance":lower);
        if(key!=null)return key;
        var data=definition(player).r15();if(data==null)return null;
        int slot=-1;try{slot=Integer.parseInt(lower);}catch(NumberFormatException ignored){}
        for(var emote:data.emotes())if(emote.name().equalsIgnoreCase(lower)||emote.slot()==slot)return "asset:"+emote.assetId();
        return null;
    }
    /** Whether an emote's clip is known to be unplayable (its asset is denied or gone), so the wheel can say so instead of silently doing nothing. */
    private static boolean failed(String key){
        if(!key.startsWith("asset:"))return false;
        try{return com.roblocraft.client.roblox.AnimationStore.INSTANCE.failed(Long.parseLong(key.substring(6)));}catch(NumberFormatException e){return false;}
    }
    public static boolean emoteCommand(String command){
        String text=command.strip();int split=0;
        while(split<text.length()&&!Character.isWhitespace(text.charAt(split)))split++;
        String verb=text.substring(0,split);
        if(!verb.equalsIgnoreCase("e")&&!verb.equalsIgnoreCase("emote"))return false;
        emote(text.substring(split).trim());return true;
    }
    public static boolean emoting(AbstractClientPlayer player){return r15(player)?r15Animator(player).emoting():animator(player).emoting();}
    public static Map<String,R6Rig.Pose> emotePose(AbstractClientPlayer player,float partial){
        var d=data(player);Map<String,R6Rig.Pose> pose=new HashMap<>();
        Set<String> names=new HashSet<>(d.previous.keySet());names.addAll(d.current.keySet());
        for(String name:names)pose.put(name,R6Rig.Pose.interpolate(d.previous.getOrDefault(name,R6Rig.Pose.IDENTITY),d.current.getOrDefault(name,R6Rig.Pose.IDENTITY),partial));
        return pose;
    }
    private static void send(AbstractClientPlayer player) {
        if(!ClientPlayNetworking.canSend(AvatarStatePayload.TYPE))return;
        Motion m=motion(player);boolean r15=r15(player);int count=r15?R15Rig.PARTS:6;float[] transforms=new float[count*16];Matrix4f[] pose=r15?poses15(player,1):poses(player,1);
        for(int i=0;i<count;i++)pose[i].get(transforms,i*16);
        var tilt=RobloxPlayerState.INSTANCE.tilt();
        ClientPlayNetworking.send(new AvatarStatePayload(player.getUUID(),m.state().ordinal(),m.speed(),m.vertical(),(float)(player.getDeltaMovement().x*20/.36),(float)(player.getDeltaMovement().z*20/.36),player.yBodyRot,AvatarConfig.definition().id(),pendingEmote,transforms,flying(player),flyPitch(player),tilt.x,tilt.y,tilt.z,tilt.w,encode(data(player).outgoing)));data(player).outgoing=new ArrayList<>();pendingEmote="";
    }
    public static void receive(AbstractClientPlayer a,AvatarStatePayload p) {
        var d=data(a);
        d.synced=p;d.received=a.level().getGameTime();
        var samples=decode(p.samples());
        d.incoming.addAll(samples.isEmpty()?List.of(StateSample.of(State.values()[p.state()],p.speed(),p.vertical())):samples);
        if(d.incoming.size()>AvatarStatePayload.MAX_SAMPLES*2)d.incoming=new ArrayList<>(d.incoming.subList(d.incoming.size()-AvatarStatePayload.MAX_SAMPLES,d.incoming.size()));
        if(!p.emote().isEmpty()){if(r15(a))r15Animator(a).playEmote(p.emote());else d.animator.playEmote(p.emote().contains("#")?p.emote().substring(0,p.emote().indexOf('#')):p.emote());}
    }
    public static void initialize() {
        AvatarConfig.load();VertexLighting.initialize();AvatarIris.register();
        ClientPlayNetworking.registerGlobalReceiver(AvatarStatePayload.TYPE,(p,c)->{
            if(c.client().level==null)return;var player=c.client().level.getPlayerByUUID(p.player());
            if(player instanceof AbstractClientPlayer a && a!=c.client().player && p.state()>=0&&p.state()<State.values().length) {
                receive(a,p);
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{PLAYERS.values().forEach(d->d.sounds.stop());PLAYERS.clear();death=0;});
        ClientSendMessageEvents.ALLOW_COMMAND.register(command->!emoteCommand(command));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registry)->{
            for(String alias:List.of("e","emote"))dispatcher.register(literal(alias).executes(c->1)
                .then(argument("name",StringArgumentType.greedyString()).executes(c->{emote(StringArgumentType.getString(c,"name"));return 1;})));
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registry)->dispatcher.register(literal("roblox")
            .then(literal("avatar").executes(c->{net.minecraft.client.Minecraft.getInstance().setScreen(new com.roblocraft.client.roblox.RoblocraftSettingsScreen(null));return 1;}))
            .then(literal("anim").then(argument("name",StringArgumentType.word()).suggests((c,b)->{AnimationLibrary.CLIPS.keySet().forEach(b::suggest);return b.buildFuture();}).executes(c->{String name=StringArgumentType.getString(c,"name");boolean ok=animator(c.getSource().getPlayer()).playEmote(name);c.getSource().sendFeedback(Component.literal(ok?"Playing "+name:"Unknown animation "+name));return ok?1:0;})))));
        ClientTickEvents.END_CLIENT_TICK.register(AvatarClient::tick);

    }
    private static void tick(Minecraft mc) {
        if(mc.level==null||mc.player==null||mc.isPaused())return;
        boolean localRoblox=RobloxPlayerState.INSTANCE.isEnabled();
        ticks++;
        Set<UUID> alive=new HashSet<>();
        for(var p:mc.level.players()) {
            alive.add(p.getUUID());
            boolean visual=com.roblocraft.RobloxServer.visual(p);
            var d=data(p);if(d.lastTick==p.tickCount)continue;d.lastTick=p.tickCount;d.advances++;
            if(p!=mc.player&&flying(p)){d.bodyYaw.approach(d.synced.yaw());d.flyPitch.approach(d.synced.pitch());}
            // The tilt a remote player sends is relative to the sender's own torso heading, so a fallen character only lies the way it does on the sender's screen if the observer draws it with that heading too (vanilla derives the remote body yaw from the camera yaw).
            else if(p!=mc.player&&d.synced!=null&&!p.isPassenger()&&p.level().getGameTime()-d.received<10){d.bodyYaw.approach(d.synced.yaw());d.flyPitch.tick(flyPitch(p));}
            else {d.bodyYaw.tick(p.yBodyRot);d.flyPitch.tick(flyPitch(p));}
            d.previousTilt.set(d.currentTilt);
            if(p==mc.player)d.currentTilt.set(RobloxPlayerState.INSTANCE.controls(mc.player)&&!flying(p)?RobloxPlayerState.INSTANCE.tilt():new org.joml.Quaternionf());
            else if(flying(p)||d.synced==null)d.currentTilt.identity();
            else d.currentTilt.nlerp(new org.joml.Quaternionf(d.synced.tiltX(),d.synced.tiltY(),d.synced.tiltZ(),d.synced.tiltW()).normalize(),.5f);
            d.previousGrip=d.currentGrip;d.currentGrip=com.roblocraft.client.gear.GearClientState.out(p.getId())?1:0;
            d.animator.scriptPlayer(p.getUUID());if(r15(p))r15Animator(p).scriptPlayer(p.getUUID());
            boolean scripted=p==mc.player&&com.roblocraft.luau.client.ClientHost.scriptedCharacter();d.animator.scripted(scripted);if(r15(p))r15Animator(p).scripted(scripted);
            Motion m=motion(p);var samples=samples(p,m);if(p==mc.player)queue(d,samples);boolean held=!p.getMainHandItem().isEmpty()||!p.getOffhandItem().isEmpty()||com.roblocraft.luau.client.ToolClient.holding(p);d.previous=d.current;d.current=r15(p)?r15Animator(p).update(samples,held,.05f):d.animator.update(samples,held,.05f);if(visual&&!com.roblocraft.luau.client.ClientHost.scriptedSounds())d.sounds.update(samples);else d.sounds.stop();
            if(r15(p)&&d.face!=null){var animator=r15Animator(p);d.face.update(.05f,animator.mainClip(),animator.mainTime(),animator.emoting());}
        }
        PLAYERS.entrySet().removeIf(e->{if(alive.contains(e.getKey()))return false;e.getValue().sounds.stop();return true;});
        if(!localRoblox){death=0;requested=false;if(mc.player.isAlive()&&ticks%2==0)send(mc.player);}
        else if(mc.player.isAlive()) {death=0;requested=false;if(ticks%2==0)send(mc.player);}
        else {
            if(death==0)death=System.nanoTime();
            if(!requested&&System.nanoTime()-death>=5_000_000_000L){requested=true;mc.player.respawn();Roblocraft.LOGGER.info("[RoblocraftTest] avatar client respawn request delay={}s",(System.nanoTime()-death)/1e9);}
        }
    }
}
