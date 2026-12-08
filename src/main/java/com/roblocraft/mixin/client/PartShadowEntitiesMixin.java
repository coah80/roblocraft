package com.roblocraft.mixin.client;

import com.roblocraft.client.ClientEntities;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.client.terrain.TerrainClient;
import com.roblocraft.luau.client.VisualLighting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class PartShadowEntitiesMixin {
    @Inject(method="entitiesForRendering",at=@At("HEAD"),cancellable=true)
    private void roblocraft$shadowEntities(CallbackInfoReturnable<Iterable<Entity>> ci) {
        if(VertexLighting.shadowPass()&&VisualLighting.placeMaterials()&&ClientEntities.synced((ClientLevel)(Object)this))
            ci.setReturnValue(ClientEntities.others());
    }

    @Inject(method="animateTick",at=@At("HEAD"),cancellable=true)
    private void roblocraft$skipVoidAnimateTick(int x,int y,int z,CallbackInfo ci) {
        if(TerrainClient.hidesBlocks())ci.cancel();
    }
}
