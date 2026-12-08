package com.roblocraft.fire;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public final class RobloxFireBlock extends FireBlock {
    public static final MapCodec<FireBlock> CODEC = simpleCodec(RobloxFireBlock::new);
    public RobloxFireBlock(Properties properties) { super(properties); }
    @Override public MapCodec<FireBlock> codec() { return CODEC; }
    public BlockState placement(BlockGetter level, BlockPos pos) { return super.getStateForPlacement(level, pos); }
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        super.entityInside(state, level, pos, entity);
        if (!level.isClientSide && !entity.fireImmune() && entity.getRemainingFireTicks() > 0)
            ((RobloxBurning)entity).roblocraft$burning(true);
    }
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(24) == 0)
            level.playLocalSound(pos.getX()+.5, pos.getY()+.5, pos.getZ()+.5, SoundEvents.FIRE_AMBIENT,
                SoundSource.BLOCKS, 1+random.nextFloat(), random.nextFloat()*.7f+.3f, false);
    }
}
