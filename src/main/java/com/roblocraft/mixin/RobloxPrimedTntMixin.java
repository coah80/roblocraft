package com.roblocraft.mixin;

import com.roblocraft.tnt.RobloxTntEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PrimedTnt.class)
public abstract class RobloxPrimedTntMixin {
    @Inject(method="explode",at=@At("HEAD"),cancellable=true)
    private void robloxExplosion(CallbackInfo ci){if((Object)this instanceof RobloxTntEntity tnt){tnt.detonate();ci.cancel();}}
}
