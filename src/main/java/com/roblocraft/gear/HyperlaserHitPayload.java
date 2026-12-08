package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record HyperlaserHitPayload(int victim, int ticks) implements CustomPacketPayload {
    public static final Type<HyperlaserHitPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "hyperlaser_hit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HyperlaserHitPayload> CODEC = StreamCodec.of(
            (b, p) -> { b.writeVarInt(p.victim); b.writeVarInt(p.ticks); },
            b -> new HyperlaserHitPayload(b.readVarInt(), b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
