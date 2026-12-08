package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class AvatarScreenMixin {
    @Inject(method="setScreen",at=@At("HEAD"),cancellable=true)
    private void avatarDeathScreen(Screen screen,CallbackInfo ci){if((RobloxPlayerState.INSTANCE.isEnabled()||com.roblocraft.client.LuauClient.autoRespawn()) && screen instanceof DeathScreen)ci.cancel();}

    @Redirect(method="setScreen",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isDeadOrDying()Z"))
    private boolean avatarCloseWhileDead(LocalPlayer player){return !RobloxPlayerState.INSTANCE.isEnabled() && player.isDeadOrDying();}
}
