package com.roblocraft.mixin.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.avatar.AvatarRenderer;
import com.roblocraft.client.roblox.RobloxNametag;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(PlayerRenderer.class)
public abstract class AvatarPlayerRendererMixin extends LivingEntityRenderer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
    protected AvatarPlayerRendererMixin(EntityRendererProvider.Context context,PlayerModel<AbstractClientPlayer> model,float shadow){super(context,model,shadow);}
    @Inject(method="render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD"),cancellable=true)
    private void avatarRender(AbstractClientPlayer player,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light,CallbackInfo ci) {
        if(!RobloxServer.visual(player)){shadowRadius=.5f;return;}
        shadowRadius=.4f;AvatarRenderer.render(player,partial,stack,buffers,light,false);
        RobloxNametag.render(player,stack,buffers,light,partial);
        ci.cancel();
    }
    @Inject(method="renderHand",at=@At("HEAD"))
    private void emoteHandStart(PoseStack stack,MultiBufferSource buffers,int light,AbstractClientPlayer player,net.minecraft.client.model.geom.ModelPart arm,net.minecraft.client.model.geom.ModelPart sleeve,CallbackInfo ci){com.roblocraft.client.avatar.MinecraftEmotePose.firstPerson=true;}
    @Inject(method="renderHand",at=@At("RETURN"))
    private void emoteHandEnd(PoseStack stack,MultiBufferSource buffers,int light,AbstractClientPlayer player,net.minecraft.client.model.geom.ModelPart arm,net.minecraft.client.model.geom.ModelPart sleeve,CallbackInfo ci){com.roblocraft.client.avatar.MinecraftEmotePose.firstPerson=false;}
    @Inject(method="getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;",at=@At("HEAD"),cancellable=true)
    private void avatarFeet(AbstractClientPlayer player,float partial,CallbackInfoReturnable<net.minecraft.world.phys.Vec3> ci){if(RobloxServer.visual(player))ci.setReturnValue(net.minecraft.world.phys.Vec3.ZERO);}
}
