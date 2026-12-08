package com.roblocraft.mixin;

import com.roblocraft.parts.BlockEpoch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelEpochMixin implements BlockEpoch {
    @Unique private long roblocraft$epoch;

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
    private void roblocraft$changed(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValueZ()) roblocraft$epoch++;
    }

    @Override public long roblocraft$epoch() { return roblocraft$epoch; }

    @Override public void roblocraft$bump() { roblocraft$epoch++; }
}
