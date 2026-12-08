package com.roblocraft.mixin;

import com.roblocraft.tnt.RobloxTnt;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TntBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TntBlock.class)
public abstract class RobloxTntMixin {
    @Inject(method="explode(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/LivingEntity;)V",at=@At("HEAD"),cancellable=true)
    private static void primeRoblox(Level level,BlockPos pos,LivingEntity owner,CallbackInfo ci){
        if(level.getBlockState(pos).is(RobloxTnt.BLOCK)){RobloxTnt.prime(level,pos,owner);ci.cancel();}
    }
}
