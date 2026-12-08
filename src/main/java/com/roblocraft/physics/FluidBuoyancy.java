package com.roblocraft.physics;

import org.joml.Vector3d;

public final class FluidBuoyancy {
    public interface Source { VoxelSource.Fluid at(int x, int y, int z); }

    public static final double GRAVITY = -KernelConstants.GRAVITY_STUD * KernelConstants.STUD;
    private static final double S = KernelConstants.STUD, REFERENCE_SPEED = 15, MAX_RATE = .2;

    private FluidBuoyancy() {}

    public static double floatRatio(VoxelSource.FluidKind kind, double density) {
        return kind.density / Math.min(density, kind.cap * kind.density);
    }

    public static VoxelSource.Fluid sample(Source source, double x, double z, double bottom, double top, double[] wet) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        VoxelSource.Fluid found = null;
        double amount = 0;
        for (int cell = (int) Math.floor(bottom); cell <= (int) Math.floor(top); cell++) {
            var f = source.at(bx, cell, bz);
            if (f == null) continue;
            if (found == null || found.flowX() == 0 && found.flowZ() == 0 && (f.flowX() != 0 || f.flowZ() != 0)) found = f;
            double from = Math.max(bottom, cell), to = Math.min(top, cell + f.height());
            if (to > from) amount += to - from;
        }
        wet[0] = top > bottom ? amount / (top - bottom) : 0;
        return found;
    }

    public static boolean sphere(Source source, double x, double y, double z, double radius, double density, Vector3d velocity, double dt) {
        return sphere(source,x,y,z,radius,density,velocity,dt,196.2);
    }

    public static boolean sphere(Source source,double x,double y,double z,double radius,double density,Vector3d velocity,double dt,double gravity) {
        double[] wet = new double[1];
        var fluid = sample(source, x, z, y - radius, y + radius, wet);
        if (fluid == null || wet[0] <= 0) return false;
        var kind = fluid.kind();
        double depth = wet[0], ratio = depth * depth * (3 - 2 * depth);
        velocity.y += gravity * S * floatRatio(kind, density) * ratio * dt;
        double flowX = fluid.flowX() * kind.flowSpeed, flowZ = fluid.flowZ() * kind.flowSpeed;
        double rx = velocity.x - flowX, ry = velocity.y, rz = velocity.z - flowZ;
        double speed = Math.sqrt(rx * rx + ry * ry + rz * rz) / S, r = radius / S;
        double cross = Math.PI * r * r / 8, mass = 4 * Math.PI / 3 * r * r * r * density;
        double perStep = Math.min(HumanoidBody.WATER_VISCOSITY * kind.viscosity * (1 + speed / REFERENCE_SPEED) * cross / mass, MAX_RATE);
        double keep = Math.exp(-perStep / KernelConstants.KERNEL_DT * ratio * dt);
        velocity.set(flowX + rx * keep, ry * keep, flowZ + rz * keep);
        return true;
    }
}
