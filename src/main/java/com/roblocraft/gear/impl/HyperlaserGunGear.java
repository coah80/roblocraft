package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class HyperlaserGunGear extends GearBehavior {
    public static final int DEMATERIALIZE_TICKS = 18;
    private static final List<Dematerializing> PENDING = new ArrayList<>();
    private record Dematerializing(ServerLevel level, int victim, UUID owner, long dieAt) {}
    private final Map<UUID, Long> reloadAt = new HashMap<>();
    public HyperlaserGunGear() { super(GearKind.HYPERLASER_GUN); }
    @Override public boolean perInstanceCooldown() { return true; }
    @Override public void register() {
        if (HyperlaserShotEntity.TYPE == null) return;
        PayloadTypeRegistry.playS2C().register(HyperlaserHitPayload.TYPE, HyperlaserHitPayload.CODEC);
    }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f().translation(0, -.1f, .75f); }
    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        if (!player.isAlive() || player.getHealth() <= 0) return false;
        Matrix4f hand = GearHandles.hand(player, kind);
        Vec3 nozzle = GearHandles.point(hand, 0, .4f, -1.1f);
        Vec3 aim = target.subtract(nozzle);
        if (aim.lengthSqr() < 1e-6) aim = direction;
        aim = aim.normalize();
        Vec3 start = nozzle.add(aim.scale(1.5 * GearMath.STUD));
        var level = player.serverLevel();
        if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(start))) return false;
        var shot = new HyperlaserShotEntity(HyperlaserShotEntity.TYPE, level);
        shot.setPos(start);
        shot.launch(player, aim.scale(100 * GearMath.STUD));
        level.addFreshEntity(shot);
        GearServer.sound(level, player.position(), "hyperlaser_gun_130113322", .5f, 1);
        reloadAt.put(GearInstanceIds.id(player), level.getGameTime() + 12);
        return true;
    }
    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        var ids = GearInstanceIds.instances(player, kind);
        UUID previous = GearInstanceIds.held(player, kind);if (previous != null) ids.add(previous);
        long now = player.serverLevel().getGameTime();
        for (UUID id : ids) {
            Long at = reloadAt.get(id);
            if (at == null || now < at) continue;
            reloadAt.remove(id);
            GearServer.sound(player.serverLevel(), player.position(), "hyperlaser_gun_130113370", .5f, 1);
        }
    }
    public static void dematerialize(ServerLevel level, LivingEntity victim, ServerPlayer owner) {
        for (Dematerializing pending : PENDING) if (pending.victim == victim.getId()) return;
        if (victim instanceof Mob mob) mob.setNoAi(true);
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked = true;
        PENDING.add(new Dematerializing(level, victim.getId(), owner == null ? null : owner.getUUID(), level.getGameTime() + DEMATERIALIZE_TICKS));
        var payload = new HyperlaserHitPayload(victim.getId(), DEMATERIALIZE_TICKS);
        if (victim instanceof ServerPlayer self) ServerPlayNetworking.send(self, payload);
        for (var viewer : PlayerLookup.tracking(victim)) ServerPlayNetworking.send(viewer, payload);
    }
    @Override public void levelTick(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Dematerializing> it = PENDING.iterator(); it.hasNext(); ) {
            Dematerializing pending = it.next();
            if (pending.level != level) continue;
            var entity = level.getEntity(pending.victim);
            if (!(entity instanceof LivingEntity living)) { it.remove(); continue; }
            if (!living.isAlive()) { if (!(living instanceof Player)) living.remove(Entity.RemovalReason.KILLED); it.remove(); continue; }
            living.setDeltaMovement(Vec3.ZERO);
            if (now < pending.dieAt) continue;
            it.remove();
            ServerPlayer owner = pending.owner == null ? null : level.getServer().getPlayerList().getPlayer(pending.owner);
            GearServer.damage(living, 10000, owner);
            if (!(living instanceof Player)) {
                if (living.isAlive()) { living.setHealth(0); living.die(GearServer.source(level, "gear", owner)); }
                living.remove(Entity.RemovalReason.KILLED);
            }
        }
    }
    @Override public void reset(ServerPlayer player, GearServer.State state) {
        for (UUID id : GearInstanceIds.instances(player, kind)) reloadAt.remove(id);
        GearInstanceIds.forget(player);
    }
}
