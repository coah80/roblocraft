package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record SeatInputPayload(int throttle,int steer,int action) implements CustomPacketPayload {
    public static final Type<SeatInputPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","luau_seat_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SeatInputPayload> CODEC=StreamCodec.of((b,p)->{b.writeByte(p.throttle);b.writeByte(p.steer);b.writeByte(p.action);},b->new SeatInputPayload(b.readByte(),b.readByte(),b.readByte()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
