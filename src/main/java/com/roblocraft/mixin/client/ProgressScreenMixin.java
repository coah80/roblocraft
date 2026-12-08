package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The blank progress screen Minecraft flashes while it disconnects before a load keeps the Roblox frame up instead; its stop handling is untouched. */
@Mixin(ProgressScreen.class)
public abstract class ProgressScreenMixin {
    @Shadow private boolean stop;
    @Shadow private Component header;
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void robloxRender(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(stop||!LoadingScreens.enabled())return;LoadingScreens.screen(g,LoadingScreens.voice(header),-1,null,false,LoadingScreens.ux(mx),LoadingScreens.uy(my));ci.cancel();}
    @Inject(method="render",at=@At("TAIL"))
    private void placeProgress(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(!LoadingScreens.enabled())com.roblocraft.client.place.PlaceProgress.vanillaOverlay(g);}
}
