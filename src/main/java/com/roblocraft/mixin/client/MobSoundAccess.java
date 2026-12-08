package com.roblocraft.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface MobSoundAccess {
    @Invoker("getDeathSound") SoundEvent robloxDeathSound();
}
