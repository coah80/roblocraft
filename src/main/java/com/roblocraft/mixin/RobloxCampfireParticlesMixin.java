package com.roblocraft.mixin;

import com.roblocraft.fire.Firecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CampfireBlock.class)
public abstract class RobloxCampfireParticlesMixin {
    @Inject(method="makeParticles",at=@At("HEAD"),cancellable=true)
    private static void robloxSmoke(Level level,BlockPos pos,boolean signal,boolean dowse,CallbackInfo ci) {
        if(level.getBlockState(pos).is(Firecraft.CAMPFIRE)) ci.cancel();
    }
}
