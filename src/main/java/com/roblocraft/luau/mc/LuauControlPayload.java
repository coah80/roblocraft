package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauControlPayload(double gravity,boolean platform,boolean autoRotate,double hipHeight,int disabledStates,boolean waiting,boolean seated,boolean vehicle,double mx,double my,double mz,boolean relative,boolean autoRespawn,int moveSequence,double yaw,int yawSequence) implements CustomPacketPayload {
    public static final Type<LuauControlPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","luau_control"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LuauControlPayload> CODEC=StreamCodec.of((b,p)->{b.writeDouble(p.gravity);b.writeBoolean(p.platform);b.writeBoolean(p.autoRotate);b.writeDouble(p.hipHeight);b.writeInt(p.disabledStates);b.writeBoolean(p.waiting);b.writeBoolean(p.seated);b.writeBoolean(p.vehicle);b.writeDouble(p.mx);b.writeDouble(p.my);b.writeDouble(p.mz);b.writeBoolean(p.relative);b.writeBoolean(p.autoRespawn);b.writeInt(p.moveSequence);b.writeDouble(p.yaw);b.writeInt(p.yawSequence);},b->new LuauControlPayload(b.readDouble(),b.readBoolean(),b.readBoolean(),b.readDouble(),b.readInt(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readBoolean(),b.readInt(),b.readDouble(),b.readInt()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
