package com.roblocraft.physics;

public final class SolverLinks {
    private SolverLinks() {}

    static final double STUD = KernelConstants.STUD;
    static final double K_POINT = 960000;
    static final double K_ANG = 1200;
    static final double K_ANGD = 2.4 * Math.sqrt(K_ANG);
    static final double K_ALIGN = 120000, D_ALIGN = 800, MOTOR_RATE = 960;
    static final double VEL_RATE = 96;
    static final double STIFF_LIMIT = .4, DAMP_LIMIT = .8;
    static final double MAX_CORRECTION = 120, MAX_TURN = 30;

    static double stiff(double stiffness, double inverse, double dt) { return inverse > 1e-12 ? Math.min(stiffness, STIFF_LIMIT / (inverse * dt * dt)) : stiffness; }

    static double damp(double damping, double inverse, double dt) { return inverse > 1e-12 ? Math.min(damping, DAMP_LIMIT / (inverse * dt)) : damping; }

    static double held(double spring, double inverse, double dt, double x, double y, double z) {
        double e = Math.sqrt(x * x + y * y + z * z), limit = MAX_CORRECTION / (Math.max(inverse, 1e-12) * dt);
        return spring * e > limit ? limit / e : spring;
    }

    static double shared(LegacyKernel k, int ra, int rb, double a, double b) {
        return Math.max(a + b, Math.max(a * k.linkCount(ra), b * k.linkCount(rb)));
    }

    static double alongShared(LegacyKernel k, int ra, int rb, double[] pa, double[] pb, double x, double y, double z) {
        return shared(k, ra, rb, ra >= 0 ? k.alongInverse(ra, pa[0], pa[1], pa[2], x, y, z) : 0, rb >= 0 ? k.alongInverse(rb, pb[0], pb[1], pb[2], x, y, z) : 0);
    }

    static double alongInverse(LegacyKernel k, int ra, int rb, double[] pa, double[] pb, double x, double y, double z) {
        return (ra >= 0 ? k.alongInverse(ra, pa[0], pa[1], pa[2], x, y, z) : 0) + (rb >= 0 ? k.alongInverse(rb, pb[0], pb[1], pb[2], x, y, z) : 0);
    }

    static double leverInverse(LegacyKernel k, int ra, int rb, double[] pa, double[] pb) {
        return shared(k, ra, rb, ra >= 0 ? k.leverInverse(ra, pa[0], pa[1], pa[2]) : 0, rb >= 0 ? k.leverInverse(rb, pb[0], pb[1], pb[2]) : 0);
    }

    static double alignK(LegacyKernel k) { double dt = k.jointDt(); return Math.min(K_ALIGN, .05 / (dt * dt)); }

    static double alignD(LegacyKernel k) { return Math.min(D_ALIGN, .25 / k.jointDt()); }

    static double motorRate(LegacyKernel k) { return Math.min(MOTOR_RATE, .25 / k.jointDt()); }
    static double aligned(LegacyKernel k, double err) { double limit = MAX_TURN / k.jointDt(); return clamp(alignK(k) * err, -limit, limit); }

    static void alignTorque(LegacyKernel k, int ra, int rb, double[] stA, double[] stB, double[] faAxis, double[] fbAxis, double err) {
        double cx = faAxis[1] * fbAxis[2] - faAxis[2] * fbAxis[1];
        double cy = faAxis[2] * fbAxis[0] - faAxis[0] * fbAxis[2];
        double cz = faAxis[0] * fbAxis[1] - faAxis[1] * fbAxis[0];
        double sin = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double ax = 0, ay = 0, az = 0;
        if (sin > 1e-9) {
            double t = aligned(k, err) / sin;
            ax = cx * t; ay = cy * t; az = cz * t;
        }
        double wx = (rb >= 0 ? stB[6] : 0) - (ra >= 0 ? stA[6] : 0);
        double wy = (rb >= 0 ? stB[7] : 0) - (ra >= 0 ? stA[7] : 0);
        double wz = (rb >= 0 ? stB[8] : 0) - (ra >= 0 ? stA[8] : 0);
        double spin = wx * faAxis[0] + wy * faAxis[1] + wz * faAxis[2];
        double d = alignD(k);
        ax += (wx - faAxis[0] * spin) * d;
        ay += (wy - faAxis[1] * spin) * d;
        az += (wz - faAxis[2] * spin) * d;
        turn(k, ra, rb, ax, ay, az);
    }

    static void turn(LegacyKernel k, int ra, int rb, double x, double y, double z) {
        if (x == 0 && y == 0 && z == 0) return;
        double[] t = k.turn;
        if (k.pairInertia(ra, rb, x, y, z, t)) torquePair(k, ra, rb, t[0], t[1], t[2]);
    }

    static boolean inertia(LegacyKernel k, int ra, int rb, double x, double y, double z, double[] out) {
        return k.pairInertia(ra, rb, x, y, z, out);
    }

    static void axisTorque(LegacyKernel k, int ra, int rb, double[] stA, double[] stB, double[] axis, double err) {
        double wx = (rb >= 0 ? stB[6] : 0) - (ra >= 0 ? stA[6] : 0);
        double wy = (rb >= 0 ? stB[7] : 0) - (ra >= 0 ? stA[7] : 0);
        double wz = (rb >= 0 ? stB[8] : 0) - (ra >= 0 ? stA[8] : 0);
        double relW = wx * axis[0] + wy * axis[1] + wz * axis[2];
        double t = aligned(k, err) + alignD(k) * relW;
        turn(k, ra, rb, axis[0] * t, axis[1] * t, axis[2] * t);
    }

    static void drive(LegacyKernel k, int ra, int rb, double[] axis, double accel, double maxTorque) {
        double[] t = k.turn;
        if (accel == 0 || !k.pairInertia(ra, rb, axis[0] * accel, axis[1] * accel, axis[2] * accel, t)) return;
        double along = Math.abs(t[0] * axis[0] + t[1] * axis[1] + t[2] * axis[2]), s = along > maxTorque ? maxTorque / along : 1;
        torquePair(k, ra, rb, -t[0] * s, -t[1] * s, -t[2] * s);
    }

    public static abstract class Link {
        public RigidBox a, b;
        public RigidBox sa, sb;
        public final double[] wa = new double[3], wb = new double[3];
        public final double[] xwa = {1, 0, 0}, ywa = {0, 1, 0}, zwa = {0, 0, 1};
        public final double[] xwb = {1, 0, 0}, ywb = {0, 1, 0}, zwb = {0, 0, 1};
        public final double[] la = new double[3], lb = new double[3];
        public final double[] xa = {1, 0, 0}, ya = {0, 1, 0}, za = {0, 0, 1};
        public final double[] xb = {1, 0, 0}, yb = {0, 1, 0}, zb = {0, 0, 1};
        public boolean enabled = true;
        public double current;
        boolean stale;

        boolean outdated() { return sa != null && a != null && a.solverBody() != sa || sb != null && b != null && b.solverBody() != sb; }

        public boolean involves(RigidBox body) { return a == body || b == body || sa == body || sb == body; }

        public boolean sleepable;
        boolean driving() { return false; }

        void rebind() {
            RigidBox na = a == null ? null : a.solverBody(), nb = b == null ? null : b.solverBody();
            if (sa != null && sa != na) world(sa, la, xa, ya, za, wa, xwa, ywa, zwa);
            if (sb != null && sb != nb) world(sb, lb, xb, yb, zb, wb, xwb, ywb, zwb);
            bind();
        }

        private static void world(RigidBox s, double[] local, double[] lx, double[] ly, double[] lz, double[] position, double[] wx, double[] wy, double[] wz) {
            position[0] = s.position.x / STUD + s.axes[0].x * local[0] + s.axes[1].x * local[1] + s.axes[2].x * local[2];
            position[1] = s.position.y / STUD + s.axes[0].y * local[0] + s.axes[1].y * local[1] + s.axes[2].y * local[2];
            position[2] = s.position.z / STUD + s.axes[0].z * local[0] + s.axes[1].z * local[1] + s.axes[2].z * local[2];
            worldDir(s, lx, wx);
            worldDir(s, ly, wy);
            worldDir(s, lz, wz);
        }

        private static void worldDir(RigidBox s, double[] local, double[] out) {
            out[0] = s.axes[0].x * local[0] + s.axes[1].x * local[1] + s.axes[2].x * local[2];
            out[1] = s.axes[0].y * local[0] + s.axes[1].y * local[1] + s.axes[2].y * local[2];
            out[2] = s.axes[0].z * local[0] + s.axes[1].z * local[1] + s.axes[2].z * local[2];
        }

        public void bind() {
            sa = a == null ? null : a.solverBody();
            sb = b == null ? null : b.solverBody();
            if (sa != null) { local(sa, wa, la); localDir(sa, xwa, xa); localDir(sa, ywa, ya); localDir(sa, zwa, za); }
            if (sb != null) { local(sb, wb, lb); localDir(sb, xwb, xb); localDir(sb, ywb, yb); localDir(sb, zwb, zb); }
        }

        static void local(RigidBox s, double[] world, double[] out) {
            double px = world[0] - s.position.x / STUD, py = world[1] - s.position.y / STUD, pz = world[2] - s.position.z / STUD;
            out[0] = rotInv(s, px, py, pz, 0);
            out[1] = rotInv(s, px, py, pz, 1);
            out[2] = rotInv(s, px, py, pz, 2);
        }

        static double rotInv(RigidBox s, double x, double y, double z, int c) {
            return x * s.axes[c].x + y * s.axes[c].y + z * s.axes[c].z;
        }

