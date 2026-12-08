package com.roblocraft.mixin.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.avatar.MinecraftDancePose;
import com.roblocraft.client.avatar.MinecraftEmotePose;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.gear.impl.DancePotionClientGear;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class MinecraftDanceModelMixin {
    @Unique private ModelPart[] roblocraft$danceParts;
    @Unique private PartPose[] roblocraft$beforeDance;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void restoreDance(LivingEntity entity, float limbSwing, float limbAmount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (roblocraft$beforeDance == null) return;
        for (int i = 0; i < roblocraft$danceParts.length; i++) roblocraft$danceParts[i].loadPose(roblocraft$beforeDance[i]);
        roblocraft$beforeDance = null;
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void animateDance(LivingEntity entity, float limbSwing, float limbAmount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player) || RobloxServer.visual(player) || MinecraftEmotePose.firstPerson || (!DancePotionClientGear.dancing(player.getId())&&!AvatarClient.emoting(player))) return;
        var model = (PlayerModel<?>) (Object) this;
        if (roblocraft$danceParts == null) roblocraft$danceParts = MinecraftDancePose.parts(model);
        roblocraft$beforeDance = new PartPose[roblocraft$danceParts.length];
        for (int i = 0; i < roblocraft$danceParts.length; i++) roblocraft$beforeDance[i] = roblocraft$danceParts[i].storePose();
        float partial=Math.clamp(age-player.tickCount,0,1);
        if(AvatarClient.emoting(player))MinecraftEmotePose.apply(model,player,partial);
        else MinecraftDancePose.apply(model,player,partial);
    }
}
