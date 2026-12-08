package com.roblocraft.parts;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;

public final class PartSpawnBatch {
    private static final boolean ENABLED=!Boolean.getBoolean("roblocraft.parts.noBulkSpawn");
    private static final Set<ServerLevel> ACTIVE=Collections.newSetFromMap(new IdentityHashMap<>());
    private record Queue(ServerLevel level,ArrayList<Packet<? super ClientGamePacketListener>> packets){}
    private static final Map<ServerPlayer,Queue> QUEUED=new IdentityHashMap<>();
    private PartSpawnBatch(){}
    public static void begin(ServerLevel level,int expected){if(expected<1000)return;if(ENABLED)ACTIVE.add(level);}
    public static void end(ServerLevel level){
        if(!ACTIVE.remove(level))return;
        for(var player:List.copyOf(QUEUED.keySet()))if(QUEUED.get(player).level==level)flush(player);
    }
    public static boolean offer(ServerPlayer player,PhysicsPartEntity part,Packet<?> packet){
        if(!ACTIVE.contains(player.serverLevel())||part.f3x()||part.avatarPart()>=0||!part.buildingView().isEmpty()||part.isPassenger()||!part.getPassengers().isEmpty()||!ServerPlayNetworking.canSend(player,PartSpawnPayload.TYPE)||!ServerPlayNetworking.canSend(player,PartPoseStreamPayload.TYPE)||!(packet instanceof ClientboundBundlePacket bundle))return false;
        int size=0;
        for(var p:bundle.subPackets()){if(!(p instanceof ClientboundAddEntityPacket||p instanceof ClientboundSetEntityDataPacket||p instanceof ClientboundSetEntityMotionPacket))return false;size++;}
        var queue=QUEUED.get(player);
        if(queue!=null&&queue.level!=player.serverLevel()){QUEUED.remove(player);queue=null;}
        if(queue!=null&&queue.packets.size()+size>768){flush(player);queue=null;}
        if(queue==null){queue=new Queue(player.serverLevel(),new ArrayList<>(768));QUEUED.put(player,queue);}
        for(var p:bundle.subPackets())queue.packets.add(p);
        return true;
    }
    public static void flush(ServerPlayer player){
        var queue=QUEUED.remove(player);if(queue==null||queue.packets.isEmpty()||player.hasDisconnected()||queue.level!=player.serverLevel())return;
        ServerPlayNetworking.send(player,new PartSpawnPayload(queue.packets));
    }
}
