package com.roblocraft.mixin.client;

import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.client.fx.FxGpuTimer;
import com.roblocraft.client.fx.FxSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class ParticleFrameTimingMixin {
    @Unique private long roblocraft$start;
    @Unique private boolean roblocraft$timing;
    @Inject(method="render",at=@At("HEAD"))
    private void begin(LightTexture light,Camera camera,float partial,CallbackInfo ci){
        roblocraft$timing=com.roblocraft.client.FxAutotest.running()&&!VertexLighting.shadowPass();
        if(roblocraft$timing){roblocraft$start=System.nanoTime();FxGpuTimer.begin();}
    }
    @Inject(method="render",at=@At("RETURN"))
    private void end(LightTexture light,Camera camera,float partial,CallbackInfo ci){
        if(roblocraft$timing){FxGpuTimer.end();FxSystem.frameMillis+=(System.nanoTime()-roblocraft$start)/1e6;FxSystem.gpuMillis=FxGpuTimer.millis;}
    }
}
