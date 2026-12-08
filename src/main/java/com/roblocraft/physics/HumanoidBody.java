package com.roblocraft.physics;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * The local player's R6 character as the engine builds it: one rigid assembly of Motor6D-joined parts (HumanoidRootPart 0.1, Torso, Head, arms, legs; mass = volume, hollow-box inertia) inside the ported legacy kernel's joint-body integrator.
 * Everything here is in studs. The humanoid's own force pass runs at kernel rate inside {@link #worldStep}; contacts with the world are the engine's real-time spring connectors, recomputed every kernel step.
 */
public final class HumanoidBody {
    public double gravity=196.2;
    public static final int ROOT = 0, TORSO = 1, HEAD = 2, RIGHT_ARM = 3, LEFT_ARM = 4, RIGHT_LEG = 5, LEFT_LEG = 6, PARTS = 7;
    public static final double[][] SIZE = {{2, 2, 1}, {2, 2, 1}, {2, 1, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}};
    public static final double[][] OFFSET = {{0, 0, 0}, {0, 0, 0}, {0, 1.5, 0}, {1.5, 0, 0}, {-1.5, 0, 0}, {.5, -2, 0}, {-.5, -2, 0}};
    public static final double[] MASS = {.1, 4, 2, 2, 2, 2, 2};
    public static final double S = KernelConstants.STUD, MASS_TOTAL, WATER_VISCOSITY = .02, SPECIFIC_GRAVITY = .7;
    public static final Vector3d COFM = new Vector3d();
    public static final Matrix3d BRANCH_I = new Matrix3d();
    public static final Vector3d BRANCH_IV3 = new Vector3d();
    private static final double[] JOINT_K = new double[PARTS];

    static {
        double mass = 0;
        for (int i = 0; i < PARTS; i++) { mass += MASS[i]; COFM.fma(MASS[i], new Vector3d(OFFSET[i][0], OFFSET[i][1], OFFSET[i][2])); }
        MASS_TOTAL = mass;
        COFM.div(mass);
        BRANCH_I.zero();
        for (int i = 0; i < PARTS; i++) {
            double m = MASS[i], x = SIZE[i][0], y = SIZE[i][1], z = SIZE[i][2];
            double dx = OFFSET[i][0] - COFM.x, dy = OFFSET[i][1] - COFM.y, dz = OFFSET[i][2] - COFM.z, d2 = dx * dx + dy * dy + dz * dz;
            BRANCH_I.m00 += RigidBox.moment(m, x, y, z) + m * (d2 - dx * dx); BRANCH_I.m11 += RigidBox.moment(m, y, z, x) + m * (d2 - dy * dy); BRANCH_I.m22 += RigidBox.moment(m, z, x, y) + m * (d2 - dz * dz);
            BRANCH_I.m01 -= m * dx * dy; BRANCH_I.m10 -= m * dx * dy; BRANCH_I.m02 -= m * dx * dz; BRANCH_I.m20 -= m * dx * dz; BRANCH_I.m12 -= m * dy * dz; BRANCH_I.m21 -= m * dy * dz;
            JOINT_K[i] = KernelConstants.jointK(x, y, z, false);
        }
        BRANCH_IV3.set(BRANCH_I.m00, BRANCH_I.m11, BRANCH_I.m22);
    }

    /** Called once per kernel step, after contacts and buoyancy have added their forces: the humanoid's own force callback. */
    public interface ForceHook { void computeForce(HumanoidBody body); }
    public interface WaterField {
        boolean cellHasWater(int x, int y, int z);
        /** Surface height of the water in that cell, in studs: the cell top when water sits above it. */
        double surface(int x, int y, int z);
    }

    private final LegacyKernel kernel = new LegacyKernel();
    private final ContactGeometry geometry = new ContactGeometry();
    private final RigidBox assembly = new RigidBox(-2, new Vector3d(), new Vector3d(1, 1, 1), Material.Plastic);
    private final RigidBox[] parts = new RigidBox[PARTS];
    private final double[] s = new double[19], r = new double[9];
    private final Vector3d rootPos = new Vector3d(), tmp = new Vector3d();
    private final HashMap<Long, Spring> springs = new HashMap<>();
    private final HashMap<Long, int[]> features = new HashMap<>();
    private final ArrayList<Spring> active = new ArrayList<>();
    private final HashMap<Long, Collision> collisions = new HashMap<>();
    private long step;
    private final double[] seenX = new double[128], seenY = new double[128], seenZ = new double[128], seenNx = new double[128], seenNy = new double[128], seenNz = new double[128];
    private int seen;
    private int slot = -1;
    private ForceHook hook;
    private final double[] friction = {.3, .3, .3, .3, .3, .3, .3};
    private final boolean[] collides = new boolean[PARTS], buoyant = new boolean[PARTS];
    private final double[][][] buoyantForce = new double[PARTS][8][3];
    private final double[][] submerge = new double[PARTS][8];
    private final double[][] octant = new double[8][3];
    private WaterField water;

