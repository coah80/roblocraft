package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.roblox.SmoothGrid;
import com.roblocraft.terrain.TerrainCollision;
import com.roblocraft.terrain.TerrainGrid;
import com.roblocraft.terrain.TerrainMesher;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.WeakHashMap;

final class PathGrid {
    static final int TILE = 64, COLUMNS = TILE * TILE, WALK = 1, SLOPE = 2, TRUSS = 4, TERRAIN = 8;
    private static final double WALK_NY = Math.cos(Math.toRadians(46.5));
    private static final int MAX_TILES = 4096;
    private static final int[][] BOX_FACES = {{1, 3, 7, 5}, {0, 2, 6, 4}, {2, 3, 7, 6}, {0, 1, 5, 4}, {4, 5, 7, 6}, {0, 1, 3, 2}};
    private static final int[][] WEDGE_FACES = {{0, 1, 3, 2}, {2, 3, 5, 4}, {0, 1, 5, 4}, {0, 2, 4}, {1, 3, 5}};
    private static final int[][] CORNER_FACES = {{0, 1, 3, 2}, {0, 1, 4}, {1, 3, 4}, {3, 2, 4}, {2, 0, 4}};

    record Volume(QueryGeometry.Shape shape, int label) {}

    static final class Tile {
        final int[] off = new int[COLUMNS + 1];
        float[] lo, hi;
        short[] label, zone;
        byte[] flags;
        ArrayList<Volume> volumes;
    }

    private interface ColumnSink {
        void span(int column, double lo, double hi, double normalY);
    }

    final RbxEnv env;
    final ArrayList<String> labels = new ArrayList<>(java.util.List.of(""));
    final Set<Instance> modifiers = Collections.newSetFromMap(new WeakHashMap<>());
    final Set<Instance> links = Collections.newSetFromMap(new WeakHashMap<>());
    final Set<Pathfinding.PathInst> watched = Collections.newSetFromMap(new WeakHashMap<>());
    private final HashMap<String, Integer> labelIds = new HashMap<>();
    private final HashMap<Long, Tile> tiles = new HashMap<>();
    private final IdentityHashMap<BasePart, long[]> partTiles = new IdentityHashMap<>();
    private final IdentityHashMap<Instance, Boolean> owners = new IdentityHashMap<>();
    private final double[] ax = new double[16], ay = new double[16], az = new double[16], bx = new double[16], by = new double[16], bz = new double[16];
    private int modifierSignature, terrainVersion;
    private boolean ticking;

    private PathGrid(RbxEnv env) {
        this.env = env;
        labelIds.put("", 0);
    }

    static PathGrid of(RbxEnv env) {
        if (env.pathGrid == null) env.pathGrid = new PathGrid(env);
        return env.pathGrid;
    }

    int labelId(String label) {
        Integer id = labelIds.get(label);
        if (id != null) return id;
        labelIds.put(label, labels.size());
        labels.add(label);
        return labels.size() - 1;
    }

    private static long key(int tx, int tz) {
        return (long) tx << 32 | (tz & 0xffffffffL);
    }

    private static int tileOf(double v) {
        return (int) Math.floor(v / TILE);
    }

