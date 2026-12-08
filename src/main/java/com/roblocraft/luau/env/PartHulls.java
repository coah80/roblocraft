package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.RbxCsg;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import org.joml.Vector3d;

public final class PartHulls {
    public static final class Set {
        final double[][] planes;
        final float[][][] vertices;
        final float[] bounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};

        Set(List<RbxCsg.Hull> hulls) {
            planes = new double[hulls.size()][];
            vertices = new float[hulls.size()][][];
            for (int h = 0; h < hulls.size(); h++) {
                vertices[h] = hulls.get(h).vertices();
                planes[h] = planes(hulls.get(h));
                for (float[] v : vertices[h]) for (int i = 0; i < 3; i++) {
                    bounds[i] = Math.min(bounds[i], v[i]);
                    bounds[i + 3] = Math.max(bounds[i + 3], v[i]);
                }
            }
        }

        private static double[] planes(RbxCsg.Hull hull) {
            double cx = 0, cy = 0, cz = 0;
            float[][] v = hull.vertices();
            double[] low = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}, high = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
            for (float[] p : v) {
                cx += p[0]; cy += p[1]; cz += p[2];
                for (int i = 0; i < 3; i++) { low[i] = Math.min(low[i], p[i]); high[i] = Math.max(high[i], p[i]); }
            }
            cx /= v.length; cy /= v.length; cz /= v.length;
            double[] out = new double[hull.faces().length * 4 + 24];
            int n = 0;
            for (int i = 0; i < 3; i++) {
                out[n + i] = 1; out[n + 3] = high[i]; n += 4;
                out[n + i] = -1; out[n + 3] = -low[i]; n += 4;
            }
            for (int[] f : hull.faces()) {
                float[] a = v[f[0]], b = v[f[1]], c = v[f[2]];
                double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], wx = c[0] - a[0], wy = c[1] - a[1], wz = c[2] - a[2];
                double nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx, length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (length < 1e-12) continue;
                nx /= length; ny /= length; nz /= length;
                double d = nx * a[0] + ny * a[1] + nz * a[2];
                if (nx * cx + ny * cy + nz * cz > d) { nx = -nx; ny = -ny; nz = -nz; d = -d; }
                out[n++] = nx; out[n++] = ny; out[n++] = nz; out[n++] = d;
            }
            return n == out.length ? out : java.util.Arrays.copyOf(out, n);
        }
    }

    private static final Set NONE = new Set(List.of());
    private static final HashMap<String, Set> STORED = new HashMap<>();
    private PartHulls() {}

    public static Set of(BasePart p) {
        if (p instanceof CsgPart csg) {
            RbxCsg.Geometry g = csg.collision;
            if (g == null || g.hulls().isEmpty() || "Box".equals(Visuals.text(p, "CollisionFidelity"))) return null;
            if (csg.queryHullsOf != g) { csg.queryHulls = new Set(g.hulls()); csg.queryHullsOf = g; }
            return csg.queryHulls;
        }
        if (!(p instanceof NpcClasses.MeshPart mesh) || "Box".equals(Visuals.text(p, "CollisionFidelity"))) return null;
        String data = Visuals.text(p, "PhysicalConfigData");
        if (data.isEmpty()) data = Visuals.text(p, "PhysicsData");
        if (mesh.queryHullsOf != data) { mesh.queryHulls = stored(data); mesh.queryHullsOf = data; }
        return mesh.queryHulls == NONE ? null : mesh.queryHulls;
    }

    private static Set stored(String data) {
        if (!data.startsWith("CSGPHS")) return NONE;
        synchronized (STORED) {
            Set set = STORED.get(data);
            if (set != null) return set;
            try {
                List<RbxCsg.Hull> hulls = RbxCsg.hulls(data.getBytes(StandardCharsets.ISO_8859_1));
                set = hulls.isEmpty() ? NONE : new Set(hulls);
            } catch (java.io.IOException | RuntimeException ex) {
                set = NONE;
            }
            STORED.put(data, set);
            return set;
        }
    }

    private static void frame(BasePart p, Set h, double[] center, double[] scale) {
        if (p instanceof CsgPart csg && csg.collisionFrame(new float[] {p.sx, p.sy, p.sz}, center, scale)) return;
        float[] size = {p.sx, p.sy, p.sz};
        for (int i = 0; i < 3; i++) {
            double extent = h.bounds[i + 3] - h.bounds[i];
            scale[i] = extent > 1e-6 ? size[i] / extent : 1;
            center[i] = (h.bounds[i] + h.bounds[i + 3]) * .5;
        }
    }

    public static QueryGeometry.Contact ray(BasePart p, Set h, double ax, double ay, double az, double dx, double dy, double dz) {
        double[] center = new double[3], scale = new double[3];
        frame(p, h, center, scale);
        RbxCFrame c = p.bodyFrame();
        double rx = ax - c.x, ry = ay - c.y, rz = az - c.z;
        double ox = (c.r00 * rx + c.r10 * ry + c.r20 * rz) / scale[0] + center[0], oy = (c.r01 * rx + c.r11 * ry + c.r21 * rz) / scale[1] + center[1], oz = (c.r02 * rx + c.r12 * ry + c.r22 * rz) / scale[2] + center[2];
        double lx = (c.r00 * dx + c.r10 * dy + c.r20 * dz) / scale[0], ly = (c.r01 * dx + c.r11 * dy + c.r21 * dz) / scale[1], lz = (c.r02 * dx + c.r12 * dy + c.r22 * dz) / scale[2];
        double best = Double.NaN, nx = 0, ny = 0, nz = 0;
        for (double[] planes : h.planes) {
            double t = 0, exit = 1, px = 0, py = 0, pz = 0;
            boolean inside = true, touching = false, miss = false;
            for (int i = 0; i < planes.length; i += 4) {
                double dist = planes[i] * ox + planes[i + 1] * oy + planes[i + 2] * oz - planes[i + 3], den = planes[i] * lx + planes[i + 1] * ly + planes[i + 2] * lz;
                if (dist > 1e-6) inside = false;
                if (Math.abs(den) < 1e-15) {
                    if (dist > 0) { miss = true; break; }
                    continue;
                }
                double time = -dist / den;
                if (den < 0) {
                    if (dist > -1e-6) touching = true;
                    if (time > t || (time == 0 && dist > -1e-6)) { t = time; px = planes[i]; py = planes[i + 1]; pz = planes[i + 2]; }
                } else exit = Math.min(exit, time);
                if (t > exit) { miss = true; break; }
            }
            if (miss || (inside && !touching) || t < 0 || t > 1) continue;
            if (Double.isNaN(best) || t < best) { best = t; nx = px; ny = py; nz = pz; }
        }
        if (Double.isNaN(best)) return null;
        Vector3d local = new Vector3d(nx / scale[0], ny / scale[1], nz / scale[2]).normalize();
        Vector3d normal = new Vector3d(c.r00 * local.x + c.r01 * local.y + c.r02 * local.z, c.r10 * local.x + c.r11 * local.y + c.r12 * local.z, c.r20 * local.x + c.r21 * local.y + c.r22 * local.z);
        return new QueryGeometry.Contact(best * Math.sqrt(dx * dx + dy * dy + dz * dz), normal, new Vector3d(ax + dx * best, ay + dy * best, az + dz * best));
    }

    public static float fraction(BasePart p, Set h, LuaVector a, LuaVector b) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        QueryGeometry.Contact hit = ray(p, h, a.x, a.y, a.z, dx, dy, dz);
        return hit == null ? Float.NaN : length < 1e-12 ? 0f : (float) (hit.distance() / length);
    }

    private static QueryGeometry.Shape[] shapes(BasePart p, Set h) {
        double[] center = new double[3], scale = new double[3];
        frame(p, h, center, scale);
        RbxCFrame c = p.bodyFrame();
        QueryGeometry.Shape[] out = new QueryGeometry.Shape[h.vertices.length];
        for (int i = 0; i < out.length; i++) {
            float[][] source = h.vertices[i], local = new float[source.length][];
            for (int v = 0; v < source.length; v++) local[v] = new float[] {(float) ((source[v][0] - center[0]) * scale[0]), (float) ((source[v][1] - center[1]) * scale[1]), (float) ((source[v][2] - center[2]) * scale[2])};
            out[i] = new QueryGeometry.Shape(c, p.sx / 2.0, p.sy / 2.0, p.sz / 2.0, "Hull", local);
        }
        return out;
    }

    public static QueryGeometry.Contact cast(BasePart p, Set h, QueryGeometry.Shape start, Vector3d d) {
        if (start.x() == 0 && start.y() == 0 && start.z() == 0) return ray(p, h, start.c().x, start.c().y, start.c().z, d.x, d.y, d.z);
        QueryGeometry.Contact best = null;
        for (QueryGeometry.Shape hull : shapes(p, h)) {
            QueryGeometry.Contact hit = QueryGeometry.cast(start, hull, d);
            if (hit != null && (best == null || hit.distance() < best.distance())) best = hit;
        }
        return best;
    }

    public static boolean overlaps(BasePart p, QueryGeometry.Shape shape) {
        Set h = of(p);
        if (h == null) return true;
        for (QueryGeometry.Shape hull : shapes(p, h)) if (QueryGeometry.distance(shape, hull).distance() <= 1e-5) return true;
        return false;
    }
}
