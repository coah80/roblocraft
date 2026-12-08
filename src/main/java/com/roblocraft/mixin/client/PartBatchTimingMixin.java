package com.roblocraft.mixin.client;

import com.mojang.blaze3d.vertex.MeshData;
import com.roblocraft.client.PartRenderBatch;
import com.roblocraft.client.PartsPerformanceProbe;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderType.class)
public abstract class PartBatchTimingMixin {
    @Unique private long roblocraft$startBytes;
    @Inject(method="draw",at=@At("HEAD"))
    private void begin(MeshData data,CallbackInfo ci){if(PartsPerformanceProbe.ENABLED&&PartRenderBatch.INSTANCE.contains((RenderType)(Object)this))roblocraft$startBytes=PartsPerformanceProbe.allocated();}
    @Inject(method="draw",at=@At("RETURN"))
    private void end(MeshData data,CallbackInfo ci){if(PartsPerformanceProbe.ENABLED&&PartRenderBatch.INSTANCE.contains((RenderType)(Object)this))PartsPerformanceProbe.batched(PartsPerformanceProbe.allocated()-roblocraft$startBytes);}
}
