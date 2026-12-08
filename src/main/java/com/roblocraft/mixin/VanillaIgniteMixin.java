package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxBurning;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonSittingPhase;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.SmallFireball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

public final class VanillaIgniteMixin {
    private VanillaIgniteMixin() {}

    @Mixin(SmallFireball.class)
    public static abstract class Fireball {
        @Redirect(method="onHitEntity", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/Entity;igniteForSeconds(F)V"))
        private void blaze(Entity target, float seconds) {
            int before = target.getRemainingFireTicks();
            target.igniteForSeconds(seconds);
            if (target.getRemainingFireTicks() > before) RobloxBurning.mark(target, false);
        }
    }

    @Mixin(AbstractHurtingProjectile.class)
    public static abstract class Hurting {
        @Redirect(method="tick", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/projectile/AbstractHurtingProjectile;igniteForSeconds(F)V"))
        private void self(AbstractHurtingProjectile entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }

    @Mixin(ArmorStand.class)
    public static abstract class Stand {
        @Redirect(method="hurt", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/decoration/ArmorStand;igniteForSeconds(F)V"))
        private void struck(ArmorStand entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }

    @Mixin(WitherSkeleton.class)
    public static abstract class Wither {
        @Redirect(method="getArrow", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/projectile/AbstractArrow;igniteForSeconds(F)V"))
        private void arrow(AbstractArrow entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }

    @Mixin(AbstractDragonSittingPhase.class)
    public static abstract class Dragon {
        @Redirect(method="onHurt", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/Entity;igniteForSeconds(F)V"))
        private void deflect(Entity entity, float seconds) {
            entity.igniteForSeconds(seconds);
            RobloxBurning.mark(entity, false);
        }
    }
}
