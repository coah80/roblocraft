package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public record GearImpulsePayload(Vec3 velocity,boolean support) implements CustomPacketPayload {
    public static final Type<GearImpulsePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_impulse"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearImpulsePayload> CODEC=StreamCodec.of((b,p)->{b.writeDouble(p.velocity.x);b.writeDouble(p.velocity.y);b.writeDouble(p.velocity.z);b.writeBoolean(p.support);},b->new GearImpulsePayload(new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