    public HumanoidBody() {
        for (int i = 0; i < PARTS; i++) parts[i] = new RigidBox(-3 - i, new Vector3d(), new Vector3d(SIZE[i][0] * S, SIZE[i][1] * S, SIZE[i][2] * S), Material.Plastic);
        assembly.mass = MASS_TOTAL;
        assembly.inverseMass = 1 / MASS_TOTAL;
        assembly.inverseInertia.set(1 / (BRANCH_IV3.x * S * S), 1 / (BRANCH_IV3.y * S * S), 1 / (BRANCH_IV3.z * S * S));
        assembly.anchored = false;
        place(new Vector3d(), new Quaterniond(), new Vector3d(), new Vector3d());
    }

    public static double mass(int part) { return MASS[part]; }

    // ---- state in the engine's terms: root part CFrame, root part velocity, branch (center of mass) velocity ----

    public void place(Vector3d root, Quaterniond rotation, Vector3d rootVelocity, Vector3d angular) {
        syncRotation(rotation);
        double x = COFM.x, y = COFM.y, z = COFM.z;
        s[0] = root.x + r[0] * x + r[1] * y + r[2] * z; s[1] = root.y + r[3] * x + r[4] * y + r[5] * z; s[2] = root.z + r[6] * x + r[7] * y + r[8] * z;
        s[6] = angular.x; s[7] = angular.y; s[8] = angular.z;
        double cx = s[0] - root.x, cy = s[1] - root.y, cz = s[2] - root.z;
        s[3] = rootVelocity.x + angular.y * cz - angular.z * cy; s[4] = rootVelocity.y + angular.z * cx - angular.x * cz; s[5] = rootVelocity.z + angular.x * cy - angular.y * cx;
        s[9] = rotation.x; s[10] = rotation.y; s[11] = rotation.z; s[12] = rotation.w;
        s[13] = s[14] = s[15] = s[16] = s[17] = s[18] = 0;
        rootPos.set(root);
    }

    private void syncRotation(Quaterniond q) {
        double x = q.x, y = q.y, z = q.z, w = q.w, xx = x * x, yy = y * y, zz = z * z, xy = x * y, xz = x * z, yz = y * z, wx = w * x, wy = w * y, wz = w * z;
        r[0] = 1 - 2 * (yy + zz); r[1] = 2 * (xy - wz); r[2] = 2 * (xz + wy); r[3] = 2 * (xy + wz); r[4] = 1 - 2 * (xx + zz); r[5] = 2 * (yz - wx); r[6] = 2 * (xz - wy); r[7] = 2 * (yz + wx); r[8] = 1 - 2 * (xx + yy);
    }

    private void refresh() {
        if (slot >= 0) kernel.read(slot, s);
        double qx = s[9], qy = s[10], qz = s[11], qw = s[12];
        syncRotation(tmpQ.set(qx, qy, qz, qw));
        rootPos.set(s[0] - (r[0] * COFM.x + r[1] * COFM.y + r[2] * COFM.z), s[1] - (r[3] * COFM.x + r[4] * COFM.y + r[5] * COFM.z), s[2] - (r[6] * COFM.x + r[7] * COFM.y + r[8] * COFM.z));
    }
    private final Quaterniond tmpQ = new Quaterniond();

