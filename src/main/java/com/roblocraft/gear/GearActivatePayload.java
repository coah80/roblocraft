package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public record GearActivatePayload(int slot,Vec3 aimPoint,Vec3 aimDir,Vec3 origin,UUID instance,Vec3 cameraDir,Vec3 cameraUp) implements CustomPacketPayload {
    public GearActivatePayload(int slot,Vec3 aimPoint,Vec3 aimDir,Vec3 origin,UUID instance,Vec3 cameraDir){this(slot,aimPoint,aimDir,origin,instance,cameraDir,up(cameraDir));}
    public GearActivatePayload(int slot,Vec3 aimPoint,Vec3 aimDir,Vec3 origin,UUID instance){this(slot,aimPoint,aimDir,origin,instance,aimDir);}
    private static Vec3 up(Vec3 direction){var right=new Vec3(-direction.z,0,direction.x).normalize();if(right.lengthSqr()<.5)right=new Vec3(-1,0,0);return right.cross(direction).normalize();}
    public GearActivatePayload(int slot,Vec3 aimPoint,Vec3 aimDir){this(slot,aimPoint,aimDir,null,null);}
    public GearActivatePayload(int slot,Vec3 aimPoint,Vec3 aimDir,Vec3 origin){this(slot,aimPoint,aimDir,origin,null);}
    public static final Type<GearActivatePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_activate"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearActivatePayload> CODEC=StreamCodec.of((b,p)->{
        b.writeVarInt(p.slot);b.writeDouble(p.aimPoint.x);b.writeDouble(p.aimPoint.y);b.writeDouble(p.aimPoint.z);b.writeDouble(p.aimDir.x);b.writeDouble(p.aimDir.y);b.writeDouble(p.aimDir.z);
        b.writeBoolean(p.origin!=null);if(p.origin!=null){b.writeDouble(p.origin.x);b.writeDouble(p.origin.y);b.writeDouble(p.origin.z);}
        b.writeBoolean(p.instance!=null);if(p.instance!=null)b.writeUUID(p.instance);
        b.writeDouble(p.cameraDir.x);b.writeDouble(p.cameraDir.y);b.writeDouble(p.cameraDir.z);
        b.writeDouble(p.cameraUp.x);b.writeDouble(p.cameraUp.y);b.writeDouble(p.cameraUp.z);
    },b->{int slot=b.readVarInt();Vec3 point=new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),dir=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());Vec3 origin=b.readBoolean()?new Vec3(b.readDouble(),b.readDouble(),b.readDouble()):null;UUID id=b.readBoolean()?b.readUUID():null;Vec3 camera=new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),up=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());return new GearActivatePayload(slot,point,dir,origin,id,camera,up);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
