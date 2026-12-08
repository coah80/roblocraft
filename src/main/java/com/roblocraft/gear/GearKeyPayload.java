package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record GearKeyPayload(int slot,int key,boolean down) implements CustomPacketPayload {
    public static final Type<GearKeyPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_key"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearKeyPayload> CODEC=StreamCodec.of((b,p)->{b.writeVarInt(p.slot);b.writeVarInt(p.key);b.writeBoolean(p.down);},b->new GearKeyPayload(b.readVarInt(),b.readVarInt(),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