    /** HumanoidRootPart position (the torso centre). */
    public Vector3d position(Vector3d out) { refresh(); return out.set(rootPos); }
    public double y() { refresh(); return rootPos.y; }
    public Quaterniond rotation(Quaterniond out) { refresh(); return out.set(s[9], s[10], s[11], s[12]); }
    /** Column of the root part's rotation matrix (0 right, 1 up, 2 back; look vector is minus column 2). */
    public Vector3d axis(int column, Vector3d out) { refresh(); return out.set(r[column], r[3 + column], r[6 + column]); }
    /** Root part velocity (at the part's origin, not the center of mass). */
    public Vector3d velocity(Vector3d out) {
        refresh();
        double dx = rootPos.x - s[0], dy = rootPos.y - s[1], dz = rootPos.z - s[2];
        return out.set(s[3] + s[7] * dz - s[8] * dy, s[4] + s[8] * dx - s[6] * dz, s[5] + s[6] * dy - s[7] * dx);
    }
    public Vector3d angularVelocity(Vector3d out) { refresh(); return out.set(s[6], s[7], s[8]); }
    /** Velocity at the assembly's center of mass. */
    public Vector3d branchVelocity(Vector3d out) { refresh(); return out.set(s[3], s[4], s[5]); }
    /** Force accumulated this kernel step, gravity included. */
    public Vector3d branchForce(Vector3d out) { refresh(); return out.set(s[13], s[14], s[15]); }
    public Vector3d branchTorque(Vector3d out) { refresh(); return out.set(s[16], s[17], s[18]); }
    public Vector3d velocityAtPoint(double x, double y, double z, Vector3d out) { refresh(); return out.set(s[3] + s[7] * (z - s[2]) - s[8] * (y - s[1]), s[4] + s[8] * (x - s[0]) - s[6] * (z - s[2]), s[5] + s[6] * (y - s[1]) - s[7] * (x - s[0])); }
    public void forceAtCenter(double x, double y, double z) { if (slot >= 0) kernel.forceAtCenter(slot, x, y, z); }
    public void torque(double x, double y, double z) { if (slot >= 0) kernel.torque(slot, x, y, z); }
    public boolean inKernel() { return slot >= 0; }
    public boolean buoyant(int part) { return buoyant[part]; }
    public void setFriction(int part, double value) { friction[part] = value; }
    public double friction(int part) { return friction[part]; }
    public Vector3d position(int part, Vector3d out) { refresh(); return out.set(rootPos.x + r[0] * OFFSET[part][0] + r[1] * OFFSET[part][1] + r[2] * OFFSET[part][2], rootPos.y + r[3] * OFFSET[part][0] + r[4] * OFFSET[part][1] + r[5] * OFFSET[part][2], rootPos.z + r[6] * OFFSET[part][0] + r[7] * OFFSET[part][1] + r[8] * OFFSET[part][2]); }
    /** Adds a linear impulse at the center of mass between kernel runs (the engine's accumulateImpulseAtBranchCofm). */
    public void impulse(double x, double y, double z) { s[3] += x / MASS_TOTAL; s[4] += y / MASS_TOTAL; s[5] += z / MASS_TOTAL; }
    public Vector3d center(Vector3d out) { refresh(); return out.set(s[0], s[1], s[2]); }
    /** A linear impulse applied at a world point between kernel runs: velocity changes by J/m and spin by the diagonal branch inertia, as SimBody::applyImpulse. */
    public void impulseAt(double jx, double jy, double jz, double px, double py, double pz) {
        refresh();
        s[3] += jx / MASS_TOTAL; s[4] += jy / MASS_TOTAL; s[5] += jz / MASS_TOTAL;
        double rx = px - s[0], ry = py - s[1], rz = pz - s[2];
        double lx = ry * jz - rz * jy, ly = rz * jx - rx * jz, lz = rx * jy - ry * jx;
        double ax = (r[0] * lx + r[3] * ly + r[6] * lz) / BRANCH_IV3.x, ay = (r[1] * lx + r[4] * ly + r[7] * lz) / BRANCH_IV3.y, az = (r[2] * lx + r[5] * ly + r[8] * lz) / BRANCH_IV3.z;
        s[6] += r[0] * ax + r[1] * ay + r[2] * az; s[7] += r[3] * ax + r[4] * ay + r[5] * az; s[8] += r[6] * ax + r[7] * ay + r[8] * az;
    }
    /**
     * Explosion::doBlast on this assembly: every part whose bounds touch the blast cube gets impulse = direction * pressure * radius^2 / 4560 at its centre
     * plus a rotational impulse of impulse * 0.5 * radius. Returns the last part's impulse (what the humanoid carries as its activate-physics impulse).
     */
    public Vector3d blast(double cx, double cy, double cz, double blastRadius, double pressure) {
        refresh(); syncParts();
        var last = new Vector3d();
        for (int p = 0; p < PARTS; p++) {
            var b = parts[p].bounds();
            if (b.maxX() / S < cx - blastRadius || b.minX() / S > cx + blastRadius || b.maxY() / S < cy - blastRadius || b.minY() / S > cy + blastRadius || b.maxZ() / S < cz - blastRadius || b.minZ() / S > cz + blastRadius) continue;
            double px = parts[p].position.x / S, py = parts[p].position.y / S, pz = parts[p].position.z / S;
            double dx = px - cx, dy = py - cy, dz = pz - cz, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double nx = length == 0 ? 0 : dx / length, ny = length == 0 ? 1 : dy / length, nz = length == 0 ? 0 : dz / length;
            double radius = Math.sqrt(SIZE[p][0] * SIZE[p][0] + SIZE[p][1] * SIZE[p][1] + SIZE[p][2] * SIZE[p][2]) / 2;
            double scale = pressure * radius * radius / 4560;
            double jx = nx * scale, jy = ny * scale, jz = nz * scale;
            impulseAt(jx, jy, jz, px, py, pz);
            double sx = jx * .5 * radius, sy = jy * .5 * radius, sz = jz * .5 * radius;
            double ax = (r[0] * sx + r[3] * sy + r[6] * sz) / BRANCH_IV3.x, ay = (r[1] * sx + r[4] * sy + r[7] * sz) / BRANCH_IV3.y, az = (r[2] * sx + r[5] * sy + r[8] * sz) / BRANCH_IV3.z;
            s[6] += r[0] * ax + r[1] * ay + r[2] * az; s[7] += r[3] * ax + r[4] * ay + r[5] * az; s[8] += r[6] * ax + r[7] * ay + r[8] * az;
            last.set(jx, jy, jz);
        }
        return last;
    }
    public void setVelocity(Vector3d rootVelocity, Vector3d angular) {
        refresh();
        place(new Vector3d(rootPos), tmpQ.set(s[9], s[10], s[11], s[12]), rootVelocity, angular);
    }

    public void collides(int part, boolean value) { collides[part] = value; }
    private double legLedge;
    public void legLedge(double studs) { legLedge = studs; }

    // ---- contacts ----

