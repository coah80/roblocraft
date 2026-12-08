package com.roblocraft.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.fire.RobloxBurning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public abstract class RobloxScreenFireMixin {
    @Inject(method="renderFire",at=@At("HEAD"),cancellable=true)
    private static void robloxOverlay(Minecraft mc,PoseStack pose,CallbackInfo ci) {
        if(mc.player!=null && RobloxBurning.active(mc.player)) ci.cancel();
    }
}
