package com.roblocraft.client.gear.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.avatar.VanillaAvatarPose;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.client.gear.GearClientState;
import com.roblocraft.client.gear.GearRenderer;
import com.roblocraft.gear.GearBehaviors;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import com.roblocraft.gear.impl.ClassicSwordGear;
import com.roblocraft.humanoid.Humanoid;
import com.roblocraft.physics.HumanoidBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

public class ClassicSwordClientGear extends GearClientBehavior {
    protected final float sx, sy, sz, alpha, reflectance;
    protected final int color;
    protected final boolean plain;
    private long seenLunge = -100;
    private boolean hopping;

    protected ClassicSwordClientGear(GearKind kind, float sx, float sy, float sz, int color, float alpha, float reflectance, boolean plain) {
        super(kind);
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.color = color;
        this.alpha = alpha;
        this.reflectance = reflectance;
        this.plain = plain;
    }

    @Override public void tick(Minecraft mc, boolean held) {
        if (mc.player == null || mc.level == null || !RobloxServer.serverPresent() || !RobloxPlayerState.INSTANCE.isEnabled()) return;
        if (!(GearBehaviors.get(kind) instanceof ClassicSwordGear sword)) return;
        var humanoid = RobloxPlayerState.INSTANCE.getController().humanoid();
        long now = mc.level.getGameTime();
        long lunge = GearClientState.lunge(kind, mc.player.getId());
        if (held && lunge != seenLunge && now < lunge + sword.hopTicks) {
            seenLunge = lunge;
            humanoid.setMod(HOP_KEY, new LungeHop(sword));
            hopping = true;
        }
        if (hopping && now >= seenLunge + sword.hopTicks) stopHop(humanoid);
    }

    @Override public void disconnect() {
        if (hopping && RobloxPlayerState.INSTANCE.isEnabled()) stopHop(RobloxPlayerState.INSTANCE.getController().humanoid());
        hopping = false;
        seenLunge = -100;
    }

    private void stopHop(Humanoid humanoid) {
        humanoid.removeMod(HOP_KEY);
        hopping = false;
    }

    private static final String HOP_KEY = "classic_sword_lunge";
    private static final double BODY_VELOCITY_P = 1250;

    private static final class LungeHop implements Humanoid.Mod {
        private final double velocity, cap, mass;
        private final Vector3d scratch = new Vector3d();

        LungeHop(ClassicSwordGear sword) {
            velocity = sword.hopVelocity;
            mass = HumanoidBody.MASS_TOTAL + sword.handleMass;
            cap = sword.hopMaxForce < 0 ? HumanoidBody.MASS_TOTAL * 196.2 : sword.hopMaxForce;
        }

        @Override public void kernelForce(Humanoid humanoid) {
            humanoid.body.velocity(scratch);
            double force = Math.clamp(mass * BODY_VELOCITY_P * (velocity - scratch.y), -cap, cap);
            humanoid.body.forceAtCenter(0, force, 0);
        }
    }

    public Vector3f heldScale() {
        return new Vector3f(sx, sy, sz);
    }

    @Override public boolean renderHeld(ItemStack item, int player, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.scale(sx, sy, sz);
        var texture = plain ? GearServer.id("textures/avatar/white.png") : GearServer.id("textures/gear/" + kind.texture.toLowerCase(java.util.Locale.ROOT) + ".png");
        GearRenderer.mesh(kind.mesh, texture, color, stack, buffers, light, alpha, plain ? reflectance : 0);
        stack.popPose();
        return true;
    }

    public static Vector3f handle(AbstractClientPlayer player, GearKind kind, float partial) {
        var pos = player.getPosition(partial);
        var fallback = new Vector3f((float) pos.x, (float) pos.y + 1.2f, (float) pos.z);
        var def = AvatarClient.definition(player);
        if (def == null) return fallback;
        boolean r15 = def.isR15() && def.layout() != null;
        Matrix4f[] pose15 = r15 ? AvatarClient.poses15(player, partial) : null;
        Matrix4f[] pose = r15 ? def.layout().compat(pose15) : AvatarClient.poses(player, partial);
        var m = new Matrix4f().translation((float) pos.x, (float) pos.y, (float) pos.z).scale(R6Rig.STUD).mul(VanillaAvatarPose.root(player, partial));
        if (r15) m.mul(def.layout().grip(pose15, false));
        else if (pose != null && pose.length > 2 && pose[2] != null) m.mul(R6Rig.grip(pose[2]));
        m.mul(AvatarClient.gearGrip(player, kind, partial));
        return m.getTranslation(fallback);
    }
}
