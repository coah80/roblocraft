package com.roblocraft.mixin.client;

import com.roblocraft.client.terrain.TerrainClient;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=LevelRenderer.class,priority=1100)
abstract class TerrainHideMixin {
    @Inject(method="renderSectionLayer",at=@At("HEAD"),cancellable=true,require=0)
    private void roblocraft$hideBlocks(CallbackInfo ci){
        if(TerrainClient.hidesBlocks())ci.cancel();
    }
}
