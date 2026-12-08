package com.roblocraft.mixin;

import com.roblocraft.avatar.AvatarServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class AvatarServerPlayerMixin {
    @Inject(method="die",at=@At("HEAD"))
    private void avatarDeath(DamageSource source,CallbackInfo ci){AvatarServer.died((ServerPlayer)(Object)this);}
}
