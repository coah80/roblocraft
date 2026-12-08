package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import com.roblocraft.client.loading.LoadingSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The chunk-grid screen of a starting integrated server becomes the Roblox loading screen; the grid moves into the place tile. */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenMixin {
    @Shadow @Final private StoringChunkProgressListener progressListener;
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void robloxRender(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){
        if(!LoadingScreens.enabled())return;
        LoadingScreens.screen(g,LoadingSession.freshWorld()?"Generating world":"Preparing spawn area",Math.clamp(progressListener.getProgress(),0,100),progressListener,false,LoadingScreens.ux(mx),LoadingScreens.uy(my));
        ci.cancel();
    }
    @Inject(method="render",at=@At("TAIL"))
    private void placeProgress(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(!LoadingScreens.enabled())com.roblocraft.client.place.PlaceProgress.vanillaOverlay(g);}
}
