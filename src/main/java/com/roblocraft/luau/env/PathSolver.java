package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxPathWaypoint;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

final class PathSolver {
    record Params(double radius, double height, boolean canJump, boolean canClimb, double spacing, Map<String, Double> costs) {}
    record Result(boolean ok, ArrayList<RbxPathWaypoint> waypoints) {}
    private record Snap(double x, double z, int cx, int cz, int k, float h, int flags) {}
    private record Custom(double fx, double fy, double fz, double tx, double ty, double tz, Snap to, String label, double mult) {}
    private record Open(Rec rec, double f, double g) implements Comparable<Open> {
        @Override public int compareTo(Open o) {
            int c = Double.compare(f, o.f);
            return c != 0 ? c : Double.compare(o.g, g);
        }
    }
    private record Scan(int cx, int cz, int k, float top) {}

    private static final class Rec {
        final long key;
        final int cx, cz, k, flags;
        final float h;
        double px, pz, g = Double.POSITIVE_INFINITY, hv, fixedY = Double.NaN;
        Rec parent;
        boolean closed, hard, linked;
        String linkAction, linkLabel;
        Rec(long key, int cx, int cz, int k, float h, int flags) {
            this.key = key;
            this.cx = cx;
            this.cz = cz;
            this.k = k;
            this.h = h;
            this.flags = flags;
            px = cx + .5;
            pz = cz + .5;
        }
    }

