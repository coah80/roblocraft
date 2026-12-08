package com.roblocraft.mixin;

import com.roblocraft.EquipState;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class EquipServerPlayerMixin {
    @Inject(method="drop(Z)Z", at=@At("HEAD"), cancellable=true)
    private void robloxNoDrop(boolean all, CallbackInfoReturnable<Boolean> ci) {
        if(com.roblocraft.luau.mc.ToolBridge.drop((ServerPlayer)(Object)this)){ci.setReturnValue(false);return;}
        var p=(net.minecraft.world.entity.player.Player)(Object)this;
        if(com.roblocraft.RobloxServer.enabled(p)&&p.getMainHandItem().getItem() instanceof com.roblocraft.gear.GearItem gear&&!gear.kind.canBeDropped()){ci.setReturnValue(false);return;}
        if (EquipState.unequipped((net.minecraft.world.entity.player.Player)(Object)this)) ci.setReturnValue(false);
    }
}
