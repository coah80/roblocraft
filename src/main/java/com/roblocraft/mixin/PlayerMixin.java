package com.roblocraft.mixin;

import com.roblocraft.RobloxServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @org.spongepowered.asm.mixin.Unique private final java.util.List<float[]> roblocraftMeals=new java.util.ArrayList<>();
    @Inject(method="causeFoodExhaustion",at=@At("HEAD"),cancellable=true)
    private void noExhaustion(float amount,CallbackInfo ci){var p=(Player)(Object)this;if(RobloxServer.enabled(p)&&!com.roblocraft.HungerRule.enabled(p))ci.cancel();}
    @Inject(method="canEat",at=@At("HEAD"),cancellable=true)
    private void healingFood(boolean always,CallbackInfoReturnable<Boolean> ci){var p=(Player)(Object)this;if(RobloxServer.enabled(p)&&!com.roblocraft.HungerRule.enabled(p))ci.setReturnValue(always||p.isHurt());}
    @Inject(method="eat",at=@At("HEAD"))
    private void foodHeal(net.minecraft.world.level.Level level,net.minecraft.world.item.ItemStack stack,net.minecraft.world.food.FoodProperties food,CallbackInfoReturnable<net.minecraft.world.item.ItemStack> ci){
        var p=(Player)(Object)this;if(!level.isClientSide&&RobloxServer.enabled(p)&&!com.roblocraft.HungerRule.enabled(p))roblocraftMeals.add(new float[]{food.nutrition()/20f,20});
    }
    @Inject(method="tick",at=@At("TAIL"))
    private void mealTick(CallbackInfo ci){var p=(Player)(Object)this;if(p.level().isClientSide)return;if(!p.isAlive()||!RobloxServer.enabled(p)){roblocraftMeals.clear();return;}for(var it=roblocraftMeals.iterator();it.hasNext();){var meal=it.next();p.heal(meal[0]);if(--meal[1]<=0)it.remove();}}

    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
    private void robloxPoseAlwaysFits(net.minecraft.world.entity.Pose pose, CallbackInfoReturnable<Boolean> ci) {
        if (RobloxServer.enabled((Player)(Object)this)) ci.setReturnValue(true);
    }

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void robloxFall(float distance, float multiplier, DamageSource source, CallbackInfoReturnable<Boolean> ci) {
        var player=(Player)(Object)this;
        if (RobloxServer.enabled(player)||com.roblocraft.gear.DoomspireMotion.landing(player)) ci.setReturnValue(false);
    }
    @Inject(method="tick",at=@At("TAIL"))
    private void doomspireFlightTick(CallbackInfo ci){com.roblocraft.gear.DoomspireMotion.tick((Player)(Object)this);}
    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"))
    private void robloxPeacefulHeal(Player player, float amount) { if (!RobloxServer.enabled(player) && !com.roblocraft.RobloxHealth.scripted(player)) player.heal(amount); }
}
