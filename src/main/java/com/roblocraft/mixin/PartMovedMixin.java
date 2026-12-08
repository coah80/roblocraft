package com.roblocraft.mixin;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class PartMovedMixin {
    @Inject(method="setPosRaw",at=@At("TAIL"))
    private void roblocraft$partMoved(double x,double y,double z,CallbackInfo ci){if((Object)this instanceof PhysicsPartEntity part)part.sectionCheck();}
}
