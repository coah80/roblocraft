package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import java.util.ArrayList;
import java.util.LinkedHashSet;

final class TouchTracker {
    static final double BEGIN_MARGIN = 0.05;
    static final double END_MARGIN = 0.25;

    static final long MAX_WORK = 3_000_000L;

    final RbxEnv env;
    boolean warned;
    int sweepId;
    final LinkedHashSet<BasePart> parts = new LinkedHashSet<>();
    final LinkedHashSet<BasePart> seeds = new LinkedHashSet<>();
    final LinkedHashSet<BasePart> held = new LinkedHashSet<>();
    final LinkedHashSet<Seat> seats = new LinkedHashSet<>();
    int primeEpoch;

    TouchTracker(RbxEnv env) {
        this.env = env;
    }

    void membershipChanged(BasePart p, boolean inWorld) {
        if (inWorld) {
            parts.add(p);
            p.touchEpoch = primeEpoch;
            p.touchMoved = false;
            p.touchDirty = true;
            if (seedable(p)) seeds.add(p);
            if (!p.touching.isEmpty()) held.add(p);
            if (p instanceof Seat s) seats.add(s);
        } else {
            parts.remove(p);
            seeds.remove(p);
            held.remove(p);
            if (p instanceof Seat s) seats.remove(s);
            p.touchPrimed = false;
            p.touchMoved = false;
            p.touchDirty = false;
            p.touchWasListening = false;
        }
    }

    boolean primed(BasePart p) {
        return p.touchPrimed || p.touchEpoch < primeEpoch;
    }

    static boolean seedable(BasePart p) {
        return !p.anchored || p.characterOwner != null || p.eventIfExists("Touched") != null || p.eventIfExists("TouchEnded") != null || p.cls.name.equals("SpawnLocation");
    }

    void refresh(BasePart p) {
        if (!parts.contains(p)) return;
        if (seedable(p)) seeds.add(p);
        else seeds.remove(p);
    }

    static boolean teamChange(BasePart p) {
        return p.cls.name.equals("SpawnLocation") && p.allowTeamChangeOnTouch && p.spawnEnabled;
    }

    static boolean listening(BasePart p) {
        RbxSignal a = p.eventIfExists("Touched");
        RbxSignal b = p.eventIfExists("TouchEnded");
        return (a != null && a.hasListeners()) || (b != null && b.hasListeners()) || teamChange(p);
    }

    boolean simulated(BasePart p) {
        return p.characterOwner != null || !env.joints.grounded(p);
    }

    void warnOnce(String message) {
        if (warned) return;
        warned = true;
        env.output.warn(message, null);
    }

    void step() {
        if (seeds.isEmpty() && held.isEmpty()) return;
        ArrayList<BasePart> listeners = new ArrayList<>(), movers = new ArrayList<>(), dirty = new ArrayList<>(), holding = new ArrayList<>(held.size());
        boolean both = false;
        for (BasePart p : seeds) {
            if (p.destroyed() || !p.canTouch || p instanceof Terrain) continue;
            boolean listen = listening(p), moving = simulated(p);
            if (listen && !p.touchWasListening) p.touchDirty = true;
            p.touchWasListening = listen;
            if (listen) listeners.add(p);
            if (moving) movers.add(p);
            if (listen && moving) both = true;
            if (p.touchDirty && (listen || moving)) dirty.add(p);
        }
        for (BasePart p : held) if (!p.destroyed() && p.canTouch && !(p instanceof Terrain)) holding.add(p);
        if (listeners.isEmpty() && holding.isEmpty()) {
            for (BasePart p : dirty) p.touchDirty = false;
            return;
        }
        if (!listeners.isEmpty() && !movers.isEmpty() && !dirty.isEmpty()) {
            ArrayList<BasePart> chosen = dirty.size() <= Math.min(listeners.size(), movers.size()) ? dirty
                : listeners.size() <= movers.size() ? listeners : movers;
            sweep(chosen);
        }
        for (BasePart a : holding) {
            for (BasePart b : new ArrayList<>(a.touching)) {
                if (!parts.contains(b) || b.destroyed() || !b.canTouch) end(a, b);
            }
        }
        for (BasePart a : holding) {
            for (BasePart b : new ArrayList<>(a.touching)) {
                if ((a.touchDirty || b.touchDirty) && !aabb(a, b, END_MARGIN)) end(a, b);
            }
        }
        for (BasePart p : dirty) p.touchDirty = false;
        for (BasePart p : listeners) p.touchPrimed = true;
        for (BasePart p : movers) p.touchPrimed = true;
        for (BasePart p : holding) { p.touchPrimed = true; p.touchDirty = false; }
        if (both) primeEpoch++;
    }

