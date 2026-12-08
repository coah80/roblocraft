package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GrappleReleasePayload(int slot) implements CustomPacketPayload {
    public static final Type<GrappleReleasePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "grapple_release"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GrappleReleasePayload> CODEC = StreamCodec.of(
            (b, p) -> b.writeVarInt(p.slot),
            b -> new GrappleReleasePayload(b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
