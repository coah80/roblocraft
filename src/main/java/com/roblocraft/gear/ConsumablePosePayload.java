package com.roblocraft.gear;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public record ConsumablePosePayload(int player, int gear, boolean drinking) implements CustomPacketPayload {
    public static final Type<ConsumablePosePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "consumable_pose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ConsumablePosePayload> CODEC = StreamCodec.of(
            (b, p) -> { b.writeVarInt(p.player); b.writeVarInt(p.gear); b.writeBoolean(p.drinking); },
            b -> new ConsumablePosePayload(b.readVarInt(), b.readVarInt(), b.readBoolean()));
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    public static void send(ServerPlayer player, GearKind kind, boolean drinking) {
        if (player.hasDisconnected()) return;
        var payload = new ConsumablePosePayload(player.getId(), kind.ordinal(), drinking);
        if (ServerPlayNetworking.canSend(player, TYPE)) ServerPlayNetworking.send(player, payload);
        for (var viewer : PlayerLookup.tracking(player)) if (ServerPlayNetworking.canSend(viewer, TYPE)) ServerPlayNetworking.send(viewer, payload);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
