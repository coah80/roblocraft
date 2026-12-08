package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record FoodEatenPayload(int player,int food,int variant,int seed) implements CustomPacketPayload {
    public static final int EAT=0,BUFF=1,SMOKE=2,CLEAR=3;
    public static final Type<FoodEatenPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","food_eaten"));
    public static final StreamCodec<RegistryFriendlyByteBuf,FoodEatenPayload> CODEC=StreamCodec.of((b,p)->{b.writeVarInt(p.player);b.writeVarInt(p.food);b.writeVarInt(p.variant);b.writeVarInt(p.seed);},b->new FoodEatenPayload(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
