package com.roblocraft.mixin.client;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks")
public abstract class PartClientTickMixin {
    @Inject(method="onTickingStart(Lnet/minecraft/world/entity/Entity;)V",at=@At("RETURN"))
    private void roblocraft$poses(Entity entity,CallbackInfo ci){
        if(entity instanceof PhysicsPartEntity part){
            part.clientTickActive=true;
            if(com.roblocraft.parts.PartsTickPolicy.CLIENT&&!part.isPassenger()&&part.getPassengers().isEmpty()){((PartClientTickAccess)part.level()).roblocraft$partTicks().remove(part);part.clientTickDetached=true;}
        }
    }
    @Inject(method="onTickingEnd(Lnet/minecraft/world/entity/Entity;)V",at=@At("RETURN"))
    private void roblocraft$stop(Entity entity,CallbackInfo ci){if(entity instanceof PhysicsPartEntity part){part.clientTickActive=false;part.clientTickDetached=false;}}
}
