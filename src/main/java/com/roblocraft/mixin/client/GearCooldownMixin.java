package com.roblocraft.mixin.client;

import com.roblocraft.client.gear.GearClient;
import com.roblocraft.gear.GearItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemCooldowns.class)
public abstract class GearCooldownMixin {
    @Inject(method="isOnCooldown",at=@At("HEAD"),cancellable=true)
    private void gearVisualCooldown(Item item,CallbackInfoReturnable<Boolean> ci){
        var mc=Minecraft.getInstance();
        if(item instanceof GearItem&&GearClient.mcMode(mc)&&mc.player.getCooldowns()==(Object)this)ci.setReturnValue(false);
    }
}
