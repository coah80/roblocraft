package com.roblocraft.client;

import java.util.Map;

import static java.util.Map.entry;

public final class MaterialTable {
    private static final int[] PLASTIC={153,0};
    private static final Map<String,int[]> CURRENT=Map.ofEntries(
        entry("Plastic",PLASTIC),entry("SmoothPlastic",new int[]{60,0}),entry("Neon",new int[]{128,0}),entry("ForceField",new int[]{128,0}),
        entry("Snow",new int[]{125,0}),entry("Sandstone",new int[]{193,0}),entry("Wood",new int[]{160,0}),entry("WoodPlanks",new int[]{141,0}),
        entry("Marble",new int[]{110,0}),entry("Slate",new int[]{148,0}),entry("Concrete",new int[]{181,0}),entry("Granite",new int[]{40,0}),
        entry("Brick",new int[]{151,0}),entry("Pebble",new int[]{213,0}),entry("CorrodedMetal",new int[]{153,40}),entry("DiamondPlate",new int[]{86,255}),
        entry("Foil",new int[]{60,255}),entry("Metal",new int[]{46,255}),entry("Grass",new int[]{231,0}),entry("Sand",new int[]{190,0}),
        entry("Fabric",new int[]{229,0}),entry("Ice",new int[]{100,0}),entry("Cobblestone",new int[]{222,0}),entry("Glass",new int[]{29,0}),
        entry("Mud",new int[]{136,0}),entry("Limestone",new int[]{170,0}),entry("Basalt",new int[]{207,0}),entry("Ground",new int[]{231,0}),
        entry("LeafyGrass",new int[]{233,0}),entry("Rock",new int[]{177,0}),entry("Pavement",new int[]{195,0}),entry("Glacier",new int[]{100,0}),
        entry("CrackedLava",new int[]{188,0}),entry("Salt",new int[]{162,0}),entry("Asphalt",new int[]{223,0}),entry("Cardboard",new int[]{171,0}),
        entry("Carpet",new int[]{205,0}),entry("CeramicTiles",new int[]{67,0}),entry("ClayRoofTiles",new int[]{134,0}),entry("RoofShingles",new int[]{194,0}),
        entry("Leather",new int[]{118,0}),entry("Plaster",new int[]{242,0}),entry("Rubber",new int[]{147,47})
    );
    private static final Map<String,int[]> PRE_2022=Map.ofEntries(
        entry("Wood",new int[]{136,22}),entry("WoodPlanks",new int[]{169,61}),entry("Marble",new int[]{125,0}),entry("Slate",new int[]{140,0}),
        entry("Concrete",new int[]{131,0}),entry("Granite",new int[]{149,0}),entry("Brick",new int[]{252,0}),entry("Pebble",new int[]{153,0}),
        entry("CorrodedMetal",new int[]{186,134}),entry("DiamondPlate",new int[]{97,168}),entry("Foil",new int[]{43,255}),entry("Metal",new int[]{89,202}),
        entry("Grass",new int[]{205,0}),entry("Sand",new int[]{136,0}),entry("Fabric",new int[]{239,0}),entry("Ice",new int[]{45,0}),entry("Cobblestone",new int[]{128,0})
    );

    private MaterialTable(){}

    public static int[] bytes(String material,boolean use2022){
        int[] old=use2022?null:PRE_2022.get(material);
        return old!=null?old:CURRENT.getOrDefault(material,PLASTIC);
    }
}
