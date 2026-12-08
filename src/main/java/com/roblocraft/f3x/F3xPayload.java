package com.roblocraft.f3x;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import java.util.*;

public record F3xPayload(String dimension, String action, List<UUID> parts, List<BlockPos> blocks, int axis, int mode, double amount, double x, double y, double z, int color, String material, double sizeY, double sizeZ, boolean focusBlock) implements CustomPacketPayload {
    public F3xPayload(String dimension,String action,List<UUID> parts,List<BlockPos> blocks,int axis,int mode,double amount,double x,double y,double z,int color,String material){this(dimension,action,parts,blocks,axis,mode,amount,x,y,z,color,material,1,1,false);}
    public F3xPayload(String dimension,String action,List<UUID> parts,List<BlockPos> blocks,int axis,int mode,double amount,double x,double y,double z,int color,String material,double sizeY,double sizeZ){this(dimension,action,parts,blocks,axis,mode,amount,x,y,z,color,material,sizeY,sizeZ,false);}
    public static final Type<F3xPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft", "f3x"));
    public static final StreamCodec<RegistryFriendlyByteBuf, F3xPayload> CODEC = StreamCodec.of((b,p) -> {
        b.writeUtf(p.dimension, 128); b.writeUtf(p.action, 24); b.writeVarInt(p.parts.size()); p.parts.forEach(b::writeUUID);
        b.writeVarInt(p.blocks.size()); p.blocks.forEach(b::writeBlockPos);
        b.writeVarInt(p.axis); b.writeVarInt(p.mode); b.writeDouble(p.amount); b.writeDouble(p.x); b.writeDouble(p.y); b.writeDouble(p.z); b.writeInt(p.color); b.writeUtf(p.material, 32); b.writeDouble(p.sizeY); b.writeDouble(p.sizeZ); b.writeBoolean(p.focusBlock);
    }, b -> {
        String dimension = b.readUtf(128), action = b.readUtf(24);
        int count = b.readVarInt(); if (count < 0 || count > 512) throw new IllegalArgumentException("Part selection limit");
        var parts = new ArrayList<UUID>(); for (int i=0;i<count;i++) parts.add(b.readUUID());
        count = b.readVarInt(); if (count < 0 || count > 32768) throw new IllegalArgumentException("Block selection limit");
        var blocks = new ArrayList<BlockPos>(); for (int i=0;i<count;i++) blocks.add(b.readBlockPos());
        return new F3xPayload(dimension, action, List.copyOf(parts), List.copyOf(blocks), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readInt(), b.readUtf(32), b.readDouble(), b.readDouble(), b.readBoolean());
    });
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
