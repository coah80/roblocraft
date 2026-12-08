package com.roblocraft.gear;

import com.roblocraft.RobloxServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class GearHands {
    private GearHands() {}
    public static boolean valid(Player player, int slot) {
        return player != null && (slot >= 0 && slot <= 8 && slot == player.getInventory().selected
                || slot == Inventory.SLOT_OFFHAND && !RobloxServer.enabled(player));
    }
    public static ItemStack stack(Player player, int slot) {
        return valid(player, slot) ? player.getItemInHand(hand(slot)) : ItemStack.EMPTY;
    }
    public static InteractionHand hand(int slot) { return slot == Inventory.SLOT_OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND; }
    public static int slot(Player player, InteractionHand hand) { return hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : player.getInventory().selected; }
    public static boolean matches(ItemStack stack, GearKind kind) { return stack.getItem() instanceof GearItem item && item.kind == kind; }
    public static int slot(Player player, GearKind kind) {
        if (player == null) return -1;
        if (matches(player.getMainHandItem(), kind)) return player.getInventory().selected;
        if (!RobloxServer.enabled(player) && !sword(kind) && matches(player.getOffhandItem(), kind)) return Inventory.SLOT_OFFHAND;
        return -1;
    }
    public static boolean held(Player player, GearKind kind) { return slot(player, kind) >= 0; }
    public static boolean sword(GearKind kind) { return kind == GearKind.SWORD || com.roblocraft.gear.impl.ClassicSwordGear.family(kind); }
    public static boolean passive(GearKind kind) { return kind == GearKind.GRAVITY_COIL || kind == GearKind.SPEED_COIL; }
}
