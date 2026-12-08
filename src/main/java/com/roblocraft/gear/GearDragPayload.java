package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** {@code origin}: the camera the cursor ray started from (null: the player's eye). */
public record GearDragPayload(boolean release,Vec3 aimDir,int rotation,Vec3 origin) implements CustomPacketPayload {
    public GearDragPayload(boolean release,Vec3 aimDir){this(release,aimDir,0,null);}
    public GearDragPayload(boolean release,Vec3 aimDir,int rotation){this(release,aimDir,rotation,null);}
    public static final Type<GearDragPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_drag"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearDragPayload> CODEC=StreamCodec.of((b,p)->{b.writeBoolean(p.release);b.writeVarInt(p.rotation);b.writeDouble(p.aimDir.x);b.writeDouble(p.aimDir.y);b.writeDouble(p.aimDir.z);b.writeBoolean(p.origin!=null);if(p.origin!=null){b.writeDouble(p.origin.x);b.writeDouble(p.origin.y);b.writeDouble(p.origin.z);}},b->{boolean release=b.readBoolean();int rotation=b.readVarInt();Vec3 dir=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());return new GearDragPayload(release,dir,rotation,b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
