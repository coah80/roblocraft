package com.roblocraft.mixin;

import com.roblocraft.tnt.RobloxTnt;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.TntBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireBlock.class)
public abstract class RobloxTntFireMixin {
    @Unique private boolean roblocraftTnt;
    @Inject(method="checkBurnOut",at=@At("HEAD"))
    private void rememberTnt(Level level,BlockPos pos,int chance,RandomSource random,int age,CallbackInfo ci){roblocraftTnt=level.getBlockState(pos).is(RobloxTnt.BLOCK);}
    @Redirect(method="checkBurnOut",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/block/TntBlock;explode(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void burnTnt(Level level,BlockPos pos){if(roblocraftTnt)RobloxTnt.prime(level,pos,null);else TntBlock.explode(level,pos);}
}
