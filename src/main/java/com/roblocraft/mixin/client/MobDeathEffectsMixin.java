package com.roblocraft.mixin.client;

import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.client.gear.impl.HyperlaserGunClientGear;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public abstract class MobDeathEffectsMixin {
    @Inject(method="makePoofParticles",at=@At("HEAD"),cancellable=true)
    private void robloxNoPoof(CallbackInfo ci){var entity=(LivingEntity)(Object)this;if(HyperlaserGunClientGear.dematerializing(entity)||MobBreakup.captured(entity))ci.cancel();}
    @Redirect(method="handleEntityEvent",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getDeathSound()Lnet/minecraft/sounds/SoundEvent;"))
    private SoundEvent robloxNoDeathSound(LivingEntity e){return HyperlaserGunClientGear.dematerializing(e)||com.roblocraft.client.ui.UiConfig.mobOof&&MobBreakup.eligible(e)?null:((MobSoundAccess)e).robloxDeathSound();}
}
