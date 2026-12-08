package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauPushPayload(int seq, boolean set, double x, double y, double z) implements CustomPacketPayload {
    public static final Type<LuauPushPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "luau_push"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauPushPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.seq);
        b.writeBoolean(p.set);
        b.writeDouble(p.x);
        b.writeDouble(p.y);
        b.writeDouble(p.z);
    }, b -> new LuauPushPayload(b.readVarInt(), b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
