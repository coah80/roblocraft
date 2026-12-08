package com.roblocraft.client;

import com.roblocraft.ModePayload;
import com.roblocraft.RobloxServer;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.humanoid.Humanoid;
import com.roblocraft.humanoid.HumanoidController;
import com.roblocraft.humanoid.StateType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import static com.roblocraft.humanoid.RobloxConstants.*;

public final class RobloxPlayerState {
    public static final RobloxPlayerState INSTANCE = new RobloxPlayerState();
    /** World steps of 1/240 s in one 20 Hz client tick. */
    private static final int WORLD_STEPS = 12;
    private static final double STEP_PRESENT_RATE = .3, STEP_PRESENT_LAG = .4, STEP_PRESENT_RANGE = .75;
    private boolean enabled = true;
    private LocalPlayer owner;
    private HumanoidController controller;
    private CharacterWorldAdapter world;
    private boolean wasControlling;
    private double shownY = Double.NaN;
    private Vec3 placed, lastDelta, headTilt = Vec3.ZERO, previousHeadTilt = Vec3.ZERO;
    private final Quaterniond previousBody = new Quaterniond(), currentBody = new Quaterniond();
    private final com.roblocraft.humanoid.KohlsFlyController fly = new com.roblocraft.humanoid.KohlsFlyController();
    public com.roblocraft.humanoid.KohlsFlyController flyController() { return fly; }
    public boolean flying() { var p = Minecraft.getInstance().player; return active() && RobloxServer.clientServerFeatures && p.isAlive() && p.getAbilities().flying && !p.isPassenger() && !LuauClient.seated() && !LuauClient.platformStanding() && !LuauClient.waiting(); }
    public void resetFly() { fly.reset(); }
    /** The state the Animate script's pose follows: the machine's state, with flight (Kohl's script) as PlatformStanding. */
    public HumanoidController.State animationState() {
        return flying() ? HumanoidController.State.PlatformStanding : getController().getState();
    }
    /** The 60 Hz humanoid steps since the last call: the stream the Animate and Sound scripts' events are raised from. */
    public java.util.List<com.roblocraft.humanoid.StateSample> drainSamples() {
        return controller == null ? java.util.List.of() : controller.humanoid().drainSamples();
    }
    public boolean isEnabled() { return enabled; }
    public HumanoidController getController() { ensure(Minecraft.getInstance().player); return controller; }
    public boolean active() {
        var p = Minecraft.getInstance().player;
        return enabled && p != null && !p.isSpectator() && !p.isFallFlying();
    }
    /** The simulated humanoid drives the player only when the server runs Roblocraft: its movement checks accept the humanoid's speeds and heights, a vanilla server's would not. */
    public boolean controls(LocalPlayer player) { return active() && RobloxServer.clientServerFeatures && player == Minecraft.getInstance().player && player.isAlive() && !player.isPassenger() && !player.isSleeping() && !player.isAutoSpinAttack(); }
    /** The simulated torso's world orientation, interpolated between client ticks (the avatar renders from the HumanoidRootPart's full frame). */
    public Quaternionf bodyOrientation(float partial) { return new Quaternionf(previousBody.nlerp(currentBody, partial, new Quaterniond())); }
    private final Quaternionf tilt = new Quaternionf();
    /** The torso's orientation relative to a character facing the same way standing up. */
    public Quaternionf tilt() { return new Quaternionf(tilt); }
    /** Where the head sits relative to a standing character, in blocks, interpolated; the camera follows it when the body tilts. */
    public Vec3 headTilt(float partial) { return previousHeadTilt.lerp(headTilt, partial); }
    public void toggle() { setMode(!enabled, true); }
    public void synced(java.util.UUID id, boolean roblox) {
        var mc = Minecraft.getInstance();
        boolean self = mc.player != null && mc.player.getUUID().equals(id);
        if (self && roblox != enabled && System.nanoTime() - toggledAt < STALE_SYNC_NANOS) return;
        RobloxServer.remote(id, roblox);
        if (self && roblox != enabled) setMode(roblox, false);
    }
    public void reconcile() {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Boolean announced = RobloxServer.remoteMode(mc.player.getUUID());
        if (RobloxServer.clientServerFeatures && announced != null && announced != enabled) setMode(announced, false);
        ensure(mc.player);
        if (!enabled && vanillaHandoffPending && world.terrainReady(mc.player.getX(), mc.player.getZ())) {
            settleForVanilla(mc.player);
            com.roblocraft.VanillaModeHandoff.resolve(mc.player);
            vanillaHandoffPending = false;
        }
    }
    private boolean vanillaHandoffPending;
    private long toggledAt;
    private static final long STALE_SYNC_NANOS = 1_000_000_000L;
    private void setMode(boolean value, boolean notify) {
        if (notify) toggledAt = System.nanoTime();
        enabled = value;
        RobloxServer.clientEnabled = enabled;
        var mc = Minecraft.getInstance();
        if (mc.player != null) {
            RobloxServer.remote(mc.player.getUUID(), enabled);
            RobloxServer.applyStep(mc.player, enabled);
            mc.player.resetFallDistance();
            if (!enabled) {
                EquipClient.set(false);
                fly.reset();
                settleForVanilla(mc.player);
                com.roblocraft.VanillaModeHandoff.resolve(mc.player);
                vanillaHandoffPending = owner != mc.player || world == null || !world.terrainReady(mc.player.getX(), mc.player.getZ());
            } else vanillaHandoffPending = false;
            if (notify && ClientPlayNetworking.canSend(ModePayload.TYPE)) ClientPlayNetworking.send(new ModePayload(enabled));
        }
        RobloxCamera.INSTANCE.modeChanged();
        wasControlling = false;
    }
    private static final double VANILLA_HANDOFF_SPEED = .6;
    private void settleForVanilla(LocalPlayer player) {
        var v = player.getDeltaMovement();
        double horizontal = Math.hypot(v.x, v.z), scale = horizontal > VANILLA_HANDOFF_SPEED ? VANILLA_HANDOFF_SPEED / horizontal : 1;
        player.setDeltaMovement(v.x * scale, Math.max(-.9, Math.min(.9, v.y)), v.z * scale);
        player.yBodyRot = player.getYRot();
        player.yHeadRot = player.getYRot();
        tilt.identity();
        previousBody.identity();
        currentBody.identity();
        headTilt = Vec3.ZERO;
        previousHeadTilt = Vec3.ZERO;
    }
    /**
     * Join-time detection of a server without Roblocraft. The mod's payload channels are registered on the server, and the server announces its registered channels during the configuration phase,
     * so before the first play tick {@code canSend(ModePayload)} is true exactly when the server runs the mod (the integrated server always does). A vanilla, Paper or Fabric server without the mod announces none of ours.
     */
    public void joined() {
        owner = null;
        RobloxCamera.INSTANCE.resetZoom();
        vanillaHandoffPending = true;
        var mc = Minecraft.getInstance();
        boolean features = mc.hasSingleplayerServer() || ClientPlayNetworking.canSend(ModePayload.TYPE);
        RobloxServer.clientServerFeatures = features;
        RobloxServer.clearRemote();
        wasControlling = false;
        com.roblocraft.Roblocraft.LOGGER.info("[Roblocraft] server features {} (mod channels {})", features ? "available" : "unavailable: offline-only mode", features ? "registered" : "not registered by the server");
        if (!features) net.minecraft.client.gui.components.toasts.SystemToast.addOrUpdate(mc.getToasts(), new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(10000L), net.minecraft.network.chat.Component.literal("Roblocraft"), net.minecraft.network.chat.Component.literal("Roblocraft server features unavailable on this server"));
    }

