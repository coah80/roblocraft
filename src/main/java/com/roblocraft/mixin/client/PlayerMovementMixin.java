package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerMovementMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void robloxTravel(Vec3 input, CallbackInfo ci) {
        if ((Object)this instanceof LocalPlayer player) {
            if (RobloxPlayerState.INSTANCE.controls(player)) { RobloxPlayerState.INSTANCE.move(player); ci.cancel(); }
            else RobloxPlayerState.INSTANCE.fallback(player);
        }
    }
    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void robloxJump(CallbackInfo ci) {
        if ((Object)this instanceof LocalPlayer player && RobloxPlayerState.INSTANCE.controls(player)) ci.cancel();
    }
}
