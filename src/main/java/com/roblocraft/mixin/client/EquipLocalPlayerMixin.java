package com.roblocraft.mixin.client;

import com.roblocraft.EquipState;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class EquipLocalPlayerMixin {
    @Inject(method="drop(Z)Z", at=@At("HEAD"), cancellable=true)
    private void robloxNoDrop(boolean all, CallbackInfoReturnable<Boolean> ci) {
        var p=(net.minecraft.world.entity.player.Player)(Object)this;
        if(com.roblocraft.RobloxServer.enabled(p)&&p.getMainHandItem().getItem() instanceof com.roblocraft.gear.GearItem gear&&!gear.kind.canBeDropped()){ci.setReturnValue(false);return;}
        if (EquipState.unequipped((net.minecraft.world.entity.player.Player)(Object)this)) ci.setReturnValue(false);
    }
}
