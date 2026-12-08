package com.roblocraft.client.gear.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AnimationLibrary;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.ObjMesh;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearMath;
import com.roblocraft.gear.GearServer;
import com.roblocraft.gear.GrappleHookEntity;
import com.roblocraft.gear.GrappleReleasePayload;
import com.roblocraft.gear.GrappleStatePayload;
import com.roblocraft.humanoid.Humanoid;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class GrappleHookClientGear extends GearClientBehavior {
    private static final Map<Integer, Pull> PULLS = new HashMap<>();
    private static final Map<Integer, Boolean> PINNED = new HashMap<>();
    private static boolean receiver, modded, jumpSent;
    private static final String CROUCH = "gear_grapple_hook_287325678";
    private record Pull(boolean pulling, boolean crouching, double x, double y, double z) {}
    public static net.minecraft.world.phys.Vec3 mcPull(int player) { Pull state = PULLS.get(player); return state == null || !state.pulling ? null : new net.minecraft.world.phys.Vec3(state.x, state.y, state.z); }
    private final Humanoid.Mod pull = new Humanoid.Mod() {
        @Override public void beforeStep(Humanoid humanoid) {
            humanoid.setActivatePhysics(true, new Vector3d());
            if (!humanoid.jumpInput) jumpSent = false;
            else if (!jumpSent) { jumpSent = true; release(); }
        }
        @Override public void removed(Humanoid humanoid) { humanoid.setActivatePhysics(false, new Vector3d()); }
        @Override public void kernelForce(Humanoid humanoid) {
            var mc = Minecraft.getInstance();
            if (mc.player == null) return;
            Pull state = PULLS.get(mc.player.getId());
            if (state == null || !state.pulling) return;
            var pos = humanoid.body.position(new Vector3d());
            var vel = humanoid.body.velocity(new Vector3d());
            double tx = state.x / GearMath.STUD, ty = state.y / GearMath.STUD, tz = state.z / GearMath.STUD;
            humanoid.body.forceAtCenter(force(tx - pos.x, vel.x), force(ty - pos.y, vel.y), force(tz - pos.z, vel.z));
            double err = Humanoid.radWrap(Humanoid.heading(tx - pos.x, tz - pos.z) - humanoid.torsoHeading());
            var ang = humanoid.body.angularVelocity(new Vector3d());
            humanoid.body.torque(0, Math.clamp(3000 * err - 500 * ang.y, -100000, 100000), 0);
        }
    };
    public GrappleHookClientGear() { super(GearKind.GRAPPLE_HOOK); }
    private static double force(double offset, double velocity) { return Math.clamp(3000 * offset - 1000 * velocity, -1000000, 1000000); }
    @Override public int[] keys() { return new int[]{GLFW.GLFW_KEY_Q, GLFW.GLFW_KEY_C}; }
    @Override public void initialize() {
        if (receiver) return;
        receiver = true;
        ClientPlayNetworking.registerGlobalReceiver(GrappleStatePayload.TYPE, (payload, context) -> context.client().execute(() ->
                PULLS.put(payload.player(), new Pull(payload.pulling(), payload.crouching(), payload.x(), payload.y(), payload.z()))));
    }
    public void mcRelease() { release(); }
    private void release() {
        var mc = Minecraft.getInstance();
        if (!RobloxServer.serverPresent() || mc.player == null || !ClientPlayNetworking.canSend(GrappleReleasePayload.TYPE)) return;
        ClientPlayNetworking.send(new GrappleReleasePayload(com.roblocraft.client.gear.GearClient.slot(GearKind.GRAPPLE_HOOK)));
    }
    @Override public void tick(Minecraft mc, boolean held) {
        if (!RobloxServer.serverPresent() || mc.player == null || mc.level == null) { drop(); return; }
        Pull state = PULLS.get(mc.player.getId());
        boolean pulling = held && state != null && state.pulling;
        var humanoid = RobloxPlayerState.INSTANCE.getController() == null ? null : RobloxPlayerState.INSTANCE.getController().humanoid();
        if (humanoid != null) {
            if (pulling && !modded) { humanoid.setMod("grapple", pull); modded = true; }
            if (!pulling && modded) { humanoid.removeMod("grapple"); modded = false; }
        }
        float time = (mc.level.getGameTime() % 20) * .05f;
        var clip = AnimationLibrary.TRACKS.get(CROUCH);
        Set<Integer> live = new HashSet<>();
        if (clip != null) for (var player : mc.level.players()) {
            Pull theirs = PULLS.get(player.getId());
            if (theirs == null || !theirs.crouching || !(player instanceof AbstractClientPlayer avatar)) continue;
            live.add(player.getId());
            boolean r15 = AvatarClient.r15(avatar);
            var sampled = clip.sample(time);
            if (r15) AvatarClient.r15Animator(avatar).pinPoses(retarget(sampled));
            else AvatarClient.animator(avatar).pinPoses(sampled);
            PINNED.put(player.getId(), r15);
        }
        for (var id : new HashSet<>(PINNED.keySet())) {
            if (live.contains(id)) continue;
            if (mc.level.getEntity(id) instanceof AbstractClientPlayer avatar) {
                if (PINNED.get(id)) AvatarClient.r15Animator(avatar).pinPoses(null);
                else AvatarClient.animator(avatar).pinPoses(null);
            }
            PINNED.remove(id);
        }
    }
    private static Map<String, R6Rig.Pose> retarget(Map<String, R6Rig.Pose> r6) {
        var out = new HashMap<String, R6Rig.Pose>();
        put(out, r6, "Head", "Head");
        put(out, r6, "Torso", "UpperTorso");
        put(out, r6, "Torso", "LowerTorso");
        put(out, r6, "Right Arm", "RightUpperArm");
        put(out, r6, "Left Arm", "LeftUpperArm");
        put(out, r6, "Right Leg", "RightUpperLeg");
        put(out, r6, "Left Leg", "LeftUpperLeg");
        return Map.copyOf(out);
    }
    private static void put(Map<String, R6Rig.Pose> out, Map<String, R6Rig.Pose> r6, String from, String to) {
        var pose = r6.get(from);
        if (pose != null) out.put(to, pose);
    }
    @Override public void render(WorldRenderContext context, boolean held) {
        if (!RobloxServer.serverPresent() || context.matrixStack() == null || context.consumers() == null || Minecraft.getInstance().level == null) return;
        var camera = context.camera().getPosition();
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (var entity : com.roblocraft.client.ClientEntities.others()) {
            if (!(entity instanceof GrappleHookEntity hook)) continue;
            if (!(Minecraft.getInstance().level.getEntity(hook.ownerEntity()) instanceof AbstractClientPlayer player)) continue;
            Vec3 end = hook.getPosition(partial);
            Vec3 start = player.getPosition(partial).add(0, 1.15, 0).add(player.getLookAngle().scale(.45));
            rope(context, camera, start, end);
        }
    }
    private static void rope(WorldRenderContext context, Vec3 camera, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 mid = start.add(end).scale(.5);
        var stack = context.matrixStack();
        stack.pushPose();
        stack.translate(mid.x - camera.x, mid.y - camera.y, mid.z - camera.z);
        stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), delta.normalize().toVector3f()));
        float radius = .018f, half = (float) length / 2;
        DebugRenderer.renderFilledBox(stack, context.consumers(), -radius, -half, -radius, radius, half, radius, 0, 0, 0, 1);
        stack.popPose();
    }
    @Override public boolean renderHeld(ItemStack item, int player, PoseStack stack, MultiBufferSource buffers, int light) {
        if (!RobloxServer.serverPresent() || Minecraft.getInstance().level == null) return false;
        boolean bare = false;
        for (var entity : com.roblocraft.client.ClientEntities.others())
            if (entity instanceof GrappleHookEntity hook && hook.ownerEntity() == player) bare = true;
        if (!bare) return false;
        stack.pushPose();
        stack.scale(.4f, .4f, .4f);
        VertexLighting.mesh(ObjMesh.get("gear/grapple_hook_30308256").vertices(), GearServer.id("textures/gear/grapple_hook_handle.png"), stack, buffers, light, 1, 1, 1, 1);
        stack.popPose();
        return true;
    }
    private void drop() {
        if (!modded) return;
        var controller = RobloxPlayerState.INSTANCE.getController();
        if (controller != null) controller.humanoid().removeMod("grapple");
        modded = false;
    }
    @Override public void disconnect() { PULLS.clear(); PINNED.clear(); drop(); jumpSent = false; }
}
