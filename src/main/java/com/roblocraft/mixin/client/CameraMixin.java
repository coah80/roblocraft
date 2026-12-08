package com.roblocraft.mixin.client;

import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.luau.client.ClientHost;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Inject(method = "setup", at = @At("TAIL"))
    private void robloxCamera(BlockGetter level, Entity entity, boolean detached, boolean reverse, float partial, CallbackInfo ci) {
        ClientHost.beforeCamera();
        RobloxCamera.INSTANCE.setup((Camera)(Object)this, partial);
    }
}
