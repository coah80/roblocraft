package com.roblocraft.mixin.client;

import com.roblocraft.client.gear.impl.WitchesBrewHeadRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
public abstract class WitchesBrewModelPartMixin {
    @Inject(method="translateAndRotate",at=@At("TAIL"))
    private void brewScale(PoseStack poses, CallbackInfo ci) {
        var state = WitchesBrewHeadRender.active();
        if (state != null && state.affects((ModelPart)(Object)this) && state.scale() != 1f) {
            poses.scale(state.scale(), state.scale(), state.scale());
        }
    }

    @ModifyVariable(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",at=@At("HEAD"),argsOnly=true,ordinal=2)
    private int brewColor(int color) {
        var state = WitchesBrewHeadRender.active();
        return state != null && state.affects((ModelPart)(Object)this) ? state.tint(color) : color;
    }
}
