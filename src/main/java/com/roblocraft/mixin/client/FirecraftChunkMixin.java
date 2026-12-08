package com.roblocraft.mixin.client;

import com.roblocraft.client.fx.FirecraftFx;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class FirecraftChunkMixin {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void blockChanged(BlockPos pos,BlockState state,boolean moving,CallbackInfoReturnable<BlockState> ci) {
        if(((LevelChunk)(Object)this).getLevel().isClientSide && ci.getReturnValue()!=null) FirecraftFx.changed(pos,state);
    }
}
