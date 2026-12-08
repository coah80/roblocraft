package com.roblocraft.mixin;

import com.roblocraft.luau.mc.LuauServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FallingBlock.class)
public abstract class TerrainFallingBlockMixin {
    @Inject(method="tick", at=@At("HEAD"), cancellable=true)
    private void placeTerrainStays(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        var env = LuauServer.env();
        if (env != null && env.placeWorld && level.dimension() == Level.OVERWORLD) ci.cancel();
    }
}
