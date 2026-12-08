package com.roblocraft.fire;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import com.roblocraft.gear.GearServer;

public final class Firecraft {
    public static final RobloxFireBlock FIRE = Registry.register(BuiltInRegistries.BLOCK, GearServer.id("roblox_fire"),
        new RobloxFireBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.FIRE)));
    public static final RobloxCampfireBlock CAMPFIRE = Registry.register(BuiltInRegistries.BLOCK, GearServer.id("roblox_campfire"),
        new RobloxCampfireBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CAMPFIRE)));
    public static final Item CAMPFIRE_ITEM = Registry.register(BuiltInRegistries.ITEM, GearServer.id("roblox_campfire"), new BlockItem(CAMPFIRE,new Item.Properties()));
    public static final Item FLINT = Registry.register(BuiltInRegistries.ITEM, GearServer.id("roblox_flint_and_steel"), new RobloxFlintAndSteelItem(new Item.Properties().durability(64)));
    public static void initialize() {
        BlockEntityType.CAMPFIRE.addSupportedBlock(CAMPFIRE);
        ItemGroupEvents.modifyEntriesEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, GearServer.id("gears")))
            .register(entries -> { entries.accept(FLINT); entries.accept(CAMPFIRE_ITEM); });
    }
}
