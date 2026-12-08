package com.roblocraft.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camera.class)
public interface CameraAccess {
    @Invoker("setPosition") void robloxPosition(Vec3 position);
    @Invoker("setRotation") void robloxRotation(float yaw, float pitch);
    @Invoker("move") void robloxMove(float forward, float up, float right);
    @Invoker("getMaxZoom") float robloxMaxZoom(float distance);
}
