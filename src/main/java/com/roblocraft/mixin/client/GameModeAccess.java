package com.roblocraft.mixin.client;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MultiPlayerGameMode.class)
public interface GameModeAccess {
    @Invoker("ensureHasSentCarriedItem") void robloxSyncSlot();
}