    private static final class Spring {
        long key;
        boolean live;
        int part, owner;
        double[] local = new double[3], localNormal = new double[3], localPlane = new double[3], world = new double[3], worldNormal = new double[3], worldPlane = new double[3], velocity = new double[3];
        double kSpring, kNeg, kFriction, firstApproach, threshold, forceMagLast, fx, fy, fz;
        /** Set for a loose part: the engine pushes both bodies with the contact, so this one can only hand the character the momentum a body of its mass has. */
        Collision collision;
        double restitution, partMass;
        double length, px, py, pz, nx, ny, nz, approach;
    }

    private static final double COLLISION_APPROACH = 3;

    /**
     * One loose part against the character. The part is a kinematic box here (the server moves it), so its springs would push the character with the
     * stiffness of a wall however light it is. The engine's connector pushes both bodies, so the momentum the part can give is capped by the two body
     * collision: (1 + restitution) * reducedMass * approach speed, spent by the springs over the contact's life.
     */
    private static final class Collision {
        double budget = -1, impulse;
        long seen;
    }

    /** Statics near the character, set by the world adapter once per tick. */
    public void worldStep(List<StaticBox> statics, WaterField waterField, ForceHook forceHook) {
        kernel.gravity=-gravity;
        water = waterField;
        step++;
        refresh();
        syncParts();
        narrowphase(statics);
        buoyancyBand();
        double sx = s[0] * S, sy = s[1] * S, sz = s[2] * S;
        assembly.position.set(sx, sy, sz);
        assembly.linearVelocity.set(s[3] * S, s[4] * S, s[5] * S);
        assembly.angularVelocity.set(s[6], s[7], s[8]);
        assembly.orientation.set(s[9], s[10], s[11], s[12]);
        assembly.refresh();
        kernel.begin();
        slot = kernel.add(assembly);
        kernel.joint(slot);
        hook = forceHook;
        kernel.substepJoints(this::kernelStep);
        kernel.read(slot, s);
        slot = -1;
        hook = null;
        refresh();
    }

    /** Water contact only, for a body that is out of the kernel (the engine still raises the buoyancy flag for it). */
    public void sense(WaterField waterField) { water = waterField; refresh(); syncParts(); buoyancyBand(); }

    private void kernelStep() {
        refresh();
        buoyancyForces();
        for (int i = 0; i < active.size(); i++) spring(active.get(i));
        hook.computeForce(this);
    }

    private void syncParts() {
        for (int i = 0; i < PARTS; i++) {
            var b = parts[i];
            b.position.set((rootPos.x + r[0] * OFFSET[i][0] + r[1] * OFFSET[i][1] + r[2] * OFFSET[i][2]) * S, (rootPos.y + r[3] * OFFSET[i][0] + r[4] * OFFSET[i][1] + r[5] * OFFSET[i][2]) * S, (rootPos.z + r[6] * OFFSET[i][0] + r[7] * OFFSET[i][1] + r[8] * OFFSET[i][2]) * S);
            b.orientation.set(s[9], s[10], s[11], s[12]);
            b.refresh();
        }
    }

    /** True when the part's box overlaps any of these boxes (the contact manager's collision test). */
    public boolean touching(int part, List<StaticBox> statics) {
        refresh(); syncParts();
        var box = parts[part];
        var b = box.bounds();
        double x0 = b.minX() / S, y0 = b.minY() / S, z0 = b.minZ() / S, x1 = b.maxX() / S, y1 = b.maxY() / S, z1 = b.maxZ() / S;
        for (int j = 0, count = statics.size(); j < count; j++) {
            var st = statics.get(j);
            if (!st.sensor && st.overlaps(x0, y0, z0, x1, y1, z1) && StaticBox.depth(box, st.rigid()) > 0) return true;
        }
        return false;
    }

    private void narrowphase(List<StaticBox> statics) {
        for (int i = 0; i < active.size(); i++) active.get(i).live = false;
        active.clear();
        seen = 0;
        for (int p = 0; p < PARTS; p++) {
            if (!collides[p]) continue;
            var box = parts[p];
            double lx = box.position.x / S, ly = box.position.y / S, lz = box.position.z / S, reach = Math.sqrt(SIZE[p][0] * SIZE[p][0] + SIZE[p][1] * SIZE[p][1] + SIZE[p][2] * SIZE[p][2]) / 2 + .1;
            for (int j = 0; j < statics.size(); j++) {
                var st = statics.get(j);
                if (st.sensor || !st.overlaps(lx - reach, ly - reach, lz - reach, lx + reach, ly + reach, lz + reach)) continue;
                if (legLedge > 0 && (p == LEFT_LEG || p == RIGHT_LEG) && st.maxY <= box.bounds().minY() / S + legLedge) continue;
                long pair = pairKey(p, st.key);
                int[] f = features.get(pair);
                if (f == null) features.put(pair, f = new int[]{-1, -1, 0, 0});
                geometry.feature0 = f[0]; geometry.feature1 = f[1]; geometry.witness = f[2]; geometry.axis = f[3];
                geometry.block(box, st.rigid(), 0);
                f[0] = geometry.feature0; f[1] = geometry.feature1; f[2] = geometry.witness; f[3] = geometry.axis;
                if (!geometry.hit || geometry.count == 0) continue;
                for (int i = 0; i < geometry.count; i++) {
                    if (seenPoint(geometry.px[i], geometry.py[i], geometry.pz[i], geometry.nx[i], geometry.ny[i], geometry.nz[i])) continue;
                    contact(p, st, i);
                }
            }
        }
        springs.values().removeIf(c -> !c.live);
        collisions.values().removeIf(c -> c.seen < step - 24);
        if (features.size() > 512) features.clear();
    }