    private static final class V {
        double x, z, fixedY;
        float h;
        int flags;
        V(double x, double z, float h, int flags, double fixedY) {
            this.x = x;
            this.z = z;
            this.h = h;
            this.flags = flags;
            this.fixedY = fixedY;
        }
    }

    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, -1, 1, -1, 1, -1, 1};
    private static final boolean[] UP_LATTICE = new boolean[64], ACROSS_LATTICE = new boolean[64];
    private static final long PLAIN_BUDGET = 400_000, THETA_BUDGET = 120_000, STEP_LIMIT = 6_000_000;
    private static final double LINK_COST = 2.2, MAX_DROP = 105, INF = Double.POSITIVE_INFINITY, OFFSET_EXTRA = .5;
    private static final double TIE = 1e-8, TIE_ORDER = 1e-3, ZONE_DEFAULT = 2.2, MIN_HEADROOM = 3, BEND_REACH = .793;
    private static final int CORNER_REACH = 3, MAX_CORNERS = 48;
    private static final int OFF = 1 << 23, MAX_RISE = 6, MAX_GAP = 6, MAX_WALL_GAP = 4, PROJECT = 64, XZ_WEIGHT = 36, BIG_POLYGON = 48, MIN_BIG_RUN = 7, DENSE_DROP = 40;
    static {
        for (int v : new int[] {22, 24, 26, 29, 31, 34, 37}) UP_LATTICE[v] = true;
        for (int v : new int[] {19, 24, 28, 33, 38, 42}) ACROSS_LATTICE[v] = true;
    }

    private final PathGrid grid;
    private final Params params;
    private final double height, headroom;
    private double tieX, tieZ;
    private double[] zoneMults = new double[32];
    private final double hScale, jumpMult, climbMult;
    private final boolean jump, climb;
    private final HashMap<Long, Rec> map = new HashMap<>();
    private final PriorityQueue<Open> open = new PriorityQueue<>();
    private final HashMap<Long, List<Custom>> customs = new HashMap<>();
    private double[] mults = new double[32];
    private double gx, gz;
    private Snap startSnap, goalSnap;
    private PathGrid.Tile cacheTile;
    private int cacheX = Integer.MIN_VALUE, cacheZ = Integer.MIN_VALUE;
    private long steps;
    private boolean aborted;
    private float lastH, enterH;
    private int lastFlags, enterFlags;
    private double enterMult;

    PathSolver(PathGrid grid, Params params) {
        this.grid = grid;
        this.params = params;
        height = params.height();
        headroom = Math.max(height, MIN_HEADROOM);
        double lowest = 1;
        for (double v : params.costs().values()) lowest = Math.min(lowest, Math.max(v, 1e-3));
        hScale = lowest * (1 - 1e-7);
        jumpMult = cost("Jump");
        climbMult = cost("Climb");
        jump = params.canJump() && jumpMult != INF;
        climb = params.canClimb() && climbMult != INF;
    }

    private double cost(String label) {
        Double v = params.costs().get(label);
        if (v == null) return 1;
        if (v >= 1e9) return INF;
        return v > 1 ? 2 * v - 1 : Math.max(v, 1e-3);
    }

    private double mult(int id) {
        if (id >= mults.length) mults = java.util.Arrays.copyOf(mults, Math.max(mults.length * 2, id + 1));
        double m = mults[id];
        if (m == 0) m = mults[id] = cost(grid.labels.get(id));
        return m;
    }

    private double zoneMult(int id) {
        if (id >= zoneMults.length) zoneMults = java.util.Arrays.copyOf(zoneMults, Math.max(zoneMults.length * 2, id + 1));
        double m = zoneMults[id];
        if (m != 0) return m;
        String label = grid.labels.get(id);
        return zoneMults[id] = params.costs().containsKey(label) ? cost(label) : ZONE_DEFAULT;
    }

    private double costOf(PathGrid.Tile t, int k) {
        if (t.zone[k] != 0) return zoneMult(t.zone[k]);
        return params.costs().isEmpty() ? 1 : mult(t.label[k]);
    }

    private static double tent(double v) {
        double m = Math.abs(v) % 64;
        return Math.min(m, 64 - m);
    }

    private static double tentArea(double v) {
        double a = Math.abs(v), r = a % 64, area = 1024 * Math.floor(a / 64) + (r <= 32 ? r * r / 2 : 512 + 64 * (r - 32) - (r * r - 1024) / 2);
        return v < 0 ? -area : area;
    }

    private static double tentMean(double a, double b) {
        return Math.abs(b - a) < 1e-9 ? tent((a + b) / 2) : (tentArea(b) - tentArea(a)) / (b - a);
    }

    private double tied(double cost, double ax, double az, double bx, double bz) {
        double order = 2 * ((ax + bx) / 2 - tieX) + (az + bz) / 2 - tieZ;
        return cost * (1 + TIE * (tentMean(ax, bx) + tentMean(az, bz) + TIE_ORDER * order));
    }

    private double bend(Rec s, double nx, double nz) {
        Rec a = s.parent;
        double l1 = Math.hypot(s.px - a.px, s.pz - a.pz), l2 = Math.hypot(nx - s.px, nz - s.pz);
        if (l1 < 1e-9 || l2 < 1e-9) return 0;
        return BEND_REACH * Math.hypot((s.px - a.px) / l1 - (nx - s.px) / l2, (s.pz - a.pz) / l1 - (nz - s.pz) / l2);
    }

    private PathGrid.Tile tile(int cx, int cz) {
        int tx = cx >> 6, tz = cz >> 6;
        if (tx != cacheX || tz != cacheZ || cacheTile == null) {
            cacheTile = grid.tile(tx, tz);
            cacheX = tx;
            cacheZ = tz;
        }
        return cacheTile;
    }

    private static int column(int cx, int cz) {
        return (cx & 63) | (cz & 63) << 6;
    }

    private static long nodeKey(int cx, int cz, int k) {
        return (long) (cx + OFF) << 36 | (long) (cz + OFF) << 12 | k;
    }

    private static int ceil(float h) {
        return (int) Math.ceil(h - 1e-3f);
    }

    private static boolean step(float ah, int af, float bh, int bf, double len) {
        if (((af | bf) & PathGrid.SLOPE) != 0) return Math.abs(ah - bh) <= Math.max(1, 1.05 * len);
        return Math.abs(ceil(ah) - ceil(bh)) <= 1;
    }

    private static float ceilingOf(PathGrid.Tile t, int i, int k) {
        return k + 1 < t.off[i + 1] ? t.lo[k + 1] : Float.MAX_VALUE;
    }

    private boolean walkable(PathGrid.Tile t, int i, int k) {
        return (t.flags[k] & PathGrid.WALK) != 0 && ceilingOf(t, i, k) - t.hi[k] >= headroom - 1e-3;
    }

    private int near(int cx, int cz, float h, int flags, double len) {
        PathGrid.Tile t = tile(cx, cz);
        int i = column(cx, cz), best = -1;
        float bestD = Float.MAX_VALUE;
        for (int k = t.off[i]; k < t.off[i + 1]; k++) {
            if (!walkable(t, i, k) || !step(h, flags, t.hi[k], t.flags[k], len)) continue;
            float d = Math.abs(t.hi[k] - h);
            if (d < bestD) {
                bestD = d;
                best = k;
            }
        }
        return best;
    }

    private Snap project(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || Math.abs(x) > 1e7 || Math.abs(z) > 1e7) return null;
        int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
        Snap best = null;
        double bestD = INF;
        for (int r = 0; r <= PROJECT; r++) {
            if (best != null && XZ_WEIGHT * (r - 1) * (r - 1) > bestD) break;
            for (int dz = -r; dz <= r; dz++) {
                int stride = Math.abs(dz) == r || r == 0 ? 1 : 2 * r;
                for (int dx = -r; dx <= r; dx += stride) {
                    int ccx = cx + dx, ccz = cz + dz;
                    PathGrid.Tile t = tile(ccx, ccz);
                    int i = column(ccx, ccz);
                    for (int k = t.off[i]; k < t.off[i + 1]; k++) {
                        if (!walkable(t, i, k)) continue;
                        double dy = t.hi[k] - y;
                        if (Math.abs(dy) > PROJECT) continue;
                        double qx = Math.max(ccx, Math.min(ccx + 1, x)), qz = Math.max(ccz, Math.min(ccz + 1, z));
                        double d = XZ_WEIGHT * ((qx - x) * (qx - x) + (qz - z) * (qz - z)) + dy * dy;
                        if (d < bestD) {
                            bestD = d;
                            best = new Snap(qx, qz, ccx, ccz, k, t.hi[k], t.flags[k]);
                        }
                    }
                }
            }
        }
        return best;
    }

    Result solve(LuaVector from, LuaVector to) {
        if (params.radius() < 0 || params.height() < 0) return new Result(false, new ArrayList<>());
        startSnap = project(from.x, from.y, from.z);
        goalSnap = project(to.x, to.y, to.z);
        if (startSnap == null || goalSnap == null) return new Result(false, new ArrayList<>());
        if (Math.abs(startSnap.x - goalSnap.x) < 1e-4 && Math.abs(startSnap.z - goalSnap.z) < 1e-4 && startSnap.k == goalSnap.k) return new Result(false, new ArrayList<>());
        gx = goalSnap.x;
        gz = goalSnap.z;
        tieX = (startSnap.x + gx) / 2;
        tieZ = (startSnap.z + gz) / 2;
        prepareCustoms();
        Rec plain = search(false, INF, PLAIN_BUDGET);
        if (plain == null) return new Result(false, new ArrayList<>());
        aborted = false;
        steps = 0;
        Rec best = search(true, plain.g * 1.1 + 16, THETA_BUDGET);
        steps = 0;
        return new Result(true, build(best == null ? plain : best));
    }

    private void prepareCustoms() {
        for (Instance link : grid.links) {
            if (link.destroyed() || link.parent() == null) continue;
            FxInstance a = attachment(link, "Attachment0"), b = attachment(link, "Attachment1");
            if (a == null || b == null) continue;
            String label = PathGrid.text(link, "Label");
            double m = label.isEmpty() ? 1 : cost(label);
            if (m == INF) continue;
            RbxCFrame p = a.worldFrame(), q = b.worldFrame();
            addCustom(p, q, label, m);
            if (PathGrid.flag(link, "IsBidirectional")) addCustom(q, p, label, m);
        }
    }

    private static FxInstance attachment(Instance link, String property) {
        Object raw = PlaceApis.raw(link.env, link, property);
        Instance i = raw instanceof Instance x ? x : raw == null ? null : Instance.from(raw);
        return i instanceof FxInstance f && f.isA("Attachment") && !f.destroyed() ? f : null;
    }

    private void addCustom(RbxCFrame p, RbxCFrame q, String label, double m) {
        Snap from = project(p.x, p.y, p.z), to = project(q.x, q.y, q.z);
        if (from == null || to == null) return;
        customs.computeIfAbsent(nodeKey(from.cx, from.cz, from.k), k -> new ArrayList<>()).add(new Custom(p.x, p.y, p.z, q.x, q.y, q.z, to, label, m));
    }

    private Rec search(boolean theta, double bound, long budget) {
        map.clear();
        open.clear();
        Rec first = new Rec(nodeKey(startSnap.cx, startSnap.cz, startSnap.k), startSnap.cx, startSnap.cz, startSnap.k, startSnap.h, startSnap.flags);
        first.px = startSnap.x;
        first.pz = startSnap.z;
        first.hard = true;
        first.g = 0;
        first.hv = heuristic(first.px, first.pz);
        map.put(first.key, first);
        push(first);
        long expanded = 0;
        while (!open.isEmpty()) {
            Open o = open.poll();
            Rec s = o.rec;
            if (s.closed || o.g > s.g + 1e-9) continue;
            s.closed = true;
            if (s.cx == goalSnap.cx && s.cz == goalSnap.cz && s.k == goalSnap.k) return s;
            if (++expanded > budget || aborted) return null;
            expand(s, theta, bound);
            if (aborted) return null;
        }
        return null;
    }

    private void push(Rec r) {
        open.add(new Open(r, r.g + r.hv, r.g));
    }

    private double heuristic(double x, double z) {
        return Math.hypot(gx - x, gz - z) * hScale;
    }

    private void shortcut(Rec s, double bound) {
        long key = nodeKey(goalSnap.cx, goalSnap.cz, goalSnap.k);
        Rec n = map.get(key);
        if (n == null) {
            n = new Rec(key, goalSnap.cx, goalSnap.cz, goalSnap.k, goalSnap.h, goalSnap.flags);
            n.px = gx;
            n.pz = gz;
            n.hv = 0;
            map.put(key, n);
        }
        if (n.closed) return;
        Rec a = s.parent;
        double c = line(a.px, a.pz, a.h, a.flags, gx, gz);
        if (c < 0 || Math.abs(lastH - n.h) > 1.5) return;
        double g = a.g + c + (!a.hard && a.parent != null ? bend(a, gx, gz) : 0);
        if (g >= n.g || g > bound) return;
        n.g = g;
        n.parent = a;
        n.linked = false;
        push(n);
    }

    private void expand(Rec s, boolean theta, double bound) {
        if (theta && !s.hard && s.parent != null && Math.abs(s.px - gx) <= 3 && Math.abs(s.pz - gz) <= 3) shortcut(s, bound);
        for (int d = 0; d < 8; d++) {
            int nx = s.cx + DX[d], nz = s.cz + DZ[d];
            double len = d < 4 ? 1 : Math.sqrt(2);
            PathGrid.Tile t = tile(nx, nz);
            int i = column(nx, nz);
            int a = t.off[i], b = t.off[i + 1];
            if (a == b) continue;
            for (int k = a; k < b; k++) {
                if (!walkable(t, i, k) || !step(s.h, s.flags, t.hi[k], t.flags[k], len)) continue;
                if (d >= 4 && (near(s.cx + DX[d], s.cz, s.h, s.flags, 1) < 0 || near(s.cx, s.cz + DZ[d], s.h, s.flags, 1) < 0)) continue;
                t = tile(nx, nz);
                double m = costOf(t, k);
                if (m == INF) continue;
                relax(s, nx, nz, k, t, m, theta, bound);
                t = tile(nx, nz);
            }
        }
        if (jump || climb) links(s, theta, bound);
        if (!customs.isEmpty()) {
            List<Custom> list = customs.get(s.key & (-1L >>> 4));
            if (list != null) {
                int index = 0;
                for (Custom c : list) {
                    double len = Math.sqrt((c.tx - c.fx) * (c.tx - c.fx) + (c.ty - c.fy) * (c.ty - c.fy) + (c.tz - c.fz) * (c.tz - c.fz));
                    long key = nodeKey(c.to.cx, c.to.cz, c.to.k) ^ 1L << 63 ^ (long) (index++ & 7) << 60;
                    addLink(s, c.fx, c.fz, c.to.cx, c.to.cz, c.to.k, tile(c.to.cx, c.to.cz), c.tx, c.tz, len * c.mult, "Custom", c.label, key, c.fy, c.ty, theta, bound);
                }
            }
        }
    }

    private void relax(Rec s, int nx, int nz, int k, PathGrid.Tile t, double m, boolean theta, double bound) {
        long key = nodeKey(nx, nz, k);
        Rec n = map.get(key);
        if (n == null) {
            n = new Rec(key, nx, nz, k, t.hi[k], t.flags[k]);
            if (nx == goalSnap.cx && nz == goalSnap.cz && k == goalSnap.k) {
                n.px = gx;
                n.pz = gz;
            }
            n.hv = heuristic(n.px, n.pz);
            map.put(key, n);
        }
        if (n.closed) return;
        if (theta && !s.hard && s.parent != null) {
            Rec a = s.parent;
            if (a.g + Math.hypot(n.px - a.px, n.pz - a.pz) * hScale < n.g) {
                double c = line(a.px, a.pz, a.h, a.flags, n.px, n.pz);
                double turn = c >= 0 && !a.hard && a.parent != null ? bend(a, n.px, n.pz) : 0;
                if (c >= 0 && Math.abs(lastH - n.h) <= 1.5 && a.g + c + turn < n.g) {
                    if (a.g + c + turn + n.hv > bound) return;
                    n.g = a.g + c + turn;
                    n.parent = a;
                    n.linked = false;
                    push(n);
                    return;
                }
            }
        }
        double g = s.g + tied(Math.hypot(n.px - s.px, n.pz - s.pz) * m, s.px, s.pz, n.px, n.pz);
        if (theta && !s.hard && s.parent != null) g += bend(s, n.px, n.pz);
        if (g >= n.g || g + n.hv > bound) return;
        n.g = g;
        n.parent = s;
        n.linked = false;
        push(n);
    }

    private void links(Rec s, boolean theta, double bound) {
        for (int d = 0; d < 4; d++) {
            int dx = DX[d], dz = DZ[d], nx = s.cx + dx, nz = s.cz + dz;
            int nk = near(nx, nz, s.h, s.flags, 1);
            double qx = dx > 0 ? s.cx : dx < 0 ? s.cx + 1 : s.cx + .5, qz = dz > 0 ? s.cz : dz < 0 ? s.cz + 1 : s.cz + .5;
            if (nk < 0) {
                if (jump) drop(s, d, qx, qz, theta, bound);
                if (near(s.cx - dx, s.cz - dz, s.h, s.flags, 1) < 0) {
                    PathGrid.Tile own = tile(s.cx, s.cz);
                    forward(s, s.cx, s.cz, s.h, ceilingOf(own, column(s.cx, s.cz), s.k), d, qx, qz, theta, bound);
                }
            } else {
                PathGrid.Tile t = tile(nx, nz);
                int i = column(nx, nz);
                float h2 = t.hi[nk];
                int f2 = t.flags[nk];
                float up = ceilingOf(t, i, nk);
                if (near(nx + dx, nz + dz, h2, f2, 1) < 0) forward(s, nx, nz, h2, up, d, qx, qz, theta, bound);
            }
        }
    }

    private void drop(Rec s, int d, double qx, double qz, boolean theta, double bound) {
        int dx = DX[d], dz = DZ[d], nx = s.cx + dx, nz = s.cz + dz;
        PathGrid.Tile t = tile(nx, nz);
        int i = column(nx, nz), ch = ceil(s.h), best = -1;
        for (int k = t.off[i + 1] - 1; k >= t.off[i]; k--) {
            if (t.lo[k] >= s.h + height) continue;
            if (ceil(t.hi[k]) >= ch - 1) return;
            if (!walkable(t, i, k)) return;
            best = k;
            break;
        }
        if (best < 0 || s.h - t.hi[best] > MAX_DROP || !dropAllowed(s.cx, s.cz, s.h, d)) return;
        float top = t.hi[best];
        int flags = t.flags[best];
        int fx = nx, fz = nz, fk = best;
        int k2 = near(nx + dx, nz + dz, top, flags, 1);
        if (k2 >= 0) {
            fx = nx + dx;
            fz = nz + dz;
            fk = k2;
        }
        PathGrid.Tile ft = tile(fx, fz);
        double px = dx > 0 ? fx + 1 : dx < 0 ? fx : s.cx + .5, pz = dz > 0 ? fz + 1 : dz < 0 ? fz : s.cz + .5;
        double fall = s.h - ft.hi[fk];
        double len = Math.sqrt((px - qx) * (px - qx) + (pz - qz) * (pz - qz) + fall * fall);
        addLink(s, qx, qz, fx, fz, fk, ft, px, pz, len * jumpMult + LINK_COST, "Jump", "Jump", nodeKey(fx, fz, fk) ^ (long) (d + 1) << 60, Double.NaN, Double.NaN, theta, bound);
    }

    private void forward(Rec s, int ex, int ez, float hS, float ceilS, int d, double qx, double qz, boolean theta, double bound) {
        int dx = DX[d], dz = DZ[d];
        if (climb) {
            int cx = ex + dx, cz = ez + dz;
            PathGrid.Tile t = tile(cx, cz);
            int i = column(cx, cz);
            for (int k = t.off[i]; k < t.off[i + 1]; k++) {
                if ((t.flags[k] & PathGrid.TRUSS) == 0 || t.hi[k] <= hS + 1 || t.lo[k] > hS + MAX_RISE || !walkable(t, i, k)) continue;
                double px = dx > 0 ? cx + .5 : dx < 0 ? cx + .5 : s.cx + .5, pz = dz > 0 ? cz + .5 : dz < 0 ? cz + .5 : s.cz + .5;
                double rise = t.hi[k] - s.h;
                double len = Math.sqrt((px - qx) * (px - qx) + (pz - qz) * (pz - qz) + rise * rise);
                addLink(s, qx, qz, cx, cz, k, t, px, pz, len * climbMult, "Custom", "Climb", nodeKey(cx, cz, k) ^ (long) (d + 5) << 60, Double.NaN, Double.NaN, theta, bound);
                break;
            }
        }
        if (!jump) return;
        Scan up = scan(ex, ez, hS, ceilS, d, true);
        if (up != null && lattice(true, ex, ez, hS, ceilS, d, up)) emit(s, up, d, qx, qz, hS, theta, bound);
        Scan across = scan(ex, ez, hS, ceilS, d, false);
        if (across != null && lattice(false, ex, ez, hS, ceilS, d, across)) emit(s, across, d, qx, qz, hS, theta, bound);
    }

    private void emit(Rec s, Scan r, int d, double qx, double qz, float hS, boolean theta, double bound) {
        int dx = DX[d], dz = DZ[d];
        double px = dx > 0 ? r.cx + 1 : dx < 0 ? r.cx : s.cx + .5, pz = dz > 0 ? r.cz + 1 : dz < 0 ? r.cz : s.cz + .5;
        double rise = r.top - s.h;
        double len = Math.sqrt((px - qx) * (px - qx) + (pz - qz) * (pz - qz) + rise * rise);
        addLink(s, qx, qz, r.cx, r.cz, r.k, tile(r.cx, r.cz), px, pz, len * jumpMult + LINK_COST, "Jump", "Jump", nodeKey(r.cx, r.cz, r.k) ^ (long) (d + 1) << 60, Double.NaN, Double.NaN, theta, bound);
    }

    private Scan scan(int ex, int ez, float hS, float ceilS, int d, boolean wantUp) {
        int dx = DX[d], dz = DZ[d], ch = ceil(hS);
        boolean pit = false;
        for (int n = 1; n <= MAX_GAP + 1; n++) {
            int cx = ex + dx * n, cz = ez + dz * n;
            PathGrid.Tile t = tile(cx, cz);
            int i = column(cx, cz), ob = -1;
            for (int k = t.off[i]; k < t.off[i + 1]; k++) {
                if (ceil(t.hi[k]) >= ch && t.lo[k] < hS + height) {
                    ob = k;
                    break;
                }
            }
            if (ob < 0) {
                pit = true;
                continue;
            }
            float top = t.hi[ob];
            int delta = ceil(top) - ch;
            boolean ok = walkable(t, i, ob);
            if (delta > MAX_RISE) return null;
            if (n == 1) {
                if (wantUp) return delta > 1 && ok && ceilS - top >= 1 ? new Scan(cx, cz, ob, top) : null;
                continue;
            }
            if (wantUp) return null;
            int gap = n - 1;
            if (pit) return ok && gap <= MAX_GAP - .75 * delta && ceilS - top >= 1 ? new Scan(cx, cz, ob, top) : null;
            if (delta <= 1) return ok && gap <= MAX_WALL_GAP ? new Scan(cx, cz, ob, top) : null;
        }
        return null;
    }

    private boolean level(boolean alongZ, int ex, int ez, int c, float hS) {
        int x = alongZ ? ex : c, z = alongZ ? c : ez;
        PathGrid.Tile t = tile(x, z);
        int i = column(x, z);
        for (int n = t.off[i]; n < t.off[i + 1]; n++) if (Math.abs(t.hi[n] - hS) < 1e-2f && walkable(t, i, n)) return true;
        return false;
    }

    private boolean dropAllowed(int ex, int ez, float hS, int d) {
        boolean alongZ = DX[d] != 0;
        int c = alongZ ? ez : ex, base = Math.floorDiv(c, 64) * 64, lo = c, hi = c;
        while (lo - 1 >= base && level(alongZ, ex, ez, lo - 1, hS)) lo--;
        while (hi + 1 < base + 64 && level(alongZ, ex, ez, hi + 1, hS)) hi++;
        int length = hi - lo + 1;
        if (length >= DENSE_DROP) return true;
        int index = c < 0 ? hi - c : c - lo;
        return index == (length - 1) / 2 || index == length / 2;
    }

    private boolean lattice(boolean up, int ex, int ez, float hS, float ceilS, int d, Scan r) {
        boolean alongZ = DX[d] != 0;
        int c = alongZ ? ez : ex;
        boolean[] table = up ? UP_LATTICE : ACROSS_LATTICE;
        int base = Math.floorDiv(c, 64) * 64, polyLo = c, polyHi = c;
        while (polyLo - 1 >= base && level(alongZ, ex, ez, polyLo - 1, hS)) polyLo--;
        while (polyHi + 1 < base + 64 && level(alongZ, ex, ez, polyHi + 1, hS)) polyHi++;
        int polyLength = polyHi - polyLo + 1;
        boolean big = polyLength >= BIG_POLYGON;
        if (candidate(table, c, polyLo, polyLength, big)) return true;
        int lo = c, hi = c;
        while (lo - 1 >= polyLo && sameEdge(up, alongZ, ex, ez, lo - 1, hS, d, r)) {
            lo--;
            if (candidate(table, lo, polyLo, polyLength, big)) return false;
        }
        while (hi + 1 <= polyHi && sameEdge(up, alongZ, ex, ez, hi + 1, hS, d, r)) {
            hi++;
            if (candidate(table, hi, polyLo, polyLength, big)) return false;
        }
        if (big && hi - lo + 1 < MIN_BIG_RUN) return false;
        double band = polyLo + polyLength / 2.0;
        return c == (Math.abs(lo + .5 - band) <= Math.abs(hi + .5 - band) ? lo : hi);
    }

    private static boolean candidate(boolean[] table, int c, int polyLo, int polyLength, boolean big) {
        if (big) return table[(int) Math.abs(c + .5) % 64];
        int margin = (int) Math.floor(.36 * (polyLength - 1)), index = c - polyLo;
        return index >= margin && index <= polyLength - 1 - margin;
    }

    private boolean sameEdge(boolean up, boolean alongZ, int ex, int ez, int c, float hS, int d, Scan r) {
        int x = alongZ ? ex : c, z = alongZ ? c : ez;
        PathGrid.Tile t = tile(x, z);
        int i = column(x, z), k = -1;
        for (int n = t.off[i]; n < t.off[i + 1]; n++) {
            if (Math.abs(t.hi[n] - hS) < 1e-2f && walkable(t, i, n)) {
                k = n;
                break;
            }
        }
        if (k < 0) return false;
        float up2 = ceilingOf(t, i, k);
        int flags = t.flags[k];
        if (near(x + DX[d], z + DZ[d], hS, flags, 1) >= 0) return false;
        Scan other = scan(x, z, hS, up2, d, up);
        return other != null && Math.abs(other.top - r.top) < 1e-2f && (alongZ ? other.cx == r.cx : other.cz == r.cz);
    }

    private void addLink(Rec s, double qx, double qz, int cx, int cz, int k, PathGrid.Tile t, double px, double pz, double linkCost, String action, String label, long key, double srcY, double dstY, boolean theta, double bound) {
        double g = s.g + tied(Math.hypot(qx - s.px, qz - s.pz), s.px, s.pz, qx, qz);
        Rec parent = s;
        if (theta && !s.hard && s.parent != null) {
            Rec a = s.parent;
            if (a.g + Math.hypot(qx - a.px, qz - a.pz) * hScale < g) {
                double c = line(a.px, a.pz, a.h, a.flags, qx, qz);
                double turn = c >= 0 && !a.hard && a.parent != null ? bend(a, qx, qz) : 0;
                if (c >= 0 && Math.abs(lastH - s.h) <= 1.5 && a.g + c + turn < g) {
                    g = a.g + c + turn;
                    parent = a;
                }
            }
        }
        t = tile(cx, cz);
        Rec n = map.get(key);
        if (n == null) {
            n = new Rec(key, cx, cz, k, t.hi[k], t.flags[k]);
            n.px = px;
            n.pz = pz;
            n.hard = true;
            n.hv = heuristic(px, pz);
            map.put(key, n);
        }
        double total = g + linkCost;
        if (n.closed || total >= n.g || total + n.hv > bound) return;
        Rec src = new Rec(0, s.cx, s.cz, s.k, s.h, s.flags);
        src.px = qx;
        src.pz = qz;
        src.parent = parent;
        src.g = g;
        src.fixedY = srcY;
        n.parent = src;
        n.g = total;
        n.linked = true;
        n.linkAction = action;
        n.linkLabel = label;
        n.fixedY = dstY;
        push(n);
    }

    private boolean enter(int cx, int cz, float h, int flags) {
        int k = near(cx, cz, h, flags, 1);
        if (k < 0) return false;
        PathGrid.Tile t = tile(cx, cz);
        enterH = t.hi[k];
        enterFlags = t.flags[k];
        enterMult = costOf(t, k);
        return true;
    }

    private static int cellStart(double a, double d) {
        double f = Math.floor(a);
        return (int) (d < 0 && a == f ? f - 1 : f);
    }

    private double line(double ax, double az, float ah, int af, double bx, double bz) {
        double c = rawLine(ax, az, ah, af, bx, bz);
        return c < 0 ? c : tied(c, ax, az, bx, bz);
    }

    private double rawLine(double ax, double az, float ah, int af, double bx, double bz) {
        lastH = ah;
        lastFlags = af;
        double dx = bx - ax, dz = bz - az, len = Math.hypot(dx, dz);
        if (len < 1e-9) return 0;
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0, sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        int ix = cellStart(ax, dx), iz = cellStart(az, dz);
        boolean edgeX = sx == 0 && ax == Math.rint(ax), edgeZ = sz == 0 && az == Math.rint(az);
        double tx = sx == 0 ? INF : ((sx > 0 ? ix + 1 : ix) - ax) / dx, tz = sz == 0 ? INF : ((sz > 0 ? iz + 1 : iz) - az) / dz;
        double stepX = sx == 0 ? INF : Math.abs(1 / dx), stepZ = sz == 0 ? INF : Math.abs(1 / dz);
        double t = 0, cost = 0;
        float h = ah;
        int f = af;
        while (true) {
            if (++steps > STEP_LIMIT) {
                aborted = true;
                return -1;
            }
            double next = Math.min(1, Math.min(tx, tz));
            double seg = (next - t) * len;
            if (seg > 1e-9) {
                boolean ok = enter(ix, iz, h, f);
                if (edgeX || edgeZ) {
                    double m0 = ok ? enterMult : INF;
                    float h0 = enterH;
                    int f0 = enterFlags;
                    boolean other = edgeX ? enter(ix - 1, iz, h, f) : enter(ix, iz - 1, h, f);
                    if (other && enterMult < m0) {
                        ok = true;
                    } else if (ok) {
                        enterMult = m0;
                        enterH = h0;
                        enterFlags = f0;
                    }
                }
                if (!ok || enterMult == INF) return -1;
                cost += seg * enterMult;
                h = enterH;
                f = enterFlags;
            }
            if (next >= 1) break;
            t = next;
            boolean hitX = tx <= next + 1e-12, hitZ = tz <= next + 1e-12;
            if (hitX && hitZ) {
                if (!enter(ix + sx, iz, h, f) && !enter(ix, iz + sz, h, f)) return -1;
                ix += sx;
                iz += sz;
                tx += stepX;
                tz += stepZ;
            } else if (hitX) {
                ix += sx;
                tx += stepX;
            } else {
                iz += sz;
                tz += stepZ;
            }
        }
        lastH = h;
        lastFlags = f;
        return cost;
    }

    private double lineCost(V a, V b) {
        double c = line(a.x, a.z, a.h, a.flags, b.x, b.z);
        return c >= 0 && Math.abs(lastH - b.h) <= 1.5 ? c : -1;
    }

    private ArrayList<V> shorten(ArrayList<V> in) {
        ArrayList<V> out = new ArrayList<>(in);
        for (int pass = 0; pass < 16; pass++) {
            boolean changed = false;
            for (int m = 1; m < out.size() - 1; m++) {
                V a = out.get(m - 1), v = out.get(m), b = out.get(m + 1);
                double ca = lineCost(a, v), cb = lineCost(v, b), now = ca >= 0 && cb >= 0 ? ca + cb : INF;
                double direct = lineCost(a, b);
                if (direct >= 0 && direct <= now + 1e-6) {
                    out.remove(m--);
                    changed = true;
                }
            }
            if (!changed) break;
        }
        return out;
    }

    private boolean free(int cx, int cz, float h, int flags) {
        int k = near(cx, cz, h, flags, 1.5);
        return k >= 0 && costOf(tile(cx, cz), k) <= 1;
    }

    private boolean corner(int vx, int vz, float h, int flags) {
        boolean a = free(vx - 1, vz - 1, h, flags), b = free(vx, vz - 1, h, flags), c = free(vx - 1, vz, h, flags), d = free(vx, vz, h, flags);
        int blocked = (a ? 0 : 1) + (b ? 0 : 1) + (c ? 0 : 1) + (d ? 0 : 1);
        return blocked == 1 || blocked == 2 && a == d && b == c;
    }

    private ArrayList<V> tighten(ArrayList<V> in) {
        ArrayList<V> out = shorten(in);
        if (out.size() <= 2) return out;
        java.util.LinkedHashMap<Long, V> corners = new java.util.LinkedHashMap<>();
        for (int m = 1; m < out.size() - 1; m++) {
            V v = out.get(m);
            int fx = (int) Math.floor(v.x), fz = (int) Math.floor(v.z);
            for (int vz = fz - CORNER_REACH; vz <= fz + CORNER_REACH + 1; vz++) {
                for (int vx = fx - CORNER_REACH; vx <= fx + CORNER_REACH + 1; vx++) {
                    long key = (long) vx << 32 | (vz & 0xffffffffL);
                    if (!corners.containsKey(key) && corner(vx, vz, v.h, v.flags)) corners.put(key, new V(vx, vz, v.h, v.flags, Double.NaN));
                }
            }
        }
        if (corners.size() > MAX_CORNERS) return out;
        ArrayList<V> graph = new ArrayList<>();
        graph.add(out.get(0));
        graph.addAll(corners.values());
        V tail = out.get(out.size() - 1);
        graph.add(tail);
        int n = graph.size();
        double[] dist = new double[n];
        int[] prev = new int[n];
        boolean[] done = new boolean[n];
        java.util.Arrays.fill(dist, INF);
        java.util.Arrays.fill(prev, -1);
        dist[0] = 0;
        while (true) {
            int u = -1;
            for (int i = 0; i < n; i++) if (!done[i] && dist[i] < INF && (u < 0 || dist[i] < dist[u])) u = i;
            if (u < 0 || u == n - 1) break;
            done[u] = true;
            V a = graph.get(u);
            for (int v = 0; v < n; v++) {
                if (done[v]) continue;
                V b = graph.get(v);
                if (dist[u] + Math.hypot(b.x - a.x, b.z - a.z) * hScale >= dist[v]) continue;
                double c = line(a.x, a.z, a.h, a.flags, b.x, b.z);
                if (c < 0 || v == n - 1 && Math.abs(lastH - b.h) > 1.5) continue;
                if (dist[u] + c < dist[v]) {
                    dist[v] = dist[u] + c;
                    prev[v] = u;
                    if (v != n - 1) {
                        b.h = lastH;
                        b.flags = lastFlags;
                    }
                }
            }
        }
        if (dist[n - 1] == INF) return out;
        double now = 0;
        for (int m = 1; m < out.size(); m++) {
            double c = lineCost(out.get(m - 1), out.get(m));
            now = c < 0 ? INF : now + c;
        }
        if (dist[n - 1] > now + 1e-6) return out;
        ArrayList<V> path = new ArrayList<>();
        for (int i = n - 1; i >= 0; i = prev[i]) path.add(graph.get(i));
        java.util.Collections.reverse(path);
        return shorten(path);
    }

    private ArrayList<V> offset(ArrayList<V> in) {
        ArrayList<V> out = new ArrayList<>();
        out.add(in.get(0));
        double reach = params.radius() + OFFSET_EXTRA;
        for (int m = 1; m < in.size() - 1; m++) {
            V a = in.get(m - 1), v = in.get(m), b = in.get(m + 1), prev = out.get(out.size() - 1);
            double l1 = Math.hypot(v.x - a.x, v.z - a.z), l2 = Math.hypot(b.x - v.x, b.z - v.z);
            if (l1 < 1e-9 || l2 < 1e-9) continue;
            double ux = (v.x - a.x) / l1, uz = (v.z - a.z) / l1, wx = (b.x - v.x) / l2, wz = (b.z - v.z) / l2;
            double nx = ux - wx, nz = uz - wz, nl = Math.hypot(nx, nz);
            if (nl < 1e-6) continue;
            nx /= nl;
            nz /= nl;
            V placed = v;
            for (double scale = 1; scale > 0; scale -= .25) {
                double x = v.x + nx * reach * scale, z = v.z + nz * reach * scale;
                double c1 = line(prev.x, prev.z, prev.h, prev.flags, x, z);
                if (c1 < 0) continue;
                float h = lastH;
                int f = lastFlags;
                if (line(x, z, h, f, b.x, b.z) < 0 || Math.abs(lastH - b.h) > 1.5) continue;
                placed = new V(x, z, h, f, Double.NaN);
                break;
            }
            out.add(placed);
        }
        out.add(in.get(in.size() - 1));
        return out;
    }

    private ArrayList<RbxPathWaypoint> build(Rec end) {
        ArrayList<Rec> chain = new ArrayList<>();
        for (Rec r = end; r != null; r = r.parent) chain.add(r);
        java.util.Collections.reverse(chain);
        ArrayList<RbxPathWaypoint> out = new ArrayList<>();
        ArrayList<V> leg = new ArrayList<>();
        String action = "Walk", label = null;
        for (Rec r : chain) {
            if (r.linked) {
                emitLeg(out, leg, action, label);
                leg = new ArrayList<>();
                action = r.linkAction;
                label = r.linkLabel;
            }
            leg.add(new V(r.px, r.pz, r.h, r.flags, r.fixedY));
        }
        V tail = leg.get(leg.size() - 1);
        if (Math.abs(tail.x - gx) > 1e-6 || Math.abs(tail.z - gz) > 1e-6) leg.add(new V(gx, gz, goalSnap.h, goalSnap.flags, Double.NaN));
        emitLeg(out, leg, action, label);
        return out;
    }

    private void emitLeg(ArrayList<RbxPathWaypoint> out, ArrayList<V> leg, String action, String label) {
        ArrayList<V> pts = leg.size() > 2 ? offset(tighten(leg)) : leg;
        V first = pts.get(0);
        out.add(waypoint(first, first.x, first.z, first.h, first.flags, action, label));
        double spacing = params.spacing();
        for (int i = 1; i < pts.size(); i++) {
            V a = pts.get(i - 1), b = pts.get(i);
            double len = Math.hypot(b.x - a.x, b.z - a.z);
            if (Double.isFinite(spacing)) {
                float h = a.h;
                int f = a.flags;
                for (int n = 1; n * spacing < len - 1e-3; n++) {
                    double t = n * spacing / len, x = a.x + (b.x - a.x) * t, z = a.z + (b.z - a.z) * t;
                    int[] found = locate(x, z, h, f);
                    if (found != null) {
                        PathGrid.Tile tile = tile(found[0], found[1]);
                        h = tile.hi[found[2]];
                        f = tile.flags[found[2]];
                    }
                    out.add(waypoint(null, x, z, h, f, "Walk", null));
                }
            }
            out.add(waypoint(b, b.x, b.z, b.h, b.flags, "Walk", null));
        }
    }

    private int[] locate(double x, double z, float h, int f) {
        int fx = (int) Math.floor(x), fz = (int) Math.floor(z);
        for (int attempt = 0; attempt < 4; attempt++) {
            int cx = fx - ((attempt & 1) != 0 && x == fx ? 1 : 0), cz = fz - ((attempt & 2) != 0 && z == fz ? 1 : 0);
            int k = near(cx, cz, h, f, 1.5);
            if (k >= 0) return new int[] {cx, cz, k};
        }
        return null;
    }

    private RbxPathWaypoint waypoint(V v, double x, double z, float h, int flags, String action, String label) {
        double y = v != null && !Double.isNaN(v.fixedY) ? v.fixedY : ceil(h) + ((flags & PathGrid.TERRAIN) != 0 ? 1 : 0);
        String text = label != null ? label : labelAt(x, z, h, flags);
        return new RbxPathWaypoint(new LuaVector((float) x, (float) y, (float) z), RbxEnumItem.get("PathWaypointAction", action), text);
    }

    private String labelAt(double x, double z, float h, int flags) {
        int[] found = locate(x, z, h, flags);
        if (found == null) return "";
        PathGrid.Tile t = tile(found[0], found[1]);
        int k = found[2];
        if (t.zone[k] != 0 && t.volumes != null) {
            for (PathGrid.Volume v : t.volumes) {
                if (v.label() == t.zone[k] && PathGrid.contains(v, x, t.hi[k], z)) return grid.labels.get(t.zone[k]);
            }
        }
        return grid.labels.get(t.label[k]);
    }

    boolean segmentBlocked(LuaVector a, LuaVector b) {
        double dx = b.x - a.x, dz = b.z - a.z, dy = b.y - a.y, len = Math.hypot(dx, dz);
        int samples = Math.max(1, (int) Math.ceil(len * 2));
        for (int n = 0; n <= samples; n++) {
            double t = (double) n / samples, x = a.x + dx * t, z = a.z + dz * t, y = a.y + dy * t;
            int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
            PathGrid.Tile tile = tile(cx, cz);
            int i = column(cx, cz);
            for (int k = tile.off[i]; k < tile.off[i + 1]; k++) if (tile.lo[k] < y + height - .25 && tile.hi[k] > y + .5) return true;
        }
        return false;
    }
}
