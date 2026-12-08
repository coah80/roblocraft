package com.roblocraft.physics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

public final class ConvexShape {
    final double[] v;
    final int vertexCount;
    final double[] n;
    final int faceCount;
    final int[][] face;
    final int[] edge;
    final int[] edgeFace;
    final int edgeCount;
    final double[] center = new double[3];
    final double[] min = new double[3], max = new double[3];

    private static ConvexShape of(double[] v, List<double[]> planes) {
        int count = v.length / 3;
        double extent = 0;
        for (int k = 0; k < 3; k++) { double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY; for (int i = 0; i < count; i++) { lo = Math.min(lo, v[i * 3 + k]); hi = Math.max(hi, v[i * 3 + k]); } extent = Math.max(extent, hi - lo); }
        double eps = Math.max(extent * 1e-4, 1e-9);
        List<double[]> normals = new ArrayList<>();
        List<int[]> loops = new ArrayList<>();
        for (double[] plane : planes) {
            int[] loop = loop(v, plane, eps);
            if (loop.length < 3) continue;
            normals.add(plane);
            loops.add(loop);
        }
        double[] n = new double[normals.size() * 3];
        for (int f = 0; f < normals.size(); f++) { double[] p = normals.get(f); n[f * 3] = p[0]; n[f * 3 + 1] = p[1]; n[f * 3 + 2] = p[2]; }
        return new ConvexShape(v, n, loops.toArray(int[][]::new));
    }

    private ConvexShape(double[] v, double[] n, int[][] face) {
        this.v = v;
        vertexCount = v.length / 3;
        for (int i = 0; i < vertexCount; i++) for (int k = 0; k < 3; k++) center[k] += v[i * 3 + k] / vertexCount;
        Arrays.fill(min, Double.POSITIVE_INFINITY);
        Arrays.fill(max, Double.NEGATIVE_INFINITY);
        for (int i = 0; i < vertexCount; i++) for (int k = 0; k < 3; k++) { min[k] = Math.min(min[k], v[i * 3 + k]); max[k] = Math.max(max[k], v[i * 3 + k]); }
        this.n = n;
        this.face = face;
        faceCount = face.length;
        HashMap<Long, Integer> open = new HashMap<>();
        int[] edges = new int[64], faces = new int[64];
        int count = 0;
        for (int f = 0; f < faceCount; f++) {
            int[] loop = face[f];
            for (int i = 0; i < loop.length; i++) {
                int a = loop[i], b = loop[(i + 1) % loop.length];
                long key = (long) Math.min(a, b) << 32 | Math.max(a, b);
                Integer other = open.remove(key);
                if (other == null) { open.put(key, f); continue; }
                if (other == f) continue;
                if (count * 2 + 2 > edges.length) { edges = Arrays.copyOf(edges, edges.length * 2); faces = Arrays.copyOf(faces, faces.length * 2); }
                edges[count * 2] = a; edges[count * 2 + 1] = b;
                faces[count * 2] = other; faces[count * 2 + 1] = f;
                count++;
            }
        }
        edge = Arrays.copyOf(edges, count * 2);
        edgeFace = Arrays.copyOf(faces, count * 2);
        edgeCount = count;
    }

