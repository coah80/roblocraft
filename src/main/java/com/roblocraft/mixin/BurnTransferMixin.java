package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxBurning;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Zombie.class)
public abstract class BurnTransferMixin {
    @Redirect(method="doHurtTarget", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/Entity;igniteForSeconds(F)V"))
    private void transferred(Entity target, float seconds) {
        int before = target.getRemainingFireTicks();
        target.igniteForSeconds(seconds);
        if (target.getRemainingFireTicks() > before) RobloxBurning.mark(target, ((RobloxBurning)(Object)this).roblocraft$burning());
    }
}
