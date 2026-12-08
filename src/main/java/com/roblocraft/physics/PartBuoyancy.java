package com.roblocraft.physics;

import org.joml.Vector3d;

final class PartBuoyancy {
    interface Source { VoxelSource.Fluid at(int x, int y, int z); }

    private static final double S = KernelConstants.STUD, GRAVITY = -KernelConstants.GRAVITY_STUD, WATER_VISCOSITY = HumanoidBody.WATER_VISCOSITY, REFERENCE_SPEED = 15, MAX_RATE = .2;
    double fx, fy, fz, tx, ty, tz, stride = 1;
    double gravity=196.2;
    private final Source source;
    private final double[] r = new double[9], ox = new double[8], oy = new double[8], oz = new double[8], ratio = new double[8];
    private final VoxelSource.Fluid[] fluid = new VoxelSource.Fluid[8];
    private VoxelSource.Fluid found;

    PartBuoyancy(Source source) { this.source = source; }

    private double column(double x, double z, double bottom, double top) {
        int bx = (int) Math.floor(x * S), bz = (int) Math.floor(z * S);
        double low = bottom * S, high = top * S, wet = 0;
        for (int cell = (int) Math.floor(low); cell <= (int) Math.floor(high); cell++) {
            var f = source.at(bx, cell, bz);
            if (f == null) continue;
            if (found == null || found.flowX() == 0 && found.flowZ() == 0 && (f.flowX() != 0 || f.flowZ() != 0)) found = f;
            double from = Math.max(low, cell), to = Math.min(high, cell + f.height());
            if (to > from) wet += to - from;
        }
        return wet / (high - low);
    }

