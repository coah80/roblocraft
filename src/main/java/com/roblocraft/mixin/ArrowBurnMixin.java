package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxBurning;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
public abstract class ArrowBurnMixin {
    @Unique private Entity robloxTarget;
    @Unique private int robloxTicks;
    @Inject(method="onHitEntity", at=@At("HEAD"))
    private void before(EntityHitResult hit, CallbackInfo ci) {
        robloxTarget = hit.getEntity();
        robloxTicks = robloxTarget.getRemainingFireTicks();
    }
    @Inject(method="onHitEntity", at=@At("RETURN"))
    private void after(EntityHitResult hit, CallbackInfo ci) {
        if (robloxTarget != null && robloxTarget.getRemainingFireTicks() > robloxTicks)
            RobloxBurning.mark(robloxTarget, ((RobloxBurning)(Object)this).roblocraft$burning());
    }
}
