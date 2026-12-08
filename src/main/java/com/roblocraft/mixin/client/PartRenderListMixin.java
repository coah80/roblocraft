package com.roblocraft.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.roblocraft.client.MovingParts;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
public abstract class PartRenderListMixin {
    @ModifyExpressionValue(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;entitiesForRendering()Ljava/lang/Iterable;"))
    private Iterable<Entity> roblocraft$parts(Iterable<Entity> original){return MovingParts.renderEntities(original);}
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiled(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean roblocraft$partsIgnoreSections(LevelRenderer self,net.minecraft.core.BlockPos pos,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original,@com.llamalad7.mixinextras.sugar.Local Entity entity){
        return entity instanceof com.roblocraft.parts.PhysicsPartEntity||original.call(self,pos);
    }
}
