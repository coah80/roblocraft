package com.roblocraft.ui;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ResetPayload() implements CustomPacketPayload {
    public static final Type<ResetPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"reset"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ResetPayload> CODEC=StreamCodec.unit(new ResetPayload());
    public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