    private static long pairKey(int part, long key) { return key * 8 + part; }

    private void contact(int p, StaticBox st, int i) {
        long key = ((pairKey(p, st.key) * 31 + geometry.kind[i]) * 131 + geometry.param0[i]) * 131 + geometry.param1[i];
        key = key * 2 + geometry.owner[i];
        Spring c = springs.get(key);
        if (c == null) { c = new Spring(); c.key = key; springs.put(key, c); }
        c.live = true; c.part = p; c.owner = geometry.owner[i];
        double x = geometry.px[i], y = geometry.py[i], z = geometry.pz[i], nx = geometry.nx[i], ny = geometry.ny[i], nz = geometry.nz[i], length = geometry.sep[i];
        double qx = x + nx * length, qy = y + ny * length, qz = z + nz * length;
        if (c.owner == 0) {
            toLocal(x, y, z, c.local);
            c.worldNormal[0] = nx; c.worldNormal[1] = ny; c.worldNormal[2] = nz; c.worldPlane[0] = qx; c.worldPlane[1] = qy; c.worldPlane[2] = qz;
        } else {
            c.world[0] = x; c.world[1] = y; c.world[2] = z;
            toLocalVector(nx, ny, nz, c.localNormal);
            toLocal(qx, qy, qz, c.localPlane);
        }
        c.velocity[0] = st.vx; c.velocity[1] = st.vy; c.velocity[2] = st.vz;
        c.kSpring = Math.min(JOINT_K[p], st.jointK());
        c.kNeg = c.kSpring * KernelConstants.elasticMultiplier(Math.min(parts[p].elasticity, st.elasticity));
        c.kFriction = KernelConstants.friction(friction[p], st.friction);
        if (st.part && !st.anchored && st.mass < 1e6) {
            c.collision = collisions.computeIfAbsent(st.key, k -> new Collision());
            c.collision.seen = step;
            c.partMass = st.mass;
            c.restitution = Math.min(parts[p].elasticity, st.elasticity);
        } else c.collision = null;
        active.add(c);
    }

    private boolean seenPoint(double x, double y, double z, double nx, double ny, double nz) {
        for (int i = 0; i < seen; i++) {
            double dx = seenX[i] - x, dy = seenY[i] - y, dz = seenZ[i] - z;
            if (dx * dx + dy * dy + dz * dz < 1e-4 && seenNx[i] * nx + seenNy[i] * ny + seenNz[i] * nz > .999) return true;
        }
        if (seen < seenX.length) { seenX[seen] = x; seenY[seen] = y; seenZ[seen] = z; seenNx[seen] = nx; seenNy[seen] = ny; seenNz[seen] = nz; seen++; }
        return false;
    }

    private void toLocal(double x, double y, double z, double[] out) {
        double dx = x - rootPos.x, dy = y - rootPos.y, dz = z - rootPos.z;
        out[0] = r[0] * dx + r[3] * dy + r[6] * dz; out[1] = r[1] * dx + r[4] * dy + r[7] * dz; out[2] = r[2] * dx + r[5] * dy + r[8] * dz;
    }

    private void toLocalVector(double x, double y, double z, double[] out) {
        out[0] = r[0] * x + r[3] * y + r[6] * z; out[1] = r[1] * x + r[4] * y + r[7] * z; out[2] = r[2] * x + r[5] * y + r[8] * z;
    }

    private void toWorld(double[] l, double[] out) {
        out[0] = rootPos.x + r[0] * l[0] + r[1] * l[1] + r[2] * l[2]; out[1] = rootPos.y + r[3] * l[0] + r[4] * l[1] + r[5] * l[2]; out[2] = rootPos.z + r[6] * l[0] + r[7] * l[1] + r[8] * l[2];
    }

    private void toWorldVector(double[] l, double[] out) {
        out[0] = r[0] * l[0] + r[1] * l[1] + r[2] * l[2]; out[1] = r[3] * l[0] + r[4] * l[1] + r[5] * l[2]; out[2] = r[6] * l[0] + r[7] * l[1] + r[8] * l[2];
    }

    private final double[] pa = new double[3], pb = new double[3], nrm = new double[3];