        static void localDir(RigidBox s, double[] dir, double[] out) {
            out[0] = s.axes[0].x * dir[0] + s.axes[0].y * dir[1] + s.axes[0].z * dir[2];
            out[1] = s.axes[1].x * dir[0] + s.axes[1].y * dir[1] + s.axes[1].z * dir[2];
            out[2] = s.axes[2].x * dir[0] + s.axes[2].y * dir[1] + s.axes[2].z * dir[2];
        }

        public void solve(LegacyKernel k, int ra, int rb, double dt) {}
    }

    static void point(LegacyKernel k, RigidBox s, int slot, double[] l, double[] out) {
        if (slot >= 0) k.point(slot, l[0], l[1], l[2], out);
        else if (s != null) {
            out[0] = s.position.x / STUD + s.axes[0].x * l[0] + s.axes[1].x * l[1] + s.axes[2].x * l[2];
            out[1] = s.position.y / STUD + s.axes[0].y * l[0] + s.axes[1].y * l[1] + s.axes[2].y * l[2];
            out[2] = s.position.z / STUD + s.axes[0].z * l[0] + s.axes[1].z * l[1] + s.axes[2].z * l[2];
        }
    }

    static void axis(LegacyKernel k, RigidBox s, int slot, double[] l, double[] out) {
        if (slot >= 0) k.axis(slot, l[0], l[1], l[2], out);
        else if (s != null) {
            out[0] = s.axes[0].x * l[0] + s.axes[1].x * l[1] + s.axes[2].x * l[2];
            out[1] = s.axes[0].y * l[0] + s.axes[1].y * l[1] + s.axes[2].y * l[2];
            out[2] = s.axes[0].z * l[0] + s.axes[1].z * l[1] + s.axes[2].z * l[2];
        }
    }

    static void pointVel(LegacyKernel k, int slot, double[] st, double[] p, double[] out) {
        if (slot >= 0) {
            out[0] = st[3] + st[7] * (p[2] - st[2]) - st[8] * (p[1] - st[1]);
            out[1] = st[4] + st[8] * (p[0] - st[0]) - st[6] * (p[2] - st[2]);
            out[2] = st[5] + st[6] * (p[1] - st[1]) - st[7] * (p[0] - st[0]);
        } else out[0] = out[1] = out[2] = 0;
    }

    static double effMass(LegacyKernel k, int ra, int rb) {
        double i = (ra >= 0 ? k.invMassOf(ra) : 0) + (rb >= 0 ? k.invMassOf(rb) : 0);
        return i > 1e-12 ? 1 / i : 0;
    }

    static double effInertia(LegacyKernel k, int ra, int rb) {
        double i = (ra >= 0 ? k.invInertiaOf(ra) : 0) + (rb >= 0 ? k.invInertiaOf(rb) : 0);
        return i > 1e-9 ? 1 / i : 1;
    }

    static void force(LegacyKernel k, int slot, double x, double y, double z, double[] p) {
        if (slot >= 0) k.force(slot, x, y, z, p[0], p[1], p[2]);
    }

    static void pair(LegacyKernel k, int ra, int rb, double x, double y, double z, double[] pa, double[] pb) {
        if (ra >= 0) k.force(ra, x, y, z, pa[0], pa[1], pa[2]);
        if (rb >= 0) k.force(rb, -x, -y, -z, pb[0], pb[1], pb[2]);
    }

    static void torquePair(LegacyKernel k, int ra, int rb, double x, double y, double z) {
        if (ra >= 0) k.torque(ra, x, y, z);
        if (rb >= 0) k.torque(rb, -x, -y, -z);
    }

