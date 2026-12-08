package com.roblocraft.luau.mc;

import com.roblocraft.roblox.RbxCsg;
import java.util.*;

final class HullSlices {
    private static final double CELL = .24, MAX_CELL = 2.4;
    private static final int MAX_AXIS = 56, MAX_BOXES = 768, MAX_TRIANGLES = 60000, MAX_SHAPES = 256;
    private HullSlices() {}

    static List<float[]> hulls(List<RbxCsg.Hull> hulls, boolean single, float[] size) {
        if (hulls.isEmpty() || size[0] <= 0 || size[1] <= 0 || size[2] <= 0) return List.of();
        float[] bounds = bounds(hulls);
        double[] scale = new double[3], center = new double[3];
        for (int i = 0; i < 3; i++) {
            double extent = bounds[i + 3] - bounds[i];
            scale[i] = extent > 1e-6 ? size[i] / extent : 1;
            center[i] = (bounds[i] + bounds[i + 3]) * .5;
        }
        List<RbxCsg.Hull> list = hulls;
        if (single) {
            RbxCsg.Hull hull = hullOf(hulls);
            if (hull != null) list = List.of(hull);
        }
        return build(list, center, scale);
    }

    static com.roblocraft.physics.ConvexShape[] shapes(Object source, List<RbxCsg.Hull> hulls, boolean single, float[] size) {
        if (hulls.isEmpty() || size[0] <= 0 || size[1] <= 0 || size[2] <= 0) return null;
        float[] bounds = bounds(hulls);
        double[] scale = new double[3], center = new double[3];
        for (int i = 0; i < 3; i++) {
            double extent = bounds[i + 3] - bounds[i];
            scale[i] = extent > 1e-6 ? size[i] / extent : 1;
            center[i] = (bounds[i] + bounds[i + 3]) * .5;
        }
        return shapes(source, hulls, single, center, scale);
    }

