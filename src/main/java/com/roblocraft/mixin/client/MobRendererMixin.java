package com.roblocraft.mixin.client;

import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.client.mob.HyperlaserParts;
import com.roblocraft.client.gear.impl.HyperlaserGunClientGear;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@SuppressWarnings({"rawtypes","unchecked"})
@Mixin(LivingEntityRenderer.class)
public abstract class MobRendererMixin {
    @Unique private int roblocraftTint=0xffffff;
    @Unique private float roblocraftAlpha=1;
    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD"))
    private void paintStart(LivingEntity e,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci){roblocraftTint=((com.roblocraft.gear.GearEffects)e).roblocraft$tint();roblocraftAlpha=HyperlaserGunClientGear.dematerializing(e)?HyperlaserGunClientGear.fade(e.getId(),partial):1;}
    @Inject(method="getRenderType",at=@At("HEAD"),cancellable=true)
    private void hyperlaserRenderType(LivingEntity e,boolean visible,boolean translucent,boolean glowing,CallbackInfoReturnable<RenderType> cir){if(HyperlaserGunClientGear.dematerializing(e))cir.setReturnValue(RenderType.entityTranslucent(((LivingEntityRenderer)(Object)this).getTextureLocation(e)));}
    @ModifyArg(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"),index=3)
    private int hyperlaserOverlay(int overlay){return roblocraftHyperlaser?OverlayTexture.NO_OVERLAY:overlay;}
    @ModifyArg(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"),index=4)
    private int paintColor(int color){
        int r=(color>>16&255)*(roblocraftTint>>16&255)/255,g=(color>>8&255)*(roblocraftTint>>8&255)/255,b=(color&255)*(roblocraftTint&255)/255;
        return Math.round((color>>>24)*roblocraftAlpha)<<24|r<<16|g<<8|b;
    }
    @Unique private int robloxDeathTime;
    @Unique private boolean roblocraftHyperlaser;
    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD"),cancellable=true)
    private void robloxDeathStart(LivingEntity e,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci){robloxDeathTime=-1;roblocraftHyperlaser=HyperlaserGunClientGear.dematerializing(e);if(roblocraftHyperlaser){if(HyperlaserGunClientGear.fade(e.getId(),partial)<=0){ci.cancel();return;}robloxDeathTime=e.deathTime;e.deathTime=0;return;}if(!MobBreakup.eligible(e))return;if(MobBreakup.captured(e)){ci.cancel();return;}if(e.isDeadOrDying()){robloxDeathTime=e.deathTime;e.deathTime=0;}}
    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void robloxCaptureBegin(LivingEntity e,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci){if(roblocraftHyperlaser)HyperlaserParts.begin(e.getId());else if(robloxDeathTime>=0)MobBreakup.begin(e,((LivingEntityRenderer)(Object)this).getTextureLocation(e),light);}
    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",shift=At.Shift.AFTER),cancellable=true)
    private void robloxCaptureEnd(LivingEntity e,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci){if(roblocraftHyperlaser){HyperlaserParts.finish();e.deathTime=robloxDeathTime;robloxDeathTime=-1;poses.popPose();ci.cancel();return;}if(robloxDeathTime>=0){e.deathTime=robloxDeathTime;robloxDeathTime=-1;if(MobBreakup.finish()){poses.popPose();ci.cancel();}}}
    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("RETURN"))
    private void robloxRestoreDeath(LivingEntity e,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light,CallbackInfo ci){if(robloxDeathTime>=0){e.deathTime=robloxDeathTime;robloxDeathTime=-1;MobBreakup.finish();}}
}
