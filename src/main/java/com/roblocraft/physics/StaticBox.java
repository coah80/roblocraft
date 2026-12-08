package com.roblocraft.physics;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/** One piece of collidable world geometry as the character sees it, in studs: a Minecraft collision box or a physics part posed where the client last saw it. */
public final class StaticBox {
    public static final double DEFAULT_FRICTION = KernelConstants.PART_FRICTION;
    public final long key;
    public final double cx, cy, cz, hx, hy, hz;
    public final Quaterniond rotation;
    /** World axes as columns: x axis, y axis, z axis. */
    public final double[] axes = new double[9];
    public final double minX, minY, minZ, maxX, maxY, maxZ;
    public double friction = KernelConstants.PART_FRICTION, elasticity = KernelConstants.PART_ELASTICITY, mass = 1e9, vx, vy, vz;
    public boolean anchored = true, truss, part;
    /** Not solid: only the ladder search sees it (vines and other climbables with no collision shape). */
    public boolean sensor;
    private RigidBox rigid;

    public StaticBox(long key, double cx, double cy, double cz, double hx, double hy, double hz, Quaterniond rotation) {
        this.key = key; this.cx = cx; this.cy = cy; this.cz = cz; this.hx = hx; this.hy = hy; this.hz = hz;
        this.rotation = new Quaterniond(rotation).normalize();
        var x = this.rotation.transform(new Vector3d(1, 0, 0)); var y = this.rotation.transform(new Vector3d(0, 1, 0)); var z = this.rotation.transform(new Vector3d(0, 0, 1));
        axes[0] = x.x; axes[1] = x.y; axes[2] = x.z; axes[3] = y.x; axes[4] = y.y; axes[5] = y.z; axes[6] = z.x; axes[7] = z.y; axes[8] = z.z;
        double ex = Math.abs(axes[0]) * hx + Math.abs(axes[3]) * hy + Math.abs(axes[6]) * hz;
        double ey = Math.abs(axes[1]) * hx + Math.abs(axes[4]) * hy + Math.abs(axes[7]) * hz;
        double ez = Math.abs(axes[2]) * hx + Math.abs(axes[5]) * hy + Math.abs(axes[8]) * hz;
        minX = cx - ex; maxX = cx + ex; minY = cy - ey; maxY = cy + ey; minZ = cz - ez; maxZ = cz + ez;
    }

    public StaticBox(long key, double cx, double cy, double cz, double hx, double hy, double hz) { this(key, cx, cy, cz, hx, hy, hz, new Quaterniond()); }

    public static long partKey(int id, int piece) { return -((((long) id) << 12) | (piece & 0xfff)) - 1 - (1L << 52); }

    public RigidBox rigid() {
        if (rigid == null) {
            double s = KernelConstants.STUD;
            rigid = new RigidBox(-1, new Vector3d(cx * s, cy * s, cz * s), new Vector3d(hx * 2 * s, hy * 2 * s, hz * 2 * s), Material.Plastic);
            rigid.orientation.set(rotation);
            rigid.anchored = true;
            rigid.refresh();
        }
        return rigid;
    }

    public double jointK() { return KernelConstants.jointK(hx * 2, hy * 2, hz * 2, false); }

    public boolean overlaps(double x0, double y0, double z0, double x1, double y1, double z1) { return maxX >= x0 && minX <= x1 && maxY >= y0 && minY <= y1 && maxZ >= z0 && minZ <= z1; }

