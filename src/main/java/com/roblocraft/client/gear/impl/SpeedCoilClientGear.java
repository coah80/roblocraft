package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.fx.EffectDefinitions;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.fx.ParticleEmitter;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearItem;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearMath;
import com.roblocraft.humanoid.Humanoid;
import com.roblocraft.humanoid.RobloxConstants;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

public final class SpeedCoilClientGear extends GearClientBehavior {
    private static final Humanoid.Mod BOOST = new Humanoid.Mod() {
        @Override public void beforeStep(Humanoid humanoid) { humanoid.walkSpeed = 32; }
        @Override public void removed(Humanoid humanoid) { humanoid.walkSpeed = RobloxConstants.WALK_SPEED; }
    };
    private final Map<Integer, List<ParticleEmitter>> smoke = new HashMap<>();
    private boolean on;
    public SpeedCoilClientGear() { super(GearKind.SPEED_COIL); }
    @Override public void tick(Minecraft mc, boolean held) {
        var player = mc.player;
        if (player == null || mc.level == null) return;
        if (!RobloxServer.serverPresent()) {
            if (on) { on = false; RobloxPlayerState.INSTANCE.getController().humanoid().removeMod("speed_coil"); }
            for (var list : smoke.values()) FxSystem.stop(list);
            smoke.clear();
            return;
        }
        var state = RobloxPlayerState.INSTANCE;
        if (held && RobloxServer.enabled(player) && state.controls(player)) { state.getController().humanoid().setMod("speed_coil", BOOST); on = true; }
        else if (on) { state.getController().humanoid().removeMod("speed_coil"); on = false; }
        var seen = new HashSet<Integer>();
        for (var entity : mc.level.players()) {
            if (!(entity instanceof AbstractClientPlayer p)) continue;
            if (!com.roblocraft.gear.GearHands.held(p, kind)) continue;
            seen.add(p.getId());
            boolean emitting = speed(p) > 10;
            var list = smoke.get(p.getId());
            if (emitting && list == null) {
                var settings = EffectDefinitions.smoke(.5f, 2, .25f, 0xffffff).getFirst();
                settings.box = 0;
                smoke.put(p.getId(), FxSystem.attach(List.of(settings), frame(p, 1)));
            } else if (!emitting && list != null) {
                FxSystem.stop(list);
                smoke.remove(p.getId());
            }
        }
        smoke.keySet().removeIf(id -> {
            if (seen.contains(id)) return false;
            FxSystem.stop(smoke.get(id));
            return true;
        });
    }
    @Override public void render(WorldRenderContext context, boolean held) {
        if (context.world() == null) return;
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (var entity : context.world().players()) {
            if (!(entity instanceof AbstractClientPlayer p)) continue;
            var list = smoke.get(p.getId());
            if (list == null) continue;
            var frame = frame(p, partial);
            var velocity = p.getDeltaMovement();
            for (var emitter : list) {
                emitter.frame.set(frame).translate(new Vector3f(emitter.settings.offset).mul(ParticleEmitter.STUD));
                emitter.linear.set((float) velocity.x * 20, (float) velocity.y * 20, (float) velocity.z * 20);
            }
        }
    }
    @Override public void disconnect() {
        if (on) {
            on = false;
            var player = Minecraft.getInstance().player;
            if (player != null && RobloxPlayerState.INSTANCE.controls(player)) RobloxPlayerState.INSTANCE.getController().humanoid().removeMod("speed_coil");
        }
        for (var list : smoke.values()) FxSystem.stop(list);
        smoke.clear();
    }
    private static float speed(AbstractClientPlayer player) {
        var mc = Minecraft.getInstance();
        if (player == mc.player && mc.player != null && RobloxPlayerState.INSTANCE.controls(mc.player)) return (float) RobloxPlayerState.INSTANCE.getController().getSpeed();
        var v = player.getDeltaMovement();
        return (float) (Math.hypot(v.x, v.z) * 20 / GearMath.STUD);
    }
    private static Matrix4f frame(AbstractClientPlayer player, float partial) {
        var pos = player.getPosition(partial);
        float yaw = (float) Math.toRadians(180 - Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        float root = AvatarClient.rootHeight(player) * (float) GearMath.STUD;
        return new Matrix4f().translation((float) pos.x, (float) pos.y + root, (float) pos.z).rotateY(yaw).translate(0, -3.5f * (float) GearMath.STUD, 0).rotateX((float) (Math.PI / 4));
    }
}
