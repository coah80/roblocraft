package com.roblocraft.mixin.client;

import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method="render",at=@At("HEAD"))
    private void robloxCursors(net.minecraft.client.DeltaTracker delta,boolean renderLevel,CallbackInfo ci){com.roblocraft.client.ui.RobloxCursors.update();}
    @Inject(method="renderLevel",at=@At("HEAD"))
    private void robloxParticlesPrepare(net.minecraft.client.DeltaTracker delta,CallbackInfo ci){com.roblocraft.client.lighting.RbxRender.prepareTarget();com.roblocraft.client.fx.FxSystem.prepareParticles();}
    @Inject(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V",shift=At.Shift.AFTER))
    private void robloxParticlesAfterIris(net.minecraft.client.DeltaTracker delta,CallbackInfo ci){com.roblocraft.client.lighting.RbxRender.drawAfterIris();com.roblocraft.client.fx.FxSystem.drawParticlesAfterIris();com.roblocraft.client.ui.GuiWorldRender.drawLate();com.roblocraft.luau.client.VisualLighting.drawPost();com.roblocraft.client.ui.GuiWorldRender.drawTop();com.roblocraft.client.FxAutotest.captureLate();}

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void robloxFov(net.minecraft.client.Camera camera, float partial, boolean changing, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Double> cir) { if (com.roblocraft.client.camera.RobloxCamera.INSTANCE.fovSet) { cir.setReturnValue(com.roblocraft.client.camera.RobloxCamera.INSTANCE.scriptFov); return; } if (com.roblocraft.client.RobloxPlayerState.INSTANCE.active()) cir.setReturnValue(com.roblocraft.humanoid.RobloxConstants.CAMERA_FOV); }
    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void avatarNoViewBob(com.mojang.blaze3d.vertex.PoseStack stack, float partial, CallbackInfo ci) { if (com.roblocraft.client.RobloxPlayerState.INSTANCE.isEnabled()) ci.cancel(); }
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void avatarNoDeathTilt(com.mojang.blaze3d.vertex.PoseStack stack, float partial, CallbackInfo ci) { if (com.roblocraft.client.RobloxPlayerState.INSTANCE.isEnabled()) ci.cancel(); }
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void avatarNoHands(net.minecraft.client.Camera camera, float partial, org.joml.Matrix4f matrix, CallbackInfo ci) { if (com.roblocraft.client.RobloxPlayerState.INSTANCE.isEnabled()) ci.cancel(); }
    @Inject(method = "displayItemActivation", at = @At("HEAD"))
    private void robloxTotem(net.minecraft.world.item.ItemStack stack, CallbackInfo ci) { if (com.roblocraft.client.ui.CoreGui.active() && stack.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) com.roblocraft.client.ui.SurvivalHud.totem(); }
    @Inject(method = "pick(F)V", at = @At("HEAD"), cancellable = true)
    private void robloxPick(float partial, CallbackInfo ci) {
        if(com.roblocraft.client.F3xClient.equipped()){com.roblocraft.client.F3xClient.pick(partial);ci.cancel();return;}
        if(com.roblocraft.gear.GearServer.holding(net.minecraft.client.Minecraft.getInstance().player)||com.roblocraft.client.gear.GearClient.mcMode(net.minecraft.client.Minecraft.getInstance())&&net.minecraft.client.Minecraft.getInstance().player.getOffhandItem().getItem() instanceof com.roblocraft.gear.GearItem){com.roblocraft.client.gear.GearClient.pick(partial);if(!com.roblocraft.client.gear.GearClient.mcMode(net.minecraft.client.Minecraft.getInstance())){ci.cancel();return;}}
        if (RobloxCamera.INSTANCE.active()) { RobloxCamera.INSTANCE.pick(partial); ci.cancel(); }
    }
    @Inject(method = "pick(F)V", at = @At("RETURN"))
    private void hammerPick(float partial, CallbackInfo ci) {
        if(!com.roblocraft.client.F3xClient.equipped()&&com.roblocraft.client.gear.GearClient.mcMode(net.minecraft.client.Minecraft.getInstance())&&com.roblocraft.client.gear.GearClient.hammerPicking()){
            var mc=net.minecraft.client.Minecraft.getInstance();
            mc.hitResult=com.roblocraft.client.gear.GearClient.hit();
            mc.crosshairPickEntity=mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit?hit.getEntity():null;
        }
    }
}
