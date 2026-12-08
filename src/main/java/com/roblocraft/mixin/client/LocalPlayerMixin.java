package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Shadow private boolean crouching;
    @Inject(method = "isShiftKeyDown", at = @At("HEAD"), cancellable = true)
    private void robloxNoSneak(CallbackInfoReturnable<Boolean> ci) { if (RobloxPlayerState.INSTANCE.active() && !((LocalPlayer)(Object)this).isPassenger()) ci.setReturnValue(false); }
    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/tutorial/Tutorial;onInput(Lnet/minecraft/client/player/Input;)V"))
    private void robloxInput(CallbackInfo ci) {
        var player = (LocalPlayer)(Object)this;
        com.roblocraft.luau.client.ClientHost.controllerInput(player.input.forwardImpulse, player.input.leftImpulse, player.input.jumping);
        if (!com.roblocraft.luau.client.ClientHost.controlsEnabled()) {
            player.input.forwardImpulse = 0; player.input.leftImpulse = 0; player.input.jumping = false;
            player.input.up = false; player.input.down = false; player.input.left = false; player.input.right = false;
        }
        if (RobloxPlayerState.INSTANCE.active()) { if (!((LocalPlayer)(Object)this).isPassenger()) ((LocalPlayer)(Object)this).input.shiftKeyDown = false; crouching = false; }
        RobloxPlayerState.INSTANCE.steerVanilla((LocalPlayer)(Object)this);
        RobloxPlayerState.INSTANCE.steerMount((LocalPlayer)(Object)this);
    }
    /** Vanilla nudges a player out of overlapping blocks; the character's own contact springs decide how far it may enter. */
    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void robloxNoNudge(double x, double z, CallbackInfo ci) { if (RobloxPlayerState.INSTANCE.controls((LocalPlayer)(Object)this)) ci.cancel(); }
    @Inject(method = "tick", at = @At("TAIL"))
    private void robloxBody(CallbackInfo ci) {
        var p = (LocalPlayer)(Object)this;
        if (RobloxPlayerState.INSTANCE.controls(p) && !RobloxPlayerState.INSTANCE.flying()) p.yBodyRot = (float)Math.toDegrees(RobloxPlayerState.INSTANCE.getController().getYaw());
    }
}
