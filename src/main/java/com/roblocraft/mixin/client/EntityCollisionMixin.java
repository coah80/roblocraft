package com.roblocraft.mixin.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityCollisionMixin {
    @Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
    private void robloxCharacterIsSolid(CallbackInfoReturnable<Boolean> ci) {
        if (!((Object) this instanceof AbstractClientPlayer other) || other.isLocalPlayer() || RobloxPlayerState.INSTANCE.isEnabled() || !RobloxServer.clientServerFeatures) return;
        if (RobloxServer.visual(other) && other.isAlive() && !other.isSpectator() && !other.isPassenger() && !other.getAbilities().flying) ci.setReturnValue(true);
    }
}
