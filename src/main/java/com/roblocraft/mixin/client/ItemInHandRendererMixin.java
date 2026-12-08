package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.gear.McHeldGear;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow
    protected abstract void renderPlayerArm(PoseStack pose, MultiBufferSource buffers, int light, float equip, float swing, HumanoidArm arm);

    @Inject(method={"renderHandsWithItems", "renderArmWithItem"},at=@At("HEAD"),cancellable=true)
    private void robloxNoVanillaHands(CallbackInfo ci) {
        if(RobloxPlayerState.INSTANCE.isEnabled())ci.cancel();
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void coilHand(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if(stack.getItem() instanceof com.roblocraft.luau.mc.LuauToolItem){if(!RobloxPlayerState.INSTANCE.isEnabled()&&!player.isInvisible())renderPlayerArm(pose,buffers,light,equip,swing,hand==InteractionHand.MAIN_HAND?player.getMainArm():player.getMainArm().getOpposite());ci.cancel();return;}
        if (RobloxPlayerState.INSTANCE.isEnabled() || !McHeldGear.armCoil(player, stack)) return;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        if (!player.isInvisible()) {
            pose.pushPose();
            com.roblocraft.client.gear.HeldTuning.apply(((com.roblocraft.gear.GearItem) stack.getItem()).kind, arm == HumanoidArm.LEFT, pose);
            renderPlayerArm(pose, buffers, light, equip, swing, arm);
            pose.popPose();
        }
        ci.cancel();
    }

    @Redirect(method = "renderPlayerArm", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;)V"))
    private void rightCoil(PlayerRenderer renderer, PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player) {
        renderer.renderRightHand(pose, buffers, light, player);
        renderCoil(renderer, pose, buffers, light, player, false);
    }

    @Redirect(method = "renderPlayerArm", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/player/PlayerRenderer;renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;)V"))
    private void leftCoil(PlayerRenderer renderer, PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player) {
        renderer.renderLeftHand(pose, buffers, light, player);
        renderCoil(renderer, pose, buffers, light, player, true);
    }

    private void renderCoil(PlayerRenderer renderer, PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, boolean left) {
        ItemStack stack = left == (player.getMainArm() == HumanoidArm.LEFT) ? player.getMainHandItem() : player.getOffhandItem();
        if (!McHeldGear.armCoil(player, stack)) return;
        pose.pushPose();
        var arm = left ? renderer.getModel().leftArm : renderer.getModel().rightArm;
        arm.translateAndRotate(pose);
        float centerX = player.getSkin().model() == PlayerSkin.Model.SLIM ? -.03125f : -.0625f;
        McHeldGear.renderArmCoil(player, stack, left, centerX, pose, buffers, light);
        pose.popPose();
    }
}
