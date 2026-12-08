package com.roblocraft.physics;

import java.util.List;

final class AutoJoints {
    private AutoJoints() {}

    static void join(PhysicsWorld world, RigidBox body, List<RigidBox> bodies) {
        for (int i = 0; i < bodies.size(); i++) {
            RigidBox other = bodies.get(i);
            if (other == body || other.solverBody() == body.solverBody()) continue;
            int face = match(body, other);
            if (face < 0) continue;
            int back = opposite(body, other, face);
            byte sa = body.surface[face], sb = back < 0 ? 0 : other.surface[back];
            if (snap(sa, sb) || weld(sa, sb)) world.weld(body, other);
            else if (sa == 4 || sb == 4) world.glue(body, other, face);
        }
    }

    private static boolean snap(byte a, byte b) { return a == 1 && b == 2 || a == 2 && b == 1; }
    private static boolean weld(byte a, byte b) { return a == 3 && (b == 3 || b == 5) || b == 3 && (a == 3 || a == 5) || a == 5 && b == 5; }

    private static int match(RigidBox a, RigidBox b) {
        double best = 0.05 / KernelConstants.STUD;
        int face = -1;
        for (int i = 0; i < 6; i++) {
            double gap = gap(a, b, i);
            double ax = normal(a, i, 0), ay = normal(a, i, 1), az = normal(a, i, 2);
            double tx = (b.position.x - a.position.x) - ax * ((b.position.x - a.position.x) * ax + (b.position.y - a.position.y) * ay + (b.position.z - a.position.z) * az);
            double ty = (b.position.y - a.position.y) - ay * ((b.position.x - a.position.x) * ax + (b.position.y - a.position.y) * ay + (b.position.z - a.position.z) * az);
            double tz = (b.position.z - a.position.z) - az * ((b.position.x - a.position.x) * ax + (b.position.y - a.position.y) * ay + (b.position.z - a.position.z) * az);
            double planar = Math.sqrt(tx * tx + ty * ty + tz * tz);
            byte sa = a.surface[i];
            boolean loose = sa == 4;
            double limit = (loose ? 0.05 : 0.01) * KernelConstants.STUD;
            if (gap >= -limit && gap <= limit && planar <= (loose ? 0.05 : 0.05) * KernelConstants.STUD + a.radius && gap < best) {
                int back = opposite(a, b, i);
                if (back >= 0 && compatible(sa, b.surface[back])) { best = gap; face = i; }
            }
        }
        return face;
    }

    private static boolean compatible(byte a, byte b) { return snap(a, b) || weld(a, b) || a == 4 || b == 4; }

    private static int opposite(RigidBox a, RigidBox b, int face) {
        double nx = normal(a, face, 0), ny = normal(a, face, 1), nz = normal(a, face, 2);
        int best = -1; double dot = -0.999;
        for (int i = 0; i < 6; i++) {
            double d = nx * normal(b, i, 0) + ny * normal(b, i, 1) + nz * normal(b, i, 2);
            if (d < dot) { dot = d; best = i; }
        }
        return best;
    }

    private static double gap(RigidBox a, RigidBox b, int face) {
        double nx = normal(a, face, 0), ny = normal(a, face, 1), nz = normal(a, face, 2);
        double dist = (b.position.x - a.position.x) * nx + (b.position.y - a.position.y) * ny + (b.position.z - a.position.z) * nz;
        return dist - extent(a, nx, ny, nz) - extent(b, nx, ny, nz);
    }

    private static double extent(RigidBox box, double nx, double ny, double nz) {
        return Math.abs(box.axes[0].x * nx + box.axes[0].y * ny + box.axes[0].z * nz) * box.halfExtents.x
                + Math.abs(box.axes[1].x * nx + box.axes[1].y * ny + box.axes[1].z * nz) * box.halfExtents.y
                + Math.abs(box.axes[2].x * nx + box.axes[2].y * ny + box.axes[2].z * nz) * box.halfExtents.z;
    }

    private static double normal(RigidBox box, int face, int axis) {
        double x = face == 4 ? 1 : face == 5 ? -1 : 0, y = face == 0 ? 1 : face == 1 ? -1 : 0, z = face == 2 ? 1 : face == 3 ? -1 : 0;
        double vx = box.axes[0].x * x + box.axes[1].x * y + box.axes[2].x * z;
        double vy = box.axes[0].y * x + box.axes[1].y * y + box.axes[2].y * z;
        double vz = box.axes[0].z * x + box.axes[1].z * y + box.axes[2].z * z;
        return axis == 0 ? vx : axis == 1 ? vy : vz;
    }
}
