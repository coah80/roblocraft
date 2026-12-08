package com.roblocraft.admin;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record FlyGrantPayload(boolean granted) implements CustomPacketPayload {
    public static final Type<FlyGrantPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "fly_grant"));
    public static final StreamCodec<RegistryFriendlyByteBuf,FlyGrantPayload> CODEC = StreamCodec.of((b,p) -> b.writeBoolean(p.granted), b -> new FlyGrantPayload(b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
