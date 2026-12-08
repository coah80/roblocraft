package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauPushAckPayload(int seq) implements CustomPacketPayload {
    public static final Type<LuauPushAckPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "luau_push_ack"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauPushAckPayload> CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.seq), b -> new LuauPushAckPayload(b.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
