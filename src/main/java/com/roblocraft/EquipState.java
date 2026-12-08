package com.roblocraft;

public interface EquipState {
    boolean robloxUnequipped();
    void robloxUnequipped(boolean value);
    static boolean unequipped(net.minecraft.world.entity.player.Player player) {
        return player != null && ((EquipState)player).robloxUnequipped();
    }
}