    private static int[] loop(double[] v, double[] plane, double eps) {
        int vertexCount = v.length / 3;
        int[] on = new int[vertexCount];
        int k = 0;
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < vertexCount; i++) {
            double d = plane[0] * v[i * 3] + plane[1] * v[i * 3 + 1] + plane[2] * v[i * 3 + 2] - plane[3];
            if (Math.abs(d) <= eps * 4) { on[k++] = i; cx += v[i * 3]; cy += v[i * 3 + 1]; cz += v[i * 3 + 2]; }
        }
        if (k < 3) return new int[0];
        cx /= k; cy /= k; cz /= k;
        double ux, uy, uz;
        if (Math.abs(plane[0]) < .9) { ux = 0; uy = plane[2]; uz = -plane[1]; } else { ux = -plane[2]; uy = 0; uz = plane[0]; }
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul;
        double wx = plane[1] * uz - plane[2] * uy, wy = plane[2] * ux - plane[0] * uz, wz = plane[0] * uy - plane[1] * ux;
        Integer[] order = new Integer[k];
        double[] angle = new double[vertexCount];
        for (int i = 0; i < k; i++) {
            int id = on[i];
            double dx = v[id * 3] - cx, dy = v[id * 3 + 1] - cy, dz = v[id * 3 + 2] - cz;
            angle[id] = Math.atan2(dx * wx + dy * wy + dz * wz, dx * ux + dy * uy + dz * uz);
            order[i] = id;
        }
        Arrays.sort(order, (p, q) -> Double.compare(angle[p], angle[q]));
        int[] out = new int[k];
        for (int i = 0; i < k; i++) out[i] = order[i];
        return out;
    }

    public static ConvexShape fromTriangles(float[][] vertices, int[][] triangles, double[] center, double[] scale) {
        int count = vertices.length;
        if (count == 0) return null;
        double[] raw = new double[count * 3];
        for (int i = 0; i < count; i++) for (int k = 0; k < 3; k++) raw[i * 3 + k] = (vertices[i][k] - center[k]) * scale[k];
        ConvexShape shape = fromTriangles(raw, triangles);
        if (shape != null && shape.valid()) return shape;
        double[] points = unique(raw);
        if (points.length / 3 > HULL_LIMIT) points = extremes(points);
        ConvexShape rebuilt = hull(points);
        return rebuilt != null ? rebuilt : bounds(points);
    }

    private static final int HULL_LIMIT = 1024;
    private static final double[] DIRECTIONS = directions(256);

    private static double[] directions(int count) {
        double[] out = new double[count * 3];
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < count; i++) {
            double y = 1 - 2 * (i + .5) / count, r = Math.sqrt(1 - y * y), a = golden * i;
            out[i * 3] = Math.cos(a) * r; out[i * 3 + 1] = y; out[i * 3 + 2] = Math.sin(a) * r;
        }
        return out;
    }

    private static double[] extremes(double[] points) {
        int count = points.length / 3;
        boolean[] keep = new boolean[count];
        for (int d = 0; d < DIRECTIONS.length / 3; d++) {
            double dx = DIRECTIONS[d * 3], dy = DIRECTIONS[d * 3 + 1], dz = DIRECTIONS[d * 3 + 2], best = Double.NEGATIVE_INFINITY;
            int at = 0;
            for (int i = 0; i < count; i++) { double s = points[i * 3] * dx + points[i * 3 + 1] * dy + points[i * 3 + 2] * dz; if (s > best) { best = s; at = i; } }
            keep[at] = true;
        }
        int k = 0;
        double[] out = new double[count * 3];
        for (int i = 0; i < count; i++) if (keep[i]) { out[k * 3] = points[i * 3]; out[k * 3 + 1] = points[i * 3 + 1]; out[k * 3 + 2] = points[i * 3 + 2]; k++; }
        return Arrays.copyOf(out, k * 3);
    }

    private static double[] slab(double[] p, double[] plane, double thick) {
        int count = p.length / 3;
        double[] out = new double[count * 6];
        for (int i = 0; i < count; i++) for (int k = 0; k < 3; k++) { out[i * 6 + k] = p[i * 3 + k] + plane[k] * thick; out[i * 6 + 3 + k] = p[i * 3 + k] - plane[k] * thick; }
        return out;
    }

    private static ConvexShape hull(double[] p) { return hull(p, false); }

    private static ConvexShape hull(double[] p, boolean flat) {
        int count = p.length / 3;
        if (count < 4) return null;
        int[] loAt = new int[3], hiAt = new int[3];
        for (int i = 1; i < count; i++) for (int k = 0; k < 3; k++) { if (p[i * 3 + k] < p[loAt[k] * 3 + k]) loAt[k] = i; if (p[i * 3 + k] > p[hiAt[k] * 3 + k]) hiAt[k] = i; }
        int axis = 0;
        for (int k = 1; k < 3; k++) if (p[hiAt[k] * 3 + k] - p[loAt[k] * 3 + k] > p[hiAt[axis] * 3 + axis] - p[loAt[axis] * 3 + axis]) axis = k;
        double extent = p[hiAt[axis] * 3 + axis] - p[loAt[axis] * 3 + axis];
        if (!(extent > 1e-9)) return null;
        double eps = extent * 1e-5;
        int a = loAt[axis], b = hiAt[axis], c = -1, d = -1;
        double best = 0;
        for (int i = 0; i < count; i++) {
            double cx = cross(p, a, b, i, 0), cy = cross(p, a, b, i, 1), cz = cross(p, a, b, i, 2), s = cx * cx + cy * cy + cz * cz;
            if (s > best) { best = s; c = i; }
        }
        if (c < 0 || Math.sqrt(best) <= eps * extent * 10) return null;
        double[] plane = plane(p, a, b, c);
        best = 0;
        for (int i = 0; i < count; i++) { double s = Math.abs(plane[0] * p[i * 3] + plane[1] * p[i * 3 + 1] + plane[2] * p[i * 3 + 2] - plane[3]); if (s > best) { best = s; d = i; } }
        if (d < 0 || best <= eps * 10) return flat ? null : hull(slab(p, plane, Math.max(extent * 1e-3, .005)), true);
        double[] inside = new double[3];
        for (int k = 0; k < 3; k++) inside[k] = (p[a * 3 + k] + p[b * 3 + k] + p[c * 3 + k] + p[d * 3 + k]) / 4;
        List<int[]> tris = new ArrayList<>();
        List<double[]> planes = new ArrayList<>();
        int[][] start = {{a, b, c}, {a, b, d}, {a, c, d}, {b, c, d}};
        for (int[] t : start) {
            double[] q = plane(p, t[0], t[1], t[2]);
            if (q[0] * inside[0] + q[1] * inside[1] + q[2] * inside[2] > q[3]) { int swap = t[1]; t[1] = t[2]; t[2] = swap; q = plane(p, t[0], t[1], t[2]); }
            tris.add(t); planes.add(q);
        }
        Integer[] order = new Integer[count];
        double[] far = new double[count];
        for (int i = 0; i < count; i++) { order[i] = i; double x = p[i * 3] - inside[0], y = p[i * 3 + 1] - inside[1], z = p[i * 3 + 2] - inside[2]; far[i] = x * x + y * y + z * z; }
        Arrays.sort(order, (x, y) -> Double.compare(far[y], far[x]));
        boolean[] seen = new boolean[count];
        seen[a] = seen[b] = seen[c] = seen[d] = true;
        HashMap<Long, Integer> owner = new HashMap<>();
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int at : order) {
            if (seen[at]) continue;
            double px = p[at * 3], py = p[at * 3 + 1], pz = p[at * 3 + 2];
            int top = -1;
            double most = eps;
            for (int f = 0; f < tris.size(); f++) { double[] q = planes.get(f); double s = q[0] * px + q[1] * py + q[2] * pz - q[3]; if (s > most) { most = s; top = f; } }
            if (top < 0) continue;
            owner.clear();
            for (int f = 0; f < tris.size(); f++) { int[] t = tris.get(f); for (int e = 0; e < 3; e++) owner.put(key(t[e], t[(e + 1) % 3]), f); }
            boolean[] lit = new boolean[tris.size()];
            lit[top] = true;
            queue.clear();
            queue.add(top);
            while (!queue.isEmpty()) {
                int[] t = tris.get(queue.poll());
                for (int e = 0; e < 3; e++) {
                    Integer g = owner.get(key(t[(e + 1) % 3], t[e]));
                    if (g == null || lit[g]) continue;
                    double[] q = planes.get(g);
                    if (q[0] * px + q[1] * py + q[2] * pz - q[3] > eps) { lit[g] = true; queue.add(g); }
                }
            }
            HashMap<Integer, Integer> horizon = new HashMap<>();
            boolean simple = true;
            for (int f = 0; f < tris.size() && simple; f++) {
                if (!lit[f]) continue;
                int[] t = tris.get(f);
                for (int e = 0; e < 3; e++) {
                    int u = t[e], w = t[(e + 1) % 3];
                    Integer g = owner.get(key(w, u));
                    if (g != null && lit[g]) continue;
                    if (horizon.put(u, w) != null) { simple = false; break; }
                }
            }
            if (!simple || horizon.size() < 3) continue;
            int first = horizon.keySet().iterator().next(), walk = first, steps = 0;
            do { Integer to = horizon.get(walk); if (to == null) { steps = -1; break; } walk = to; steps++; } while (walk != first && steps <= horizon.size());
            if (steps != horizon.size()) continue;
            List<int[]> keep = new ArrayList<>(tris.size() + horizon.size());
            List<double[]> keepPlanes = new ArrayList<>(tris.size() + horizon.size());
            for (int f = 0; f < tris.size(); f++) if (!lit[f]) { keep.add(tris.get(f)); keepPlanes.add(planes.get(f)); }
            for (var edge : horizon.entrySet()) { int u = edge.getKey(), w = edge.getValue(); keep.add(new int[] {u, w, at}); keepPlanes.add(plane(p, u, w, at)); }
            tris = keep;
            planes = keepPlanes;
            seen[at] = true;
        }
        return merged(p, tris, planes, extent);
    }

    private static ConvexShape merged(double[] p, List<int[]> tris, List<double[]> planes, double extent) {
        int faces = tris.size();
        double cx = 0, cy = 0, cz = 0;
        for (int[] t : tris) for (int v : t) { cx += p[v * 3]; cy += p[v * 3 + 1]; cz += p[v * 3 + 2]; }
        cx /= faces * 3; cy /= faces * 3; cz /= faces * 3;
        for (double[] q : planes) if (q[0] * cx + q[1] * cy + q[2] * cz > q[3]) for (int k = 0; k < 4; k++) q[k] = -q[k];
        HashMap<Long, Integer> owner = new HashMap<>();
        for (int f = 0; f < faces; f++) { int[] t = tris.get(f); for (int e = 0; e < 3; e++) owner.put(key(t[e], t[(e + 1) % 3]), f); }
        int[] root = new int[faces];
        for (int f = 0; f < faces; f++) root[f] = f;
        double flat = extent * 1e-4;
        boolean[] sliver = new boolean[faces];
        int[][] near = new int[faces][3];
        for (int f = 0; f < faces; f++) {
            int[] t = tris.get(f);
            double[] q = planes.get(f);
            double longest = 0;
            for (int e = 0; e < 3; e++) {
                int u = t[e], w = t[(e + 1) % 3];
                double dx = p[w * 3] - p[u * 3], dy = p[w * 3 + 1] - p[u * 3 + 1], dz = p[w * 3 + 2] - p[u * 3 + 2];
                longest = Math.max(longest, dx * dx + dy * dy + dz * dz);
                Integer g = owner.get(key(w, u));
                if (g == null) return null;
                near[f][e] = g;
            }
            sliver[f] = q[0] * q[0] + q[1] * q[1] + q[2] * q[2] < .5 || triangleArea(p, t) < longest * 2e-3;
        }
        for (int f = 0; f < faces; f++) {
            if (sliver[f]) continue;
            double[] q = planes.get(f);
            for (int g : near[f]) {
                if (sliver[g]) continue;
                double[] r = planes.get(g);
                if (q[0] * r[0] + q[1] * r[1] + q[2] * r[2] < 1 - 1e-4 || off(p, q, tris.get(g)) > flat) continue;
                int x = find(root, f), y = find(root, g);
                if (x != y) root[Math.max(x, y)] = Math.min(x, y);
            }
        }
        boolean[] placed = new boolean[faces];
        for (int f = 0; f < faces; f++) placed[f] = !sliver[f];
        for (int pass = 0; pass < 2; pass++) for (boolean moved = true; moved; ) {
            moved = false;
            for (int f = 0; f < faces; f++) {
                if (placed[f]) continue;
                int host = -1;
                double fit = pass == 0 ? flat : Double.POSITIVE_INFINITY;
                for (int g : near[f]) {
                    if (!placed[g]) continue;
                    int at = find(root, g);
                    double o = off(p, planes.get(at), tris.get(f));
                    if (o <= fit) { fit = o; host = at; }
                }
                if (host < 0) continue;
                root[f] = host;
                placed[f] = moved = true;
            }
        }
        HashMap<Integer, List<Integer>> groups = new HashMap<>();
        for (int f = 0; f < faces; f++) groups.computeIfAbsent(find(root, f), x -> new ArrayList<>()).add(f);
        List<double[]> normals = new ArrayList<>();
        List<int[]> loops = new ArrayList<>();
        for (List<Integer> group : groups.values()) {
            double nx = 0, ny = 0, nz = 0;
            for (int f : group) { int[] t = tris.get(f); double[] q = planes.get(f); double area = triangleArea(p, t); nx += q[0] * area; ny += q[1] * area; nz += q[2] * area; }
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            int[] loop = len > 0 ? boundary(tris, group, root) : null;
            boolean ok = loop != null;
            if (ok) {
                nx /= len; ny /= len; nz /= len;
                double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
                for (int f : group) for (int v : tris.get(f)) { double s = nx * p[v * 3] + ny * p[v * 3 + 1] + nz * p[v * 3 + 2]; lo = Math.min(lo, s); hi = Math.max(hi, s); }
                ok = hi - lo <= flat;
            }
            if (ok) { normals.add(new double[] {nx, ny, nz}); loops.add(loop); continue; }
            for (int f : group) { double[] q = planes.get(sliver[f] ? find(root, f) : f); normals.add(new double[] {q[0], q[1], q[2]}); loops.add(tris.get(f).clone()); }
        }
        int[] remap = new int[p.length / 3];
        Arrays.fill(remap, -1);
        int used = 0;
        for (int[] loop : loops) for (int v : loop) if (remap[v] < 0) remap[v] = used++;
        double[] v = new double[used * 3];
        for (int i = 0; i < remap.length; i++) if (remap[i] >= 0) { v[remap[i] * 3] = p[i * 3]; v[remap[i] * 3 + 1] = p[i * 3 + 1]; v[remap[i] * 3 + 2] = p[i * 3 + 2]; }
        double[] n = new double[normals.size() * 3];
        int[][] face = new int[loops.size()][];
        for (int f = 0; f < loops.size(); f++) {
            double[] q = normals.get(f); n[f * 3] = q[0]; n[f * 3 + 1] = q[1]; n[f * 3 + 2] = q[2];
            int[] loop = loops.get(f); face[f] = new int[loop.length];
            for (int k = 0; k < loop.length; k++) face[f][k] = remap[loop[k]];
        }
        ConvexShape shape = new ConvexShape(v, n, face);
        return shape.faceCount >= 4 && shape.valid() ? shape : null;
    }

    private static int[] boundary(List<int[]> tris, List<Integer> group, int[] root) {
        if (group.size() == 1) return tris.get(group.get(0)).clone();
        HashMap<Long, Integer> inGroup = new HashMap<>();
        int id = find(root, group.get(0));
        for (int f : group) { int[] t = tris.get(f); for (int e = 0; e < 3; e++) inGroup.put(key(t[e], t[(e + 1) % 3]), f); }
        HashMap<Integer, Integer> next = new HashMap<>();
        for (int f : group) {
            int[] t = tris.get(f);
            for (int e = 0; e < 3; e++) {
                int u = t[e], w = t[(e + 1) % 3];
                Integer back = inGroup.get(key(w, u));
                if (back != null && find(root, back) == id) continue;
                if (next.put(u, w) != null) return null;
            }
        }
        if (next.size() < 3) return null;
        int first = next.keySet().iterator().next(), at = first, k = 0;
        int[] loop = new int[next.size()];
        do {
            if (k == loop.length) return null;
            loop[k++] = at;
            Integer to = next.get(at);
            if (to == null) return null;
            at = to;
        } while (at != first);
        return k == loop.length ? loop : null;
    }

    private static double off(double[] p, double[] q, int[] t) {
        double worst = 0;
        for (int v : t) worst = Math.max(worst, Math.abs(q[0] * p[v * 3] + q[1] * p[v * 3 + 1] + q[2] * p[v * 3 + 2] - q[3]));
        return worst;
    }

    private static int find(int[] root, int x) { while (root[x] != x) { root[x] = root[root[x]]; x = root[x]; } return x; }

    private static long key(int u, int w) { return (long) u << 32 | (w & 0xffffffffL); }

    private static double cross(double[] p, int a, int b, int i, int axis) {
        double ux = p[b * 3] - p[a * 3], uy = p[b * 3 + 1] - p[a * 3 + 1], uz = p[b * 3 + 2] - p[a * 3 + 2];
        double wx = p[i * 3] - p[a * 3], wy = p[i * 3 + 1] - p[a * 3 + 1], wz = p[i * 3 + 2] - p[a * 3 + 2];
        return axis == 0 ? uy * wz - uz * wy : axis == 1 ? uz * wx - ux * wz : ux * wy - uy * wx;
    }

    private static double[] plane(double[] p, int a, int b, int c) {
        double ux = p[b * 3] - p[a * 3], uy = p[b * 3 + 1] - p[a * 3 + 1], uz = p[b * 3 + 2] - p[a * 3 + 2];
        double wx = p[c * 3] - p[a * 3], wy = p[c * 3 + 1] - p[a * 3 + 1], wz = p[c * 3 + 2] - p[a * 3 + 2];
        double nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx, len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 0) { nx /= len; ny /= len; nz /= len; }
        return new double[] {nx, ny, nz, nx * p[a * 3] + ny * p[a * 3 + 1] + nz * p[a * 3 + 2]};
    }

    private static double triangleArea(double[] p, int[] t) {
        double cx = cross(p, t[0], t[1], t[2], 0), cy = cross(p, t[0], t[1], t[2], 1), cz = cross(p, t[0], t[1], t[2], 2);
        return Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    private static ConvexShape bounds(double[] points) {
        int count = points.length / 3;
        if (count == 0) return null;
        double[] lo = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}, hi = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (int i = 0; i < count; i++) for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], points[i * 3 + k]); hi[k] = Math.max(hi[k], points[i * 3 + k]); }
        double extent = Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2])), thick = Math.max(extent * 1e-3, .005);
        for (int k = 0; k < 3; k++) if (hi[k] - lo[k] < thick) { double mid = (hi[k] + lo[k]) * .5; lo[k] = mid - thick; hi[k] = mid + thick; }
        double[] v = new double[24];
        for (int i = 0; i < 8; i++) { v[i * 3] = (i & 1) == 0 ? lo[0] : hi[0]; v[i * 3 + 1] = (i & 2) == 0 ? lo[1] : hi[1]; v[i * 3 + 2] = (i & 4) == 0 ? lo[2] : hi[2]; }
        return fromPoints(v);
    }

    boolean valid() {
        double extent = 0;
        for (int k = 0; k < 3; k++) extent = Math.max(extent, max[k] - min[k]);
        double eps = extent * 1e-3;
        for (int f = 0; f < faceCount; f++) {
            int p = face[f][0];
            double d = n[f * 3] * v[p * 3] + n[f * 3 + 1] * v[p * 3 + 1] + n[f * 3 + 2] * v[p * 3 + 2];
            for (int i = 0; i < vertexCount; i++) if (n[f * 3] * v[i * 3] + n[f * 3 + 1] * v[i * 3 + 1] + n[f * 3 + 2] * v[i * 3 + 2] - d > eps) return false;
        }
        return edgeCount == vertexCount + faceCount - 2;
    }

    private static double[] unique(double[] raw) {
        int count = raw.length / 3;
        double extent = 0;
        for (int k = 0; k < 3; k++) { double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY; for (int i = 0; i < count; i++) { lo = Math.min(lo, raw[i * 3 + k]); hi = Math.max(hi, raw[i * 3 + k]); } extent = Math.max(extent, hi - lo); }
        double weld = Math.max(extent * 1e-5, 1e-9);
        double[] out = new double[raw.length];
        int k = 0;
        outer:
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < k; j++) if (Math.abs(out[j * 3] - raw[i * 3]) <= weld && Math.abs(out[j * 3 + 1] - raw[i * 3 + 1]) <= weld && Math.abs(out[j * 3 + 2] - raw[i * 3 + 2]) <= weld) continue outer;
            out[k * 3] = raw[i * 3]; out[k * 3 + 1] = raw[i * 3 + 1]; out[k * 3 + 2] = raw[i * 3 + 2];
            k++;
        }
        return Arrays.copyOf(out, k * 3);
    }

    static ConvexShape fromTriangles(double[] raw, int[][] triangles) {
        int count = raw.length / 3;
        if (count < 4) return null;
        double extent = 0;
        for (int k = 0; k < 3; k++) { double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY; for (int i = 0; i < count; i++) { lo = Math.min(lo, raw[i * 3 + k]); hi = Math.max(hi, raw[i * 3 + k]); } extent = Math.max(extent, hi - lo); }
        if (!(extent > 1e-7)) return null;
        double weld = extent * 1e-5;
        int[] map = new int[count];
        double[] kept = new double[count * 3];
        int k = 0;
        HashMap<Long, Integer> cells = new HashMap<>();
        for (int i = 0; i < count; i++) {
            double x = raw[i * 3], y = raw[i * 3 + 1], z = raw[i * 3 + 2];
            long key = (Math.round(x / weld) * 73856093L) ^ (Math.round(y / weld) * 19349663L) ^ (Math.round(z / weld) * 83492791L);
            Integer at = cells.get(key);
            if (at != null && Math.abs(kept[at * 3] - x) <= weld && Math.abs(kept[at * 3 + 1] - y) <= weld && Math.abs(kept[at * 3 + 2] - z) <= weld) { map[i] = at; continue; }
            kept[k * 3] = x; kept[k * 3 + 1] = y; kept[k * 3 + 2] = z;
            cells.put(key, k);
            map[i] = k++;
        }
        double[] v = Arrays.copyOf(kept, k * 3);
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < k; i++) { cx += v[i * 3] / k; cy += v[i * 3 + 1] / k; cz += v[i * 3 + 2] / k; }
        double eps = extent * 1e-4;
        List<double[]> planes = new ArrayList<>();
        for (int[] t : triangles) {
            if (t.length < 3) continue;
            int a = map[t[0]], b = map[t[1]], c = map[t[2]];
            if (a == b || b == c || a == c) continue;
            double e1x = v[b * 3] - v[a * 3], e1y = v[b * 3 + 1] - v[a * 3 + 1], e1z = v[b * 3 + 2] - v[a * 3 + 2];
            double e2x = v[c * 3] - v[a * 3], e2y = v[c * 3 + 1] - v[a * 3 + 1], e2z = v[c * 3 + 2] - v[a * 3 + 2];
            double nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < extent * extent * 1e-9) continue;
            nx /= len; ny /= len; nz /= len;
            double d = nx * v[a * 3] + ny * v[a * 3 + 1] + nz * v[a * 3 + 2];
            if (nx * cx + ny * cy + nz * cz > d) { nx = -nx; ny = -ny; nz = -nz; d = -d; }
            addPlane(planes, v, k, nx, ny, nz, d, eps);
        }
        if (planes.size() < 4) return null;
        ConvexShape shape = of(v, planes);
        return shape.faceCount < 4 ? null : shape;
    }

    static ConvexShape fromPoints(double[] v) {
        int count = v.length / 3;
        double extent = 0;
        for (int k = 0; k < 3; k++) { double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY; for (int i = 0; i < count; i++) { lo = Math.min(lo, v[i * 3 + k]); hi = Math.max(hi, v[i * 3 + k]); } extent = Math.max(extent, hi - lo); }
        double eps = Math.max(extent * 1e-4, 1e-9);
        List<double[]> planes = new ArrayList<>();
        for (int a = 0; a < count; a++) for (int b = a + 1; b < count; b++) for (int c = b + 1; c < count; c++) {
            double e1x = v[b * 3] - v[a * 3], e1y = v[b * 3 + 1] - v[a * 3 + 1], e1z = v[b * 3 + 2] - v[a * 3 + 2];
            double e2x = v[c * 3] - v[a * 3], e2y = v[c * 3 + 1] - v[a * 3 + 1], e2z = v[c * 3 + 2] - v[a * 3 + 2];
            double nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < extent * extent * 1e-7) continue;
            nx /= len; ny /= len; nz /= len;
            double d = nx * v[a * 3] + ny * v[a * 3 + 1] + nz * v[a * 3 + 2];
            boolean above = false, below = false;
            for (int i = 0; i < count && !(above && below); i++) {
                double s = nx * v[i * 3] + ny * v[i * 3 + 1] + nz * v[i * 3 + 2] - d;
                if (s > eps) above = true; else if (s < -eps) below = true;
            }
            if (above && below) continue;
            if (above) { nx = -nx; ny = -ny; nz = -nz; d = -d; }
            addPlane(planes, v, count, nx, ny, nz, d, eps);
        }
        return planes.size() < 4 ? null : of(v, planes);
    }

    private static void addPlane(List<double[]> planes, double[] v, int count, double nx, double ny, double nz, double d, double eps) {
        for (double[] p : planes) if (p[0] * nx + p[1] * ny + p[2] * nz > 1 - 1e-6 && Math.abs(p[3] - d) <= eps * 4) return;
        planes.add(new double[] {nx, ny, nz, d});
    }

    public static ConvexShape wedge(double hx, double hy, double hz) {
        return fromPoints(new double[] {-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, hx, hy, hz, -hx, hy, hz});
    }

    public static ConvexShape corner(double hx, double hy, double hz) {
        return fromPoints(new double[] {-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, hx, hy, -hz});
    }

    public static ConvexShape cylinder(double hx, double hy, double hz, int sides) {
        double[] v = new double[sides * 6];
        for (int i = 0; i < sides; i++) {
            double a = Math.PI * 2 * i / sides, y = Math.cos(a) * hy, z = Math.sin(a) * hz;
            v[i * 6] = -hx; v[i * 6 + 1] = y; v[i * 6 + 2] = z;
            v[i * 6 + 3] = hx; v[i * 6 + 4] = y; v[i * 6 + 5] = z;
        }
        return fromPoints(v);
    }

    static final ConvexShape BOX = fromPoints(new double[] {1, 1, 1, 1, 1, -1, 1, -1, 1, 1, -1, -1, -1, 1, 1, -1, 1, -1, -1, -1, 1, -1, -1, -1});
}