    /** The engine's ContactConnector::computeForce for a real-time contact: recompute length/normal/position from the bodies, then a spring plus a friction spring. */
    private void spring(Spring c) {
        double[] point, plane, normal;
        if (c.owner == 0) { toWorld(c.local, pa); point = pa; normal = c.worldNormal; plane = c.worldPlane; }
        else { point = c.world; toWorldVector(c.localNormal, nrm); normal = nrm; toWorld(c.localPlane, pb); plane = pb; }
        double length = normal[0] * (plane[0] - point[0]) + normal[1] * (plane[1] - point[1]) + normal[2] * (plane[2] - point[2]);
        c.length = length; c.px = point[0]; c.py = point[1]; c.pz = point[2]; c.nx = normal[0]; c.ny = normal[1]; c.nz = normal[2];
        if (length >= 0) { c.firstApproach = c.threshold = c.forceMagLast = 0; c.fx = c.fy = c.fz = 0; c.approach = 0; return; }
        double nx = normal[0], ny = normal[1], nz = normal[2];
        double cvx = s[3] + s[7] * (point[2] - s[2]) - s[8] * (point[1] - s[1]), cvy = s[4] + s[8] * (point[0] - s[0]) - s[6] * (point[2] - s[2]), cvz = s[5] + s[6] * (point[1] - s[1]) - s[7] * (point[0] - s[0]);
        double dvx, dvy, dvz;
        if (c.owner == 0) { dvx = c.velocity[0] - cvx; dvy = c.velocity[1] - cvy; dvz = c.velocity[2] - cvz; }
        else { dvx = cvx - c.velocity[0]; dvy = cvy - c.velocity[1]; dvz = cvz - c.velocity[2]; }
        double normalVel = nx * dvx + ny * dvy + nz * dvz;
        c.approach = -normalVel;
        double dt = KernelConstants.KERNEL_DT;
        c.fx += (dvx - nx * normalVel) * dt; c.fy += (dvy - ny * normalVel) * dt; c.fz += (dvz - nz * normalVel) * dt;
        double frictionK = c.kSpring * .2;
        double current = Math.sqrt(c.fx * c.fx + c.fy * c.fy + c.fz * c.fz) * frictionK, max = c.forceMagLast * c.kFriction;
        if (current > max && current > 1e-8) { double scale = max / current; c.fx *= scale; c.fy *= scale; c.fz *= scale; }
        double along = nx * c.fx + ny * c.fy + nz * c.fz;
        c.fx -= nx * along; c.fy -= ny * along; c.fz -= nz * along;
        c.threshold = c.threshold != 0 ? -KernelConstants.OVERLAP + (c.threshold + KernelConstants.OVERLAP) * .999 : c.firstApproach == 0 ? 0 : length;
        c.firstApproach = c.firstApproach != 0 ? -KernelConstants.OVERLAP + (c.firstApproach + KernelConstants.OVERLAP) * .999 : length;
        double k = normalVel < 0 ? c.kSpring : c.kNeg;
        c.forceMagLast = k * (c.firstApproach - length);
        c.forceMagLast = length <= c.threshold ? c.forceMagLast : 0;
        if (c.collision != null) c.forceMagLast = limit(c, dt);
        double fx = c.forceMagLast * nx - c.fx * frictionK, fy = c.forceMagLast * ny - c.fy * frictionK, fz = c.forceMagLast * nz - c.fz * frictionK;
        double sign = c.owner == 0 ? -1 : 1;
        kernel.force(slot, sign * fx, sign * fy, sign * fz, point[0], point[1], point[2]);
    }

    private static double partApproach(Spring c) {
        double along = c.nx * c.velocity[0] + c.ny * c.velocity[1] + c.nz * c.velocity[2];
        return c.owner == 0 ? -along : along;
    }

    /** The normal force this contact may apply now: what is left of its collision's momentum budget. */
    private double limit(Spring c, double dt) {
        var collision = c.collision;
        if (collision.budget < 0) {
            double mass = c.partMass, reduced = mass * MASS_TOTAL / (mass + MASS_TOTAL);
            collision.budget = partApproach(c) < COLLISION_APPROACH ? Double.POSITIVE_INFINITY : (1 + c.restitution) * reduced * c.approach;
        }
        double force = Math.min(c.forceMagLast, Math.max(0, collision.budget - collision.impulse) / dt);
        collision.impulse += force * dt;
        return force;
    }

    /** Fastest approach speed (studs/s) of any contact on a part, the engine's lastContactVel scan; also reports the contact's normal speeds for the high-impact test. */
    public boolean highImpact(int part, double criteria) {
        refresh();
        for (int i = 0; i < active.size(); i++) {
            var c = active.get(i);
            if (c.part != part || c.length >= 0) continue;
            if (c.approach <= criteria) continue;
            velocityAtPoint(c.px, c.py, c.pz, tmp);
            double human = Math.abs(c.nx * tmp.x + c.ny * tmp.y + c.nz * tmp.z), object = Math.abs(c.nx * c.velocity[0] + c.ny * c.velocity[1] + c.nz * c.velocity[2]);
            if (human >= object) continue;
            return true;
        }
        return false;
    }

    /** Contact count of a part with geometry that is close but not overlapping (the contact manager's "near" contacts). */
    public int nearCount(int part, List<StaticBox> statics) {
        refresh(); syncParts();
        var box = parts[part];
        double margin = 2 * KernelConstants.OVERLAP, x = box.position.x / S, y = box.position.y / S, z = box.position.z / S;
        var b = box.bounds();
        int count = 0;
        double x0 = b.minX() / S - margin, y0 = b.minY() / S - margin, z0 = b.minZ() / S - margin, x1 = b.maxX() / S + margin, y1 = b.maxY() / S + margin, z1 = b.maxZ() / S + margin;
        for (int j = 0, size = statics.size(); j < size; j++) {
            var st = statics.get(j);
            if (st.sensor || !st.overlaps(x0, y0, z0, x1, y1, z1)) continue;
            if (StaticBox.depth(box, st.rigid()) <= 0) count++;
        }
        return count;
    }

