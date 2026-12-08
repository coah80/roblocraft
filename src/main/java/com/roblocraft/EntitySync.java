package com.roblocraft;

import com.roblocraft.fire.RobloxBurning;
import com.roblocraft.gear.GearEffects;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Entity effect state travels in its own payload instead of SynchedEntityData: an extra data item defined on Entity or LivingEntity renumbers every vanilla item after it,
 * and a server without the mod then sends data ids the client reads as the wrong type. Players of a vanilla server simply never receive the payload.
 */
public final class EntitySync {
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(EntityEffectsPayload.TYPE, EntityEffectsPayload.CODEC);
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> { if (!isDefault(entity)) send(player, entity); });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> { if (!isDefault(handler.player)) send(handler.player, handler.player); });
    }

    private static boolean isDefault(Entity entity) {
        return !(entity instanceof RobloxBurning b && b.roblocraft$burning())
            && !(entity instanceof GearEffects g && (g.roblocraft$tint() != 0xffffff || g.roblocraft$forceUntil() != 0));
    }

    private static EntityEffectsPayload payload(Entity entity) {
        return new EntityEffectsPayload(entity.getId(), entity instanceof RobloxBurning b && b.roblocraft$burning(),
            entity instanceof GearEffects g ? g.roblocraft$tint() : 0xffffff, entity instanceof GearEffects g ? g.roblocraft$forceUntil() : 0, !(entity instanceof GearEffects g) || g.roblocraft$forceVisible());
    }

    private static void send(ServerPlayer viewer, Entity entity) {
        if (viewer.connection != null && ServerPlayNetworking.canSend(viewer, EntityEffectsPayload.TYPE)) ServerPlayNetworking.send(viewer, payload(entity));
    }

    /** An effect value changed on the server: tell everyone who sees the entity (and the entity itself, if it is a player). */
    public static void changed(Entity entity) {
        if (entity.level().isClientSide || entity.isRemoved()) return;
        for (ServerPlayer viewer : PlayerLookup.tracking(entity)) send(viewer, entity);
        if (entity instanceof ServerPlayer self) send(self, entity);
    }

    /** Applies a received payload on the client. */
    public static void apply(Entity entity, EntityEffectsPayload payload) {
        if (entity instanceof RobloxBurning b) b.roblocraft$burning(payload.burning());
        if (entity instanceof GearEffects g) { g.roblocraft$tint(payload.tint()); g.roblocraft$forceUntil(payload.forceUntil()); g.roblocraft$forceVisible(payload.forceVisible()); }
    }
}