    static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }

    static double finite(double v) {
        if (v != v || v == Double.POSITIVE_INFINITY || v == Double.NEGATIVE_INFINITY) return 0;
        if (v > 1e8) return 1e8;
        if (v < -1e8) return -1e8;
        return v;
    }

    static void axes(LegacyKernel k, RigidBox s, int slot, double[] lx, double[] ly, double[] lz, double[][] out) {
        axis(k, s, slot, lx, out[0]);
        axis(k, s, slot, ly, out[1]);
        axis(k, s, slot, lz, out[2]);
    }

    static double twistAbout(double[] x, double[] yFrom, double[] yTo) {
        double cx = yFrom[1] * yTo[2] - yFrom[2] * yTo[1], cy = yFrom[2] * yTo[0] - yFrom[0] * yTo[2], cz = yFrom[0] * yTo[1] - yFrom[1] * yTo[0];
        return Math.atan2(cx * x[0] + cy * x[1] + cz * x[2], yFrom[0] * yTo[0] + yFrom[1] * yTo[1] + yFrom[2] * yTo[2]);
    }

    public static final class BallSocket extends Link {
        public boolean limits, twistLimits;
        public double upperAngle = Double.MAX_VALUE, twistLower = -Double.MAX_VALUE, twistUpper = Double.MAX_VALUE;
        public double restitution, maxFrictionTorque;
        final double[] pa = new double[3], pb = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double m = effMass(k, ra, rb);
            double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
            double lever = leverInverse(k, ra, rb, pa, pb), spring = held(stiff(K_POINT, lever, dt), lever, dt, ex, ey, ez);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), lever, dt);
            double fx = -spring * ex - c * (vb[0] - va[0]);
            double fy = -spring * ey - c * (vb[1] - va[1]);
            double fz = -spring * ez - c * (vb[2] - va[2]);
            if (rb >= 0) k.force(rb, fx, fy, fz, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, -fx, -fy, -fz, pa[0], pa[1], pa[2]);
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            if (limits) {
                double swing = Math.acos(clamp(fa[0][0] * fb[0][0] + fa[0][1] * fb[0][1] + fa[0][2] * fb[0][2], -1, 1));
                if (swing > upperAngle) alignTorque(k, ra, rb, stA, stB, fa[0], fb[0], swing - upperAngle);
            }
            if (twistLimits) {
                double twist = twistAbout(fa[0], fa[1], fb[1]);
                double v = twist > twistUpper ? twist - twistUpper : twist < twistLower ? twist - twistLower : 0;
                if (v != 0) axisTorque(k, ra, rb, stA, stB, fa[0], v);
            }
            if (maxFrictionTorque > 0 && ra >= 0 && rb >= 0) {
                double wx = stB[6] - stA[6], wy = stB[7] - stA[7], wz = stB[8] - stA[8];
                double w = Math.sqrt(wx * wx + wy * wy + wz * wz);
                if (w > 1e-6 && inertia(k, ra, rb, wx / dt, wy / dt, wz / dt, va)) {
                    double t = Math.sqrt(va[0] * va[0] + va[1] * va[1] + va[2] * va[2]), s = t > maxFrictionTorque ? maxFrictionTorque / t : 1;
                    torquePair(k, ra, rb, va[0] * s, va[1] * s, va[2] * s);
                }
            }
        }
    }

    public static final class Hinge extends Link {
        @Override boolean driving() { return actuator == 1 && angularVelocity != 0 && motorMaxTorque > 0; }
        public int actuator;
        public double angularVelocity, motorMaxTorque = Double.MAX_VALUE, motorMaxAcceleration = Double.MAX_VALUE;
        public double servoMaxTorque = Double.MAX_VALUE, targetAngle, angularSpeed = Double.MAX_VALUE;
        public boolean limits;
        public double lowerAngle = -Double.MAX_VALUE, upperAngle = Double.MAX_VALUE, restitution;
        public double responsiveness = 5;
        public boolean useResponsiveness, softlock;
        final double[] pa = new double[3], pb = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double m = effMass(k, ra, rb);
            double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
            double lever = leverInverse(k, ra, rb, pa, pb), spring = held(stiff(K_POINT, lever, dt), lever, dt, ex, ey, ez);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), lever, dt);
            if (rb >= 0) k.force(rb, -spring * ex - c * (vb[0] - va[0]), -spring * ey - c * (vb[1] - va[1]), -spring * ez - c * (vb[2] - va[2]), pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, spring * ex + c * (vb[0] - va[0]), spring * ey + c * (vb[1] - va[1]), spring * ez + c * (vb[2] - va[2]), pa[0], pa[1], pa[2]);
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            alignTorque(k, ra, rb, stA, stB, fa[0], fb[0], Math.acos(clamp(fa[0][0] * fb[0][0] + fa[0][1] * fb[0][1] + fa[0][2] * fb[0][2], -1, 1)) * 2);
            double angle = twistAbout(fa[0], fa[1], fb[1]);
            current = angle;
            double relW = (rb >= 0 ? stB[6] : 0) * fa[0][0] + (rb >= 0 ? stB[7] : 0) * fa[0][1] + (rb >= 0 ? stB[8] : 0) * fa[0][2]
                    - ((ra >= 0 ? stA[6] : 0) * fa[0][0] + (ra >= 0 ? stA[7] : 0) * fa[0][1] + (ra >= 0 ? stA[8] : 0) * fa[0][2]);
            if (actuator == 1) {
                drive(k, ra, rb, fa[0], clamp((angularVelocity - relW) * motorRate(k), -motorMaxAcceleration, motorMaxAcceleration), motorMaxTorque);
            } else if (actuator == 2) {
                double gain = useResponsiveness ? Math.max(responsiveness, 0.01) : 8;
                double desired = clamp((targetAngle - angle) * gain, -angularSpeed, angularSpeed);
                if (softlock && Math.abs(targetAngle - angle) < 0.02) desired = 0;
                drive(k, ra, rb, fa[0], (desired - relW) * motorRate(k), servoMaxTorque);
            }
            if (limits) {
                double v = angle > upperAngle ? angle - upperAngle : angle < lowerAngle ? angle - lowerAngle : 0;
                if (v != 0) {
                    axisTorque(k, ra, rb, stA, stB, fa[0], v);
                    if (restitution > 0) axisTorque(k, ra, rb, stA, stB, fa[0], v * restitution * 0.2);
                }
            }
        }
    }

    public static class Prismatic extends Link {
        @Override boolean driving() { return actuator == 1 && velocity != 0 && motorMaxForce > 0 || spinFree && angleActuator == 1 && angularVelocity != 0 && motorMaxTorque > 0; }
        public int actuator;
        public double velocity, motorMaxForce = Double.MAX_VALUE;
        public double speed = Double.MAX_VALUE, servoMaxForce = Double.MAX_VALUE, targetPosition;
        public boolean limits;
        public double lowerLimit = -Double.MAX_VALUE, upperLimit = Double.MAX_VALUE;
        public double linearResponsiveness;
        public boolean useLinearResponsiveness, softlock;
        public double linearMaxAcceleration = Double.MAX_VALUE, restitution;
        public boolean spinFree;
        public double angleResponsiveness, angularRestitution;
        public boolean useAngleResponsiveness, softlockAngle;
        public double angularVelocity, motorMaxTorque = Double.MAX_VALUE, motorMaxAcceleration = Double.MAX_VALUE;
        public double servoMaxTorque = Double.MAX_VALUE, targetAngle, angularSpeed = Double.MAX_VALUE;
        public double lowerAngle = -Double.MAX_VALUE, upperAngle = Double.MAX_VALUE;
        public boolean angleLimits;
        public int angleActuator;
        public double angleCurrent;
        public double inclination;
        final double[] pa = new double[3], pb = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];
        final double[] ax = new double[3];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            double m = effMass(k, ra, rb);
            double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
            ax[0] = fa[0][0]; ax[1] = fa[0][1]; ax[2] = fa[0][2];
            double d = ex * ax[0] + ey * ax[1] + ez * ax[2];
            double px = ex - ax[0] * d, py = ey - ax[1] * d, pz = ez - ax[2] * d;
            double rvx = vb[0] - va[0], rvy = vb[1] - va[1], rvz = vb[2] - va[2];
            double rva = rvx * ax[0] + rvy * ax[1] + rvz * ax[2];
            double pvx = rvx - ax[0] * rva, pvy = rvy - ax[1] * rva, pvz = rvz - ax[2] * rva;
            double lever = leverInverse(k, ra, rb, pa, pb), spring = held(stiff(K_POINT, lever, dt), lever, dt, px, py, pz);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), lever, dt);
            double axisInverse = alongInverse(k, ra, rb, pa, pb, ax[0], ax[1], ax[2]);
            double axisMass = axisInverse > 1e-12 ? 1 / axisInverse : 0;
            double fx = -spring * px - c * pvx, fy = -spring * py - c * pvy, fz = -spring * pz - c * pvz;
            if (rb >= 0) k.force(rb, fx, fy, fz, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, -fx, -fy, -fz, pa[0], pa[1], pa[2]);
            current = d;
            double along = 0;
            double gain = useLinearResponsiveness ? Math.max(linearResponsiveness, 0.01) : 8;
            if (actuator == 1) {
                double raw = (velocity - rva) * axisMass * motorRate(k);
                if (linearMaxAcceleration < Double.MAX_VALUE / 2) raw = clamp(raw, -linearMaxAcceleration * axisMass, linearMaxAcceleration * axisMass);
                along = clamp(raw, -motorMaxForce, motorMaxForce);
            } else if (actuator == 2) {
                double desired = clamp((targetPosition - d) * gain, -speed, speed);
                if (softlock && Math.abs(targetPosition - d) < 0.05) desired = 0;
                along = clamp((desired - rva) * axisMass * motorRate(k), -servoMaxForce, servoMaxForce);
            }
            if (limits) {
                double v = d > upperLimit ? d - upperLimit : d < lowerLimit ? d - lowerLimit : 0;
                if (v != 0) {
                    along -= held(stiff(K_POINT * 0.5, axisInverse, dt), axisInverse, dt, v, 0, 0) * v + damp(c, axisInverse, dt) * rva;
                    if (restitution > 0) along += -Math.signum(v) * Math.abs(rva) * axisMass * restitution;
                }
            }
            if (along != 0) {
                if (rb >= 0) k.force(rb, ax[0] * along, ax[1] * along, ax[2] * along, pb[0], pb[1], pb[2]);
                if (ra >= 0) k.force(ra, -ax[0] * along, -ax[1] * along, -ax[2] * along, pa[0], pa[1], pa[2]);
            }
            double cth = Math.cos(inclination), sth = Math.sin(inclination);
            if (cth != cth || sth != sth) { cth = 1; sth = 0; }
            double sx = fa[0][0] * cth + fa[1][0] * sth, sy = fa[0][1] * cth + fa[1][1] * sth, sz = fa[0][2] * cth + fa[1][2] * sth;
            double sl = Math.hypot(sx, Math.hypot(sy, sz));
            if (sl < 1e-8) { sx = fa[0][0]; sy = fa[0][1]; sz = fa[0][2]; }
            else { sx /= sl; sy /= sl; sz /= sl; }
            double[] spin = {sx, sy, sz};
            alignTorque(k, ra, rb, stA, stB, spin, fb[0], Math.acos(clamp(sx * fb[0][0] + sy * fb[0][1] + sz * fb[0][2], -1, 1)) * 2);
            if (!spinFree) alignTorque(k, ra, rb, stA, stB, fa[1], fb[1], Math.acos(clamp(fa[1][0] * fb[1][0] + fa[1][1] * fb[1][1] + fa[1][2] * fb[1][2], -1, 1)) * 2);
            double angle = twistAbout(spin, fa[1], fb[1]);
            angleCurrent = angle;
            double relW = (rb >= 0 ? stB[6] : 0) * sx + (rb >= 0 ? stB[7] : 0) * sy + (rb >= 0 ? stB[8] : 0) * sz
                    - ((ra >= 0 ? stA[6] : 0) * sx + (ra >= 0 ? stA[7] : 0) * sy + (ra >= 0 ? stA[8] : 0) * sz);
            if (spinFree && angleActuator == 1) {
                drive(k, ra, rb, spin, clamp((angularVelocity - relW) * motorRate(k), -motorMaxAcceleration, motorMaxAcceleration), motorMaxTorque);
            } else if (spinFree && angleActuator == 2) {
                double again = useAngleResponsiveness ? Math.max(angleResponsiveness, 0.01) : 8;
                double desired = clamp((targetAngle - angle) * again, -angularSpeed, angularSpeed);
                if (softlockAngle && Math.abs(targetAngle - angle) < 0.02) desired = 0;
                drive(k, ra, rb, spin, (desired - relW) * motorRate(k), servoMaxTorque);
            }
            if (angleLimits) {
                double v = angle > upperAngle ? angle - upperAngle : angle < lowerAngle ? angle - lowerAngle : 0;
                if (v != 0) {
                    axisTorque(k, ra, rb, stA, stB, spin, v);
                    if (angularRestitution > 0) axisTorque(k, ra, rb, stA, stB, spin, v * angularRestitution * 0.2);
                }
            }
        }
    }

    public static final class Distance extends Link {
        public double length = 5;
        public double stiffness = K_POINT, damping;
        public double maxForce = Double.MAX_VALUE;
        public boolean minOnly;
        public boolean compress = true;
        public boolean limits;
        public double minLength, maxLength = Double.MAX_VALUE;
        public double freeLength;
        public double restitution;
        final double[] pa = new double[3], pb = new double[3], va = new double[3], vb = new double[3];
        final double[] stA = new double[19], stB = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
            double d = Math.sqrt(ex * ex + ey * ey + ez * ez);
            current = d;
            if (d < 1e-6) return;
            double nx = ex / d, ny = ey / d, nz = ez / d;
            double rv = (vb[0] - va[0]) * nx + (vb[1] - va[1]) * ny + (vb[2] - va[2]) * nz;
            double f = 0;
            double err = d - length;
            double inverse = alongShared(k, ra, rb, pa, pb, nx, ny, nz);
            double bounce = restitution > 0 && minOnly && err > 0 && rv > 0 ? 40 * restitution : 0;
            double spring = held(stiff(stiffness, inverse, dt), inverse, dt, err, 0, 0), friction = damp(damping + bounce, inverse, dt);
            if (minOnly) {
                if (err > 0) f = spring * err + friction * rv;
            } else f = spring * err + friction * rv;
            if (f > maxForce) f = maxForce;
            if (f < -maxForce) f = -maxForce;
            if (limits) {
                double hard = stiff(K_POINT, inverse, dt);
                if (d < minLength) f -= held(hard, inverse, dt, minLength - d, 0, 0) * (minLength - d);
                if (d > maxLength) f += held(hard, inverse, dt, d - maxLength, 0, 0) * (d - maxLength);
            }
            if (rb >= 0) k.force(rb, -nx * f, -ny * f, -nz * f, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, nx * f, ny * f, nz * f, pa[0], pa[1], pa[2]);
        }
    }

    public static final class Rod extends Link {
        public double length = 5;
        public boolean limits;
        public double limitAngle = Double.MAX_VALUE;
        final Distance dist = new Distance();
        final double[] pa = new double[3], pb = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] stA = new double[19], stB = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            dist.a = a; dist.b = b; dist.sa = sa; dist.sb = sb;
            System.arraycopy(la, 0, dist.la, 0, 3); System.arraycopy(lb, 0, dist.lb, 0, 3);
            System.arraycopy(wa, 0, dist.wa, 0, 3); System.arraycopy(wb, 0, dist.wb, 0, 3);
            dist.length = length; dist.stiffness = K_POINT; dist.damping = 40;
            dist.solve(k, ra, rb, dt);
            current = dist.current;
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            if (limits) {
                double swing = Math.acos(clamp(fa[0][0] * fb[0][0] + fa[0][1] * fb[0][1] + fa[0][2] * fb[0][2], -1, 1));
                if (swing > limitAngle) alignTorque(k, ra, rb, stA, stB, fa[0], fb[0], swing - limitAngle);
            }
        }
    }

    public static final class AlignPosition extends Link {
        public boolean twoAttach;
        public final double[] target = new double[3];
        public double maxForce = Double.MAX_VALUE, maxVelocity = Double.MAX_VALUE, responsiveness = 15;
        public boolean rigid, atCenter, reactionForce, perAxis;
        public final double[] maxAxes = {10000, 10000, 10000};
        public int forceFrame;
        final double[] pa = new double[3], pb = new double[3], va = new double[3], vb = new double[3];
        final double[] stA = new double[19], stB = new double[19], inverse = new double[18];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            if (atCenter) { k.read(ra, stA); pa[0] = stA[0]; pa[1] = stA[1]; pa[2] = stA[2]; }
            else point(k, sa, ra, la, pa);
            double tx, ty, tz;
            if (twoAttach && sb != null) { point(k, sb, rb, lb, pb); tx = pb[0]; ty = pb[1]; tz = pb[2]; }
            else { tx = target[0]; ty = target[1]; tz = target[2]; }
            k.read(ra, stA);
            pointVel(k, ra, stA, pa, va);
            double w = rigid ? VEL_RATE * 4 : Math.max(responsiveness * 4, 10);
            double ex = tx - pa[0], ey = ty - pa[1], ez = tz - pa[2];
            double e = Math.sqrt(ex * ex + ey * ey + ez * ez);
            double cap = Math.min(maxVelocity, e * w);
            double ux = e > 1e-6 ? ex / e : 0, uy = e > 1e-6 ? ey / e : 0, uz = e > 1e-6 ? ez / e : 0;
            if (!k.pointMass(ra, pa[0], pa[1], pa[2], inverse)) return;
            double dx = ux * cap - va[0], dy = uy * cap - va[1], dz = uz * cap - va[2];
            double fx = w * (inverse[0] * dx + inverse[1] * dy + inverse[2] * dz), fy = w * (inverse[3] * dx + inverse[4] * dy + inverse[5] * dz), fz = w * (inverse[6] * dx + inverse[7] * dy + inverse[8] * dz);
            if (perAxis) {
                if (forceFrame != 0) {
                    double[][] fr = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
                    axes(k, forceFrame == 2 ? sb : sa, forceFrame == 2 ? rb : ra, forceFrame == 2 ? xb : xa, forceFrame == 2 ? yb : ya, forceFrame == 2 ? zb : za, fr);
                    double lx = fr[0][0] * fx + fr[0][1] * fy + fr[0][2] * fz;
                    double ly = fr[1][0] * fx + fr[1][1] * fy + fr[1][2] * fz;
                    double lz = fr[2][0] * fx + fr[2][1] * fy + fr[2][2] * fz;
                    lx = clamp(lx, -maxAxes[0], maxAxes[0]);
                    ly = clamp(ly, -maxAxes[1], maxAxes[1]);
                    lz = clamp(lz, -maxAxes[2], maxAxes[2]);
                    fx = fr[0][0] * lx + fr[1][0] * ly + fr[2][0] * lz;
                    fy = fr[0][1] * lx + fr[1][1] * ly + fr[2][1] * lz;
                    fz = fr[0][2] * lx + fr[1][2] * ly + fr[2][2] * lz;
                } else {
                    fx = clamp(fx, -maxAxes[0], maxAxes[0]);
                    fy = clamp(fy, -maxAxes[1], maxAxes[1]);
                    fz = clamp(fz, -maxAxes[2], maxAxes[2]);
                }
            } else {
                double f = Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (f > maxForce) { fx *= maxForce / f; fy *= maxForce / f; fz *= maxForce / f; }
            }
            if (atCenter) k.forceAtCenter(ra, fx, fy, fz); else k.force(ra, fx, fy, fz, pa[0], pa[1], pa[2]);
            if (reactionForce && twoAttach && rb >= 0) k.force(rb, -fx, -fy, -fz, pb[0], pb[1], pb[2]);
        }
    }

    public static final class AlignOrientation extends Link {
        public boolean twoAttach;
        public final double[] q = {0, 0, 0, 1};
        public double maxTorque = Double.MAX_VALUE, maxAngularVelocity = Double.MAX_VALUE, responsiveness = 15;
        public boolean rigid, primaryAxisOnly, reaction, lookAt;
        public String alignType = "AllAxes";
        public final double[] look = new double[3];
        public final double[] primary = {1, 0, 0}, secondary = {0, 1, 0};
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] gx = new double[3], gy = new double[3], gz = new double[3], pa = new double[3];
        final double[] stA = new double[19];

        static void mix(double[] x, double[] y, double[] z, double a, double b, double[] out) {
            out[0] = x[0] * a + y[0] * b;
            out[1] = x[1] * a + y[1] * b;
            out[2] = x[2] * a + y[2] * b;
        }

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            axes(k, sa, ra, xa, ya, za, fa);
            if (twoAttach && sb != null) axes(k, sb, rb, xb, yb, zb, fb); else {
                double qx = q[0], qy = q[1], qz = q[2], qw = q[3];
                fb[0][0] = 1 - 2 * (qy * qy + qz * qz); fb[0][1] = 2 * (qx * qy + qw * qz); fb[0][2] = 2 * (qx * qz - qw * qy);
                fb[1][0] = 2 * (qx * qy - qw * qz); fb[1][1] = 1 - 2 * (qx * qx + qz * qz); fb[1][2] = 2 * (qy * qz + qw * qx);
                fb[2][0] = 2 * (qx * qz + qw * qy); fb[2][1] = 2 * (qy * qz - qw * qx); fb[2][2] = 1 - 2 * (qx * qx + qy * qy);
            }
            if (twoAttach && sb != null) {
                System.arraycopy(fb[0], 0, gx, 0, 3);
                System.arraycopy(fb[1], 0, gy, 0, 3);
                System.arraycopy(fb[2], 0, gz, 0, 3);
            } else {
                mix(fb[0], fb[1], fb[2], primary[0], primary[1], gx);
                gx[0] += fb[2][0] * primary[2]; gx[1] += fb[2][1] * primary[2]; gx[2] += fb[2][2] * primary[2];
                mix(fb[0], fb[1], fb[2], secondary[0], secondary[1], gy);
                gy[0] += fb[2][0] * secondary[2]; gy[1] += fb[2][1] * secondary[2]; gy[2] += fb[2][2] * secondary[2];
                gz[0] = gx[1] * gy[2] - gx[2] * gy[1];
                gz[1] = gx[2] * gy[0] - gx[0] * gy[2];
                gz[2] = gx[0] * gy[1] - gx[1] * gy[0];
            }
            boolean lookMode = lookAt || (!twoAttach && "PrimaryAxisLookAt".equals(alignType));
            if (lookMode) {
                if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
                double dx = this.look[0] - pa[0], dy = this.look[1] - pa[1], dz = this.look[2] - pa[2];
                double n = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (n > 1e-6) { gx[0] = dx / n; gx[1] = dy / n; gx[2] = dz / n; }
            }
            double tx, ty, tz;
            if ("Perpendicular".equals(alignType) || "PrimaryAxisPerpendicular".equals(alignType)) {
                double dot = fa[0][0] * gx[0] + fa[0][1] * gx[1] + fa[0][2] * gx[2];
                tx = (fa[0][1] * gx[2] - fa[0][2] * gx[1]) * dot;
                ty = (fa[0][2] * gx[0] - fa[0][0] * gx[2]) * dot;
                tz = (fa[0][0] * gx[1] - fa[0][1] * gx[0]) * dot;
            } else if ("Parallel".equals(alignType) || "PrimaryAxisParallel".equals(alignType) || lookMode || primaryAxisOnly) {
                tx = fa[0][1] * gx[2] - fa[0][2] * gx[1];
                ty = fa[0][2] * gx[0] - fa[0][0] * gx[2];
                tz = fa[0][0] * gx[1] - fa[0][1] * gx[0];
            } else {
                tx = (fa[0][1] * gx[2] - fa[0][2] * gx[1]) + (fa[1][1] * gy[2] - fa[1][2] * gy[1]) + (fa[2][1] * gz[2] - fa[2][2] * gz[1]);
                ty = (fa[0][2] * gx[0] - fa[0][0] * gx[2]) + (fa[1][2] * gy[0] - fa[1][0] * gy[2]) + (fa[2][2] * gz[0] - fa[2][0] * gz[2]);
                tz = (fa[0][0] * gx[1] - fa[0][1] * gx[0]) + (fa[1][0] * gy[1] - fa[1][1] * gy[0]) + (fa[2][0] * gz[1] - fa[2][1] * gz[0]);
            }
            k.read(ra, stA);
            double w = Math.min(rigid ? VEL_RATE * 4 : Math.max(responsiveness * 4, 10), DAMP_LIMIT / dt);
            double e = Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (e < 1e-9) return;
            double cap = Math.min(maxAngularVelocity, e * w);
            double ux = tx / e, uy = ty / e, uz = tz / e;
            if (!inertia(k, ra, -1, w * (ux * cap - stA[6]), w * (uy * cap - stA[7]), w * (uz * cap - stA[8]), k.turn)) return;
            double ex = k.turn[0], ey = k.turn[1], ez = k.turn[2];
            double t = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (t > maxTorque) { ex *= maxTorque / t; ey *= maxTorque / t; ez *= maxTorque / t; }
            k.torque(ra, ex, ey, ez);
            if (reaction && rb >= 0) k.torque(rb, -ex, -ey, -ez);
        }
    }

    public static final class Velocity extends Link {
        @Override boolean driving() { return maxForce > 0 && (mode == 0 ? lineSpeed != 0 : vector[0] != 0 || vector[1] != 0 || vector[2] != 0); }
        public final double[] vector = new double[3];
        public final double[] lineDir = {1, 0, 0};
        public double lineSpeed;
        public int mode;
        public double maxForce = Double.MAX_VALUE;
        public int relativeTo;
        public boolean perAxis, planarLimit;
        public final double[] maxAxes = {1000, 1000, 1000};
        public final double[] planarMax = {1000, 1000};
        public final double[] tangent0 = {1, 0, 0}, tangent1 = {0, 1, 0};
        final double[] pa = new double[3], va = new double[3], stA = new double[19], inverse = new double[18];
        final double[][] fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            axesFrame(k, ra, rb, fa);
            double tx = fa[0][0] * vector[0] + fa[1][0] * vector[1] + fa[2][0] * vector[2];
            double ty = fa[0][1] * vector[0] + fa[1][1] * vector[1] + fa[2][1] * vector[2];
            double tz = fa[0][2] * vector[0] + fa[1][2] * vector[1] + fa[2][2] * vector[2];
            double lx = fa[0][0] * lineDir[0] + fa[1][0] * lineDir[1] + fa[2][0] * lineDir[2];
            double ly = fa[0][1] * lineDir[0] + fa[1][1] * lineDir[1] + fa[2][1] * lineDir[2];
            double lz = fa[0][2] * lineDir[0] + fa[1][2] * lineDir[1] + fa[2][2] * lineDir[2];
            k.read(ra, stA);
            point(k, sa, ra, la, pa);
            pointVel(k, ra, stA, pa, va);
            double fx, fy, fz;
            if (mode == 0) {
                double err = lineSpeed - (lx * va[0] + ly * va[1] + lz * va[2]);
                double along = k.alongInverse(ra, pa[0], pa[1], pa[2], lx, ly, lz);
                double m = along > 1e-12 ? 1 / along : 0;
                fx = lx * err * m * VEL_RATE; fy = ly * err * m * VEL_RATE; fz = lz * err * m * VEL_RATE;
            } else {
                if (!k.pointMass(ra, pa[0], pa[1], pa[2], inverse)) return;
                double dx = tx - va[0], dy = ty - va[1], dz = tz - va[2];
                if (perAxis) {
                    double ex = maxAxes[0] > 0 ? fa[0][0] * dx + fa[0][1] * dy + fa[0][2] * dz : 0;
                    double ey = maxAxes[1] > 0 ? fa[1][0] * dx + fa[1][1] * dy + fa[1][2] * dz : 0;
                    double ez = maxAxes[2] > 0 ? fa[2][0] * dx + fa[2][1] * dy + fa[2][2] * dz : 0;
                    dx = fa[0][0] * ex + fa[1][0] * ey + fa[2][0] * ez;
                    dy = fa[0][1] * ex + fa[1][1] * ey + fa[2][1] * ez;
                    dz = fa[0][2] * ex + fa[1][2] * ey + fa[2][2] * ez;
                }
                fx = VEL_RATE * (inverse[0] * dx + inverse[1] * dy + inverse[2] * dz);
                fy = VEL_RATE * (inverse[3] * dx + inverse[4] * dy + inverse[5] * dz);
                fz = VEL_RATE * (inverse[6] * dx + inverse[7] * dy + inverse[8] * dz);
            }
            if (perAxis) {
                double ax = fa[0][0] * fx + fa[0][1] * fy + fa[0][2] * fz;
                double ay = fa[1][0] * fx + fa[1][1] * fy + fa[1][2] * fz;
                double az = fa[2][0] * fx + fa[2][1] * fy + fa[2][2] * fz;
                ax = clamp(ax, -maxAxes[0], maxAxes[0]);
                ay = clamp(ay, -maxAxes[1], maxAxes[1]);
                az = clamp(az, -maxAxes[2], maxAxes[2]);
                fx = fa[0][0] * ax + fa[1][0] * ay + fa[2][0] * az;
                fy = fa[0][1] * ax + fa[1][1] * ay + fa[2][1] * az;
                fz = fa[0][2] * ax + fa[1][2] * ay + fa[2][2] * az;
            } else if (planarLimit && mode == 1) {
                double p0x = fa[0][0] * tangent0[0] + fa[1][0] * tangent0[1] + fa[2][0] * tangent0[2];
                double p0y = fa[0][1] * tangent0[0] + fa[1][1] * tangent0[1] + fa[2][1] * tangent0[2];
                double p0z = fa[0][2] * tangent0[0] + fa[1][2] * tangent0[1] + fa[2][2] * tangent0[2];
                double p1x = fa[0][0] * tangent1[0] + fa[1][0] * tangent1[1] + fa[2][0] * tangent1[2];
                double p1y = fa[0][1] * tangent1[0] + fa[1][1] * tangent1[1] + fa[2][1] * tangent1[2];
                double p1z = fa[0][2] * tangent1[0] + fa[1][2] * tangent1[1] + fa[2][2] * tangent1[2];
                double n0 = Math.hypot(p0x, Math.hypot(p0y, p0z)), n1 = Math.hypot(p1x, Math.hypot(p1y, p1z));
                if (n0 > 1e-8) { p0x /= n0; p0y /= n0; p0z /= n0; }
                if (n1 > 1e-8) { p1x /= n1; p1y /= n1; p1z /= n1; }
                double c0 = clamp(fx * p0x + fy * p0y + fz * p0z, -planarMax[0], planarMax[0]);
                double c1 = clamp(fx * p1x + fy * p1y + fz * p1z, -planarMax[1], planarMax[1]);
                fx = p0x * c0 + p1x * c1;
                fy = p0y * c0 + p1y * c1;
                fz = p0z * c0 + p1z * c1;
            } else {
                double f = Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (f > maxForce) { fx *= maxForce / f; fy *= maxForce / f; fz *= maxForce / f; }
            }
            k.force(ra, fx, fy, fz, pa[0], pa[1], pa[2]);
        }

        void axesFrame(LegacyKernel k, int ra, int rb, double[][] fa) {
            if (relativeTo == 0) { fa[0][0] = 1; fa[0][1] = 0; fa[0][2] = 0; fa[1][0] = 0; fa[1][1] = 1; fa[1][2] = 0; fa[2][0] = 0; fa[2][1] = 0; fa[2][2] = 1; return; }
            RigidBox s = relativeTo == 2 ? sb : sa;
            int slot = relativeTo == 2 ? rb : ra;
            double[] lx = relativeTo == 2 ? xb : xa, ly = relativeTo == 2 ? yb : ya, lz = relativeTo == 2 ? zb : za;
            axes(k, s, slot, lx, ly, lz, fa);
        }
    }

    public static final class AngularVelocity extends Link {
        @Override boolean driving() { return maxTorque > 0 && (vector[0] != 0 || vector[1] != 0 || vector[2] != 0); }
        public final double[] vector = new double[3];
        public double maxTorque = Double.MAX_VALUE;
        public int relativeTo;
        public boolean reactionTorque;
        final double[] stA = new double[19], stB = new double[19];
        final double[][] fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            double tx = vector[0], ty = vector[1], tz = vector[2];
            if (relativeTo != 0) {
                RigidBox s = relativeTo == 2 ? sb : sa;
                int slot = relativeTo == 2 ? rb : ra;
                double[] lx = relativeTo == 2 ? xb : xa, ly = relativeTo == 2 ? yb : ya, lz = relativeTo == 2 ? zb : za;
                axes(k, s, slot, lx, ly, lz, fa);
                tx = fa[0][0] * vector[0] + fa[1][0] * vector[1] + fa[2][0] * vector[2];
                ty = fa[0][1] * vector[0] + fa[1][1] * vector[1] + fa[2][1] * vector[2];
                tz = fa[0][2] * vector[0] + fa[1][2] * vector[1] + fa[2][2] * vector[2];
            }
            k.read(ra, stA);
            double wx = stA[6], wy = stA[7], wz = stA[8];
            if (relativeTo == 2 && rb >= 0) { k.read(rb, stB); wx = stA[6] - stB[6]; wy = stA[7] - stB[7]; wz = stA[8] - stB[8]; }
            if (!inertia(k, ra, -1, (tx - wx) * VEL_RATE, (ty - wy) * VEL_RATE, (tz - wz) * VEL_RATE, k.turn)) return;
            double ex = k.turn[0], ey = k.turn[1], ez = k.turn[2];
            double t = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (t > maxTorque) { ex *= maxTorque / t; ey *= maxTorque / t; ez *= maxTorque / t; }
            k.torque(ra, ex, ey, ez);
            if (reactionTorque && rb >= 0) k.torque(rb, -ex, -ey, -ez);
        }
    }

    public static final class ConstantForce extends Link {
        public final double[] vector = new double[3];
        public int relativeTo;
        public boolean atCenter;
        final double[] pa = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            double fx = vector[0], fy = vector[1], fz = vector[2];
            if (relativeTo != 0) {
                RigidBox s = relativeTo == 2 ? sb : sa;
                int slot = relativeTo == 2 ? rb : ra;
                double[] lx = relativeTo == 2 ? xb : xa, ly = relativeTo == 2 ? yb : ya, lz = relativeTo == 2 ? zb : za;
                axes(k, s, slot, lx, ly, lz, fa);
                double ox = fa[0][0] * vector[0] + fa[1][0] * vector[1] + fa[2][0] * vector[2];
                double oy = fa[0][1] * vector[0] + fa[1][1] * vector[1] + fa[2][1] * vector[2];
                double oz = fa[0][2] * vector[0] + fa[1][2] * vector[1] + fa[2][2] * vector[2];
                fx = ox; fy = oy; fz = oz;
            }
            if (atCenter) k.forceAtCenter(ra, fx, fy, fz);
            else { point(k, sa, ra, la, pa); k.force(ra, fx, fy, fz, pa[0], pa[1], pa[2]); }
        }
    }

    public static final class ConstantTorque extends Link {
        public final double[] vector = new double[3];
        public int relativeTo;
        final double[][] fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            double tx = vector[0], ty = vector[1], tz = vector[2];
            if (relativeTo != 0) {
                RigidBox s = relativeTo == 2 ? sb : sa;
                int slot = relativeTo == 2 ? rb : ra;
                double[] lx = relativeTo == 2 ? xb : xa, ly = relativeTo == 2 ? yb : ya, lz = relativeTo == 2 ? zb : za;
                axes(k, s, slot, lx, ly, lz, fa);
                double ox = fa[0][0] * vector[0] + fa[1][0] * vector[1] + fa[2][0] * vector[2];
                double oy = fa[0][1] * vector[0] + fa[1][1] * vector[1] + fa[2][1] * vector[2];
                double oz = fa[0][2] * vector[0] + fa[1][2] * vector[1] + fa[2][2] * vector[2];
                tx = ox; ty = oy; tz = oz;
            }
            k.torque(ra, tx, ty, tz);
        }
    }

    public static final class LineForce extends Link {
        @Override boolean driving() { return magnitude != 0; }
        public double magnitude;
        public double maxForce = Double.MAX_VALUE;
        public boolean inverseSquare, atCenter, reactionForce;
        final double[] pa = new double[3], pb = new double[3];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            double ex = pb[0] - pa[0], ey = pb[1] - pa[1], ez = pb[2] - pa[2];
            double d = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (d < 1e-6) return;
            double m = magnitude / (inverseSquare ? d * d : 1);
            m = clamp(m, -maxForce, maxForce);
            double fx = ex / d * m, fy = ey / d * m, fz = ez / d * m;
            if (ra >= 0) { if (atCenter) k.forceAtCenter(ra, fx, fy, fz); else k.force(ra, fx, fy, fz, pa[0], pa[1], pa[2]); }
            if (reactionForce && rb >= 0) k.force(rb, -fx, -fy, -fz, pb[0], pb[1], pb[2]);
        }
    }

    public static final class LegacyPosition extends Link {
        public final double[] target = new double[3];
        public final double[] maxForce = {1e9, 1e9, 1e9};
        public double p = 1000, d = 500;
        public boolean reached;
        public final double[] last = new double[3];
        final double[] stA = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            k.read(ra, stA);
            double ex = target[0] - stA[0], ey = target[1] - stA[1], ez = target[2] - stA[2];
            reached = ex * ex + ey * ey + ez * ez < 0.04;
            double spring = stiff(p, k.invMassOf(ra), dt), friction = damp(d, k.invMassOf(ra), dt);
            double fx = clamp(spring * ex - friction * stA[3], -maxForce[0], maxForce[0]);
            double fy = clamp(spring * ey - friction * stA[4], -maxForce[1], maxForce[1]);
            double fz = clamp(spring * ez - friction * stA[5], -maxForce[2], maxForce[2]);
            last[0] = fx;
            last[1] = fy;
            last[2] = fz;
            k.forceAtCenter(ra, fx, fy, fz);
        }
    }

    public static final class LegacyVelocity extends Link {
        public final double[] vector = new double[3];
        public final double[] maxForce = {1e9, 1e9, 1e9};
        final double[] stA = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            k.read(ra, stA);
            double m = k.invMassOf(ra) > 1e-12 ? 1 / k.invMassOf(ra) : 0;
            double fx = clamp((vector[0] - stA[3]) * m * VEL_RATE, -maxForce[0], maxForce[0]);
            double fy = clamp((vector[1] - stA[4]) * m * VEL_RATE, -maxForce[1], maxForce[1]);
            double fz = clamp((vector[2] - stA[5]) * m * VEL_RATE, -maxForce[2], maxForce[2]);
            k.forceAtCenter(ra, fx, fy, fz);
        }
    }

    public static final class LegacyGyro extends Link {
        public final double[] q = {0, 0, 0, 1};
        public final double[] maxTorque = {1e9, 1e9, 1e9};
        public double p = 3000, d = 500;
        final double[] stA = new double[19];
        final double[][] fb = {new double[3], new double[3], new double[3]}, fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            axes(k, sa, ra, xa, ya, za, fa);
            double qx = q[0], qy = q[1], qz = q[2], qw = q[3];
            fb[0][0] = 1 - 2 * (qy * qy + qz * qz); fb[0][1] = 2 * (qx * qy + qw * qz); fb[0][2] = 2 * (qx * qz - qw * qy);
            fb[1][0] = 2 * (qx * qy - qw * qz); fb[1][1] = 1 - 2 * (qx * qx + qz * qz); fb[1][2] = 2 * (qy * qz + qw * qx);
            fb[2][0] = 2 * (qx * qz + qw * qy); fb[2][1] = 2 * (qy * qz - qw * qx); fb[2][2] = 1 - 2 * (qx * qx + qy * qy);
            double tx = (fa[0][1] * fb[0][2] - fa[0][2] * fb[0][1]) + (fa[1][1] * fb[1][2] - fa[1][2] * fb[1][1]) + (fa[2][1] * fb[2][2] - fa[2][2] * fb[2][1]);
            double ty = (fa[0][2] * fb[0][0] - fa[0][0] * fb[0][2]) + (fa[1][2] * fb[1][0] - fa[1][0] * fb[1][2]) + (fa[2][2] * fb[2][0] - fa[2][0] * fb[2][2]);
            double tz = (fa[0][0] * fb[0][1] - fa[0][1] * fb[0][0]) + (fa[1][0] * fb[1][1] - fa[1][1] * fb[1][0]) + (fa[2][0] * fb[2][1] - fa[2][1] * fb[2][0]);
            k.read(ra, stA);
            double rate = Math.min(d, DAMP_LIMIT / dt);
            if (!inertia(k, ra, -1, p * tx - rate * stA[6], p * ty - rate * stA[7], p * tz - rate * stA[8], k.turn)) return;
            double gx = clamp(k.turn[0], -maxTorque[0], maxTorque[0]);
            double gy = clamp(k.turn[1], -maxTorque[1], maxTorque[1]);
            double gz = clamp(k.turn[2], -maxTorque[2], maxTorque[2]);
            k.torque(ra, gx, gy, gz);
        }
    }

    public static final class LegacyAngular extends Link {
        public final double[] vector = new double[3];
        public final double[] maxTorque = {1e9, 1e9, 1e9};
        public double p = 3000;
        final double[] stA = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            k.read(ra, stA);
            double rate = Math.min(p, DAMP_LIMIT / dt);
            if (!inertia(k, ra, -1, rate * (vector[0] - stA[6]), rate * (vector[1] - stA[7]), rate * (vector[2] - stA[8]), k.turn)) return;
            double tx = clamp(k.turn[0], -maxTorque[0], maxTorque[0]);
            double ty = clamp(k.turn[1], -maxTorque[1], maxTorque[1]);
            double tz = clamp(k.turn[2], -maxTorque[2], maxTorque[2]);
            k.torque(ra, tx, ty, tz);
        }
    }

    public static final class Rocket extends Link {
        public final double[] target = new double[3], offset = new double[3];
        public double maxSpeed = 8, maxThrust = 1000, maxTorque = 1000;
        public double thrustP = 1500, thrustD = 500, turnP = 3000, turnD = 500, cartoonFactor = 0.7, targetRadius = 5;
        public boolean firing, reached;
        final double[] stA = new double[19];
        final double[][] fa = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0 || !firing) return;
            k.read(ra, stA);
            double m = k.invMassOf(ra) > 1e-12 ? 1 / k.invMassOf(ra) : 0;
            double ex = target[0] + offset[0] - stA[0], ey = target[1] + offset[1] - stA[1], ez = target[2] + offset[2] - stA[2];
            double d = Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (d < targetRadius) { reached = true; firing = false; return; }
            double nx = ex / d, ny = ey / d, nz = ez / d;
            axes(k, sa, ra, xa, ya, za, fa);
            double look = fa[2][0] * nx + fa[2][1] * ny + fa[2][2] * nz;
            double align = cartoonFactor + (1 - cartoonFactor) * Math.max(0, look);
            double thrust = clamp(thrustP * d * 0.001 * maxSpeed - thrustD * (stA[3] * nx + stA[4] * ny + stA[5] * nz) * 0.001, 0, maxThrust) * align;
            double tvx = nx * maxSpeed, tvy = ny * maxSpeed, tvz = nz * maxSpeed;
            double fx = clamp(thrust * nx + m * VEL_RATE * (tvx - stA[3]) * 0.25, -maxThrust, maxThrust);
            double fy = clamp(thrust * ny + m * VEL_RATE * (tvy - stA[4]) * 0.25, -maxThrust, maxThrust);
            double fz = clamp(thrust * nz + m * VEL_RATE * (tvz - stA[5]) * 0.25, -maxThrust, maxThrust);
            k.forceAtCenter(ra, fx, fy, fz);
            double cx = fa[2][1] * nz - fa[2][2] * ny, cy = fa[2][2] * nx - fa[2][0] * nz, cz = fa[2][0] * ny - fa[2][1] * nx;
            double i = k.invInertiaOf(ra) > 1e-9 ? 1 / k.invInertiaOf(ra) : 1;
            double tx = clamp(turnP * cx * i * 0.001 - turnD * stA[6] * i * 0.01, -maxTorque, maxTorque);
            double ty = clamp(turnP * cy * i * 0.001 - turnD * stA[7] * i * 0.01, -maxTorque, maxTorque);
            double tz = clamp(turnP * cz * i * 0.001 - turnD * stA[8] * i * 0.01, -maxTorque, maxTorque);
            k.torque(ra, tx, ty, tz);
        }
    }

    public static final class RigidLock extends Link {
        final double[] pa = new double[3], pb = new double[3], va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double m = effMass(k, ra, rb);
            double lever = leverInverse(k, ra, rb, pa, pb), spring = held(stiff(K_POINT, lever, dt), lever, dt, pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2]);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), lever, dt);
            double fx = finite(-spring * (pb[0] - pa[0]) - c * (vb[0] - va[0]));
            double fy = finite(-spring * (pb[1] - pa[1]) - c * (vb[1] - va[1]));
            double fz = finite(-spring * (pb[2] - pa[2]) - c * (vb[2] - va[2]));
            if (rb >= 0) k.force(rb, fx, fy, fz, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, -fx, -fy, -fz, pa[0], pa[1], pa[2]);
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            double ie = effInertia(k, ra, rb);
            for (int i = 0; i < 3; i++) {
                double d = clamp(fa[i][0] * fb[i][0] + fa[i][1] * fb[i][1] + fa[i][2] * fb[i][2], -1, 1);
                alignTorque(k, ra, rb, stA, stB, fa[i], fb[i], Math.acos(d) * 4);
            }
        }
    }

    public static final class PlaneLock extends Link {
        final double[] pa = new double[3], pb = new double[3], va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];
        final double[] normal = new double[3];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (sa != null) axis(k, sa, ra, xa, normal); else { normal[0] = xwa[0]; normal[1] = xwa[1]; normal[2] = xwa[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double nlen = Math.hypot(normal[0], Math.hypot(normal[1], normal[2]));
            if (nlen < 1e-8) return;
            normal[0] /= nlen; normal[1] /= nlen; normal[2] /= nlen;
            double dist = (pb[0] - pa[0]) * normal[0] + (pb[1] - pa[1]) * normal[1] + (pb[2] - pa[2]) * normal[2];
            double rv = (vb[0] - va[0]) * normal[0] + (vb[1] - va[1]) * normal[1] + (vb[2] - va[2]) * normal[2];
            double m = effMass(k, ra, rb);
            double inverse = alongShared(k, ra, rb, pa, pb, normal[0], normal[1], normal[2]);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), inverse, dt);
            double f = finite(-held(stiff(K_POINT, inverse, dt), inverse, dt, dist, 0, 0) * dist - c * rv);
            if (rb >= 0) k.force(rb, normal[0] * f, normal[1] * f, normal[2] * f, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, -normal[0] * f, -normal[1] * f, -normal[2] * f, pa[0], pa[1], pa[2]);
            current = dist == dist ? dist : 0;
        }
    }

    public static final class TorsionSpring extends Link {
        public double stiffness = 100, damping = 0.01, maxTorque = Double.MAX_VALUE, maxAngle = Math.toRadians(45), restitution;
        public boolean limits;
        final double[] pa = new double[3], pb = new double[3];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};
        final double[] stA = new double[19], stB = new double[19];

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            double ax = fa[1][0], ay = fa[1][1], az = fa[1][2];
            double bx = fb[1][0], by = fb[1][1], bz = fb[1][2];
            double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
            double sin = Math.sqrt(cx * cx + cy * cy + cz * cz);
            double cos = clamp(ax * bx + ay * by + az * bz, -1, 1);
            double angle = Math.atan2(sin, cos);
            if (angle != angle) angle = 0;
            current = angle;
            double nx, ny, nz;
            if (sin < 1e-8) {
                if (cos > 0) return;
                nx = fa[0][0]; ny = fa[0][1]; nz = fa[0][2];
                double n = Math.hypot(nx, Math.hypot(ny, nz));
                if (n < 1e-8) { nx = 0; ny = 1; nz = 0; n = 1; }
                nx /= n; ny /= n; nz /= n;
            } else {
                nx = cx / sin; ny = cy / sin; nz = cz / sin;
            }
            double rel = ((rb >= 0 ? stB[6] : 0) - (ra >= 0 ? stA[6] : 0)) * nx
                + ((rb >= 0 ? stB[7] : 0) - (ra >= 0 ? stA[7] : 0)) * ny
                + ((rb >= 0 ? stB[8] : 0) - (ra >= 0 ? stA[8] : 0)) * nz;
            double t = stiffness * angle - damping * rel;
            if (limits && angle > maxAngle) {
                t += Math.max(stiffness, 1) * (angle - maxAngle);
                if (restitution > 0 && rel < 0) {
                    double ie = effInertia(k, ra, rb);
                    t += -rel * ie * (1 + restitution) / Math.max(dt, 1e-4);
                }
            }
            double cap = maxTorque > 0 && Double.isFinite(maxTorque) ? maxTorque : (maxTorque > 0 ? 1e12 : 0);
            t = finite(clamp(t, -cap, cap));
            torquePair(k, ra, rb, nx * t, ny * t, nz * t);
        }
    }

    public static final class UniversalJoint extends Link {
        public boolean limits;
        public double maxAngle = Math.toRadians(45), restitution;
        final double[] pa = new double[3], pb = new double[3], va = new double[3], vb = new double[3], stA = new double[19], stB = new double[19];
        final double[][] fa = {new double[3], new double[3], new double[3]}, fb = {new double[3], new double[3], new double[3]};

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (sa != null) point(k, sa, ra, la, pa); else { pa[0] = wa[0]; pa[1] = wa[1]; pa[2] = wa[2]; }
            if (sb != null) point(k, sb, rb, lb, pb); else { pb[0] = wb[0]; pb[1] = wb[1]; pb[2] = wb[2]; }
            if (ra >= 0) k.read(ra, stA);
            if (rb >= 0) k.read(rb, stB);
            pointVel(k, ra, stA, pa, va);
            pointVel(k, rb, stB, pb, vb);
            double m = effMass(k, ra, rb);
            double lever = leverInverse(k, ra, rb, pa, pb), spring = held(stiff(K_POINT, lever, dt), lever, dt, pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2]);
            double c = damp(0.9 * Math.sqrt(K_POINT * Math.max(m, 1e-6)), lever, dt);
            double fx = finite(-spring * (pb[0] - pa[0]) - c * (vb[0] - va[0]));
            double fy = finite(-spring * (pb[1] - pa[1]) - c * (vb[1] - va[1]));
            double fz = finite(-spring * (pb[2] - pa[2]) - c * (vb[2] - va[2]));
            if (rb >= 0) k.force(rb, fx, fy, fz, pb[0], pb[1], pb[2]);
            if (ra >= 0) k.force(ra, -fx, -fy, -fz, pa[0], pa[1], pa[2]);
            if (sa != null) axes(k, sa, ra, xa, ya, za, fa); else { fa[0] = xwa; fa[1] = ywa; fa[2] = zwa; }
            if (sb != null) axes(k, sb, rb, xb, yb, zb, fb); else { fb[0] = xwb; fb[1] = ywb; fb[2] = zwb; }
            double dot = clamp(fa[0][0] * fb[0][0] + fa[0][1] * fb[0][1] + fa[0][2] * fb[0][2], -1, 1);
            double ang = Math.acos(dot);
            if (ang != ang) ang = Math.PI / 2;
            double err = ang - Math.PI / 2;
            current = ang;
            double cx = fa[0][1] * fb[0][2] - fa[0][2] * fb[0][1];
            double cy = fa[0][2] * fb[0][0] - fa[0][0] * fb[0][2];
            double cz = fa[0][0] * fb[0][1] - fa[0][1] * fb[0][0];
            double cl = Math.hypot(cx, Math.hypot(cy, cz));
            double ie = effInertia(k, ra, rb);
            if (cl >= 1e-6) alignTorque(k, ra, rb, stA, stB, fa[0], fb[0], err);
            else {
                cx = fa[1][0]; cy = fa[1][1]; cz = fa[1][2];
                cl = Math.hypot(cx, Math.hypot(cy, cz));
                if (cl < 1e-6) { cx = 0; cy = 1; cz = 0; cl = 1; }
                double t = finite(ie * K_ANG * err);
                torquePair(k, ra, rb, cx / cl * t, cy / cl * t, cz / cl * t);
            }
            if (limits && Math.abs(err) > maxAngle) {
                double over = Math.abs(err) - maxAngle;
                double nx = cl < 1e-6 ? 0 : cx / cl, ny = cl < 1e-6 ? 1 : cy / cl, nz = cl < 1e-6 ? 0 : cz / cl;
                double rel = ((rb >= 0 ? stB[6] : 0) - (ra >= 0 ? stA[6] : 0)) * nx
                    + ((rb >= 0 ? stB[7] : 0) - (ra >= 0 ? stA[7] : 0)) * ny
                    + ((rb >= 0 ? stB[8] : 0) - (ra >= 0 ? stA[8] : 0)) * nz;
                double extra = ie * K_ANG * over * Math.signum(err);
                if (restitution > 0 && err * rel > 0) extra += rel * ie * (1 + restitution) / Math.max(dt, 1e-4);
                extra = finite(extra);
                torquePair(k, ra, rb, nx * extra, ny * extra, nz * extra);
            }
        }
    }

    public static final class ControllerDrive extends Link {
        public final double[] move = new double[3], face = {0, 0, 1}, up = {0, 1, 0}, kick = new double[3];
        public double speed = 16, turn = 8, maxForce = 1000, turnTorque = 1e4, groundOffset = 1, standForce = 1e4, standSpeed = 100;
        public double accelTime, decelTime, friction = 2, frictionWeight = 1, balanceSpeed = 100, balanceTorque = 1e4;
        public double pitchTorque = 1e4, rollTorque = 1e4, pitchFactor = 1, rollFactor = 1;
        public boolean ground, swim, climb, air = true, ladder = true, maintainLinear = true, maintainAngular = true, balanceRigid;
        public double floorY = Double.NaN;
        public double rampX, rampY, rampZ;
        final double[] stA = new double[19], look = new double[3], bup = new double[3], right = new double[3];

        static double toward(double a, double b, double step) {
            double d = b - a;
            if (Math.abs(d) <= step) return b;
            return a + Math.copySign(step, d);
        }

        public void approach(double tx, double ty, double tz, double dt, boolean yToo) {
            double have = Math.hypot(rampX, rampZ);
            double want = Math.hypot(tx, tz);
            double time = climb ? accelTime : (want + 1e-3 < have ? decelTime : accelTime);
            if (time > 1e-4) {
                double step = Math.max(speed, 1e-3) * Math.max(dt, 1e-4) / time;
                rampX = toward(rampX, tx, step);
                rampZ = toward(rampZ, tz, step);
                if (yToo) rampY = toward(rampY, ty, step);
            } else {
                rampX = tx;
                rampZ = tz;
                if (yToo) rampY = ty;
            }
        }

        @Override public void solve(LegacyKernel k, int ra, int rb, double dt) {
            if (ra < 0) return;
            k.read(ra, stA);
            double m = k.invMassOf(ra) > 1e-12 ? 1 / k.invMassOf(ra) : 0;
            if (climb && !ladder) return;
            double tx = move[0] * speed, ty = move[1] * speed, tz = move[2] * speed;
            boolean coast = air && !swim && !ground && maintainLinear && tx == 0 && ty == 0 && tz == 0;
            if (!coast) approach(tx, ty, tz, dt, swim || climb || (air && !ground));
            double cap = ground ? Math.max(0, friction * frictionWeight) * standForce * 0.5 : maxForce;
            if (swim) cap = 1e8;
            double ul = Math.hypot(up[0], Math.hypot(up[1], up[2]));
            double ux = ul < 1e-8 ? 0 : up[0] / ul, uy = ul < 1e-8 ? 1 : up[1] / ul, uz = ul < 1e-8 ? 0 : up[2] / ul;
            boolean flat = ux == 0 && uz == 0 && uy > 0;
            double fx = 0, fy = 0, fz = 0;
            if (!coast) {
                if (ground && !flat) {
                    double vdot = stA[3] * ux + stA[4] * uy + stA[5] * uz;
                    fx = clamp((rampX - (stA[3] - ux * vdot)) * m * VEL_RATE, -cap, cap);
                    fy = clamp((rampY - (stA[4] - uy * vdot)) * m * VEL_RATE, -cap, cap);
                    fz = clamp((rampZ - (stA[5] - uz * vdot)) * m * VEL_RATE, -cap, cap);
                } else {
                    fx = clamp((rampX - stA[3]) * m * VEL_RATE, -cap, cap);
                    fz = clamp((rampZ - stA[5]) * m * VEL_RATE, -cap, cap);
                    if (swim || climb || (air && !ground)) fy = clamp((rampY - stA[4]) * m * VEL_RATE, -cap, cap);
                }
            }
            if (ground && floorY == floorY) {
                if (flat) {
                    double err = floorY + groundOffset - stA[1];
                    double vy = clamp(err * standSpeed - stA[4] * 8, -standForce / Math.max(m, 1e-6), standForce / Math.max(m, 1e-6));
                    fy = clamp((vy - stA[4]) * m * VEL_RATE, -standForce, standForce);
                } else {
                    double along = stA[0] * ux + stA[1] * uy + stA[2] * uz;
                    double err = floorY + groundOffset - along;
                    double vAlong = stA[3] * ux + stA[4] * uy + stA[5] * uz;
                    double want = clamp(err * standSpeed - vAlong * 8, -standForce / Math.max(m, 1e-6), standForce / Math.max(m, 1e-6));
                    double fAlong = clamp((want - vAlong) * m * VEL_RATE, -standForce, standForce);
                    fx += ux * fAlong;
                    fy += uy * fAlong;
                    fz += uz * fAlong;
                }
            }
            if (kick[0] != 0 || kick[1] != 0 || kick[2] != 0) {
                double idt = 1 / Math.max(dt, 1e-4);
                fx += kick[0] * idt;
                fy += kick[1] * idt;
                fz += kick[2] * idt;
                kick[0] = kick[1] = kick[2] = 0;
            }
            fx = finite(fx);
            fy = finite(fy);
            fz = finite(fz);
            k.forceAtCenter(ra, fx, fy, fz);
            turnToward(k, ra);
        }

        void turnToward(LegacyKernel k, int ra) {
            double ul = Math.hypot(up[0], Math.hypot(up[1], up[2]));
            double ux = ul < 1e-8 ? 0 : up[0] / ul, uy = ul < 1e-8 ? 1 : up[1] / ul, uz = ul < 1e-8 ? 0 : up[2] / ul;
            k.axis(ra, 0, 0, -1, look);
            k.axis(ra, 0, 1, 0, bup);
            k.axis(ra, 1, 0, 0, right);
            double ie = k.invInertiaOf(ra) > 1e-9 ? 1 / k.invInertiaOf(ra) : 0;
            double ld = look[0] * ux + look[1] * uy + look[2] * uz;
            double fd = face[0] * ux + face[1] * uy + face[2] * uz;
            double lx = look[0] - ux * ld, ly = look[1] - uy * ld, lz = look[2] - uz * ld;
            double fx = face[0] - ux * fd, fy = face[1] - uy * fd, fz = face[2] - uz * fd;
            double ll = Math.hypot(lx, Math.hypot(ly, lz)), fl = Math.hypot(fx, Math.hypot(fy, fz));
            double rel = stA[6] * ux + stA[7] * uy + stA[8] * uz;
            if (ll > 1e-5 && fl > 1e-5 && turn > 0) {
                lx /= ll; ly /= ll; lz /= ll; fx /= fl; fy /= fl; fz /= fl;
                double cross = ux * (ly * fz - lz * fy) + uy * (lz * fx - lx * fz) + uz * (lx * fy - ly * fx);
                double ang = Math.atan2(cross, clamp(lx * fx + ly * fy + lz * fz, -1, 1));
                if (!(Math.abs(ang) < 0.02 && maintainAngular)) {
                    double want = Math.abs(ang) < 0.02 ? 0 : clamp(ang * 8, -turn, turn);
                    double tq = clamp((want - rel) * ie * VEL_RATE, -turnTorque, turnTorque);
                    k.torque(ra, ux * tq, uy * tq, uz * tq);
                }
            } else if (!maintainAngular) {
                double tq = clamp(-rel * ie * VEL_RATE, -turnTorque, turnTorque);
                k.torque(ra, ux * tq, uy * tq, uz * tq);
            }
            double cx = bup[1] * uz - bup[2] * uy, cy = bup[2] * ux - bup[0] * uz, cz = bup[0] * uy - bup[1] * ux;
            double cl = Math.hypot(cx, Math.hypot(cy, cz));
            if (cl > 1e-5 && balanceTorque > 0) {
                double err = Math.asin(clamp(cl, 0, 1));
                double wr = (stA[6] * cx + stA[7] * cy + stA[8] * cz) / cl;
                double bSpeed = balanceRigid ? 1e4 : Math.max(balanceSpeed, 0);
                double bTorque = balanceRigid ? 1e8 : balanceTorque;
                double want = clamp(err * bSpeed * 0.05, -bSpeed, bSpeed);
                double tq = clamp((want - wr) * ie * VEL_RATE, -bTorque, bTorque);
                k.torque(ra, cx / cl * tq, cy / cl * tq, cz / cl * tq);
            }
            if (swim) {
                double pitch = look[0] * ux + look[1] * uy + look[2] * uz;
                double pr = stA[6] * right[0] + stA[7] * right[1] + stA[8] * right[2];
                double pt = clamp((-pitch * pitchFactor * 4 - pr) * ie * VEL_RATE, -pitchTorque * Math.max(pitchFactor, 0), pitchTorque * Math.max(pitchFactor, 0));
                k.torque(ra, right[0] * pt, right[1] * pt, right[2] * pt);
                double rr = stA[6] * look[0] + stA[7] * look[1] + stA[8] * look[2];
                double rt = clamp(-rr * ie * VEL_RATE, -rollTorque * Math.max(rollFactor, 0), rollTorque * Math.max(rollFactor, 0));
                k.torque(ra, look[0] * rt, look[1] * rt, look[2] * rt);
            }
        }
    }
}
