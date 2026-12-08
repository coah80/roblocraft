package com.roblocraft.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.gear.McHeldGear;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererGearMixin {
    @Inject(method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V", at = @At("HEAD"), cancellable = true)
    private void gearModel(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers, Level level, int light, int overlay, int seed, CallbackInfo ci) {
        if(stack.getItem() instanceof com.roblocraft.luau.mc.LuauToolItem&&context!=ItemDisplayContext.GUI&&context!=ItemDisplayContext.GROUND&&context!=ItemDisplayContext.FIXED){ci.cancel();return;}
        if (entity == null || !McHeldGear.handles(stack, context)) return;
        McHeldGear.render(entity, stack, context, left, pose, buffers, light);
        ci.cancel();
    }
}
