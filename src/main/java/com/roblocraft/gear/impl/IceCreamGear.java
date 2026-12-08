package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class IceCreamGear extends FoodBehavior {
    public IceCreamGear(){super(GearKind.ICE_CREAM);}
    @Override public boolean activate(ServerPlayer player,GearServer.State state,GearActivatePayload payload,Vec3 target,Vec3 direction){
        var stack=GearServer.handStack(player);
        long now=player.serverLevel().getGameTime();
        if(FoodState.stage(stack)==1&&now<FoodState.stageTick(stack))return false;
        long last=FoodState.lastUse(stack);
        int licks=(last>0&&now-last>200?0:FoodState.count(stack))+1;
        FoodState.setLastUse(stack,now);
        eat(player,"ice_cream_57723734");
        if(last>0&&now-last<40){
            GearServer.damage(player,30,player);
            say(player,"Brainfreeze!");
        }
        FoodState.setCount(stack,licks);
        if(player.getRandom().nextFloat()>1.5f/licks){
            FoodState.setCount(stack,0);
            FoodState.setStage(stack,1,now+200);
            send(player,FoodEatenPayload.BUFF,-1);
            say(player,"Sugar crash...");
        }else{
            FoodState.setStage(stack,0,now);
            send(player,FoodEatenPayload.BUFF,licks);
            say(player,"Sugar rush!");
        }
        return true;
    }
}
