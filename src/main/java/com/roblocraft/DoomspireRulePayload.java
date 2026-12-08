package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DoomspireRulePayload(boolean doomspire) implements CustomPacketPayload {
    public static final Type<DoomspireRulePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"doomspire_rule"));
    public static final StreamCodec<RegistryFriendlyByteBuf,DoomspireRulePayload> CODEC=StreamCodec.of((buf,payload)->buf.writeBoolean(payload.doomspire),buf->{boolean doomspire=buf.readBoolean();DoomspireRule.applyRemote(doomspire);return new DoomspireRulePayload(doomspire);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
