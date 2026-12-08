package com.roblocraft.gear;

import com.roblocraft.physics.FluidBuoyancy;
import com.roblocraft.physics.VoxelSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public final class GearFluids {
    private GearFluids() {}

    public static FluidBuoyancy.Source of(Level level) {
        var pos = new BlockPos.MutableBlockPos();
        return (x, y, z) -> {
            pos.set(x, y, z);
            if (!level.hasChunkAt(pos)) return null;
            var state = level.getFluidState(pos);
            if (state.isEmpty()) return null;
            var flow = state.getFlow(level, pos);
            return new VoxelSource.Fluid(state.is(FluidTags.LAVA) ? VoxelSource.FluidKind.LAVA : VoxelSource.FluidKind.WATER, state.getHeight(level, pos), flow.x, flow.z);
        };
    }

    public static Vec3 sphere(Level level, Vec3 center, double radius, double density, Vec3 velocity, double dt) {
        var v = new Vector3d(velocity.x, velocity.y, velocity.z);
        if (!FluidBuoyancy.sphere(of(level), center.x, center.y, center.z, radius, density, v, dt, com.roblocraft.luau.mc.WorldGravity.get(level))) return velocity;
        return new Vec3(v.x, v.y, v.z);
    }
}
