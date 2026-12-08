package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TerrainPayload(byte[] data) implements CustomPacketPayload {
    private static final int MAX_BYTES=1_000_000;
    public static final Type<TerrainPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"terrain_chunks"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TerrainPayload> CODEC=StreamCodec.of((b,p)->b.writeByteArray(p.data),b->new TerrainPayload(b.readByteArray(MAX_BYTES)));

    @Override
    public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