    private void ensure(LocalPlayer player) {
        if (player == null) return;
        if (owner == player && controller != null && world != null && world.level() == player.level()) return;
        owner = player;
        pendingGearImpulse=Vec3.ZERO;pendingSupport=0;pendingBlast=null;
        fly.reset();
        world = new CharacterWorldAdapter(player.level());
        controller = new HumanoidController(world);
        controller.setYaw(Math.toRadians(player.yBodyRot));
        wasControlling = false;
        placed = null;
        lastDelta = null;
        RobloxCamera.INSTANCE.spawn(player);
        RobloxServer.applyStep(player, enabled);
        if (!enabled) vanillaHandoffPending = true;
    }

    private double presentedY(Humanoid h, double actual) {
        var type = h.stateType();
        boolean grounded = h.onFloor() && (type == StateType.RUNNING || type == StateType.LANDED || type == StateType.RUNNING_NO_PHYS || type == StateType.STRAFING_NO_PHYS);
        if (!grounded || Double.isNaN(shownY) || Math.abs(actual - shownY) > STEP_PRESENT_RANGE) { shownY = actual; return actual; }
        shownY = Math.max(actual - STEP_PRESENT_LAG, Math.min(actual + STEP_PRESENT_LAG, shownY + Math.max(-STEP_PRESENT_RATE, Math.min(STEP_PRESENT_RATE, actual - shownY))));
        return shownY;
    }

