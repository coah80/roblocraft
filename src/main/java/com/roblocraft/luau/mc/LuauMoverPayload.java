package com.roblocraft.luau.mc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauMoverPayload(boolean velocity,double vx,double vy,double vz,boolean position,double px,double py,double pz,double pp,double pd,boolean gyro,double qx,double qy,double qz,double qw,double fx,double fy,double fz,boolean rocket,double rx,double ry,double rz,double rocketSpeed) implements CustomPacketPayload {
    public static final Type<LuauMoverPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","luau_mover"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LuauMoverPayload> CODEC=StreamCodec.of((b,p)->{b.writeBoolean(p.velocity);b.writeDouble(p.vx);b.writeDouble(p.vy);b.writeDouble(p.vz);b.writeBoolean(p.position);b.writeDouble(p.px);b.writeDouble(p.py);b.writeDouble(p.pz);b.writeDouble(p.pp);b.writeDouble(p.pd);b.writeBoolean(p.gyro);b.writeDouble(p.qx);b.writeDouble(p.qy);b.writeDouble(p.qz);b.writeDouble(p.qw);b.writeDouble(p.fx);b.writeDouble(p.fy);b.writeDouble(p.fz);b.writeBoolean(p.rocket);b.writeDouble(p.rx);b.writeDouble(p.ry);b.writeDouble(p.rz);b.writeDouble(p.rocketSpeed);},b->new LuauMoverPayload(b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readBoolean(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
