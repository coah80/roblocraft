package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GrappleHookGear extends GearBehavior {
    private static final int KEY_Q = 81, KEY_C = 67;
    private static final Map<UUID, GrappleHookEntity> HOOKS = new HashMap<>();
    private static final Map<UUID, Boolean> CROUCH = new HashMap<>();
    private static final Map<UUID, Vec3> PULL = new HashMap<>();
    private static final Map<UUID, UUID> PULLSOURCE = new HashMap<>();
    public GrappleHookGear() { super(GearKind.GRAPPLE_HOOK); }
    @Override public boolean perInstanceCooldown() { return true; }
    @Override public void register() {
        var ignored = GrappleHookEntity.TYPE;
        PayloadTypeRegistry.playC2S().register(GrappleReleasePayload.TYPE, GrappleReleasePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(GrappleStatePayload.TYPE, GrappleStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(GrappleReleasePayload.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            var stack = GearHands.stack(player, payload.slot());
            if (!player.isAlive() || !GearHands.matches(stack, kind)) return;
            UUID held = releaseInstance(player, stack);
            if (held != null) release(player, held, false);
        }));
    }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f().translation(0, -.6f, 1); }
    public static void pull(ServerPlayer player, Vec3 at, UUID instance) {
        PULL.put(player.getUUID(), at);
        PULLSOURCE.put(player.getUUID(), instance);
        send(player);
    }
    private static UUID releaseInstance(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        UUID source = PULLSOURCE.get(player.getUUID());
        if (source != null && !com.roblocraft.RobloxServer.enabled(player)) {
            for (var hand : net.minecraft.world.InteractionHand.values()) {
                var held = player.getItemInHand(hand);
                if (GearHands.matches(held, GearKind.GRAPPLE_HOOK) && source.equals(GearServer.instanceId(held))) return source;
            }
        }
        return GearServer.instanceId(stack);
    }
    private static void dropHook(UUID instance) {
        GrappleHookEntity hook = HOOKS.remove(instance);
        if (hook != null && !hook.isRemoved()) hook.discard();
    }
    public static void release(ServerPlayer player, UUID instance, boolean keepPull) {
        dropHook(instance);
        if (!keepPull && instance.equals(PULLSOURCE.get(player.getUUID()))) {
            PULL.remove(player.getUUID());
            PULLSOURCE.remove(player.getUUID());
        }
        send(player);
    }
    private static void send(ServerPlayer player) {
        Vec3 at = PULL.getOrDefault(player.getUUID(), player.position());
        boolean crouch = CROUCH.getOrDefault(player.getUUID(), false);
        var payload = new GrappleStatePayload(player.getId(), PULL.containsKey(player.getUUID()), crouch, at.x, at.y, at.z);
        ServerPlayNetworking.send(player, payload);
        for (var viewer : PlayerLookup.tracking(player)) ServerPlayNetworking.send(viewer, payload);
    }
    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        if (!player.isAlive() || player.getHealth() <= 0) return false;
        UUID id = GearInstanceIds.id(player);
        dropHook(id);
        Matrix4f hand = GearHandles.hand(player, kind);
        Vec3 origin = GearHandles.point(hand, 0, 0, 0);
        Vec3 aim = target.subtract(origin);
        if (aim.lengthSqr() < 1e-6) return false;
        aim = aim.normalize();
        Vec3 start = origin.add(aim.scale(5 * GearMath.STUD));
        var level = player.serverLevel();
        if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(start))) return false;
        var hook = new GrappleHookEntity(GrappleHookEntity.TYPE, level);
        hook.setPos(start);
        hook.launch(player, aim.scale(GrappleHookEntity.SPEED * GearMath.STUD), id);
        level.addFreshEntity(hook);
        HOOKS.put(id, hook);
        GearServer.sound(level, player.position(), "grapple_hook_16211041", 1, 1);
        send(player);
        return true;
    }
    @Override public void key(ServerPlayer player, GearServer.State state, int key, boolean down) {
        if (!down) return;
        if (key == KEY_Q) {
            UUID id = releaseInstance(player, GearServer.handStack(player));
            if (id != null) release(player, id, false);
        }
        if (key == KEY_C) {
            CROUCH.put(player.getUUID(), !CROUCH.getOrDefault(player.getUUID(), false));
            send(player);
        }
    }
    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        for (var entry : java.util.List.copyOf(HOOKS.entrySet())) {
            if (entry.getValue().owner() != player) continue;
            UUID id = entry.getKey();
            boolean main = GearHands.matches(player.getMainHandItem(), kind) && id.equals(GearServer.instanceId(player.getMainHandItem()));
            boolean off = !com.roblocraft.RobloxServer.enabled(player) && GearHands.matches(player.getOffhandItem(), kind) && id.equals(GearServer.instanceId(player.getOffhandItem()));
            if (!main && !off) release(player, id, false);
        }
    }
    @Override public void unequipped(ServerPlayer player, GearServer.State state) {
        CROUCH.put(player.getUUID(), false);
        for (var entry : java.util.List.copyOf(HOOKS.entrySet())) if (entry.getValue().owner() == player) dropHook(entry.getKey());
        PULL.remove(player.getUUID());PULLSOURCE.remove(player.getUUID());
        send(player);
    }
    @Override public void reset(ServerPlayer player, GearServer.State state) {
        CROUCH.put(player.getUUID(), false);
        for (var entry : java.util.List.copyOf(HOOKS.entrySet())) if (entry.getValue().owner() == player) dropHook(entry.getKey());
        PULL.remove(player.getUUID());
        PULLSOURCE.remove(player.getUUID());
        GearInstanceIds.forget(player);
        send(player);
    }
}