    private void resync(LocalPlayer player) {
        shownY = Double.NaN;
        var h = controller.humanoid();
        var delta = player.getDeltaMovement();
        h.sit = false; h.platformStanding = false; h.standKinematic = false; h.touchedHard = false;
        h.spawn(new Vector3d(player.getX() / STUD, player.getY() / STUD + HIP_HEIGHT, player.getZ() / STUD), Math.toRadians(player.yBodyRot), new Vector3d(delta.x, delta.y, delta.z).div(STUD * TICK));
        h.jumps = 0;
        placed = player.position();
        lastDelta = null;
        snapshotPose(h);
        previousBody.set(currentBody);
        previousHeadTilt = headTilt;
    }

    public void teleportYaw(double yaw){var p=Minecraft.getInstance().player;if(p==null)return;ensure(p);controller.setYaw(yaw);p.yBodyRot=(float)Math.toDegrees(yaw);p.yHeadRot=p.yBodyRot;snapshotPose(controller.humanoid());previousBody.set(currentBody);previousHeadTilt=headTilt;}

    private void snapshotPose(Humanoid h) {
        h.body.rotation(currentBody);
        var head = h.body.position(com.roblocraft.physics.HumanoidBody.HEAD, new Vector3d()).sub(h.body.position(new Vector3d())).sub(0, 1.5, 0);
        headTilt = new Vec3(head.x * STUD, head.y * STUD, head.z * STUD);
    }

    /**
     * Offline-only mode: vanilla travel (a server without Roblocraft only accepts vanilla movement), steered the way the Roblox camera steers the humanoid. The keys move the character relative to the camera and it turns
     * toward where it goes, so the vanilla input is rewritten to "walk forward" along that heading; a camera-relative view (first person, shift lock) aims the player along the camera instead.
     */
    public void steerVanilla(LocalPlayer player) {
        if (!active() || RobloxServer.clientServerFeatures || player != Minecraft.getInstance().player || !player.isAlive() || player.isPassenger() || player.isSleeping()) return;
        boolean descend = player.getAbilities().flying && Minecraft.getInstance().options.keyShift.isDown();
        player.input.shiftKeyDown = descend;
        if (RobloxCamera.INSTANCE.cameraRelative() || !RobloxCamera.INSTANCE.freeCursor()) {
            player.setYRot(RobloxCamera.INSTANCE.getYaw());
            player.setXRot(RobloxCamera.INSTANCE.getPitch());
            return;
        }
        double forward = player.input.forwardImpulse, left = player.input.leftImpulse, length = Math.hypot(forward, left);
        if (length < 1e-6) return;
        double yaw = Math.toRadians(RobloxCamera.INSTANCE.getYaw());
        double x = -Math.sin(yaw) * forward + Math.cos(yaw) * left, z = Math.cos(yaw) * forward + Math.sin(yaw) * left;
        float heading = (float)Math.toDegrees(Math.atan2(-x, z));
        player.setYRot(heading);
        player.yHeadRot = heading;
        player.input.forwardImpulse = (float)Math.min(1, length);
        player.input.leftImpulse = 0;
    }

    private int steeredVehicle = Integer.MIN_VALUE;

    public void steerMount(LocalPlayer player) {
        if (!active() || player != Minecraft.getInstance().player || !player.isPassenger() || !player.isAlive()) { steeredVehicle = Integer.MIN_VALUE; return; }
        var vehicle = player.getVehicle();
        if (vehicle instanceof net.minecraft.world.entity.vehicle.Boat || vehicle instanceof net.minecraft.world.entity.vehicle.AbstractMinecart || vehicle.getControllingPassenger() != player) return;
        if (steeredVehicle != vehicle.getId()) { steeredVehicle = vehicle.getId(); player.setYRot(vehicle.getYRot()); player.yHeadRot = vehicle.getYRot(); }
        if (RobloxCamera.INSTANCE.cameraRelative()) {
            player.setYRot(RobloxCamera.INSTANCE.getYaw());
            return;
        }
        double forward = player.input.forwardImpulse, left = player.input.leftImpulse, length = Math.hypot(forward, left);
        if (length < 1e-6) return;
        double yaw = Math.toRadians(RobloxCamera.INSTANCE.getYaw());
        double x = -Math.sin(yaw) * forward + Math.cos(yaw) * left, z = Math.cos(yaw) * forward + Math.sin(yaw) * left;
        float heading = (float)Math.toDegrees(Math.atan2(-x, z));
        player.setYRot(heading);
        player.yHeadRot = heading;
        player.input.forwardImpulse = (float)Math.min(1, length);
        player.input.leftImpulse = 0;
    }

