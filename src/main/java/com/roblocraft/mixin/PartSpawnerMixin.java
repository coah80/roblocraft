package com.roblocraft.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.parts.PartsTickPolicy;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkCache.class)
public abstract class PartSpawnerMixin {
    @Shadow @Final private ServerLevel level;
    @ModifyExpressionValue(method="tickChunks",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;getAllEntities()Ljava/lang/Iterable;"))
    private Iterable<Entity> roblocraft$parts(Iterable<Entity> original){return PartsTickPolicy.SPAWNER?PhysicsParts.manager(level).spawningEntities():original;}
}