    void sweep(ArrayList<BasePart> seeds) {
        long work = 0;
        boolean groups = env.collisionGroups.touchesUseGroups();
        double[] box = new double[6], other = new double[6];
        sweepId++;
        for (BasePart a : seeds) {
            bounds(a, box);
            boolean moving = simulated(a), heard = listening(a);
            double[] reach = {box[0] - END_MARGIN, box[1] - END_MARGIN, box[2] - END_MARGIN, box[3] + END_MARGIN, box[4] + END_MARGIN, box[5] + END_MARGIN};
            for (BasePart b : env.queries.candidates(reach)) {
                if (b == a || b.touchSweep == sweepId || !b.canTouch || b.destroyed()) continue;
                if (++work > MAX_WORK) {
                    warnOnce("Touched tracking is saturated: too many overlapping parts, some touches are skipped");
                    return;
                }
                bounds(b, other);
                if (box[3] < other[0] || other[3] < box[0] || box[4] < other[1] || other[4] < box[1] || box[5] < other[2] || other[5] < box[2]) continue;
                if (a.characterOwner != null && a.characterOwner == b.characterOwner) continue;
                if (!moving && !simulated(b)) continue;
                if (!heard && !listening(b)) continue;
                if (groups && !env.collisionGroups.collide(a.collisionGroup, b.collisionGroup)) continue;
                boolean already = a.touching.contains(b);
                boolean overlap = obbOverlap(a, b, already ? END_MARGIN : BEGIN_MARGIN);
                boolean moved = a.touchMoved || b.touchMoved;
                if (overlap && !already) begin(a, b, primed(a) && moved, primed(b) && moved);
                else if (!overlap && already) end(a, b);
            }
            a.touchSweep = sweepId;
        }
    }

    static void bounds(BasePart p, double[] out) {
        RbxCFrame c = p.cframe;
        double ex = Math.abs(c.r00) * p.sx / 2 + Math.abs(c.r01) * p.sy / 2 + Math.abs(c.r02) * p.sz / 2 + END_MARGIN;
        double ey = Math.abs(c.r10) * p.sx / 2 + Math.abs(c.r11) * p.sy / 2 + Math.abs(c.r12) * p.sz / 2 + END_MARGIN;
        double ez = Math.abs(c.r20) * p.sx / 2 + Math.abs(c.r21) * p.sy / 2 + Math.abs(c.r22) * p.sz / 2 + END_MARGIN;
        out[0] = c.x - ex;
        out[1] = c.y - ey;
        out[2] = c.z - ez;
        out[3] = c.x + ex;
        out[4] = c.y + ey;
        out[5] = c.z + ez;
    }

    void begin(BasePart a, BasePart b, boolean fireA, boolean fireB) {
        a.touching.add(b);
        b.touching.add(a);
        held.add(a);
        held.add(b);
        if (fireA && listening(a)) announce(a, b);
        if (fireB && listening(b)) announce(b, a);
    }

    void announce(BasePart p, BasePart other) {
        if (p.touchConfirmed.contains(other)) return;
        p.touchConfirmed.add(other);
        claimTeam(p, other);
        RbxSignal s = p.eventIfExists("Touched");
        if (s != null) s.fire(other);
    }

    void claimTeam(BasePart spawn, BasePart other) {
        if (!teamChange(spawn) || other.characterOwner == null) return;
        if (spawn.neutral) {
            other.characterOwner.assignNeutral(true);
            return;
        }
        Instance teams = env.game.findService("Teams");
        if (!(teams instanceof TeamsService svc)) return;
        Team match = svc.findColor(spawn.spawnTeamColor);
        if (match != null) other.characterOwner.assignTeam(match);
    }

    void end(BasePart a, BasePart b) {
        boolean was = a.touching.remove(b);
        b.touching.remove(a);
        if (a.touching.isEmpty()) held.remove(a);
        if (b.touching.isEmpty()) held.remove(b);
        if (!was) return;
        if (a.touchConfirmed.remove(b)) {
            RbxSignal sa = a.eventIfExists("TouchEnded");
            if (sa != null) sa.fire(b);
        }
        if (b.touchConfirmed.remove(a)) {
            RbxSignal sb = b.eventIfExists("TouchEnded");
            if (sb != null) sb.fire(a);
        }
    }

    static boolean aabb(BasePart a, BasePart b, double margin) {
        return obbOverlap(a, b, margin);
    }

    static boolean obbOverlap(BasePart a, BasePart b, double margin) {
        RbxCFrame A = a.cframe, B = b.cframe;
        double[][] ax = {{A.r00, A.r10, A.r20}, {A.r01, A.r11, A.r21}, {A.r02, A.r12, A.r22}};
        double[][] bx = {{B.r00, B.r10, B.r20}, {B.r01, B.r11, B.r21}, {B.r02, B.r12, B.r22}};
        double[] ea = {a.sx / 2 + margin, a.sy / 2 + margin, a.sz / 2 + margin};
        double[] eb = {b.sx / 2 + margin, b.sy / 2 + margin, b.sz / 2 + margin};
        double[] t = {B.x - A.x, B.y - A.y, B.z - A.z};
        ArrayList<double[]> axes = new ArrayList<>(15);
        for (int i = 0; i < 3; i++) axes.add(ax[i]);
        for (int i = 0; i < 3; i++) axes.add(bx[i]);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                double[] u = ax[i], v = bx[j];
                double[] c = {u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]};
                double len = Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]);
                if (len > 1e-6) axes.add(new double[] {c[0] / len, c[1] / len, c[2] / len});
            }
        }
        for (double[] L : axes) {
            double ra = 0, rb = 0;
            for (int i = 0; i < 3; i++) {
                ra += ea[i] * Math.abs(dot(ax[i], L));
                rb += eb[i] * Math.abs(dot(bx[i], L));
            }
            if (Math.abs(dot(t, L)) > ra + rb) return false;
        }
        return true;
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }
}
