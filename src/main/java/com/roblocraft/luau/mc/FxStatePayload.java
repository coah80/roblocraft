package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record FxStatePayload(long epoch,List<String> states,List<Integer> removed) implements CustomPacketPayload {
    public static final Type<FxStatePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"luau_fx"));
    public static final StreamCodec<RegistryFriendlyByteBuf,FxStatePayload> CODEC=StreamCodec.of((b,p)->{
        b.writeLong(p.epoch);b.writeVarInt(p.states.size());for(String s:p.states)b.writeUtf(s,524288);b.writeVarInt(p.removed.size());for(int id:p.removed)b.writeVarInt(id);
    },b->{long epoch=b.readLong();int count=b.readVarInt();if(count<0||count>64)throw new IllegalArgumentException("Invalid FX batch");List<String> states=new ArrayList<>();for(int i=0;i<count;i++)states.add(b.readUtf(524288));int nr=b.readVarInt();if(nr<0||nr>8192)throw new IllegalArgumentException("Invalid FX removals");List<Integer> removed=new ArrayList<>();for(int i=0;i<nr;i++)removed.add(b.readVarInt());return new FxStatePayload(epoch,states,removed);});
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
}