    void touch(BasePart p) {
        if (tiles.isEmpty()) return;
        long[] old = partTiles.remove(p);
        if (old != null) for (long k : old) tiles.remove(k);
        if (p instanceof Terrain || !p.inWorld()) return;
        if (!p.canCollide && modifiers.isEmpty()) return;
        if (humanoidOwned(p)) return;
        double[] b = new QueryGeometry.Shape(p).bounds();
        int x0 = tileOf(b[0]), x1 = tileOf(b[3]), z0 = tileOf(b[2]), z1 = tileOf(b[5]);
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > tiles.size()) {
            tiles.keySet().removeIf(k -> {
                int tx = (int) (k >> 32), tz = (int) (long) k;
                return tx >= x0 && tx <= x1 && tz >= z0 && tz <= z1;
            });
            return;
        }
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) tiles.remove(key(x, z));
    }

    void sync() {
        owners.clear();
        int signature = 0;
        for (Instance m : modifiers) if (!m.destroyed() && m.parent() != null) signature += System.identityHashCode(m.parent()) + text(m, "Label").hashCode() * 7 + (flag(m, "PassThrough") ? 1 : 0);
        TerrainCollision collision = collision();
        int version = collision == null ? 0 : collision.grid().version();
        if (signature != modifierSignature || version != terrainVersion || tiles.size() > MAX_TILES) {
            modifierSignature = signature;
            terrainVersion = version;
            tiles.clear();
            partTiles.clear();
        }
    }

    Tile tile(int tx, int tz) {
        long k = key(tx, tz);
        Tile t = tiles.get(k);
        if (t == null) {
            t = build(tx, tz);
            tiles.put(k, t);
        }
        return t;
    }

    void watch(Pathfinding.PathInst path) {
        watched.add(path);
        if (ticking) return;
        ticking = true;
        schedule();
    }

    private void schedule() {
        env.addTimer(env.scheduler.gameTime() + .3, () -> {
            if (env.closed) return;
            ArrayList<Pathfinding.PathInst> list = new ArrayList<>(watched);
            if (list.isEmpty()) {
                ticking = false;
                return;
            }
            for (Pathfinding.PathInst path : list) Pathfinding.check(env, path);
            schedule();
        });
    }

    static String text(Instance i, String property) {
        return PlaceApis.raw(i.env, i, property) instanceof String s ? s : "";
    }

    static boolean flag(Instance i, String property) {
        return PlaceApis.raw(i.env, i, property) instanceof Boolean b && b;
    }

    private TerrainCollision collision() {
        return env.client || env.host.clientSide() ? TerrainCollision.CLIENT : TerrainCollision.server();
    }

    private boolean humanoidOwned(BasePart p) {
        for (Instance x = p.parent(); x != null && !(x instanceof ServiceInstance); x = x.parent()) {
            if (!(x instanceof Model)) continue;
            Boolean known = owners.get(x);
            if (known == null) {
                known = false;
                for (Instance child : x.children()) {
                    if (child.isA("Humanoid")) {
                        known = true;
                        break;
                    }
                }
                owners.put(x, known);
            }
            if (known) return true;
        }
        return false;
    }

    private Instance modifierOf(BasePart p) {
        for (Instance child : p.children()) if (child.isA("PathfindingModifier")) return child;
        return null;
    }

    private void remember(BasePart p, long k) {
        long[] old = partTiles.get(p);
        if (old == null) {
            partTiles.put(p, new long[] {k});
            return;
        }
        for (long v : old) if (v == k) return;
        long[] next = Arrays.copyOf(old, old.length + 1);
        next[old.length] = k;
        partTiles.put(p, next);
    }

    private Tile build(int tx, int tz) {
        int x0 = tx * TILE, z0 = tz * TILE;
        long k = key(tx, tz);
        float[][] spans = new float[COLUMNS][];
        int[] counts = new int[COLUMNS];
        ArrayList<Volume> volumes = null;
        for (BasePart p : env.queries.column(x0, z0, x0 + TILE, z0 + TILE)) {
            if (p.destroyed() || p instanceof Terrain || !p.inWorld()) continue;
            Instance modifier = modifiers.isEmpty() ? null : modifierOf(p);
            String modLabel = modifier == null ? "" : text(modifier, "Label");
            if (!p.canCollide || modifier != null && flag(modifier, "PassThrough")) {
                if (modLabel.isEmpty()) continue;
                if (volumes == null) volumes = new ArrayList<>();
                volumes.add(new Volume(new QueryGeometry.Shape(p), labelId(modLabel)));
                remember(p, k);
                continue;
            }
            if (humanoidOwned(p)) continue;
            int label = labelId(modLabel.isEmpty() ? p.material : modLabel);
            int truss = p.isA("TrussPart") ? TRUSS : 0;
            forColumns(new QueryGeometry.Shape(p), x0, z0, (column, lo, hi, normalY) -> add(spans, counts, column, (float) lo, (float) hi, label, truss | (normalY >= WALK_NY ? WALK : 0) | (normalY < .999 ? SLOPE : 0)));
            remember(p, k);
        }
        terrain(spans, counts, x0, z0);
        return finish(spans, counts, volumes, x0, z0);
    }

    private static void add(float[][] spans, int[] counts, int column, float lo, float hi, int label, int flags) {
        float[] s = spans[column];
        int n = counts[column];
        if (s == null) s = spans[column] = new float[16];
        int at = 0;
        while (at < n && s[at * 4 + 1] < lo - 1e-3f) at++;
        int end = at;
        float low = lo, high = hi, surface = label, bits = flags;
        while (end < n && s[end * 4] <= hi + 1e-3f) {
            if (s[end * 4 + 1] >= high - 1e-4f) {
                high = s[end * 4 + 1];
                surface = s[end * 4 + 2];
                bits = s[end * 4 + 3];
            }
            low = Math.min(low, s[end * 4]);
            end++;
        }
        int next = n - (end - at) + 1;
        if (next * 4 > s.length) s = spans[column] = Arrays.copyOf(s, s.length * 2);
        System.arraycopy(s, end * 4, s, (at + 1) * 4, (n - end) * 4);
        s[at * 4] = low;
        s[at * 4 + 1] = high;
        s[at * 4 + 2] = surface;
        s[at * 4 + 3] = bits;
        counts[column] = next;
    }

    private Tile finish(float[][] spans, int[] counts, ArrayList<Volume> volumes, int x0, int z0) {
        Tile t = new Tile();
        int total = 0;
        for (int i = 0; i < COLUMNS; i++) total += counts[i];
        t.lo = new float[total];
        t.hi = new float[total];
        t.label = new short[total];
        t.zone = new short[total];
        t.flags = new byte[total];
        int at = 0;
        for (int i = 0; i < COLUMNS; i++) {
            t.off[i] = at;
            float[] s = spans[i];
            for (int n = 0; n < counts[i]; n++) {
                t.lo[at] = s[n * 4];
                t.hi[at] = s[n * 4 + 1];
                t.label[at] = (short) s[n * 4 + 2];
                t.flags[at] = (byte) s[n * 4 + 3];
                at++;
            }
        }
        t.off[COLUMNS] = at;
        if (volumes != null) {
            t.volumes = volumes;
            for (Volume v : volumes) {
                forColumns(v.shape(), x0, z0, (column, lo, hi, normalY) -> {
                    for (int k = t.off[column]; k < t.off[column + 1]; k++) if (t.hi[k] >= lo - .5 && t.hi[k] <= hi) t.zone[k] = (short) v.label();
                });
            }
        }
        return t;
    }

    static boolean contains(Volume v, double x, double y, double z) {
        QueryGeometry.Shape s = v.shape();
        RbxCFrame c = s.c();
        double dx = x - c.x, dy = y - c.y, dz = z - c.z;
        double lx = c.r00 * dx + c.r10 * dy + c.r20 * dz, ly = c.r01 * dx + c.r11 * dy + c.r21 * dz, lz = c.r02 * dx + c.r12 * dy + c.r22 * dz;
        return Math.abs(lx) <= s.x() + 1e-3 && Math.abs(lz) <= s.z() + 1e-3 && Math.abs(ly) <= s.y() + .5;
    }

    private static boolean axisAligned(RbxCFrame c) {
        return near01(c.r00) && near01(c.r01) && near01(c.r02) && near01(c.r10) && near01(c.r11) && near01(c.r12) && near01(c.r20) && near01(c.r21) && near01(c.r22);
    }

    private static boolean near01(float v) {
        float a = Math.abs(v);
        return a < 1e-4f || a > 1 - 1e-4f;
    }

    private void forColumns(QueryGeometry.Shape s, int x0, int z0, ColumnSink sink) {
        double[] b = s.bounds();
        int ix0 = (int) Math.floor(b[0] + 1e-4), ix1 = Math.max(ix0, (int) Math.ceil(b[3] - 1e-4) - 1), iz0 = (int) Math.floor(b[2] + 1e-4), iz1 = Math.max(iz0, (int) Math.ceil(b[5] - 1e-4) - 1);
        ix0 = Math.max(ix0, x0);
        ix1 = Math.min(ix1, x0 + TILE - 1);
        iz0 = Math.max(iz0, z0);
        iz1 = Math.min(iz1, z0 + TILE - 1);
        if (ix1 < ix0 || iz1 < iz0) return;
        String kind = s.kind();
        boolean wedge = kind.equals("Wedge") || kind.equals("CornerWedge");
        if (!wedge && axisAligned(s.c())) {
            for (int z = iz0; z <= iz1; z++) for (int x = ix0; x <= ix1; x++) sink.span((x - x0) | (z - z0) << 6, b[1], b[4], 1);
            return;
        }
        double[][] local = kind.equals("Wedge") ? new double[][] {{-1, -1, -1}, {1, -1, -1}, {-1, -1, 1}, {1, -1, 1}, {-1, 1, 1}, {1, 1, 1}}
            : kind.equals("CornerWedge") ? new double[][] {{-1, -1, -1}, {1, -1, -1}, {-1, -1, 1}, {1, -1, 1}, {1, 1, -1}}
            : new double[][] {{-1, -1, -1}, {1, -1, -1}, {-1, 1, -1}, {1, 1, -1}, {-1, -1, 1}, {1, -1, 1}, {-1, 1, 1}, {1, 1, 1}};
        int[][] faces = kind.equals("Wedge") ? WEDGE_FACES : kind.equals("CornerWedge") ? CORNER_FACES : BOX_FACES;
        RbxCFrame c = s.c();
        double[][] world = new double[local.length][3];
        for (int i = 0; i < local.length; i++) {
            double px = local[i][0] * s.x(), py = local[i][1] * s.y(), pz = local[i][2] * s.z();
            world[i][0] = c.x + c.r00 * px + c.r01 * py + c.r02 * pz;
            world[i][1] = c.y + c.r10 * px + c.r11 * py + c.r12 * pz;
            world[i][2] = c.z + c.r20 * px + c.r21 * py + c.r22 * pz;
        }
        double mx = 0, my = 0, mz = 0;
        for (double[] p : world) {
            mx += p[0] / world.length;
            my += p[1] / world.length;
            mz += p[2] / world.length;
        }
        double[] normalY = new double[faces.length];
        for (int f = 0; f < faces.length; f++) normalY[f] = faceNormalY(world, faces[f], mx, my, mz);
        for (int z = iz0; z <= iz1; z++) {
            for (int x = ix0; x <= ix1; x++) {
                double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, ny = -2;
                for (int f = 0; f < faces.length; f++) {
                    int n = clipFace(world, faces[f], x, z);
                    if (n == 0) continue;
                    double fmin = Double.MAX_VALUE, fmax = -Double.MAX_VALUE;
                    for (int v = 0; v < n; v++) {
                        fmin = Math.min(fmin, ay[v]);
                        fmax = Math.max(fmax, ay[v]);
                    }
                    lo = Math.min(lo, fmin);
                    if (fmax > hi + 1e-3) {
                        hi = fmax;
                        ny = normalY[f];
                    } else if (fmax > hi - 1e-3) {
                        hi = Math.max(hi, fmax);
                        ny = Math.max(ny, normalY[f]);
                    }
                }
                if (hi >= lo) sink.span((x - x0) | (z - z0) << 6, lo, hi, ny);
            }
        }
    }

    private static double faceNormalY(double[][] w, int[] face, double cx, double cy, double cz) {
        double[] a = w[face[0]], b = w[face[1]], d = w[face[2]];
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], vx = d[0] - a[0], vy = d[1] - a[1], vz = d[2] - a[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-9) return 0;
        double mx = 0, my = 0, mz = 0;
        for (int i : face) {
            mx += w[i][0];
            my += w[i][1];
            mz += w[i][2];
        }
        mx = mx / face.length - cx;
        my = my / face.length - cy;
        mz = mz / face.length - cz;
        double side = nx * mx + ny * my + nz * mz;
        return (side < 0 ? -ny : ny) / length;
    }

    private int clipFace(double[][] w, int[] face, int x, int z) {
        int n = face.length;
        for (int i = 0; i < n; i++) {
            ax[i] = w[face[i]][0];
            ay[i] = w[face[i]][1];
            az[i] = w[face[i]][2];
        }
        n = clip(n, ax, ay, az, bx, by, bz, true, x, true);
        n = clip(n, bx, by, bz, ax, ay, az, true, x + 1, false);
        n = clip(n, ax, ay, az, bx, by, bz, false, z, true);
        return clip(n, bx, by, bz, ax, ay, az, false, z + 1, false);
    }

    private static int clip(int n, double[] sx, double[] sy, double[] sz, double[] dx, double[] dy, double[] dz, boolean onX, double limit, boolean above) {
        int out = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double a = onX ? sx[i] : sz[i], b = onX ? sx[j] : sz[j];
            boolean ia = above ? a >= limit : a <= limit, ib = above ? b >= limit : b <= limit;
            if (ia) {
                dx[out] = sx[i];
                dy[out] = sy[i];
                dz[out] = sz[i];
                out++;
            }
            if (ia != ib) {
                double t = (limit - a) / (b - a);
                dx[out] = sx[i] + (sx[j] - sx[i]) * t;
                dy[out] = sy[i] + (sy[j] - sy[i]) * t;
                dz[out] = sz[i] + (sz[j] - sz[i]) * t;
                out++;
            }
        }
        return out;
    }

    private void terrain(float[][] spans, int[] counts, int x0, int z0) {
        TerrainCollision collision = collision();
        if (collision == null || !collision.active()) return;
        TerrainGrid grid = collision.grid();
        float[] buffer = new float[64];
        int bits = WALK | SLOPE | TERRAIN;
        for (int i = 0; i < COLUMNS; i++) {
            double x = x0 + (i & 63) + .5, z = z0 + (i >> 6) + .5;
            int n = collision.spansAt(x, z, buffer);
            for (int s = 0; s < n; s++) {
                float bottom = buffer[s * 2], top = buffer[s * 2 + 1];
                add(spans, counts, i, bottom, top, labelId(terrainLabel(collision, grid, x, top, z)), bits);
            }
        }
        water(spans, counts, grid, x0, z0, bits);
    }

    private static String terrainLabel(TerrainCollision collision, TerrainGrid grid, double x, double top, double z) {
        int cell = TerrainMesher.CELL_STUDS;
        int vx = Math.floorDiv((int) Math.floor(x), cell), vz = Math.floorDiv((int) Math.floor(z), cell), vy = Math.floorDiv((int) Math.floor(top - .01), cell);
        int material = grid.material(vx, vy, vz);
        if (material == 0) material = grid.material(vx, vy - 1, vz);
        if (material == 0) {
            TerrainCollision.Hit hit = collision.ray(x, top + .25, z, 0, -1, 0, true);
            if (hit != null) material = hit.material();
        }
        return SmoothGrid.MATERIALS[material];
    }

    private void water(float[][] spans, int[] counts, TerrainGrid grid, int x0, int z0, int bits) {
        int cell = TerrainMesher.CELL_STUDS, size = TerrainGrid.SIZE;
        int minCy = grid.minCy(), maxCy = grid.maxCy();
        if (minCy > maxCy) return;
        int label = labelId("Water");
        int vx0 = Math.floorDiv(x0, cell), vx1 = Math.floorDiv(x0 + TILE - 1, cell), vz0 = Math.floorDiv(z0, cell), vz1 = Math.floorDiv(z0 + TILE - 1, cell);
        for (int vz = vz0; vz <= vz1; vz++) {
            for (int vx = vx0; vx <= vx1; vx++) {
                int cx = vx >> TerrainGrid.SHIFT, cz = vz >> TerrainGrid.SHIFT;
                float top = Float.NaN, bottom = 0;
                for (int cy = maxCy; cy >= minCy; cy--) {
                    TerrainGrid.Chunk chunk = grid.chunk(cx, cy, cz);
                    if (chunk == null || !chunk.hasWater()) {
                        if (!Float.isNaN(top)) {
                            waterSpan(spans, counts, x0, z0, vx, vz, bottom, top, label, bits);
                            top = Float.NaN;
                        }
                        continue;
                    }
                    for (int local = size - 1; local >= 0; local--) {
                        int w = chunk.water(TerrainGrid.cell(vx, local, vz));
                        int vy = cy * size + local;
                        if (w > 0) {
                            if (Float.isNaN(top)) top = (vy + w / 255f) * cell;
                            bottom = vy * cell;
                        } else if (!Float.isNaN(top)) {
                            waterSpan(spans, counts, x0, z0, vx, vz, bottom, top, label, bits);
                            top = Float.NaN;
                        }
                    }
                }
                if (!Float.isNaN(top)) waterSpan(spans, counts, x0, z0, vx, vz, bottom, top, label, bits);
            }
        }
    }

    private static void waterSpan(float[][] spans, int[] counts, int x0, int z0, int vx, int vz, float bottom, float top, int label, int bits) {
        int cell = TerrainMesher.CELL_STUDS;
        for (int z = Math.max(z0, vz * cell); z < Math.min(z0 + TILE, (vz + 1) * cell); z++) {
            for (int x = Math.max(x0, vx * cell); x < Math.min(x0 + TILE, (vx + 1) * cell); x++) add(spans, counts, (x - x0) | (z - z0) << 6, bottom, top, label, bits);
        }
    }
}
