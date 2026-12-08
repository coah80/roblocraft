package com.roblocraft.netown;

import org.joml.Quaternionf;

public final class PartSnapshotBuffer {
    private static final class Frame {
        double t, x, y, z, vx, vy, vz;
        final Quaternionf q = new Quaternionf();
        boolean sleeping;
        void set(double t, double x, double y, double z, Quaternionf q, double vx, double vy, double vz, boolean sleeping) {
            this.t = t; this.x = x; this.y = y; this.z = z; this.q.set(q); this.vx = vx; this.vy = vy; this.vz = vz; this.sleeping = sleeping;
        }
        void set(Frame f) { set(f.t, f.x, f.y, f.z, f.q, f.vx, f.vy, f.vz, f.sleeping); }
    }

    private final Frame[] frames = new Frame[NetOwn.BUFFER_MAX];
    private int first, count;
    private final Frame prev = new Frame();
    private boolean seeded, seedPending;
    private double averageInterval = .05, targetDelay = NetOwn.TARGET_DELAY_START;
    private double lastPush = Double.NaN;
    private final Quaternionf scratch = new Quaternionf();

    public double x, y, z;
    public final Quaternionf rotation = new Quaternionf();
    public boolean sleeping;


    public boolean empty() { return count == 0 && !seeded; }
    public boolean seeded() { return seeded; }

    public void clear() { first = count = 0; seeded = false; seedPending = false; lastPush = Double.NaN; }

    private Frame at(int i) {
        int slot = (first + i) % frames.length;
        Frame frame = frames[slot];
        return frame != null ? frame : (frames[slot] = new Frame());
    }

    public void push(double stamp, double now, double x, double y, double z, Quaternionf q, double vx, double vy, double vz, boolean sleeping) {
        double age = Math.min(Math.max(0, now - stamp) / 1000, NetOwn.MAX_DELAY);
        targetDelay += (age > targetDelay ? NetOwn.EMA_FAST : NetOwn.EMA) * (age - targetDelay);
        if (count > 0) {
            Frame last = at(count - 1);
            double delta = stamp - last.t;
            averageInterval += .1 * (Math.min(delta / 1000, 1) - averageInterval) * (delta > 0 ? 1 : 0);
            if (delta < 0) return;
            if (delta == 0) { last.set(stamp, x, y, z, q, vx, vy, vz, sleeping); return; }
        }
        if (count == frames.length) { first = (first + 1) % frames.length; count--; }
        at(count).set(stamp, x, y, z, q, vx, vy, vz, sleeping);
        count++;
        if (!seeded) { prev.set(at(0)); seeded = true; }
        else if (seedPending) { prev.t = stamp - 1000 * averageInterval; seedPending = false; }

        while (count > NetOwn.BUFFER_MIN && at(1).t <= prev.t) { first = (first + 1) % frames.length; count--; }
        lastPush = stamp;
    }

    public boolean sample(double now) {
        if (!seeded) return false;
        if (count == 0) { out(prev); return true; }
        double target = now - NetOwn.DELAY_FACTOR * (averageInterval + targetDelay) * 1000;
        if (target < prev.t) { out(prev); return true; }
        int upper = -1;
        for (int i = 0; i < count; i++) if (target < at(i).t) { upper = i; break; }
        if (upper < 0) {
            var last = at(count - 1);
            prev.set(last);
            if (last.sleeping) first = count = 0;
            out(prev);
            return true;
        }
        Frame next = at(upper);
        double span = next.t - prev.t;
        double alpha = span <= 0 ? 1 : (target - prev.t) / span;
        if (alpha >= 1) alpha = 1;
        double dx = next.x - prev.x, dy = next.y - prev.y, dz = next.z - prev.z;
        double speed = span > 0 ? Math.sqrt(dx * dx + dy * dy + dz * dz) / (span / 1000) : 0;
        double own = Math.sqrt(prev.vx * prev.vx + prev.vy * prev.vy + prev.vz * prev.vz);
        double nx, ny, nz;
        scratch.set(prev.q).slerp(next.q, (float) alpha);
        nx = prev.x + dx * alpha; ny = prev.y + dy * alpha; nz = prev.z + dz * alpha;
        if (speed > NetOwn.TELEPORT_SPEED && speed > own * NetOwn.TELEPORT_RATIO) {
            nx = next.x; ny = next.y; nz = next.z; scratch.set(next.q);
        } else if (upper > 0 && upper < count - 1) {

            Frame ahead = at(upper + 1), before = at(upper - 1);
            double a2 = (target - prev.t) / Math.max(1e-6, ahead.t - prev.t);
            double bx = prev.x + (ahead.x - prev.x) * a2, by = prev.y + (ahead.y - prev.y) * a2, bz = prev.z + (ahead.z - prev.z) * a2;
            double a3 = (target - before.t) / Math.max(1e-6, next.t - before.t);
            a3 = Math.max(0, Math.min(1, a3));
            nx += (bx - nx) * a3; ny += (by - ny) * a3; nz += (bz - nz) * a3;
        }
        prev.t = target; prev.x = nx; prev.y = ny; prev.z = nz; prev.q.set(scratch);
        prev.vx = next.vx; prev.vy = next.vy; prev.vz = next.vz; prev.sleeping = false;
        out(prev);
        return true;
    }

    private void out(Frame f) { x = f.x; y = f.y; z = f.z; rotation.set(f.q); sleeping = count == 0 && f.sleeping; }

    public void seed(double x, double y, double z, Quaternionf q) {
        clear();
        prev.set(0, x, y, z, q, 0, 0, 0, false);
        seeded = true;
        seedPending = true;
    }

    public double delaySeconds() { return NetOwn.DELAY_FACTOR * (averageInterval + targetDelay); }
    public double lastPush() { return lastPush; }
}
