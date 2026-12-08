package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxFireBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FireBlock.class)
public abstract class RobloxFireSpreadMixin {
    @Inject(method="getStateWithAge", at=@At("HEAD"), cancellable=true)
    private void ownSpread(LevelAccessor level, BlockPos pos, int age, CallbackInfoReturnable<BlockState> ci) {
        if ((Object)this instanceof RobloxFireBlock fire) ci.setReturnValue(fire.placement(level,pos).setValue(FireBlock.AGE,age));
    }
    @Inject(method="getBurnOdds", at=@At("HEAD"), cancellable=true)
    private void vanillaBurnOdds(BlockState state, CallbackInfoReturnable<Integer> ci) {
        if ((Object)this instanceof RobloxFireBlock) ci.setReturnValue(((FireBlockAccess)Blocks.FIRE).roblocraft$burnOdds(state));
    }
    @Inject(method="getIgniteOdds(Lnet/minecraft/world/level/block/state/BlockState;)I", at=@At("HEAD"), cancellable=true)
    private void vanillaIgniteOdds(BlockState state, CallbackInfoReturnable<Integer> ci) {
        if ((Object)this instanceof RobloxFireBlock) ci.setReturnValue(((FireBlockAccess)Blocks.FIRE).roblocraft$igniteOdds(state));
    }
}
