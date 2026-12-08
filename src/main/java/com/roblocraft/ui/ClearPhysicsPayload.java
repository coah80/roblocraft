package com.roblocraft.ui;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ClearPhysicsPayload() implements CustomPacketPayload {
    public static final Type<ClearPhysicsPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"clear_physics"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ClearPhysicsPayload> CODEC=StreamCodec.unit(new ClearPhysicsPayload());
    public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
