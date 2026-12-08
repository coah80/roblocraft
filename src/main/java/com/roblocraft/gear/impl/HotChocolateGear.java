package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class HotChocolateGear extends FoodBehavior {
    public HotChocolateGear(){super(GearKind.HOT_CHOCOLATE);}
    @Override public boolean activate(ServerPlayer player,GearServer.State state,GearActivatePayload payload,Vec3 target,Vec3 direction){
        var stack=GearServer.handStack(player);
        long now=player.serverLevel().getGameTime();
        if(!cooledDown(stack,now,160))return false;
        FoodState.setLastUse(stack,now);
        eat(player,"hot_chocolate_10722059");
        send(player,FoodEatenPayload.SMOKE,160);
        return true;
    }
}