    /** Entry distance along a unit ray, or -1; a ray that starts inside never hits (the engine only counts positive entry distances). Writes the outward face normal. */
    public double ray(double ox, double oy, double oz, double dx, double dy, double dz, double max, double[] normal) {
        double ex = ox + dx * max, ey = oy + dy * max, ez = oz + dz * max;
        if (Math.max(ox, ex) < minX || Math.min(ox, ex) > maxX || Math.max(oy, ey) < minY || Math.min(oy, ey) > maxY || Math.max(oz, ez) < minZ || Math.min(oz, ez) > maxZ) return -1;
        double rx = ox - cx, ry = oy - cy, rz = oz - cz;
        double[] o = {rx * axes[0] + ry * axes[1] + rz * axes[2], rx * axes[3] + ry * axes[4] + rz * axes[5], rx * axes[6] + ry * axes[7] + rz * axes[8]};
        double[] d = {dx * axes[0] + dy * axes[1] + dz * axes[2], dx * axes[3] + dy * axes[4] + dz * axes[5], dx * axes[6] + dy * axes[7] + dz * axes[8]};
        double[] h = {hx, hy, hz};
        double near = Double.NEGATIVE_INFINITY, far = Double.POSITIVE_INFINITY;
        int axis = -1; double sign = 0;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-12) { if (o[i] < -h[i] || o[i] > h[i]) return -1; continue; }
            double t0 = (-h[i] - o[i]) / d[i], t1 = (h[i] - o[i]) / d[i], face = -1;
            if (t0 > t1) { double t = t0; t0 = t1; t1 = t; face = 1; }
            if (t0 > near) { near = t0; axis = i; sign = face; }
            if (t1 < far) far = t1;
            if (near > far) return -1;
        }
        if (axis < 0 || near <= 0 || near > max) return -1;
        normal[0] = axes[axis * 3] * sign; normal[1] = axes[axis * 3 + 1] * sign; normal[2] = axes[axis * 3 + 2] * sign;
        return near;
    }

    /** Separating-axis penetration test against another box; positive depth when they overlap. */
    public static double depth(RigidBox a, RigidBox b) {
        double s = KernelConstants.STUD;
        double[] ax = new double[9], bx = new double[9];
        for (int i = 0; i < 3; i++) { ax[i * 3] = a.axes[i].x; ax[i * 3 + 1] = a.axes[i].y; ax[i * 3 + 2] = a.axes[i].z; bx[i * 3] = b.axes[i].x; bx[i * 3 + 1] = b.axes[i].y; bx[i * 3 + 2] = b.axes[i].z; }
        double[] ah = {a.halfExtents.x / s, a.halfExtents.y / s, a.halfExtents.z / s}, bh = {b.halfExtents.x / s, b.halfExtents.y / s, b.halfExtents.z / s};
        double tx = (b.position.x - a.position.x) / s, ty = (b.position.y - a.position.y) / s, tz = (b.position.z - a.position.z) / s;
        double best = Double.POSITIVE_INFINITY;
        double[] axis = new double[3];
        for (int i = 0; i < 15; i++) {
            if (i < 3) { axis[0] = ax[i * 3]; axis[1] = ax[i * 3 + 1]; axis[2] = ax[i * 3 + 2]; }
            else if (i < 6) { int j = i - 3; axis[0] = bx[j * 3]; axis[1] = bx[j * 3 + 1]; axis[2] = bx[j * 3 + 2]; }
            else {
                int j = (i - 6) / 3, k = (i - 6) % 3;
                axis[0] = ax[j * 3 + 1] * bx[k * 3 + 2] - ax[j * 3 + 2] * bx[k * 3 + 1]; axis[1] = ax[j * 3 + 2] * bx[k * 3] - ax[j * 3] * bx[k * 3 + 2]; axis[2] = ax[j * 3] * bx[k * 3 + 1] - ax[j * 3 + 1] * bx[k * 3];
                double len = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2]);
                if (len < 1e-6) continue;
                axis[0] /= len; axis[1] /= len; axis[2] /= len;
            }
            double ra = 0, rb = 0;
            for (int m = 0; m < 3; m++) {
                ra += ah[m] * Math.abs(axis[0] * ax[m * 3] + axis[1] * ax[m * 3 + 1] + axis[2] * ax[m * 3 + 2]);
                rb += bh[m] * Math.abs(axis[0] * bx[m * 3] + axis[1] * bx[m * 3 + 1] + axis[2] * bx[m * 3 + 2]);
            }
            double overlap = ra + rb - Math.abs(axis[0] * tx + axis[1] * ty + axis[2] * tz);
            if (overlap <= 0) return 0;
            best = Math.min(best, overlap);
        }
        return best;
    }
}
