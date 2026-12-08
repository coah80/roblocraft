package com.roblocraft.client;

import com.roblocraft.*;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class EquipClient {
    public static void set(boolean unequipped) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.gameMode != null) ((com.roblocraft.mixin.client.GameModeAccess)mc.gameMode).robloxSyncSlot();
        ((EquipState)mc.player).robloxUnequipped(unequipped);
        if (ClientPlayNetworking.canSend(EquipStatePayload.TYPE)) ClientPlayNetworking.send(new EquipStatePayload(unequipped));
    }
}
