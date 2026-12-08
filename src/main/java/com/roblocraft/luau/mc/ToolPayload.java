package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ToolPayload(int tool, int action) implements CustomPacketPayload {
    public static final Type<ToolPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "luau_tool"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ToolPayload> CODEC = StreamCodec.of((b,p)-> {
        b.writeVarInt(p.tool); b.writeVarInt(p.action);
    }, b -> new ToolPayload(b.readVarInt(),b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
