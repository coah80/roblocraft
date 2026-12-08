package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxBurning;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

public final class SunBurnMixin {
    private SunBurnMixin() {}

    @Mixin(Zombie.class)
    public static abstract class ZombieSun {
        @Redirect(method="aiStep", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/monster/Zombie;igniteForSeconds(F)V"))
        private void daylight(Zombie entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }

    @Mixin(AbstractSkeleton.class)
    public static abstract class SkeletonSun {
        @Redirect(method="aiStep", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/monster/AbstractSkeleton;igniteForSeconds(F)V"))
        private void daylight(AbstractSkeleton entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }

    @Mixin(Phantom.class)
    public static abstract class PhantomSun {
        @Redirect(method="aiStep", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/monster/Phantom;igniteForSeconds(F)V"))
        private void daylight(Phantom entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }
}
