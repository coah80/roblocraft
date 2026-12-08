package com.roblocraft.stud;

import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;

public final class Studcraft {
    public static final Block STUD_ORE = Registry.register(BuiltInRegistries.BLOCK, GearServer.id("stud_ore"),
        new DropExperienceBlock(UniformInt.of(3, 7),
            BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3.0F, 3.0F).requiresCorrectToolForDrops().sound(SoundType.STONE)));
    public static final Block DEEPSLATE_STUD_ORE = Registry.register(BuiltInRegistries.BLOCK, GearServer.id("deepslate_stud_ore"),
        new DropExperienceBlock(UniformInt.of(3, 7),
            BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(4.5F, 3.0F).requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE)));
    public static final Block STUD_BLOCK = Registry.register(BuiltInRegistries.BLOCK, GearServer.id("stud_block"),
        new Block(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(5.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)));
    public static final Item STUD = Registry.register(BuiltInRegistries.ITEM, GearServer.id("roblox_stud"), new Item(new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final Item STUD_ORE_ITEM = Registry.register(BuiltInRegistries.ITEM, GearServer.id("stud_ore"), new BlockItem(STUD_ORE, new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final Item DEEPSLATE_STUD_ORE_ITEM = Registry.register(BuiltInRegistries.ITEM, GearServer.id("deepslate_stud_ore"), new BlockItem(DEEPSLATE_STUD_ORE, new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final Item STUD_BLOCK_ITEM = Registry.register(BuiltInRegistries.ITEM, GearServer.id("stud_block"), new BlockItem(STUD_BLOCK, new Item.Properties()));

    public static void initialize() {
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES,
            ResourceKey.create(Registries.PLACED_FEATURE, GearServer.id("stud_ore_mid")));
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES,
            ResourceKey.create(Registries.PLACED_FEATURE, GearServer.id("stud_ore_deep")));
        ItemGroupEvents.modifyEntriesEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, GearServer.id("gears")))
            .register(entries -> {
                entries.accept(STUD);
                entries.accept(STUD_ORE_ITEM);
                entries.accept(DEEPSLATE_STUD_ORE_ITEM);
                entries.accept(STUD_BLOCK_ITEM);
            });
    }

    private Studcraft() {}
}
