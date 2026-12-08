package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GrappleStatePayload(int player, boolean pulling, boolean crouching, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<GrappleStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "grapple_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GrappleStatePayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.player); b.writeBoolean(p.pulling); b.writeBoolean(p.crouching); b.writeDouble(p.x); b.writeDouble(p.y); b.writeDouble(p.z);
    }, b -> new GrappleStatePayload(b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
