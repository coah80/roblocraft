package com.roblocraft.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.joml.Quaterniond;

public final class BlockTurn {
    private static final double REACH = 64;

    private BlockTurn() {}

    public static void turn(ServerPlayer player, GearTurnPayload payload) {
        if (!player.isAlive() || player.isSpectator() || !GearHands.matches(GearHands.stack(player, payload.slot()), GearKind.GRAB)) return;
        if (GearServer.state(player).session != null) return;
        if (payload.which() < 1 || payload.which() > 2 || !Double.isFinite(payload.look().x) || !Double.isFinite(payload.look().y) || !Double.isFinite(payload.look().z)) return;
        var level = player.serverLevel();
        BlockPos pos = payload.pos();
        if (!level.hasChunkAt(pos) || pos.getCenter().distanceToSqr(player.getEyePosition()) > REACH * REACH) return;
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || paired(state) || !GearRules.allowed(player, pos) || !GearRules.mayBreak(player, pos, state, level.getBlockEntity(pos))) return;
        BlockState next = payload.which() == 1 ? state.rotate(Rotation.CLOCKWISE_90) : tilt(state, payload.look().x, payload.look().z);
        if (next == null || next == state || !next.canSurvive(level, pos)) return;
        if (!level.setBlockAndUpdate(pos, next)) return;
        level.playSound(null, pos, next.getSoundType().getPlaceSound(), SoundSource.BLOCKS, .6f, 1.2f);
    }

    private static boolean paired(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)
            || state.hasProperty(BlockStateProperties.CHEST_TYPE) && state.getValue(BlockStateProperties.CHEST_TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE;
    }

    static BlockState tilt(BlockState state, double lookX, double lookZ) {
        Direction ahead = Direction.getNearest(lookX, 0, lookZ);
        if (ahead.getAxis() == Direction.Axis.Y) ahead = Direction.NORTH;
        Direction right = ahead.getClockWise();
        var q = new Quaterniond().rotationAxis(-Math.PI / 2, right.getStepX(), right.getStepY(), right.getStepZ());
        BlockState tipped = GearRules.placementState(state, q);
        if (tipped != null && tipped != state) return tipped;
        if (state.hasProperty(BlockStateProperties.HALF)) return state.cycle(BlockStateProperties.HALF);
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE) && state.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE)
            return state.setValue(BlockStateProperties.SLAB_TYPE, state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP ? SlabType.BOTTOM : SlabType.TOP);
        return null;
    }
}
