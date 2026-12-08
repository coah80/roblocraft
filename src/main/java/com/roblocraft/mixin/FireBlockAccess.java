package com.roblocraft.mixin;

import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FireBlock.class)
public interface FireBlockAccess {
    @Invoker("getBurnOdds") int roblocraft$burnOdds(BlockState state);
    @Invoker("getIgniteOdds") int roblocraft$igniteOdds(BlockState state);
}
