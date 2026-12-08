package com.roblocraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.roblocraft.parts.PartSpawnBatch;
import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
public abstract class PartSpawnMixin {
    @Shadow @Final private Entity entity;
    @Inject(method="removePairing",at=@At("HEAD"))
    private void roblocraft$flushRemoval(ServerPlayer player,CallbackInfo ci){PartSpawnBatch.flush(player);}
    @WrapOperation(method="addPairing",at=@At(value="INVOKE",target="Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private void roblocraft$batch(ServerGamePacketListenerImpl connection,Packet<?> packet,Operation<Void> original,ServerPlayer player){
        if(entity instanceof PhysicsPartEntity part&&PartSpawnBatch.offer(player,part,packet))return;
        original.call(connection,packet);
    }
}
