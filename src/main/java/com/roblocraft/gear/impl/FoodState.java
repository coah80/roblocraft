package com.roblocraft.gear.impl;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class FoodState {
    public static long lastUse(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return tag.getLong("food_last");
    }
    public static void setLastUse(ItemStack stack,long tick){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        tag.putLong("food_last",tick);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    public static int count(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return tag.getInt("food_n");
    }
    public static void setCount(ItemStack stack,int n){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        tag.putInt("food_n",n);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    public static int stage(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return tag.getInt("food_stage");
    }
    public static void setStage(ItemStack stack,int stage,long tick){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        tag.putInt("food_stage",stage);
        tag.putLong("food_tick",tick);
        stack.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }
    public static long stageTick(ItemStack stack){
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return tag.getLong("food_tick");
    }
    private FoodState(){}
}