    // ---- buoyancy: the engine's BuoyancyBoxContact on every part touching water ----

    private double cell(double studs) { return Math.floor(studs * S); }
    private boolean under(double x, double y, double z) {
        int cx = (int) cell(x), cy = (int) cell(y), cz = (int) cell(z);
        return water.cellHasWater(cx, cy, cz) && (water.cellHasWater(cx, cy + 1, cz) || y <= water.surface(cx, cy, cz));
    }

    private double[] bounds = new double[6];
    private void partBounds(int p, double[] out) {
        var b = parts[p].bounds();
        out[0] = b.minX() / S; out[1] = b.minY() / S; out[2] = b.minZ() / S; out[3] = b.maxX() / S; out[4] = b.maxY() / S; out[5] = b.maxZ() / S;
    }

    private boolean touchingWater(int p) {
        partBounds(p, bounds);
        if (under((bounds[0] + bounds[3]) / 2, (bounds[1] + bounds[4]) / 2, (bounds[2] + bounds[5]) / 2)) return true;
        for (int i = 0; i < 8; i++) if (under(bounds[(i / 4) * 3], bounds[1 + ((i / 2) % 2) * 3], bounds[2 + (i % 2) * 3])) return true;
        return false;
    }

    private double[] band = new double[2];
    /** Water level above a point inside water: the first cell top above it within the search limit. */
    private boolean submergedLevel(double x, double y, double z, double maxY, double[] level) {
        int cx = (int) cell(x), cz = (int) cell(z), cy = (int) cell(y);
        if (!water.cellHasWater(cx, cy, cz) || y > water.surface(cx, cy, cz)) return false;
        int end = (int) cell(maxY);
        cy++;
        int last = cy - 1;
        while (cy <= end && water.cellHasWater(cx, cy, cz)) { last = cy; cy++; }
        level[0] = water.surface(cx, last, cz);
        return true;
    }

    private boolean aboveWater(double x, double y, double z, double minY, double[] level) {
        int cx = (int) cell(x), cz = (int) cell(z), cy = (int) cell(y);
        double l;
        do { l = cy / S; cy--; } while (!(water.cellHasWater(cx, cy, cz)) && l >= minY);
        if (l >= minY) { level[0] = water.surface(cx, cy, cz); return true; }
        return false;
    }

    private final double[] level = new double[1];
    private void extentsBand(double x0, double y0, double z0, double x1, double y1, double z1, double[] out) {
        double floatDistance, sinkDistance;
        if (submergedLevel(x0, y0, z0, y1, level) ) {
            floatDistance = level[0] - y0;
            if (under(x1, y1, z1)) sinkDistance = -1;
            else if (aboveWater(x1, y1, z1, y0, level)) sinkDistance = y1 - level[0];
            else if (under((x0 + x1) / 2, y0, (z0 + z1) / 2)) sinkDistance = floatDistance;
            else { floatDistance = -1; sinkDistance = 0; }
        } else if (submergedLevel(x1, y1, z1, y1, level)) {
            floatDistance = level[0] - y0;
            if (aboveWater(x0, y0, z0, y0 - floatDistance, level)) sinkDistance = y1 - level[0];
            else if (under((x0 + x1) / 2, y0, (z0 + z1) / 2)) sinkDistance = floatDistance;
            else { floatDistance = -1; sinkDistance = 0; }
        } else {
            floatDistance = 0;
            int hits = 0;
            for (int i = 1; i < 7; i++) if (under(i / 4 == 0 ? x0 : x1, (i / 2) % 2 == 0 ? y0 : y1, i % 2 == 0 ? z0 : z1)) hits++;
            floatDistance = hits;
            if (floatDistance > 0) {
                double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2;
                if (under(cx, cy, cz)) floatDistance += 1;
                for (int i = 0; i < 7; i++) if (under(((i / 4 == 0 ? x0 : x1) + cx) / 2, (((i / 2) % 2 == 0 ? y0 : y1) + cy) / 2, ((i % 2 == 0 ? z0 : z1) + cz) / 2)) floatDistance += 1;
                sinkDistance = 17 - floatDistance;
            } else { floatDistance = -1; sinkDistance = 0; }
        }
        out[0] = floatDistance; out[1] = sinkDistance;
    }

