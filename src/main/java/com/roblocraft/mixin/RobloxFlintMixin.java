package com.roblocraft.mixin;

import com.roblocraft.fire.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(FlintAndSteelItem.class)
public abstract class RobloxFlintMixin {
    @Redirect(method="useOn", at=@At(value="INVOKE", target="Lnet/minecraft/world/level/block/BaseFireBlock;getState(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState ownFire(BlockGetter level, BlockPos pos) {
        return (Object)this instanceof RobloxFlintAndSteelItem ? Firecraft.FIRE.placement(level,pos) : BaseFireBlock.getState(level,pos);
    }
}
