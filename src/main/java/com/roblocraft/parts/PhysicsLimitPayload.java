package com.roblocraft.parts;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PhysicsLimitPayload(int limit) implements CustomPacketPayload {
    public static final Type<PhysicsLimitPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"physics_limit"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PhysicsLimitPayload> CODEC=StreamCodec.of((buf,payload)->buf.writeVarInt(payload.limit),buf->{int limit=PhysicsLimit.clamp(buf.readVarInt());PhysicsLimit.applyRemote(limit);return new PhysicsLimitPayload(limit);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