    private final double[] bandOut = new double[2];
    private void buoyancyBand() {
        if (water == null) { java.util.Arrays.fill(buoyant, false); return; }
        for (int p = 0; p < PARTS; p++) {
            buoyant[p] = false;
            java.util.Arrays.fill(submerge[p], 0);
            if (!touchingWater(p)) continue;
            buoyant[p] = true;
            double mass = MASS[p], gravity = this.gravity;
            double full = mass * (gravity / SPECIFIC_GRAVITY);
            double hx = SIZE[p][0] / 2, hy = SIZE[p][1] / 2, hz = SIZE[p][2] / 2;
            double[] origin = {rootPos.x + r[0] * OFFSET[p][0] + r[1] * OFFSET[p][1] + r[2] * OFFSET[p][2], rootPos.y + r[3] * OFFSET[p][0] + r[4] * OFFSET[p][1] + r[5] * OFFSET[p][2], rootPos.z + r[6] * OFFSET[p][0] + r[7] * OFFSET[p][1] + r[8] * OFFSET[p][2]};
            double[] rel = new double[3];
            velocityAtPoint(origin[0], origin[1], origin[2], tmp);
            rel[0] = r[0] * tmp.x + r[3] * tmp.y + r[6] * tmp.z; rel[1] = r[1] * tmp.x + r[4] * tmp.y + r[7] * tmp.z; rel[2] = r[2] * tmp.x + r[5] * tmp.y + r[8] * tmp.z;
            boolean zero = tmp.lengthSquared() == 0;
            double viscosity = -WATER_VISCOSITY / KernelConstants.KERNEL_DT / 8;
            double[] area = {SIZE[p][1] * SIZE[p][2], SIZE[p][0] * SIZE[p][2], SIZE[p][0] * SIZE[p][1]};
            for (int c = 0; c < 8; c++) {
                double cxs = (c / 4 == 0 ? -hx : hx), cys = ((c / 2) % 2 == 0 ? -hy : hy), czs = (c % 2 == 0 ? -hz : hz);
                octant[c][0] = cxs / 2; octant[c][1] = cys / 2; octant[c][2] = czs / 2;
                double[] corner = {Math.min(0, cxs), Math.min(0, cys), Math.min(0, czs), Math.max(0, cxs), Math.max(0, cys), Math.max(0, czs)};
                double lo0 = Double.POSITIVE_INFINITY, lo1 = lo0, lo2 = lo0, hi0 = Double.NEGATIVE_INFINITY, hi1 = hi0, hi2 = hi0;
                for (int k = 0; k < 8; k++) {
                    double lx = k / 4 == 0 ? corner[0] : corner[3], ly = (k / 2) % 2 == 0 ? corner[1] : corner[4], lz = k % 2 == 0 ? corner[2] : corner[5];
                    double wx = origin[0] + r[0] * lx + r[1] * ly + r[2] * lz, wy = origin[1] + r[3] * lx + r[4] * ly + r[5] * lz, wz = origin[2] + r[6] * lx + r[7] * ly + r[8] * lz;
                    lo0 = Math.min(lo0, wx); lo1 = Math.min(lo1, wy); lo2 = Math.min(lo2, wz); hi0 = Math.max(hi0, wx); hi1 = Math.max(hi1, wy); hi2 = Math.max(hi2, wz);
                }
                extentsBand(lo0, lo1, lo2, hi0, hi1, hi2, bandOut);
                double ratio = bandOut[0] <= 0 ? 0 : bandOut[1] <= 0 ? 1 : bandOut[0] / (bandOut[0] + bandOut[1]);
                submerge[p][c] = ratio;
                double[] f = buoyantForce[p][c];
                f[0] = f[1] = f[2] = 0;
                if (ratio <= 0) continue;
                double partial = full / 8;
                double fx = 0, fy = partial, fz = 0;
                if (!zero) {
                    double sx = rel[0] > 0 ? 1 : 0, sy = rel[1] > 0 ? 1 : 0, sz = rel[2] > 0 ? 1 : 0;
                    int ix = c / 4, iy = (c / 2) % 2, iz = c % 2;
                    double ax = ((int) sx ^ ix) == 0 ? area[0] / 4 : 0, ay = ((int) sy ^ iy) == 0 ? area[1] / 4 : 0, az = ((int) sz ^ iz) == 0 ? area[2] / 4 : 0;
                    double ox = rel[0] * ax * viscosity, oy = rel[1] * ay * viscosity, oz = rel[2] * az * viscosity;
                    fx += r[0] * ox + r[1] * oy + r[2] * oz; fy += r[3] * ox + r[4] * oy + r[5] * oz; fz += r[6] * ox + r[7] * oy + r[8] * oz;
                }
                f[0] = fx * ratio; f[1] = fy * ratio; f[2] = fz * ratio;
            }
        }
    }

    private void buoyancyForces() {
        for (int p = 0; p < PARTS; p++) {
            if (!buoyant[p]) continue;
            double ox = rootPos.x + r[0] * OFFSET[p][0] + r[1] * OFFSET[p][1] + r[2] * OFFSET[p][2], oy = rootPos.y + r[3] * OFFSET[p][0] + r[4] * OFFSET[p][1] + r[5] * OFFSET[p][2], oz = rootPos.z + r[6] * OFFSET[p][0] + r[7] * OFFSET[p][1] + r[8] * OFFSET[p][2];
            for (int c = 0; c < 8; c++) {
                double[] f = buoyantForce[p][c];
                if (f[0] == 0 && f[1] == 0 && f[2] == 0) continue;
                double lx = octant[c][0], ly = octant[c][1], lz = octant[c][2];
                kernel.force(slot, f[0], f[1], f[2], ox + r[0] * lx + r[1] * ly + r[2] * lz, oy + r[3] * lx + r[4] * ly + r[5] * lz, oz + r[6] * lx + r[7] * ly + r[8] * lz);
            }
        }
    }
}
