package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.roblox.RobloxNametag;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class NamedLivingRendererMixin {
    @Inject(method="renderNameTag",at=@At("HEAD"),cancellable=true)
    private void robloxNamed(Entity entity,Component name,PoseStack stack,MultiBufferSource buffers,int light,float partial,CallbackInfo ci){
        if(!CoreGui.active()||!(entity instanceof LivingEntity living))return;
        if(entity instanceof net.minecraft.world.entity.player.Player){ci.cancel();return;}
        if(entity.hasCustomName()){RobloxNametag.render(living,stack,buffers,light,partial);ci.cancel();}
    }
}
