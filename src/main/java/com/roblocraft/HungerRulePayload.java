package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record HungerRulePayload(boolean hunger) implements CustomPacketPayload {
    public static final Type<HungerRulePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"hunger_rule"));
    public static final StreamCodec<RegistryFriendlyByteBuf,HungerRulePayload> CODEC=StreamCodec.of((buf,payload)->buf.writeBoolean(payload.hunger),buf->{boolean hunger=buf.readBoolean();HungerRule.applyRemote(hunger);return new HungerRulePayload(hunger);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
