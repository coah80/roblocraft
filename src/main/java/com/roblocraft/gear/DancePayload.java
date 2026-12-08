package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DancePayload(int player, boolean on) implements CustomPacketPayload {
    public static final Type<DancePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "dance_potion"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DancePayload> CODEC = StreamCodec.of((b, p) -> { b.writeVarInt(p.player); b.writeBoolean(p.on); }, b -> new DancePayload(b.readVarInt(), b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
