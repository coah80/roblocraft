package com.roblocraft.gear;

import net.minecraft.core.BlockPos;
import net.fabricmc.loader.api.FabricLoader;

public final class GearTestFixtures {
    public static BlockPos protectedCell;
    public static boolean spawnProtected(BlockPos pos){return protectedCell!=null&&protectedCell.equals(pos)&&FabricLoader.getInstance().isDevelopmentEnvironment()&&Boolean.getBoolean("roblocraft.autotest")&&"worldfx".equals(System.getProperty("roblocraft.autotest.scenario"));}
}
