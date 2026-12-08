package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** A blast's centre and radius (blocks); the pressure (0 for a visual-only blast) lets the local character take the engine's per-part blast impulse. */
public record ExplosionPayload(Vec3 center,float radius,float pressure,float timeScale,boolean visible) implements CustomPacketPayload {
    public ExplosionPayload(Vec3 center,float radius,float pressure){this(center,radius,pressure,1,true);}
    public ExplosionPayload(Vec3 center,float radius){this(center,radius,0);}
    public static final Type<ExplosionPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","explosion"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ExplosionPayload> CODEC=StreamCodec.of((b,p)->{b.writeDouble(p.center.x);b.writeDouble(p.center.y);b.writeDouble(p.center.z);b.writeFloat(p.radius);b.writeFloat(p.pressure);b.writeFloat(p.timeScale);b.writeBoolean(p.visible);},b->new ExplosionPayload(new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readFloat(),b.readFloat(),b.readFloat(),b.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
