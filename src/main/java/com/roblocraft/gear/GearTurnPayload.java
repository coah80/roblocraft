package com.roblocraft.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public record GearTurnPayload(int slot,BlockPos pos,int which,Vec3 look) implements CustomPacketPayload {
    public static final Type<GearTurnPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("roblocraft","gear_turn"));
    public static final StreamCodec<RegistryFriendlyByteBuf,GearTurnPayload> CODEC=StreamCodec.of(
        (b,p)->{b.writeVarInt(p.slot);b.writeBlockPos(p.pos);b.writeVarInt(p.which);b.writeDouble(p.look.x);b.writeDouble(p.look.y);b.writeDouble(p.look.z);},
        b->new GearTurnPayload(b.readVarInt(),b.readBlockPos(),b.readVarInt(),new Vec3(b.readDouble(),b.readDouble(),b.readDouble())));
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
