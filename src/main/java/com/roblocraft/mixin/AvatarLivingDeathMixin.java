package com.roblocraft.mixin;

import com.roblocraft.RobloxServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class AvatarLivingDeathMixin {
    @Shadow public int deathTime;
    @Inject(method="tickDeath",at=@At("HEAD"),cancellable=true)
    private void avatarKeepTracking(CallbackInfo ci){if((Object)this instanceof Player p && RobloxServer.visual(p)){deathTime++;ci.cancel();}}
}
