package com.roblocraft.gear.impl;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public abstract class ConsumableDrinkGear extends GearBehavior {
    public static final String DRINK_END = "drink_end";
    private final double healAmount;
    private final int drinkTicks;
    private final String openSound;
    private final float openVolume;
    private final String drinkSound;
    private final float drinkVolume;
    private final Map<UUID, Boolean> pose = new HashMap<>();
    private final Map<UUID, Integer> slot = new HashMap<>();

    protected ConsumableDrinkGear(GearKind kind, double healAmount, int drinkTicks, String openSound, float openVolume, String drinkSound, float drinkVolume) {
        super(kind);
        this.healAmount = healAmount;
        this.drinkTicks = drinkTicks;
        this.openSound = openSound;
        this.openVolume = openVolume;
        this.drinkSound = drinkSound;
        this.drinkVolume = drinkVolume;
    }

    public static Matrix4f grip(float x, float y, float z, float rx, float ry, float rz, float ux, float uy, float uz, float bx, float by, float bz) {
        return new Matrix4f(rx, ry, rz, 0, ux, uy, uz, 0, bx, by, bz, 0, x, y, z, 1);
    }

    @Override public void register() { ConsumablePosePayload.register(); }

    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, net.minecraft.world.phys.Vec3 target, net.minecraft.world.phys.Vec3 direction) {
        ItemStack stack = GearServer.handStack(player);
        if (!(stack.getItem() instanceof GearItem item) || item.kind != kind) return false;
        long now = player.serverLevel().getGameTime();
        if (GearCopy.getLong(stack, DRINK_END) > now) return false;
        GearCopy.putLong(stack, DRINK_END, now + drinkTicks);
        GearServer.sound(player.serverLevel(), player.position(), drinkSound, drinkVolume, 1);
        syncPose(player, true);
        return true;
    }

    @Override public void equipped(ServerPlayer player, GearServer.State state) {
        GearServer.sound(player.serverLevel(), player.position(), openSound, openVolume, 1);
    }

    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        long now = player.serverLevel().getGameTime();
        ItemStack hand = GearServer.handStack(player);
        boolean mine = held && GearHands.matches(hand, kind);
        if (mine) {
            int selected = GearServer.handSlot(player);
            Integer previous = slot.put(player.getUUID(), selected);
            if (previous != null && previous != selected) GearServer.sound(player.serverLevel(), player.position(), openSound, openVolume, 1);
        } else slot.remove(player.getUUID());
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!(stack.getItem() instanceof GearItem item) || item.kind != kind) continue;
            long end = GearCopy.getLong(stack, DRINK_END);
            if (end <= 0 || now < end) continue;
            GearCopy.putLong(stack, DRINK_END, 0);
            if (GearHands.valid(player, i) && player.isAlive()) sipped(player);
        }
        syncPose(player, held);
    }

    private void syncPose(ServerPlayer player, boolean held) {
        boolean on = false;
        for (int slot : new int[]{player.getInventory().selected, net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND}) {
            ItemStack hand = GearHands.stack(player, slot);
            if (held && GearHands.matches(hand, kind) && GearCopy.getLong(hand, DRINK_END) > player.serverLevel().getGameTime()) on = true;
        }
        if (pose.getOrDefault(player.getUUID(), false) == on) return;
        pose.put(player.getUUID(), on);
        ConsumablePosePayload.send(player, kind, on);
    }

    protected void sipped(ServerPlayer player) {
        float max = player.getMaxHealth();
        float before = player.getHealth();
        float add = (float) GearMath.damage(healAmount, max, true);
        player.setHealth(Math.min(max, before + add));
        FoodBehavior.nourish(player, kind);
        Roblocraft.LOGGER.info("[Consumable] {} health before={} add={} after={} max={} robloxHeal={}", kind.id, before, add, player.getHealth(), max, healAmount);
    }

    @Override public void reset(ServerPlayer player, GearServer.State state) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof GearItem item && item.kind == kind) GearCopy.putLong(stack, DRINK_END, 0);
        }
        slot.remove(player.getUUID());
        if (Boolean.TRUE.equals(pose.remove(player.getUUID()))) ConsumablePosePayload.send(player, kind, false);
    }
}
