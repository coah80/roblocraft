package com.roblocraft.mixin;

import com.roblocraft.gear.GearServer;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
public abstract class GearProtectionMixin {
    @Shadow protected ServerPlayer player;
    @Inject(method="destroyBlock",at=@At("HEAD"),cancellable=true)
    private void gearNoVanillaBreak(BlockPos pos,CallbackInfoReturnable<Boolean> ci){if(GearServer.holding(player)&&com.roblocraft.RobloxServer.enabled(player))ci.setReturnValue(false);}
}
