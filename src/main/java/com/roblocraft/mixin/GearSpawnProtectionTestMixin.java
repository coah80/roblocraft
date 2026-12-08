package com.roblocraft.mixin;

import com.roblocraft.gear.GearTestFixtures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
public abstract class GearSpawnProtectionTestMixin {
    @Inject(method="isUnderSpawnProtection",at=@At("HEAD"),cancellable=true)
    private void protectedFixture(ServerLevel level,BlockPos pos,Player player,CallbackInfoReturnable<Boolean> ci){if(GearTestFixtures.spawnProtected(pos))ci.setReturnValue(true);}
}
