package com.roblocraft.mixin;

import com.roblocraft.fire.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BaseFireBlock.class)
public abstract class VanillaFireSourceMixin {
    @Inject(method="entityInside",at=@At("HEAD"))
    private void vanillaSource(BlockState state,Level level,BlockPos pos,Entity entity,CallbackInfo ci) {
        if(!level.isClientSide && !((Object)this instanceof RobloxFireBlock) && !entity.fireImmune()) ((RobloxBurning)entity).roblocraft$burning(false);
    }
}
