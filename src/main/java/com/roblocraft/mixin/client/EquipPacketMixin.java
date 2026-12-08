package com.roblocraft.mixin.client;

import com.roblocraft.EquipState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class EquipPacketMixin {
    @Inject(method={"handleRespawn", "handleSetCarriedItem"}, at=@At("TAIL"))
    private void robloxResetEquip(CallbackInfo ci) {
        var player=Minecraft.getInstance().player;
        if(player!=null)((EquipState)player).robloxUnequipped(false);
        com.roblocraft.client.camera.RightClickInput.cancel();
    }
}
