package com.roblocraft.gear;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import java.util.HashSet;
import java.util.UUID;

public final class GearCopy {
    private GearCopy() {}

    public static CompoundTag tag(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static void write(ItemStack stack, CompoundTag tag) {
        if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static UUID peek(ItemStack stack) {
        CompoundTag tag = tag(stack);
        if (!tag.contains("rc_copy")) return null;
        try { return UUID.fromString(tag.getString("rc_copy")); }
        catch (IllegalArgumentException e) { return null; }
    }

    public static UUID id(ItemStack stack) {
        UUID id = peek(stack);
        if (id != null) return id;
        id = UUID.randomUUID();
        CompoundTag tag = tag(stack);
        tag.putString("rc_copy", id.toString());
        write(stack, tag);
        return id;
    }

    public static void distinct(ServerPlayer player) {
        var seen = new HashSet<String>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!(stack.getItem() instanceof GearItem)) continue;
            UUID id = peek(stack);
            if (id == null) continue;
            if (!seen.add(id.toString())) {
                CompoundTag tag = tag(stack);
                tag.putString("rc_copy", UUID.randomUUID().toString());
                write(stack, tag);
            }
        }
    }

    public static float getFloat(ItemStack stack, String key, float fallback) {
        CompoundTag tag = tag(stack);
        return tag.contains(key) ? tag.getFloat(key) : fallback;
    }

    public static void putFloat(ItemStack stack, String key, float value) {
        CompoundTag tag = tag(stack);
        if (tag.contains(key) && tag.getFloat(key) == value) return;
        tag.putFloat(key, value);
        write(stack, tag);
    }

    public static long getLong(ItemStack stack, String key) {
        CompoundTag tag = tag(stack);
        return tag.contains(key) ? tag.getLong(key) : 0L;
    }

    public static void putLong(ItemStack stack, String key, long value) {
        CompoundTag tag = tag(stack);
        if (value == 0L) {
            if (!tag.contains(key)) return;
            tag.remove(key);
        } else if (tag.getLong(key) == value) return;
        else tag.putLong(key, value);
        write(stack, tag);
    }
}