    private record ShapeKey(Object source, boolean single, List<Double> frame) {
        @Override public boolean equals(Object o) { return o instanceof ShapeKey k && (source instanceof String ? source.equals(k.source) : k.source == source) && k.single == single && k.frame.equals(frame); }
        @Override public int hashCode() { return (source instanceof String ? source.hashCode() : System.identityHashCode(source)) * 31 + frame.hashCode() + (single ? 1 : 0); }
    }
    private static final Map<ShapeKey, com.roblocraft.physics.ConvexShape[]> SHAPES = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<ShapeKey, com.roblocraft.physics.ConvexShape[]> e) { return size() > 16384; }
    };

    static com.roblocraft.physics.ConvexShape[] shapes(Object source, List<RbxCsg.Hull> hulls, boolean single, double[] center, double[] scale) {
        if (hulls.isEmpty()) return null;
        ShapeKey key = new ShapeKey(source, single, List.of(center[0], center[1], center[2], scale[0], scale[1], scale[2]));
        synchronized (SHAPES) {
            if (SHAPES.containsKey(key)) return SHAPES.get(key);
        }
        var built = buildShapes(hulls, single, center, scale);
        synchronized (SHAPES) { SHAPES.put(key, built); }
        return built;
    }

    private static com.roblocraft.physics.ConvexShape[] buildShapes(List<RbxCsg.Hull> hulls, boolean single, double[] center, double[] scale) {
        List<RbxCsg.Hull> list = hulls;
        if (single) {
            RbxCsg.Hull hull = hullOf(hulls);
            if (hull != null) list = List.of(hull);
        }
        List<com.roblocraft.physics.ConvexShape> out = new ArrayList<>();
        for (RbxCsg.Hull hull : list) {
            if (out.size() >= MAX_SHAPES) break;
            var shape = com.roblocraft.physics.ConvexShape.fromTriangles(hull.vertices(), hull.faces(), center, scale);
            if (shape != null) out.add(shape);
        }
        return out.isEmpty() ? null : out.toArray(com.roblocraft.physics.ConvexShape[]::new);
    }

    static List<float[]> hulls(List<RbxCsg.Hull> hulls, boolean single, double[] center, double[] scale) {
        if (hulls.isEmpty()) return List.of();
        List<RbxCsg.Hull> list = hulls;
        if (single) {
            RbxCsg.Hull hull = hullOf(hulls);
            if (hull != null) list = List.of(hull);
        }
        return build(list, center, scale);
    }

    static List<float[]> mesh(com.roblocraft.roblox.RbxMesh mesh, double[] center, double[] scale) {
        if (mesh == null || mesh.faces().length == 0 || mesh.faces().length > MAX_TRIANGLES || mesh.vertices().length == 0) return List.of();
        return intervals(mesh, center, scale);
    }

    static List<float[]> mesh(com.roblocraft.roblox.RbxMesh mesh, float[] size) {
        if (mesh == null || mesh.faces().length == 0 || mesh.faces().length > MAX_TRIANGLES) return List.of();
        float[][] vertices = mesh.vertices();
        if (vertices.length == 0 || size[0] <= 0 || size[1] <= 0 || size[2] <= 0) return List.of();
        float[] bounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (float[] v : vertices) for (int i = 0; i < 3; i++) { bounds[i] = Math.min(bounds[i], v[i]); bounds[i + 3] = Math.max(bounds[i + 3], v[i]); }
        double[] scale = new double[3], center = new double[3];
        for (int i = 0; i < 3; i++) {
            double extent = bounds[i + 3] - bounds[i];
            scale[i] = extent > 1e-6 ? size[i] / extent : 1;
            center[i] = (bounds[i] + bounds[i + 3]) * .5;
        }
        return intervals(mesh, center, scale);
    }

    private static List<float[]> intervals(com.roblocraft.roblox.RbxMesh mesh, double[] center, double[] scale) {
        float[][] vertices = mesh.vertices();
        float[][] local = new float[vertices.length][];
        for (int i = 0; i < vertices.length; i++) {
            float[] v = vertices[i];
            local[i] = new float[] {(float) ((v[0] - center[0]) * scale[0]), (float) ((v[1] - center[1]) * scale[1]), (float) ((v[2] - center[2]) * scale[2])};
        }
        List<float[]> out = meshIntervals(local, mesh.faces(), CELL);
        double cell = CELL;
        for (int attempt = 0; out.size() > MAX_BOXES && attempt < 4; attempt++) {
            cell = Math.min(MAX_CELL, cell * 1.8);
            out = meshIntervals(local, mesh.faces(), cell);
        }
        return out;
    }

    private static List<float[]> build(List<RbxCsg.Hull> hulls, double[] center, double[] scale) {
        List<float[]> kept = new ArrayList<>();
        for (RbxCsg.Hull hull : hulls) {
            float[][] local = local(hull.vertices(), center, scale);
            kept.addAll(slice(local, hull.faces(), CELL));
        }
        double cell = CELL;
        for (int attempt = 0; kept.size() > MAX_BOXES && attempt < 4; attempt++) {
            cell = Math.min(MAX_CELL, cell * 1.8);
            kept.clear();
            for (RbxCsg.Hull hull : hulls) kept.addAll(slice(local(hull.vertices(), center, scale), hull.faces(), cell));
        }
        return kept;
    }

    private static float[][] local(float[][] vertices, double[] center, double[] scale) {
        float[][] out = new float[vertices.length][];
        for (int i = 0; i < vertices.length; i++) {
            float[] v = vertices[i];
            out[i] = new float[] {(float) ((v[0] - center[0]) * scale[0]), (float) ((v[1] - center[1]) * scale[1]), (float) ((v[2] - center[2]) * scale[2])};
        }
        return out;
    }

    private static List<float[]> slice(float[][] vertices, int[][] faces, double cell) {
        if (vertices.length < 4 || faces.length < 4) return List.of();
        float[] bounds = vertexBounds(vertices);
        int nx = axis(bounds, 0, cell), nz = axis(bounds, 2, cell);
        double dx = (bounds[3] - bounds[0]) / nx, dz = (bounds[5] - bounds[2]) / nz;
        float[] center = new float[3];
        for (int i = 0; i < 3; i++) center[i] = (bounds[i] + bounds[i + 3]) * .5f;
        double[][] planes = planes(vertices, faces, center);
        if (planes.length < 4) return Collections.singletonList(bounds);
        boolean[] solid = new boolean[nx * nz];
        float[] spans = new float[nx * nz * 2];
        for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) {
            double x = bounds[0] + (ix + .5) * dx, z = bounds[2] + (iz + .5) * dz;
            double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
            boolean ok = true;
            for (double[] plane : planes) {
                double d = plane[0] * x + plane[2] * z + plane[3];
                if (Math.abs(plane[1]) < 1e-9) {
                    if (d > 1e-6) { ok = false; break; }
                } else {
                    double t = -d / plane[1];
                    if (plane[1] > 0) hi = Math.min(hi, t); else lo = Math.max(lo, t);
                    if (hi - lo < 1e-7) { ok = false; break; }
                }
            }
            if (!ok || !(hi > lo + 1e-6)) continue;
            lo = Math.max(lo, bounds[1]);
            hi = Math.min(hi, bounds[4]);
            if (!(hi > lo + 1e-6)) continue;
            solid[iz * nx + ix] = true;
            spans[(iz * nx + ix) * 2] = (float) lo;
            spans[(iz * nx + ix) * 2 + 1] = (float) hi;
        }
        return merge(bounds, nx, nz, dx, dz, solid, spans);
    }

    private static double[][] planes(float[][] vertices, int[][] faces, float[] center) {
        ArrayList<double[]> out = new ArrayList<>();
        for (int[] face : faces) {
            if (face[0] < 0 || face[1] < 0 || face[2] < 0 || face[0] >= vertices.length || face[1] >= vertices.length || face[2] >= vertices.length) continue;
            float[] a = vertices[face[0]], b = vertices[face[1]], c = vertices[face[2]];
            double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
            double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
            double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length < 1e-9) continue;
            nx /= length; ny /= length; nz /= length;
            double d = -(nx * a[0] + ny * a[1] + nz * a[2]);
            if (nx * center[0] + ny * center[1] + nz * center[2] + d > 0) { nx = -nx; ny = -ny; nz = -nz; d = -d; }
            if (!supporting(vertices, nx, ny, nz, d)) continue;
            out.add(new double[] {nx, ny, nz, d});
        }
        return out.toArray(double[][]::new);
    }

    private static boolean supporting(float[][] vertices, double nx, double ny, double nz, double d) {
        for (float[] v : vertices) if (nx * v[0] + ny * v[1] + nz * v[2] + d > .02) return false;
        return true;
    }

    private static List<float[]> meshIntervals(float[][] vertices, int[][] faces, double cell) {
        float[] bounds = vertexBounds(vertices);
        int nx = axis(bounds, 0, cell), nz = axis(bounds, 2, cell);
        double dx = (bounds[3] - bounds[0]) / nx, dz = (bounds[5] - bounds[2]) / nz;
        ArrayList<double[]>[] hits = new ArrayList[nx * nz];
        for (int[] face : faces) {
            if (face[0] < 0 || face[1] < 0 || face[2] < 0 || face[0] >= vertices.length || face[1] >= vertices.length || face[2] >= vertices.length) continue;
            float[] a = vertices[face[0]], b = vertices[face[1]], c = vertices[face[2]];
            float minX = Math.min(a[0], Math.min(b[0], c[0])), maxX = Math.max(a[0], Math.max(b[0], c[0]));
            float minZ = Math.min(a[2], Math.min(b[2], c[2])), maxZ = Math.max(a[2], Math.max(b[2], c[2]));
            int x0 = Math.clamp((int) Math.floor((minX - bounds[0]) / dx), 0, nx - 1), x1 = Math.clamp((int) Math.floor((maxX - bounds[0]) / dx), 0, nx - 1);
            int z0 = Math.clamp((int) Math.floor((minZ - bounds[2]) / dz), 0, nz - 1), z1 = Math.clamp((int) Math.floor((maxZ - bounds[2]) / dz), 0, nz - 1);
            for (int iz = z0; iz <= z1; iz++) for (int ix = x0; ix <= x1; ix++) {
                double x = bounds[0] + (ix + .5) * dx, z = bounds[2] + (iz + .5) * dz;
                double v0x = c[0] - a[0], v0z = c[2] - a[2];
                double v1x = b[0] - a[0], v1z = b[2] - a[2];
                double v2x = x - a[0], v2z = z - a[2];
                double denominator = v0x * v1z - v1x * v0z;
                if (Math.abs(denominator) < 1e-12) continue;
                double u = (v2x * v1z - v1x * v2z) / denominator;
                double v = (v0x * v2z - v2x * v0z) / denominator;
                if (u < -1e-9 || v < -1e-9 || u + v > 1 + 1e-9) continue;
                double y = u * c[1] + v * b[1] + (1 - u - v) * a[1];
                int at = iz * nx + ix;
                if (hits[at] == null) hits[at] = new ArrayList<>();
                hits[at].add(new double[] {y});
            }
        }
        int layers = 0;
        for (ArrayList<double[]> hit : hits) if (hit != null) layers = Math.max(layers, hit.size() / 2);
        ArrayList<float[]> out = new ArrayList<>();
        for (int layer = 0; layer < layers; layer++) {
            boolean[] solid = new boolean[nx * nz];
            float[] spans = new float[nx * nz * 2];
            for (int at = 0; at < hits.length; at++) {
                ArrayList<double[]> hit = hits[at];
                if (hit == null || hit.size() < (layer + 1) * 2) continue;
                hit.sort(Comparator.comparingDouble(v -> v[0]));
                double lo = hit.get(layer * 2)[0], hi = hit.get(layer * 2 + 1)[0];
                if (!(hi > lo + 1e-6)) continue;
                solid[at] = true;
                spans[at * 2] = (float) lo;
                spans[at * 2 + 1] = (float) hi;
            }
            out.addAll(merge(bounds, nx, nz, dx, dz, solid, spans));
        }
        return out;
    }

    private static List<float[]> merge(float[] bounds, int nx, int nz, double dx, double dz, boolean[] solid, float[] spans) {
        ArrayList<float[]> out = new ArrayList<>();
        boolean[] used = new boolean[nx * nz];
        for (int iz = 0; iz < nz; iz++) for (int ix = 0; ix < nx; ix++) {
            int at = iz * nx + ix;
            if (!solid[at] || used[at]) continue;
            float lo = spans[at * 2], hi = spans[at * 2 + 1];
            int ex = ix;
            while (ex + 1 < nx) {
                int next = iz * nx + ex + 1;
                if (!solid[next] || used[next] || !same(spans, next, lo, hi)) break;
                ex++;
            }
            int ez = iz;
            while (ez + 1 < nz) {
                int row = (ez + 1) * nx;
                boolean fits = true;
                for (int k = ix; k <= ex; k++) {
                    int next = row + k;
                    if (!solid[next] || used[next] || !same(spans, next, lo, hi)) { fits = false; break; }
                }
                if (!fits) break;
                ez++;
            }
            for (int z = iz; z <= ez; z++) for (int k = ix; k <= ex; k++) used[z * nx + k] = true;
            out.add(new float[] {(float) (bounds[0] + ix * dx), lo, (float) (bounds[2] + iz * dz), (float) (bounds[0] + (ex + 1) * dx), hi, (float) (bounds[2] + (ez + 1) * dz)});
        }
        return out;
    }

    private static boolean same(float[] spans, int at, float lo, float hi) {
        return Math.abs(spans[at * 2] - lo) < 1e-4f && Math.abs(spans[at * 2 + 1] - hi) < 1e-4f;
    }

    private static int axis(float[] bounds, int axis, double cell) {
        return Math.clamp((int) Math.ceil((bounds[axis + 3] - bounds[axis]) / cell), 1, MAX_AXIS);
    }

    private static float[] bounds(List<RbxCsg.Hull> hulls) {
        float[] b = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (RbxCsg.Hull hull : hulls) for (float[] v : hull.vertices()) for (int i = 0; i < 3; i++) {
            if (!Float.isFinite(v[i])) continue;
            b[i] = Math.min(b[i], v[i]);
            b[i + 3] = Math.max(b[i + 3], v[i]);
        }
        return b;
    }

    private static float[] vertexBounds(float[][] vertices) {
        float[] b = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (float[] v : vertices) for (int i = 0; i < 3; i++) {
            b[i] = Math.min(b[i], v[i]);
            b[i + 3] = Math.max(b[i + 3], v[i]);
        }
        return b;
    }

    private static RbxCsg.Hull hullOf(List<RbxCsg.Hull> hulls) {
        ArrayList<float[]> points = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (RbxCsg.Hull hull : hulls) for (float[] v : hull.vertices()) {
            if (!Float.isFinite(v[0]) || !Float.isFinite(v[1]) || !Float.isFinite(v[2])) continue;
            long key = ((long) Math.clamp(Math.round(v[0] * 1000), -(1 << 20), (1 << 20) - 1) & 0x1fffff) << 42
                | ((long) Math.clamp(Math.round(v[1] * 1000), -(1 << 20), (1 << 20) - 1) & 0x1fffff) << 21
                | (Math.clamp(Math.round(v[2] * 1000), -(1 << 20), (1 << 20) - 1) & 0x1fffff);
            if (seen.add(key)) points.add(v);
        }
        if (points.size() < 4) return null;
        int n = points.size();
        int i0 = 0, i1 = 0;
        double best = -1;
        for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
            double d = distance2(points.get(i), points.get(j));
            if (d > best) { best = d; i0 = i; i1 = j; }
        }
        if (best < 1e-10) return null;
        float[] p0 = points.get(i0), p1 = points.get(i1);
        int i2 = -1;
        best = -1;
        for (int i = 0; i < n; i++) {
            float[] p = points.get(i);
            double ux = p1[0] - p0[0], uy = p1[1] - p0[1], uz = p1[2] - p0[2];
            double vx = p[0] - p0[0], vy = p[1] - p0[1], vz = p[2] - p0[2];
            double cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx;
            double d = cx * cx + cy * cy + cz * cz;
            if (d > best) { best = d; i2 = i; }
        }
        if (i2 < 0 || best < 1e-10) return null;
        float[] p2 = points.get(i2);
        double ux = p1[0] - p0[0], uy = p1[1] - p0[1], uz = p1[2] - p0[2];
        double vx = p2[0] - p0[0], vy = p2[1] - p0[1], vz = p2[2] - p0[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-9) return null;
        nx /= length; ny /= length; nz /= length;
        double d0 = nx * p0[0] + ny * p0[1] + nz * p0[2];
        int i3 = -1;
        best = -1;
        for (int i = 0; i < n; i++) {
            float[] p = points.get(i);
            double d = Math.abs(nx * p[0] + ny * p[1] + nz * p[2] - d0);
            if (d > best) { best = d; i3 = i; }
        }
        if (i3 < 0 || best < 1e-7) return null;
        float[] inside = new float[3];
        for (int i : new int[] {i0, i1, i2, i3}) { inside[0] += points.get(i)[0] * .25f; inside[1] += points.get(i)[1] * .25f; inside[2] += points.get(i)[2] * .25f; }
        ArrayList<int[]> faces = new ArrayList<>();
        addFace(points, faces, i0, i1, i2, inside);
        addFace(points, faces, i0, i1, i3, inside);
        addFace(points, faces, i0, i2, i3, inside);
        addFace(points, faces, i1, i2, i3, inside);
        boolean[] initial = new boolean[n];
        initial[i0] = initial[i1] = initial[i2] = initial[i3] = true;
        for (int q = 0; q < n; q++) {
            if (initial[q]) continue;
            float[] point = points.get(q);
            ArrayList<int[]> visible = new ArrayList<>();
            for (int[] face : faces) if (side(points, face, point) > 1e-6) visible.add(face);
            if (visible.isEmpty()) continue;
            HashMap<Long, Integer> edges = new HashMap<>();
            for (int[] face : visible) for (int k = 0; k < 3; k++) edges.merge(edge(face[k], face[(k + 1) % 3]), 1, Integer::sum);
            faces.removeAll(visible);
            for (var entry : edges.entrySet()) {
                if (entry.getValue() != 1) continue;
                int a = (int) (entry.getKey() >> 32), b = (int) (long) entry.getKey();
                addFace(points, faces, a, b, q, inside);
            }
        }
        if (faces.size() < 4) return null;
        return new RbxCsg.Hull(points.toArray(float[][]::new), faces.toArray(int[][]::new));
    }

    private static void addFace(List<float[]> points, List<int[]> faces, int a, int b, int c, float[] inside) {
        float[] pa = points.get(a), pb = points.get(b), pc = points.get(c);
        double ux = pb[0] - pa[0], uy = pb[1] - pa[1], uz = pb[2] - pa[2];
        double vx = pc[0] - pa[0], vy = pc[1] - pa[1], vz = pc[2] - pa[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        if (nx * nx + ny * ny + nz * nz < 1e-18) return;
        if (nx * (inside[0] - pa[0]) + ny * (inside[1] - pa[1]) + nz * (inside[2] - pa[2]) > 0) faces.add(new int[] {a, c, b});
        else faces.add(new int[] {a, b, c});
    }

    private static double side(List<float[]> points, int[] face, float[] point) {
        float[] a = points.get(face[0]), b = points.get(face[1]), c = points.get(face[2]);
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-12) return 0;
        return (nx * (point[0] - a[0]) + ny * (point[1] - a[1]) + nz * (point[2] - a[2])) / length;
    }

    private static long edge(int a, int b) { return (long) a << 32 | (b & 0xffffffffL); }

    private static double distance2(float[] a, float[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return x * x + y * y + z * z;
    }
}
