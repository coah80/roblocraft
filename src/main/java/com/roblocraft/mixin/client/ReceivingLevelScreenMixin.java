package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import com.roblocraft.client.loading.LoadingSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loading terrain (and the portal screens of a dimension change) become the Roblox loading screen, which fades out over the world when the screen closes. */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenMixin {
    @Shadow @Final private ReceivingLevelScreen.Reason reason;
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void robloxRender(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(!LoadingScreens.enabled())return;LoadingScreens.screen(g,LoadingScreens.terrainStage(reason),-1,null,false,LoadingScreens.ux(mx),LoadingScreens.uy(my));ci.cancel();}
    @Inject(method="onClose",at=@At("HEAD"))
    private void robloxFade(CallbackInfo ci){if(LoadingScreens.enabled())LoadingSession.beginFade();}
    @Inject(method="render",at=@At("TAIL"))
    private void placeProgress(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(!LoadingScreens.enabled())com.roblocraft.client.place.PlaceProgress.vanillaOverlay(g);}
}