    public void move(LocalPlayer player) {
        ensure(player);
        if(LuauClient.waiting()){if(!wasControlling){resync(player);wasControlling=true;}player.setDeltaMovement(Vec3.ZERO);player.resetFallDistance();return;}
        if (!world.terrainReady(player.getX(), player.getZ())) {
            wasControlling = false;
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            return;
        }
        if (flying()) { moveFly(player); return; }
        fly.setActive(false);
        var h = controller.humanoid();
        if (!wasControlling || placed == null || player.position().distanceToSqr(placed) > 1e-6) resync(player);
        wasControlling = true;
        player.setSprinting(false);
        player.input.shiftKeyDown = false;
        double yaw = Math.toRadians(RobloxCamera.INSTANCE.getYaw());
        if (RobloxAutotest.avatarScenario()) yaw = 0;
        double pitch = Math.toRadians(RobloxCamera.INSTANCE.getPitch());
        double forward = player.input.forwardImpulse;
        double left = player.input.leftImpulse;
        if (RobloxAutotest.running()) { forward = RobloxAutotest.forward(); left = 0; }
        boolean jump = RobloxAutotest.running() ? RobloxAutotest.jump() : Minecraft.getInstance().options.keyJump.isDown();
        if (!com.roblocraft.luau.client.ClientHost.controlsEnabled()) { forward = 0; left = 0; jump = false; }
        com.roblocraft.luau.client.ClientHost.controllerInput(forward, left, jump);
        world.refresh(player.getX(), player.getY(), player.getZ());
        external(player, h);
        blast(h, player);
        if(pendingSupport>0){
            var v=h.body.velocity(new Vector3d());
            h.body.setVelocity(new Vector3d(v.x,Math.max(v.y,pendingSupport),v.z),h.body.angularVelocity(new Vector3d()));
            pendingSupport=0;
            h.setActivatePhysics(true,new Vector3d());
        }
        if(pendingGearImpulse.lengthSqr()>0){
            var impulse=new Vector3d(pendingGearImpulse.x,pendingGearImpulse.y,pendingGearImpulse.z).div(STUD).mul(com.roblocraft.physics.HumanoidBody.MASS_TOTAL);
            pendingGearImpulse=Vec3.ZERO;
            h.body.impulse(impulse.x,impulse.y,impulse.z);
            h.setActivatePhysics(true,new Vector3d());
        }
        if (com.roblocraft.client.gear.GearClientState.hop(player.getId())) {
            if(com.roblocraft.DoomspireRule.remote()){
                h.setMod("linked_sword_lunge",LINKED_LUNGE);
                if(h.stateType()==StateType.RUNNING_NO_PHYS||h.stateType()==StateType.STRAFING_NO_PHYS)h.setActivatePhysics(true,new Vector3d());
            }
            else{var v=h.body.velocity(new Vector3d());h.body.setVelocity(new Vector3d(v.x,10,v.z),h.body.angularVelocity(new Vector3d()));h.removeMod("linked_sword_lunge");}
        }else h.removeMod("linked_sword_lunge");
        // Humanoid:Move(vector, relativeToCamera): unit direction in the camera's frame, flattened to its heading unless swimming
        double length = Math.hypot(forward, left);
        var move = new Vector3d();
        if (length > 0) {
            double f = forward / Math.max(1, length), r = -left / Math.max(1, length);
            boolean swim = h.stateType() == StateType.SWIMMING;
            double cp = swim ? Math.cos(pitch) : 1;
            move.set(-Math.sin(yaw) * cp * f - Math.cos(yaw) * r, swim ? -Math.sin(pitch) * f : 0, Math.cos(yaw) * cp * f - Math.sin(yaw) * r);
            if (move.lengthSquared() > 0) move.normalize();
        }
        h.moveDirection.set(move);
        h.walkDirection.zero();
        h.percentWalkSpeed = 1;
        h.jumpInput = jump;
        h.cameraRelative = RobloxCamera.INSTANCE.cameraRelative();
        h.cameraLook.set(-Math.sin(yaw), 0, Math.cos(yaw));
        h.health = player.isAlive() ? 100 : 0;
        var luauRoot = h.body.position(new Vector3d());
        LuauClient.apply(h, luauRoot.x, luauRoot.z, move);
        double gyroYaw = LuauClient.gyroYaw();
        if (!Double.isNaN(gyroYaw)) {
            double diff = gyroYaw - controller.getYaw();
            diff -= Math.floor(diff / (Math.PI * 2) + .5) * Math.PI * 2;
            controller.setYaw(controller.getYaw() + diff * .3);
        }
        var before = controller.getState();
        previousBody.set(currentBody);
        previousHeadTilt = headTilt;
        h.tick(WORLD_STEPS);
        if(LuauClient.seated())h.hold(new Vector3d(player.getX()/STUD,player.getY()/STUD+HIP_HEIGHT,player.getZ()/STUD),Math.toRadians(player.getYRot()));
        var root = h.body.position(new Vector3d());
        if (!Double.isFinite(root.x + root.y + root.z)) { wasControlling = false; return; }
        player.setPos(root.x * STUD, presentedY(h, (root.y - HIP_HEIGHT) * STUD), root.z * STUD);
        placed = player.position();
        var velocity = h.body.velocity(new Vector3d());
        player.setOnGround(h.onFloor() && velocity.y <= 1);
        lastDelta = new Vec3(velocity.x, velocity.y, velocity.z).scale(STUD * TICK);
        player.setDeltaMovement(lastDelta);
        player.resetFallDistance();
        snapshotPose(h);
        if (RobloxAutotest.running() && before != controller.getState()) RobloxAutotest.transition(before, controller.getState());
        for (int i = 0; i < SUBSTEPS; i++) RobloxAutotest.sample(player);
        player.yBodyRot = (float)Math.toDegrees(controller.getYaw());
        player.yHeadRot = player.yBodyRot;
        tilt.set(new Quaternionf().rotationY((float)(Math.PI - controller.getYaw())).conjugate().mul(new Quaternionf((float)currentBody.x, (float)currentBody.y, (float)currentBody.z, (float)currentBody.w)));
        if (!RobloxCamera.INSTANCE.freeCursor()) {
            player.setYRot(RobloxCamera.INSTANCE.getYaw());
            player.setXRot(RobloxCamera.INSTANCE.getPitch());
        }
    }

