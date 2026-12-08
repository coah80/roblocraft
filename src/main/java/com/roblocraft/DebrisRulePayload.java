package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DebrisRulePayload(boolean debris) implements CustomPacketPayload {
    public static final Type<DebrisRulePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"debris_rule"));
    public static final StreamCodec<RegistryFriendlyByteBuf,DebrisRulePayload> CODEC=StreamCodec.of((buf,payload)->buf.writeBoolean(payload.debris),buf->{boolean debris=buf.readBoolean();DebrisRule.applyRemote(debris);return new DebrisRulePayload(debris);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
