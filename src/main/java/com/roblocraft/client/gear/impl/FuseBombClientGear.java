package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.fx.EffectDefinitions;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.fx.ParticleEmitter;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.client.gear.GearClientState;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearProjectile;
import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

public final class FuseBombClientGear extends GearClientBehavior {
    private record Sparks(int color, List<ParticleEmitter> emitters) {}
    private final Map<Integer, Sparks> sparks = new HashMap<>();
    public FuseBombClientGear() { super(GearKind.FUSE_BOMB); }
    @Override public GearClientState.CursorKind cursor() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !RobloxServer.serverPresent() || !RobloxServer.enabled(mc.player)) return null;
        return GearClientState.enabled(kind) ? GearClientState.CursorKind.ARROW : GearClientState.CursorKind.ARROW_FAR;
    }
    @Override public void tick(Minecraft mc, boolean held) {
        if (mc.level == null || mc.player == null) return;
        if (!RobloxServer.serverPresent()) { disconnect(); return; }
        var seen = new HashSet<Integer>();
        var box = mc.player.getBoundingBox().inflate(128);
        for (var bomb : com.roblocraft.client.ClientEntities.nearby(GearServer.PROJECTILE, box, e -> e.kind() == GearKind.FUSE_BOMB && !e.isRemoved())) {
            seen.add(bomb.getId());
            var current = sparks.get(bomb.getId());
            if (current == null || current.color != bomb.color()) {
                if (current != null) FxSystem.stop(current.emitters);
                var frame = frame(bomb, 1);
                sparks.put(bomb.getId(), new Sparks(bomb.color(), FxSystem.attach(EffectDefinitions.sparkles(bomb.color()), frame)));
            }
        }
        sparks.keySet().removeIf(id -> {
            if (seen.contains(id)) return false;
            FxSystem.stop(sparks.get(id).emitters);
            return true;
        });
    }
    @Override public void render(WorldRenderContext context, boolean held) {
        if (context.world() == null) return;
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (var entry : sparks.entrySet()) {
            if (!(context.world().getEntity(entry.getKey()) instanceof GearProjectile bomb)) continue;
            var frame = frame(bomb, partial);
            for (var emitter : entry.getValue().emitters) { emitter.frame.set(frame).translate(new Vector3f(emitter.settings.offset).mul(ParticleEmitter.STUD)); emitter.linear.set((float) bomb.getDeltaMovement().x * 20, (float) bomb.getDeltaMovement().y * 20, (float) bomb.getDeltaMovement().z * 20); }
        }
    }
    @Override public void disconnect() {
        for (var spark : sparks.values()) FxSystem.stop(spark.emitters);
        sparks.clear();
    }
    private static Matrix4f frame(GearProjectile bomb, float partial) {
        var pos = bomb.getPosition(partial);
        return new Matrix4f().translation((float) pos.x, (float) pos.y, (float) pos.z);
    }
}
