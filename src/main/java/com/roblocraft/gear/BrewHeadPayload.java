package com.roblocraft.gear;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public record BrewHeadPayload(int player, int color, float scale) implements CustomPacketPayload {
    public static final Type<BrewHeadPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "brew_head"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BrewHeadPayload> CODEC = StreamCodec.of(
            (b, p) -> { b.writeVarInt(p.player); b.writeInt(p.color); b.writeFloat(p.scale); },
            b -> new BrewHeadPayload(b.readVarInt(), b.readInt(), b.readFloat()));
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    public static void send(ServerPlayer player, int color, float scale) {
        if (player.hasDisconnected()) return;
        var payload = new BrewHeadPayload(player.getId(), color, scale);
        if (ServerPlayNetworking.canSend(player, TYPE)) ServerPlayNetworking.send(player, payload);
        for (var viewer : PlayerLookup.tracking(player)) if (ServerPlayNetworking.canSend(viewer, TYPE)) ServerPlayNetworking.send(viewer, payload);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
