package com.roblocraft.mixin.client;

import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelRenderer.class)
public abstract class LocalAvatarTraversalMixin {
    @Redirect(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/Camera;isDetached()Z"))
    private boolean includeLocalHeldItems(Camera camera){return RobloxPlayerState.INSTANCE.active()&&RobloxCamera.INSTANCE.firstPerson()||camera.isDetached();}
}
