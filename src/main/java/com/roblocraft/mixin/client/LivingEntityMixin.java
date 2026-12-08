package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @ModifyVariable(method = "setSprinting", at = @At("HEAD"), argsOnly = true)
    private boolean robloxNoSprint(boolean sprint) { return (Object)this instanceof LocalPlayer p && RobloxPlayerState.INSTANCE.controls(p) ? false : sprint; }
}
