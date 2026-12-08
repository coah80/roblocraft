package com.roblocraft.mixin;

import com.roblocraft.luau.mc.TerrainLightCells;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelLightEngine.class)
public abstract class TerrainLightCellsMixin {
    @Shadow @Final private LightEngine<?, ?> blockEngine;
    @Shadow @Final private LightEngine<?, ?> skyEngine;

    @Inject(method = "checkBlock", at = @At("HEAD"), cancellable = true)
    private void checkTerrainCells(BlockPos pos, CallbackInfo ci) {
        if (!(pos instanceof TerrainLightCells cells)) return;
        cells.forEachCell(cell -> {
            if (blockEngine != null) blockEngine.checkBlock(cell);
            if (skyEngine != null) skyEngine.checkBlock(cell);
        });
        ci.cancel();
    }
}
