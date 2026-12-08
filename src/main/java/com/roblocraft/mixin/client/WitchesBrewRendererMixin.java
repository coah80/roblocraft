package com.roblocraft.mixin.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.gear.impl.WitchesBrewHeadRender;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class WitchesBrewRendererMixin {
    @WrapOperation(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void brewHead(EntityModel<?> model, PoseStack poses, VertexConsumer vertices, int light, int overlay, int color, Operation<Void> original, @Local(argsOnly=true) LivingEntity entity) {
        if (entity instanceof Player player && !RobloxServer.visual(player) && model instanceof PlayerModel<?> playerModel) {
            WitchesBrewHeadRender.render(playerModel, player.getId(), () -> original.call(model, poses, vertices, light, overlay, color));
        } else original.call(model, poses, vertices, light, overlay, color);
    }
}
