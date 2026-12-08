package com.roblocraft.ui;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

public record StatsPayload(UUID player,int kos,int wos,int level) implements CustomPacketPayload {
    public static final Type<StatsPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"stats"));
    public static final StreamCodec<RegistryFriendlyByteBuf,StatsPayload> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.player);b.writeVarInt(p.kos);b.writeVarInt(p.wos);b.writeVarInt(p.level);},b->new StatsPayload(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarInt()));
    public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
