package com.roblocraft.parts;

import com.roblocraft.Roblocraft;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceLocation;

public record PartSpawnPayload(List<Packet<? super ClientGamePacketListener>> packets) implements CustomPacketPayload {
    public static final Type<PartSpawnPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID,"parts_spawn"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PartSpawnPayload> CODEC=StreamCodec.of(PartSpawnPayload::write,PartSpawnPayload::read);
    @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    private static void write(RegistryFriendlyByteBuf buf,PartSpawnPayload payload){
        buf.writeVarInt(payload.packets.size());
        for(var packet:payload.packets){
            if(packet instanceof ClientboundAddEntityPacket p){buf.writeByte(0);ClientboundAddEntityPacket.STREAM_CODEC.encode(buf,p);}
            else if(packet instanceof ClientboundSetEntityDataPacket p){buf.writeByte(1);ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buf,p);}
            else if(packet instanceof ClientboundSetEntityMotionPacket p){buf.writeByte(2);ClientboundSetEntityMotionPacket.STREAM_CODEC.encode(buf,p);}
            else throw new IllegalArgumentException("Unsupported part spawn packet");
        }
    }
    private static PartSpawnPayload read(RegistryFriendlyByteBuf buf){
        int count=buf.readVarInt();if(count<0||count>1024)throw new IllegalArgumentException("Invalid part spawn count");
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>(count);
        for(int i=0;i<count;i++)packets.add(switch(buf.readUnsignedByte()){
            case 0->ClientboundAddEntityPacket.STREAM_CODEC.decode(buf);
            case 1->ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buf);
            case 2->ClientboundSetEntityMotionPacket.STREAM_CODEC.decode(buf);
            default->throw new IllegalArgumentException("Invalid part spawn packet");
        });
        return new PartSpawnPayload(packets);
    }
}