    private double submerged(double x, double y, double z, double ux, double uy, double uz) {
        int n = (int) Math.clamp(Math.ceil(Math.max(ux, uz) * 2 * S / .75), 1, 3);
        double sum = 0;
        found = null;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) sum += column(x - ux + (i + .5) * 2 * ux / n, z - uz + (j + .5) * 2 * uz / n, y - uy, y + uy);
        return sum / (n * n);
    }

    private static double floatRatio(VoxelSource.FluidKind kind, RigidBox b) { return kind.density / Math.min(b.density == b.density ? b.density : b.material.density, kind.cap * kind.density); }

    boolean apply(RigidBox b, Vector3d solver) {
        fx = fy = fz = tx = ty = tz = 0;
        double px = b.position.x / S, py = b.position.y / S, pz = b.position.z / S;
        double hx = b.halfExtents.x / S, hy = b.halfExtents.y / S, hz = b.halfExtents.z / S;
        Vector3d a0 = b.axes[0], a1 = b.axes[1], a2 = b.axes[2];
        r[0] = a0.x; r[1] = a1.x; r[2] = a2.x; r[3] = a0.y; r[4] = a1.y; r[5] = a2.y; r[6] = a0.z; r[7] = a1.z; r[8] = a2.z;
        double cx = solver.x / S, cy = solver.y / S, cz = solver.z / S;
        if (b.ball) return ball(b, px, py, pz, hx, cx, cy, cz);
        boolean any = false;
        for (int c = 0; c < 8; c++) {
            double sx = (c >> 2) == 0 ? -hx : hx, sy = ((c >> 1) & 1) == 0 ? -hy : hy, sz = (c & 1) == 0 ? -hz : hz;
            ox[c] = (r[0] * sx + r[1] * sy + r[2] * sz) / 2;
            oy[c] = (r[3] * sx + r[4] * sy + r[5] * sz) / 2;
            oz[c] = (r[6] * sx + r[7] * sy + r[8] * sz) / 2;
            double ux = (Math.abs(r[0] * sx) + Math.abs(r[1] * sy) + Math.abs(r[2] * sz)) / 2, uy = (Math.abs(r[3] * sx) + Math.abs(r[4] * sy) + Math.abs(r[5] * sz)) / 2, uz = (Math.abs(r[6] * sx) + Math.abs(r[7] * sy) + Math.abs(r[8] * sz)) / 2;
            ratio[c] = submerged(px + ox[c], py + oy[c], pz + oz[c], ux, uy, uz);
            fluid[c] = found;
            if (ratio[c] > 0) any = true;
        }
        if (!any) return false;
        double areaX = 4 * hy * hz, areaY = 4 * hx * hz, areaZ = 4 * hx * hy;
        double limit = 8 * MAX_RATE * b.mass / (stride * Math.max(areaX, Math.max(areaY, areaZ)));
        double vx = b.linearVelocity.x / S, vy = b.linearVelocity.y / S, vz = b.linearVelocity.z / S;
        double wx = b.angularVelocity.x, wy = b.angularVelocity.y, wz = b.angularVelocity.z;
        for (int c = 0; c < 8; c++) {
            if (ratio[c] <= 0) continue;
            var local = fluid[c];
            var kind = local.kind();
            double flow = kind.flowSpeed / S;
            double rx = vx + (wy * oz[c] - wz * oy[c]) - local.flowX() * flow, ry = vy + (wz * ox[c] - wx * oz[c]), rz = vz + (wx * oy[c] - wy * ox[c]) - local.flowZ() * flow;
            double speed = Math.sqrt(rx * rx + ry * ry + rz * rz);
            double dx = 0, dy = 0, dz = 0;
            if (speed > 0) {
                double k = Math.min(WATER_VISCOSITY * kind.viscosity * (1 + speed / REFERENCE_SPEED), limit);
                double coefficient = -k / KernelConstants.KERNEL_DT / 8;
                double lx = r[0] * rx + r[3] * ry + r[6] * rz, ly = r[1] * rx + r[4] * ry + r[7] * rz, lz = r[2] * rx + r[5] * ry + r[8] * rz;
                double ax = ((lx > 0 ? 1 : 0) ^ (c >> 2)) == 0 ? areaX / 4 : 0, ay = ((ly > 0 ? 1 : 0) ^ ((c >> 1) & 1)) == 0 ? areaY / 4 : 0, az = ((lz > 0 ? 1 : 0) ^ (c & 1)) == 0 ? areaZ / 4 : 0;
                double vox = lx * ax, voy = ly * ay, voz = lz * az;
                dx = coefficient * (r[0] * vox + r[1] * voy + r[2] * voz);
                dy = coefficient * (r[3] * vox + r[4] * voy + r[5] * voz);
                dz = coefficient * (r[6] * vox + r[7] * voy + r[8] * voz);
            }
            double partial = b.mass * gravity * floatRatio(kind, b) / 8;
            accumulate(dx * ratio[c], (partial + dy) * ratio[c], dz * ratio[c], px + ox[c] - cx, py + oy[c] - cy, pz + oz[c] - cz);
        }
        return true;
    }

    private boolean ball(RigidBox b, double px, double py, double pz, double radius, double cx, double cy, double cz) {
        double depth = submerged(px, py, pz, 0, radius, 0);
        if (depth <= 0 || found == null) return false;
        var local = found;
        var kind = local.kind();
        double ratio = depth * depth * (3 - 2 * depth);
        double flow = kind.flowSpeed / S;
        double rx = b.linearVelocity.x / S - local.flowX() * flow, ry = b.linearVelocity.y / S, rz = b.linearVelocity.z / S - local.flowZ() * flow;
        double speed = Math.sqrt(rx * rx + ry * ry + rz * rz);
        double dx = 0, dy = 0, dz = 0;
        if (speed > 0) {
            double cross = Math.PI * radius * radius / 8;
            double k = Math.min(WATER_VISCOSITY * kind.viscosity * (1 + speed / REFERENCE_SPEED), MAX_RATE * b.mass / (stride * cross));
            double coefficient = -k / KernelConstants.KERNEL_DT * cross;
            dx = coefficient * rx;
            dy = coefficient * ry;
            dz = coefficient * rz;
        }
        accumulate(dx * ratio, (b.mass * gravity * floatRatio(kind, b) + dy) * ratio, dz * ratio, px - cx, py - cy, pz - cz);
        return true;
    }

    private void accumulate(double x, double y, double z, double lx, double ly, double lz) {
        fx += x; fy += y; fz += z;
        tx += ly * z - lz * y; ty += lz * x - lx * z; tz += lx * y - ly * x;
    }
}
