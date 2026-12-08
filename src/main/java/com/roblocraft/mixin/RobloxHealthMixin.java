package com.roblocraft.mixin;

import com.roblocraft.RobloxHealth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class RobloxHealthMixin {
    @ModifyVariable(method="heal",at=@At("HEAD"),argsOnly=true)
    private float robloxHeal(float amount){var entity=(LivingEntity)(Object)this;return RobloxHealth.scripted(entity)?0:amount*RobloxHealth.scale(entity);}
    @ModifyConstant(method="checkTotemDeathProtection",constant=@Constant(floatValue=1f))
    private float robloxTotem(float health){return health*RobloxHealth.scale((LivingEntity)(Object)this);}
    @Inject(method="hurt",at=@At("HEAD"),cancellable=true)
    private void robloxImmune(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci){if(RobloxHealth.immune((LivingEntity)(Object)this,source))ci.setReturnValue(false);}
    @Redirect(method="baseTick",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;isInWall()Z"))
    private boolean robloxInWall(LivingEntity entity){return RobloxHealth.inWall(entity);}
    @Inject(method="getDamageAfterMagicAbsorb",at=@At("RETURN"),cancellable=true)
    private void robloxDamage(DamageSource source,float amount,CallbackInfoReturnable<Float> ci){ci.setReturnValue(RobloxHealth.damage((LivingEntity)(Object)this,source,ci.getReturnValueF()));}
}
