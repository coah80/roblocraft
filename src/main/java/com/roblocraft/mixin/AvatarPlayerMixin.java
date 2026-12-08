package com.roblocraft.mixin;

import com.roblocraft.RobloxServer;
import com.roblocraft.avatar.AvatarServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Player.class)
public abstract class AvatarPlayerMixin {
    @Inject(method={"getHurtSound","getDeathSound"},at=@At("HEAD"),cancellable=true)
    private void avatarSilent(CallbackInfoReturnable<SoundEvent> ci) {if(RobloxServer.visual((Player)(Object)this))ci.setReturnValue(null);}
    @Inject(method="playStepSound",at=@At("HEAD"),cancellable=true)
    private void avatarSteps(BlockPos pos,BlockState state,CallbackInfo ci) {if(RobloxServer.visual((Player)(Object)this))ci.cancel();}
}
