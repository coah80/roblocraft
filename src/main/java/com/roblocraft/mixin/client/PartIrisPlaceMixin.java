package com.roblocraft.mixin.client;

import com.roblocraft.client.terrain.TerrainClient;
import com.roblocraft.luau.client.VisualLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.PipelineManager", remap = false)
public abstract class PartIrisPlaceMixin {
    @Unique private static boolean roblocraft$init, roblocraft$failed, roblocraft$bypassed;
    @Unique private static Object roblocraft$vanilla;
    @Unique private static java.lang.reflect.Field roblocraft$pipelineField, roblocraft$extendedField;
    @Unique private static java.lang.reflect.Method roblocraft$destroyMethod;

    @Unique
    private static boolean roblocraft$ensure() {
        if (roblocraft$init) return !roblocraft$failed;
        roblocraft$init = true;
        try {
            Class<?> pm = Class.forName("net.irisshaders.iris.pipeline.PipelineManager");
            roblocraft$pipelineField = pm.getDeclaredField("pipeline");
            roblocraft$pipelineField.setAccessible(true);
            roblocraft$destroyMethod = pm.getMethod("destroyPipeline");
            Class<?> imm = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
            roblocraft$extendedField = imm.getField("renderWithExtendedVertexFormat");
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            roblocraft$failed = true;
            return false;
        }
    }

    @Inject(method = "preparePipeline", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void roblocraft$skipVoidIris(CallbackInfoReturnable<Object> ci) {
        if (Boolean.getBoolean("roblocraft.keepIrisInPlace")) return;
        boolean bypass = TerrainClient.hidesBlocks() && VisualLighting.placeMaterials();
        if (!bypass) {
            com.roblocraft.client.avatar.VertexLighting.irisPlaceBypassed = false;
            if (roblocraft$bypassed) {
                roblocraft$bypassed = false;
                roblocraft$vanilla = null;
                if (roblocraft$ensure()) {
                    try { roblocraft$destroyMethod.invoke(this); } catch (ReflectiveOperationException | RuntimeException ignored) {}
                }
            }
            return;
        }
        if (!roblocraft$ensure()) return;
        try {
            if (!roblocraft$bypassed || roblocraft$vanilla == null) {
                if (roblocraft$pipelineField.get(this) != null) {
                    try { roblocraft$destroyMethod.invoke(this); } catch (ReflectiveOperationException | RuntimeException ignored) {}
                }
                roblocraft$vanilla = Class.forName("net.irisshaders.iris.pipeline.VanillaRenderingPipeline").getConstructor().newInstance();
                roblocraft$bypassed = true;
            }
            com.roblocraft.client.avatar.VertexLighting.irisPlaceBypassed = true;
            roblocraft$pipelineField.set(this, roblocraft$vanilla);
            roblocraft$extendedField.setBoolean(null, false);
            ci.setReturnValue(roblocraft$vanilla);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            com.roblocraft.client.avatar.VertexLighting.irisPlaceBypassed = false;
            roblocraft$failed = true;
        }
    }
}