    /** Velocity the server added (explosions, knockback) since the character last wrote its own: the engine's impulse on the assembly, waking the physics. */
    private static final Humanoid.Mod LINKED_LUNGE=new Humanoid.Mod(){
        @Override public void kernelForce(Humanoid h){
            double speed=14.5,cap=5000;
            double force=Math.clamp(1250*(speed-h.body.velocity(new Vector3d()).y),-cap,cap);
            h.body.forceAtCenter(0,force,0);
        }
    };
    private Vec3 pendingGearImpulse=Vec3.ZERO;
    private double pendingSupport;
    public void gearImpulse(Vec3 velocity,boolean support){
        if(!active())return;
        if(support)pendingSupport=Math.max(pendingSupport,velocity.y/STUD);
        else pendingGearImpulse=pendingGearImpulse.add(velocity);
    }
    private Vec3 pendingBlast;
    private float pendingRadius, pendingPressure;
    /** A server blast near the character: queued, then applied as Explosion::doBlast does to the assembly on the next client tick. */
    public void blast(Vec3 center, float radius, float pressure) {
        if (pressure <= 0 || !active() || !RobloxServer.clientServerFeatures) return;
        pendingBlast = center; pendingRadius = radius; pendingPressure = pressure;
    }

    private void blast(Humanoid h, LocalPlayer player) {
        var center = pendingBlast;
        pendingBlast = null;
        if (center == null || player.isCreative() || player.isSpectator() || h.state().kinematicHold()) return;
        var impulse = h.body.blast(center.x / STUD, center.y / STUD, center.z / STUD, pendingRadius / STUD, pendingPressure);
        if (impulse.lengthSquared() > 0) h.setActivatePhysics(true, impulse);
    }

