package com.roblocraft.luau.mc;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauConstraintPayload(List<Entry> entries) implements CustomPacketPayload {
    public record Entry(int kind,double x0,double y0,double z0,double x1,double y1,double z1,double thickness,int color,double radius,int coils) {}

    public static final Type<LuauConstraintPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","luau_constraints"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LuauConstraintPayload> CODEC=StreamCodec.of((b,p)->{b.writeVarInt(p.entries.size());for(Entry e:p.entries){b.writeVarInt(e.kind);b.writeDouble(e.x0);b.writeDouble(e.y0);b.writeDouble(e.z0);b.writeDouble(e.x1);b.writeDouble(e.y1);b.writeDouble(e.z1);b.writeDouble(e.thickness);b.writeInt(e.color);b.writeDouble(e.radius);b.writeVarInt(e.coils);}},b->{int n=b.readVarInt();Entry[] list=new Entry[Math.min(n,512)];for(int i=0;i<list.length;i++)list[i]=new Entry(b.readVarInt(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readDouble(),b.readInt(),b.readDouble(),b.readVarInt());for(int i=list.length;i<n;i++){b.readVarInt();b.readDouble();b.readDouble();b.readDouble();b.readDouble();b.readDouble();b.readDouble();b.readDouble();b.readInt();b.readDouble();b.readVarInt();}return new LuauConstraintPayload(List.of(list));});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
