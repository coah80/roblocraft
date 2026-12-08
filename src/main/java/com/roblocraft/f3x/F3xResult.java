package com.roblocraft.f3x;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import java.util.*;

public record F3xResult(String message, List<UUID> parts, List<BlockPos> blocks, int undo, int redo) implements CustomPacketPayload {
    public static final Type<F3xResult> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "f3x_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, F3xResult> CODEC = StreamCodec.of((b,p) -> {
        b.writeUtf(p.message); b.writeVarInt(p.parts.size()); p.parts.forEach(b::writeUUID); b.writeVarInt(p.blocks.size()); p.blocks.forEach(b::writeBlockPos); b.writeVarInt(p.undo); b.writeVarInt(p.redo);
    }, b -> {
        String message = b.readUtf(); int n=b.readVarInt(); if(n<0||n>512)throw new IllegalArgumentException(); var parts=new ArrayList<UUID>();for(int i=0;i<n;i++)parts.add(b.readUUID());
        n=b.readVarInt();if(n<0||n>32768)throw new IllegalArgumentException();var blocks=new ArrayList<BlockPos>();for(int i=0;i<n;i++)blocks.add(b.readBlockPos());return new F3xResult(message,parts,blocks,b.readVarInt(),b.readVarInt());
    });
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