    private void external(LocalPlayer player, Humanoid h) {
        if (lastDelta == null) return;
        var diff = player.getDeltaMovement().subtract(lastDelta);
        if (diff.lengthSqr() < .15 * .15) return;
        var impulse = new Vector3d(diff.x, diff.y, diff.z).div(STUD * TICK).mul(com.roblocraft.physics.HumanoidBody.MASS_TOTAL);
        if (h.state().kinematicHold()) return;
        h.body.impulse(impulse.x, impulse.y, impulse.z);
        if (h.stateType() == StateType.RUNNING_NO_PHYS || h.stateType() == StateType.STRAFING_NO_PHYS) h.setActivatePhysics(true, new Vector3d());
    }

    private void moveFly(LocalPlayer player) {
        wasControlling = false;
        fly.setActive(true);
        player.setSprinting(false);
        player.input.shiftKeyDown = false;
        var mc = Minecraft.getInstance();
        double yaw = Math.toRadians(RobloxCamera.INSTANCE.getYaw());
        double pitch = Math.toRadians(RobloxCamera.INSTANCE.getPitch());
        double forward = mc.screen == null ? player.input.forwardImpulse : 0;
        double left = mc.screen == null ? player.input.leftImpulse : 0;
        boolean up = mc.screen == null && mc.options.keyJump.isDown();
        boolean down = mc.screen == null && RoblocraftClient.flyDown.isDown();
        if (SmoothAutotest.running()) { forward=SmoothAutotest.forward();left=0;up=false;down=false; }
        if (FlyAutotest.running()) { forward = FlyAutotest.forward(); left = 0; up = FlyAutotest.up(); down = FlyAutotest.down(); }
        if (!com.roblocraft.luau.client.ClientHost.controlsEnabled()) { forward = 0; left = 0; up = false; down = false; }
        com.roblocraft.luau.client.ClientHost.controllerInput(forward, left, up);
        com.roblocraft.humanoid.Vector direction = new com.roblocraft.humanoid.Vector(-Math.sin(yaw)*forward + Math.cos(yaw)*left, 0, Math.cos(yaw)*forward + Math.sin(yaw)*left);
        for (int i = 0; i < SUBSTEPS; i++) {
            com.roblocraft.humanoid.Vector delta = fly.step(direction, yaw, pitch, up, down, player.getAbilities().getFlyingSpeed());
            player.move(MoverType.SELF, new Vec3(delta.x(),delta.y(),delta.z()).scale(STUD));
            if (player.onGround() && delta.y() < 0) {
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
                fly.setActive(false);
                break;
            }
        }
        com.roblocraft.humanoid.Vector v = fly.velocity();
        player.setDeltaMovement(new Vec3(v.x(),v.y(),v.z()).scale(STUD*TICK));
        player.resetFallDistance();
        player.yBodyRot = (float)Math.toDegrees(fly.yaw());
        player.yHeadRot = player.yBodyRot;
        player.setYRot(RobloxCamera.INSTANCE.getYaw());
        player.setXRot(RobloxCamera.INSTANCE.getPitch());
        var h = controller.humanoid();
        h.platformStanding = true;
        h.standKinematic = true;
        h.tick(WORLD_STEPS);
        if(LuauClient.seated())h.hold(new Vector3d(player.getX()/STUD,player.getY()/STUD+HIP_HEIGHT,player.getZ()/STUD),Math.toRadians(player.getYRot()));
        h.hold(new Vector3d(player.getX() / STUD, player.getY() / STUD + HIP_HEIGHT, player.getZ() / STUD), fly.yaw());
        placed = player.position();
        previousBody.set(currentBody);
        previousHeadTilt = headTilt;
        snapshotPose(h);
    }

    /** Vanilla travel while the character is not in control: riding is the Seated state, and Minecraft owns where the seat is. */
    public void fallback(LocalPlayer player) {
        wasControlling = false;
        fly.setActive(false);
        if (!player.isAlive()) fly.reset();
        if (active() && player == Minecraft.getInstance().player && player.isPassenger()) {
            ensure(player);
            var h = controller.humanoid();
            h.sit = true;
            h.tick(WORLD_STEPS);
        if(LuauClient.seated())h.hold(new Vector3d(player.getX()/STUD,player.getY()/STUD+HIP_HEIGHT,player.getZ()/STUD),Math.toRadians(player.getYRot()));
            h.hold(new Vector3d(player.getX() / STUD, player.getY() / STUD + HIP_HEIGHT, player.getZ() / STUD), Math.toRadians(player.yBodyRot));
        }
    }
}
