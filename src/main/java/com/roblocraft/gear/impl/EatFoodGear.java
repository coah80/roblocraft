package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class EatFoodGear extends FoodBehavior {
    private final float heal;
    private final int cooldown;
    private final String openSound,eatSound;
    private record Eating(UUID owner,long end){}
    private final Map<UUID,Eating> eating=new HashMap<>();
    public EatFoodGear(GearKind kind,float heal,int cooldown,String openSound,String eatSound){
        super(kind);this.heal=heal;this.cooldown=cooldown;this.openSound=openSound;this.eatSound=eatSound;
    }
    @Override public void register(){super.register();ConsumablePosePayload.register();}
    @Override public boolean activate(ServerPlayer player,GearServer.State state,GearActivatePayload payload,Vec3 target,Vec3 direction){
        var stack=GearServer.handStack(player);
        long now=player.serverLevel().getGameTime();
        UUID id=com.roblocraft.RobloxServer.enabled(player)?player.getUUID():GearServer.ensureInstance(stack);
        if(eating.containsKey(id)||!cooledDown(stack,now,cooldown))return false;
        FoodState.setLastUse(stack,now);
        eating.put(id,new Eating(player.getUUID(),now+cooldown));
        eat(player,eatSound);
        ConsumablePosePayload.send(player,kind,true);
        return true;
    }
    @Override public void tick(ServerPlayer player,GearServer.State state,boolean held){
        long now=player.serverLevel().getGameTime();
        boolean changed=false;
        for(var it=eating.entrySet().iterator();it.hasNext();){
            var entry=it.next();var meal=entry.getValue();
            if(!meal.owner().equals(player.getUUID())||now<meal.end())continue;
            it.remove();changed=true;
            boolean holding=com.roblocraft.RobloxServer.enabled(player)?held
                    :GearHands.matches(player.getMainHandItem(),kind)&&entry.getKey().equals(GearServer.instanceId(player.getMainHandItem()))
                    ||GearHands.matches(player.getOffhandItem(),kind)&&entry.getKey().equals(GearServer.instanceId(player.getOffhandItem()));
            if(holding&&player.isAlive())heal(player,heal);
        }
        if(changed)ConsumablePosePayload.send(player,kind,eating.values().stream().anyMatch(meal->meal.owner().equals(player.getUUID())));
    }
    @Override public void reset(ServerPlayer player,GearServer.State state){
        super.reset(player,state);
        if(eating.entrySet().removeIf(entry->entry.getValue().owner().equals(player.getUUID())))ConsumablePosePayload.send(player,kind,false);
    }
    @Override public void equipped(ServerPlayer player,GearServer.State state){
        GearServer.sound(player.serverLevel(),player.position(),openSound,1,1);
    }
}
