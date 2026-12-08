package com.roblocraft.gear.impl;

import com.roblocraft.RobloxServer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class FoodSpeed {
    private static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath("roblocraft","ice_cream_speed");
    private record Buff(long until,double speed){}
    private static final Map<UUID,Buff> BUFFS=new HashMap<>();
    public static void initialize(){
        ServerTickEvents.END_SERVER_TICK.register(server->{for(var player:server.getPlayerList().getPlayers())apply(player);});
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer,newPlayer,alive)->{clear(oldPlayer);clear(newPlayer);});
        ServerLifecycleEvents.SERVER_STOPPED.register(server->BUFFS.clear());
    }
    public static void start(ServerPlayer player,int seed){
        BUFFS.put(player.getUUID(),new Buff(player.serverLevel().getGameTime()+200,seed<0?12:20.0*seed));
        apply(player);
    }
    public static void clear(ServerPlayer player){
        BUFFS.remove(player.getUUID());
        var attribute=player.getAttribute(Attributes.MOVEMENT_SPEED);
        if(attribute!=null)attribute.removeModifier(ID);
    }
    public static void apply(ServerPlayer player){
        var buff=BUFFS.get(player.getUUID());
        if(buff!=null&&(!player.isAlive()||player.serverLevel().getGameTime()>=buff.until())){clear(player);return;}
        var attribute=player.getAttribute(Attributes.MOVEMENT_SPEED);
        if(attribute==null)return;
        var existing=attribute.getModifier(ID);
        if(buff==null||RobloxServer.enabled(player)){
            if(existing!=null)attribute.removeModifier(ID);
            return;
        }
        double amount=buff.speed()/16-1;
        if(existing!=null&&existing.amount()==amount)return;
        attribute.removeModifier(ID);
        attribute.addTransientModifier(new AttributeModifier(ID,amount,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
    private FoodSpeed(){}
}
