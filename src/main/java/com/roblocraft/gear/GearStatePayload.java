package com.roblocraft.gear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

public record GearStatePayload(int player,int gear,long ready,long lunge,int animation,boolean dragging,int part,UUID instance) implements CustomPacketPayload {
    public GearStatePayload(int player,int gear,long ready,long lunge,int animation,boolean dragging){this(player,gear,ready,lunge,animation,dragging,-1,null);}
    public GearStatePayload(int player,int gear,long ready,long lunge,int animation,boolean dragging,int part){this(player,gear,ready,lunge,animation,dragging,part,null);}
    public static final Type<GearStatePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearStatePayload> CODEC=StreamCodec.of((b,p)->{b.writeVarInt(p.player);b.writeVarInt(p.gear);b.writeLong(p.ready);b.writeLong(p.lunge);b.writeVarInt(p.animation);b.writeBoolean(p.dragging);b.writeVarInt(p.part+1);b.writeBoolean(p.instance!=null);if(p.instance!=null)b.writeUUID(p.instance);},b->{var head=new GearStatePayload(b.readVarInt(),b.readVarInt(),b.readLong(),b.readLong(),b.readVarInt(),b.readBoolean(),b.readVarInt()-1);UUID id=b.readBoolean()?b.readUUID():null;return new GearStatePayload(head.player,head.gear,head.ready,head.lunge,head.animation,head.dragging,head.part,id);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
