package com.roblocraft.luau.mc;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Map;

public final class TerrainMaterials {
    private TerrainMaterials() {}
    static final Map<String,Block> REVERSE=Map.ofEntries(
        Map.entry("Air",Blocks.AIR),Map.entry("Grass",Blocks.GRASS_BLOCK),Map.entry("Ground",Blocks.DIRT),Map.entry("Rock",Blocks.STONE),Map.entry("Slate",Blocks.DEEPSLATE),Map.entry("Cobblestone",Blocks.COBBLESTONE),
        Map.entry("Sand",Blocks.SAND),Map.entry("Sandstone",Blocks.SANDSTONE),Map.entry("Pebble",Blocks.GRAVEL),Map.entry("Snow",Blocks.SNOW_BLOCK),Map.entry("Ice",Blocks.ICE),Map.entry("Glacier",Blocks.BLUE_ICE),
        Map.entry("Water",Blocks.WATER),Map.entry("CrackedLava",Blocks.LAVA),Map.entry("Wood",Blocks.OAK_LOG),Map.entry("WoodPlanks",Blocks.OAK_PLANKS),Map.entry("Brick",Blocks.BRICKS),Map.entry("Concrete",Blocks.GRAY_CONCRETE),
        Map.entry("Glass",Blocks.GLASS),Map.entry("Metal",Blocks.IRON_BLOCK),Map.entry("DiamondPlate",Blocks.NETHERITE_BLOCK),Map.entry("Fabric",Blocks.WHITE_WOOL),Map.entry("LeafyGrass",Blocks.OAK_LEAVES),
        Map.entry("Basalt",Blocks.BASALT),Map.entry("Salt",Blocks.CALCITE),Map.entry("Marble",Blocks.QUARTZ_BLOCK),Map.entry("Granite",Blocks.GRANITE),Map.entry("Mud",Blocks.MUD),Map.entry("Plastic",Blocks.WHITE_TERRACOTTA),
        Map.entry("Asphalt",Blocks.BLACK_CONCRETE),Map.entry("Limestone",Blocks.CALCITE),Map.entry("Pavement",Blocks.SMOOTH_STONE));
    static final Map<String,BlockState> STATES=new java.util.HashMap<>();
    static{for(var en:REVERSE.entrySet()){BlockState s=en.getValue().defaultBlockState();STATES.put(en.getKey(),s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)?s.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true):s);}}
    public static BlockState block(String material){BlockState s=STATES.get(material);return s!=null?s:Blocks.WHITE_TERRACOTTA.defaultBlockState();}
    public static String material(BlockState state){
        if(state.isAir())return "Air";
        String n=BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if(n.equals("water"))return "Water";if(n.equals("lava"))return "CrackedLava";
        if(n.contains("grass_block"))return "Grass";if(n.contains("dirt")||n.contains("path")||n.contains("farmland"))return "Ground";
        if(n.contains("leaves"))return "LeafyGrass";if(n.contains("wool")||n.contains("carpet"))return "Fabric";
        if(n.contains("planks"))return "WoodPlanks";if(n.contains("log")||n.contains("wood")||n.contains("stem")||n.contains("hyphae"))return "Wood";
        if(n.contains("granite"))return "Granite";if(n.contains("basalt")||n.contains("blackstone"))return "Basalt";
        if(n.contains("mud"))return "Mud";if(n.contains("quartz"))return "Marble";if(n.contains("calcite")||n.contains("salt"))return "Salt";
        if(n.contains("sandstone"))return "Sandstone";if(n.contains("sand"))return "Sand";if(n.contains("gravel"))return "Pebble";
        if(n.contains("snow"))return "Snow";if(n.contains("blue_ice")||n.contains("packed_ice"))return "Glacier";if(n.contains("ice"))return "Ice";
        if(n.contains("glass"))return "Glass";if(n.contains("concrete"))return "Concrete";
        if(n.contains("netherite"))return "DiamondPlate";if(n.contains("iron")||n.contains("gold")||n.contains("copper")||n.contains("diamond_block"))return "Metal";
        if(n.contains("cobblestone"))return "Cobblestone";if(n.contains("brick"))return "Brick";
        if(n.contains("deepslate"))return "Slate";if(n.contains("stone")||n.contains("andesite")||n.contains("diorite")||n.contains("tuff"))return "Rock";
        return "Plastic";
    }
}
