package com.roblocraft.mixin;

import com.roblocraft.HungerRule;
import com.roblocraft.RobloxServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FoodData.class)
public abstract class FoodDataMixin {
    @Shadow private int foodLevel;
    @Shadow private int lastFoodLevel;
    @Shadow private int tickTimer;
    @Shadow private float saturationLevel;
    @Shadow private float exhaustionLevel;
    @Inject(method="tick",at=@At("HEAD"),cancellable=true)
    private void robloxHunger(Player player,CallbackInfo ci) {
        if (!RobloxServer.enabled(player)) return;
        ci.cancel();
        if (!HungerRule.enabled(player)) {foodLevel=lastFoodLevel=20;saturationLevel=20;exhaustionLevel=0;tickTimer=0;return;}
        lastFoodLevel=foodLevel;
        if (exhaustionLevel>4) {
            exhaustionLevel-=4;
            if (saturationLevel>0) saturationLevel=Math.max(saturationLevel-1,0);
            else if (player.level().getDifficulty()!=Difficulty.PEACEFUL) foodLevel=Math.max(foodLevel-1,0);
        }
        if (foodLevel>0) {tickTimer=0;return;}
        if (++tickTimer<80) return;
        tickTimer=0;
        float health=player.getHealth(),max=player.getMaxHealth();
        var difficulty=player.level().getDifficulty();
        if (health>max*.5f||difficulty==Difficulty.HARD||health>max*.05f&&difficulty==Difficulty.NORMAL) player.hurt(player.damageSources().starve(),1);
    }
}
