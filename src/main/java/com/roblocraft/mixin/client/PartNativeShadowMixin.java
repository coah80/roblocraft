package com.roblocraft.mixin.client;

import com.roblocraft.client.StaticParts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="net.irisshaders.iris.shadows.ShadowRenderer",remap=false)
public abstract class PartNativeShadowMixin {
    @Inject(method="renderEntities",at=@At("RETURN"),require=0,remap=false)
    private void roblocraft$parts(CallbackInfoReturnable<Integer> ci){StaticParts.drawNativeShadow();}
}
