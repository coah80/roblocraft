package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ModePayload(boolean enabled) implements CustomPacketPayload {
    public static final Type<ModePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "mode"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ModePayload> CODEC = StreamCodec.of((buf, value) -> buf.writeBoolean(value.enabled), buf -> new ModePayload(buf.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
