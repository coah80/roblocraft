package com.roblocraft.fire;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;

public interface RobloxBurning {
    boolean roblocraft$burning();
    void roblocraft$burning(boolean value);
    static boolean active(Entity entity) {
        return entity instanceof RobloxBurning burning && burning.roblocraft$burning() && entity.isOnFire();
    }
    static void mark(Entity entity, boolean roblox) {
        if (entity instanceof RobloxBurning burning && !entity.level().isClientSide && !entity.fireImmune()) burning.roblocraft$burning(roblox);
    }
    static void contact(Entity entity) {
        if (!(entity instanceof RobloxBurning) || entity.level().isClientSide || entity.fireImmune() || !entity.isOnFire()) return;
        var box = entity.getBoundingBox();
        var min = BlockPos.containing(box.minX + 1.0E-7, box.minY + 1.0E-7, box.minZ + 1.0E-7);
        var max = BlockPos.containing(box.maxX - 1.0E-7, box.maxY - 1.0E-7, box.maxZ - 1.0E-7);
        if (!entity.level().hasChunksAt(min, max)) return;
        boolean roblox = false, vanilla = false;
        for (var pos : BlockPos.betweenClosed(min, max)) {
            var state = entity.level().getBlockState(pos);
            if (state.getBlock() instanceof RobloxFireBlock) roblox = true;
            else if (state.is(BlockTags.FIRE) || state.is(Blocks.LAVA)) vanilla = true;
        }
        if (vanilla) mark(entity, false);
        else if (roblox) mark(entity, true);
    }
}
