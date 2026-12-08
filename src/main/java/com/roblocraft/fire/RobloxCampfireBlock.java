package com.roblocraft.fire;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;

public final class RobloxCampfireBlock extends CampfireBlock {
    public static final MapCodec<CampfireBlock> CODEC = simpleCodec(RobloxCampfireBlock::new);
    public RobloxCampfireBlock(Properties properties) { super(false, 1, properties); }
    @Override public MapCodec<CampfireBlock> codec() { return CODEC; }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : super.getTicker(level, state, type);
    }
}
