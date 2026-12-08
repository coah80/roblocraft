package com.roblocraft.roblox;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class RbxCsg {
    private RbxCsg() {}
    private static final int[] XOR = {86,46,110,88,49,32,48,4,52,105,12,119,12,1,94,0,26,96,55,105,29,82,43,7,79,36,89,101,83,4,122};
    public record Hull(float[][] vertices, int[][] faces) {}
    public record Geometry(RbxMesh mesh, float[][] colors, List<Hull> hulls) {}

    public static Geometry parse(byte[] data) throws IOException {
        if (data.length < 10 || data.length > 16 * 1024 * 1024) throw new IOException("Invalid CSG mesh size");
        try {
            if (new String(data, 0, 8, StandardCharsets.US_ASCII).equals("version ")) return new Geometry(RbxMesh.parse(data), null, List.of());
            if (new String(data, 0, 6, StandardCharsets.US_ASCII).equals("CSGPHS")) return physics(data);
            int solid = index(data, "SolidMesh");
            if (solid >= 0 && solid <= 32) return solid(data, solid + 13);
            byte[] bytes = data.clone();
            boolean plain = new String(bytes, 0, 6, StandardCharsets.US_ASCII).equals("CSGMDL");
            if (!plain) for (int i = 0; i < 10; i++) bytes[i] ^= (byte) XOR[i % XOR.length];
            ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (!new String(bytes, 0, 6, StandardCharsets.US_ASCII).equals("CSGMDL")) throw new IOException("Unknown CSG mesh format");
            int version = b.getInt(6);
            if (!plain && version != 5) for (int i = 10; i < bytes.length; i++) bytes[i] ^= (byte) XOR[i % XOR.length];
            b.position(10);
            if (version == 5) return compact(b);
            if (version != 2 && version != 4) throw new IOException("Unsupported CSGMDL version " + version);
            skip(b, 32);
            int nv = count(b, 200000), stride = count(b, 256);
            if (stride < 40) throw new IOException("Invalid CSG vertex stride");
            need(b, (long) nv * stride);
            float[][] v = new float[nv][9], colors = new float[nv][4];
            for (int i = 0; i < nv; i++) {
                int end = b.position() + stride;
                for (int j = 0; j < 6; j++) v[i][j] = finite(b.getFloat());
                for (int j = 0; j < 4; j++) colors[i][j] = Byte.toUnsignedInt(b.get()) / 255f;
                b.getInt(); v[i][6] = finite(b.getFloat()); v[i][7] = finite(b.getFloat());
                b.position(end);
            }
            int ni = count(b, 1200000);
            return geometry(v, faces(b, ni, nv), colors, List.of());
        } catch (java.nio.BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new IOException("Truncated or invalid CSG mesh", ex);
        }
    }

    static Geometry compact(ByteBuffer b) throws IOException {
        int nv = Short.toUnsignedInt(b.getShort());
        float[][] v = new float[nv][9];
        need(b, nv * 12L);
        for (float[] vertex : v) for (int j = 0; j < 3; j++) vertex[j] = finite(b.getFloat());
        int nn = Short.toUnsignedInt(b.getShort());
        int normalBytes = count(b, 4000000);
        if (normalBytes != nn * 6) throw new IOException("Invalid CSG normals");
        float[][] normals = new float[nn][3];
        for (float[] normal : normals) for (int j = 0; j < 3; j++) normal[j] = (short) (b.getShort() - 32767) / 32767f;
        int nc = Short.toUnsignedInt(b.getShort());
        float[][] colors = new float[nv][4];
        for (int i = 0; i < nc; i++) for (int j = 0; j < 4; j++) {
            float c = Byte.toUnsignedInt(b.get()) / 255f;
            if (i < nv) colors[i][j] = c;
        }
        skip(b, Short.toUnsignedInt(b.getShort()));
        int nu = Short.toUnsignedInt(b.getShort());
        for (int i = 0; i < nu; i++) {
            float u = finite(b.getFloat()), w = finite(b.getFloat());
            if (i < nv) { v[i][6] = u; v[i][7] = w; }
        }
        int nt = Short.toUnsignedInt(b.getShort()), tangentBytes = count(b, 4000000);
        if (tangentBytes != nt * 6) throw new IOException("Invalid CSG tangents");
        skip(b, tangentBytes);
        int ni = count(b, 1200000), bytes = count(b, 4000000);
        need(b, bytes);
        ByteBuffer encoded = b.slice().order(ByteOrder.LITTLE_ENDIAN); encoded.limit(bytes); skip(b, bytes);
        int[] indices = deltas(encoded, ni, nv);
        int nm = Byte.toUnsignedInt(b.get());
        if (nm < 2) throw new IOException("Missing CSG LOD ranges");
        int start = count(b, ni), end = count(b, ni);
        if (end < start || (end - start) % 3 != 0) throw new IOException("Invalid CSG LOD range");
        int[][] f = new int[(end - start) / 3][3];
        for (int i = start; i < end; i++) f[(i - start) / 3][(i - start) % 3] = indices[i];
        for (int i = 0; i < Math.min(nn, nv); i++) System.arraycopy(normals[i], 0, v[i], 3, 3);
        return geometry(v, f, nc == nv ? colors : null, List.of());
    }

    static Geometry solid(byte[] data, int offset) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN); b.position(offset);
        float[][] positions = floatTable(b, 3), normals = floatTable(b, 3), uv = floatTable(b, 2), colors = floatTable(b, 3);
        int[] indices = deltaTable(b, positions.length), normalIndices = deltaTable(b, normals.length);
        int[] uvIndices = deltaTable(b, Math.max(1, uv.length)), colorIndices = deltaTable(b, Math.max(1, colors.length));
        if (indices.length % 3 != 0) throw new IOException("Invalid SolidMesh face count");
        float[][] v = new float[indices.length][9], tint = new float[v.length][4];
        int[][] faces = new int[v.length / 3][3];
        for (int i = 0; i < v.length; i++) {
            System.arraycopy(positions[indices[i]], 0, v[i], 0, 3);
            if (i < normalIndices.length) System.arraycopy(normals[normalIndices[i]], 0, v[i], 3, 3);
            if (i < uvIndices.length && uv.length > 0) System.arraycopy(uv[uvIndices[i]], 0, v[i], 6, 2);
            if (i < colorIndices.length && colors.length > 0) System.arraycopy(colors[colorIndices[i]], 0, tint[i], 0, 3);
            else Arrays.fill(tint[i], 1);
            tint[i][3] = 1; faces[i / 3][i % 3] = i;
        }
        return geometry(v, faces, tint, List.of());
    }

    static float[][] floatTable(ByteBuffer b, int width) throws IOException {
        int n = count(b, 200000); b.getInt(); need(b, (long) n * width * 4);
        float[][] values = new float[n][width];
        for (float[] row : values) for (int i = 0; i < width; i++) row[i] = finite(b.getFloat());
        return values;
    }

    static int[] deltaTable(ByteBuffer b, int limit) throws IOException {
        int n = count(b, 1200000); b.getInt(); return deltas(b, n, limit);
    }

    static int[] deltas(ByteBuffer b, int n, int limit) throws IOException {
        int[] out = new int[n]; int index = 0;
        for (int i = 0; i < n; i++) {
            int a = Byte.toUnsignedInt(b.get());
            int delta = a < 64 ? a : a < 128 ? a - 128 : (a & 127) << 16 | Byte.toUnsignedInt(b.get()) << 8 | Byte.toUnsignedInt(b.get());
            index = (index + delta) & 0x7fffff;
            if (index >= limit) throw new IOException("Invalid CSG index");
            out[i] = index;
        }
        return out;
    }

    static Geometry physics(byte[] data) throws IOException {
        List<float[]> vertices = new ArrayList<>(); List<int[]> faces = new ArrayList<>();
        List<Hull> hulls = physics(data, vertices, faces);
        return geometry(vertices.toArray(float[][]::new), faces.toArray(int[][]::new), null, hulls);
    }

    public static String collisionFidelity(byte[] data) {
        if (data == null || data.length < 11 || !new String(data, 0, 6, StandardCharsets.US_ASCII).equals("CSGPHS")) return null;
        int version = (data[6] & 255) | (data[7] & 255) << 8 | (data[8] & 255) << 16 | (data[9] & 255) << 24;
        if (version == 0 && data.length >= 15 && new String(data, 10, 5, StandardCharsets.US_ASCII).equals("BLOCK")) return "Box";
        if (version != 7 && version != 8) return null;
        return switch (data[10] & 255) {
            case 0 -> "Box";
            case 1 -> "Hull";
            case 2, 5, 6 -> "Default";
            case 3 -> "PreciseConvexDecomposition";
            default -> null;
        };
    }

    public static List<Hull> hulls(byte[] data) throws IOException {
        if (data.length < 10 || data.length > 16 * 1024 * 1024) throw new IOException("Invalid CSG mesh size");
        try {
            if (new String(data, 0, 6, StandardCharsets.US_ASCII).equals("CSGPHS")) return physics(data, null, null);
            int solid = index(data, "SolidMesh");
            if (solid >= 0 && solid <= 32) return List.of();
            byte[] bytes = data.clone();
            boolean plain = new String(bytes, 0, 6, StandardCharsets.US_ASCII).equals("CSGMDL");
            if (!plain) for (int i = 0; i < 10; i++) bytes[i] ^= (byte) XOR[i % XOR.length];
            ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (!new String(bytes, 0, 6, StandardCharsets.US_ASCII).equals("CSGMDL")) throw new IOException("Unknown CSG mesh format");
            int version = b.getInt(6);
            if (!plain && version != 5) for (int i = 10; i < bytes.length; i++) bytes[i] ^= (byte) XOR[i % XOR.length];
            b.position(10);
            if (version == 5) compact(b);
            else {
                if (version != 2 && version != 4) throw new IOException("Unsupported CSGMDL version " + version);
                skip(b, 32);
                int nv = count(b, 200000), stride = count(b, 256);
                if (stride < 40) throw new IOException("Invalid CSG vertex stride");
                need(b, (long) nv * stride);
                b.position(b.position() + nv * stride);
                int ni = count(b, 1200000);
                faces(b, ni, nv);
            }
            return List.of();
        } catch (java.nio.BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new IOException("Truncated or invalid CSG mesh", ex);
        }
    }

    static List<Hull> physics(byte[] data, List<float[]> vertices, List<int[]> faces) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN); b.position(6);
        int version = b.getInt();
        if (version == 8) return packed(data, vertices, faces);
        if (version == 7) b.get();
        if (version == 6 || version == 7) skip(b, 40);
        else if (version != 3 && version != 5) throw new IOException("Unsupported CSGPHS version " + version);
        List<Hull> hulls = new ArrayList<>();
        while (b.hasRemaining()) {
            if (hulls.size() >= 4096) throw new IOException("CSG hull limit exceeded");
            int positionBytes = count(b, 256); skip(b, positionBytes);
            int rotationBytes = count(b, 256); skip(b, rotationBytes);
            int components = count(b, 600000), stride = count(b, 16);
            if (components % 3 != 0 || stride != 4) throw new IOException("Invalid CSG physics vertices");
            int nv = components / 3, base = vertices == null ? 0 : vertices.size(); need(b, components * 4L);
            if (base + nv > 200000) throw new IOException("CSG vertex limit exceeded");
            float[][] local = new float[nv][3];
            for (int i = 0; i < nv; i++) {
                float[] v = new float[9];
                for (int j = 0; j < 3; j++) { v[j] = finite(b.getFloat()); local[i][j] = v[j]; }
                if (vertices != null) vertices.add(v);
            }
            int ni = count(b, 1200000);
            if ((faces == null ? 0 : faces.size()) + ni / 3 > 400000) throw new IOException("CSG triangle limit exceeded");
            int[][] hf = faces(b, ni, nv);
            if (faces != null) for (int[] f : hf) { int[] g = {f[0] + base, f[1] + base, f[2] + base}; faces.add(g); }
            if (nv > 0) hulls.add(new Hull(local, hf));
        }
        return hulls;
    }

    static List<Hull> packed(byte[] data, List<float[]> vertices, List<int[]> faces) throws IOException {
        if (data.length < 16) throw new IOException("Truncated CSG data");
        byte[] raw;
        try {
            long size = io.airlift.compress.zstd.ZstdDecompressor.getDecompressedSize(data, 12, data.length - 12);
            if (size < 60 || size > 64 << 20) throw new IOException("Invalid CSG physics size");
            raw = new byte[(int) size];
            if (new io.airlift.compress.zstd.ZstdDecompressor().decompress(data, 12, data.length - 12, raw, 0, raw.length) != raw.length) throw new IOException("Invalid CSG physics size");
        } catch (RuntimeException ex) {
            throw new IOException("Invalid CSG physics data", ex);
        }
        ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int hullCount = count(b, 4096), nv = count(b, 200000), nt = count(b, 400000);
        skip(b, 8);
        int flat = count(b, raw.length), bits = count(b, Integer.MAX_VALUE), bitBytes = count(b, raw.length), vertexBytes = count(b, raw.length);
        if (vertexBytes != nv * 12 || bitBytes % 4 != 0 || bits > bitBytes * 8L || 60L + flat + bitBytes + vertexBytes != raw.length) throw new IOException("Invalid CSG physics layout");
        List<Hull> hulls = new ArrayList<>();
        int bitBase = 60 + flat, vertexBase = bitBase + bitBytes, used = 0, triangles = 0;
        int[] cursor = {0};
        for (int h = 0; h < hullCount; h++) {
            int[][] hf = connectivity(b, bitBase, bits, cursor, nt - triangles);
            int count = hf.length / 2 + 2;
            if (used + count > nv) throw new IOException("Invalid CSG physics vertices");
            float[][] local = new float[count][3];
            b.position(vertexBase + used * 12);
            for (float[] v : local) for (int j = 0; j < 3; j++) v[j] = finite(b.getFloat());
            hulls.add(packedHull(local, hf, vertices, faces));
            used += count; triangles += hf.length;
        }
        if (used != nv || triangles != nt) throw new IOException("Invalid CSG physics counts");
        if (flat > 0) flatHulls(ByteBuffer.wrap(raw, 60, flat).slice().order(ByteOrder.LITTLE_ENDIAN), hulls, vertices, faces);
        return hulls;
    }

    static Hull packedHull(float[][] local, int[][] hf, List<float[]> vertices, List<int[]> faces) throws IOException {
        int base = vertices == null ? 0 : vertices.size();
        if (base + local.length > 200000) throw new IOException("CSG vertex limit exceeded");
        if ((faces == null ? 0 : faces.size()) + hf.length > 400000) throw new IOException("CSG triangle limit exceeded");
        if (vertices != null) for (float[] p : local) { float[] v = new float[9]; System.arraycopy(p, 0, v, 0, 3); vertices.add(v); }
        if (faces != null) for (int[] f : hf) faces.add(new int[] {f[0] + base, f[1] + base, f[2] + base});
        return new Hull(local, hf);
    }

    static void flatHulls(ByteBuffer b, List<Hull> hulls, List<float[]> vertices, List<int[]> faces) throws IOException {
        int[] indexOffsets = offsets(b);
        int indexBase = b.position(); skip(b, indexOffsets[indexOffsets.length - 1] * 4);
        int[] floatOffsets = offsets(b);
        if (floatOffsets.length != indexOffsets.length) throw new IOException("Invalid CSG flat hulls");
        int floatBase = b.position(); skip(b, floatOffsets[floatOffsets.length - 1] * 4);
        if (b.hasRemaining()) throw new IOException("Invalid CSG flat hulls");
        for (int k = 0; k + 1 < indexOffsets.length; k++) {
            if (hulls.size() >= 4096) throw new IOException("CSG hull limit exceeded");
            float[][] local = new float[(floatOffsets[k + 1] - floatOffsets[k]) / 3][3];
            b.position(floatBase + floatOffsets[k] * 4);
            for (float[] v : local) for (int j = 0; j < 3; j++) v[j] = finite(b.getFloat());
            int[][] hf = new int[(indexOffsets[k + 1] - indexOffsets[k]) / 3][3];
            b.position(indexBase + indexOffsets[k] * 4);
            for (int[] f : hf) for (int j = 0; j < 3; j++) f[j] = count(b, local.length - 1);
            if (local.length > 0 && hf.length > 0) hulls.add(packedHull(local, hf, vertices, faces));
        }
    }

    static int[] offsets(ByteBuffer b) throws IOException {
        int[] out = new int[count(b, 4097)];
        if (out.length == 0) throw new IOException("Invalid CSG flat hulls");
        for (int i = 0; i < out.length; i++) {
            out[i] = count(b, 1200000);
            if (out[i] % 3 != 0 || (i == 0 ? out[i] != 0 : out[i] < out[i - 1])) throw new IOException("Invalid CSG flat hulls");
        }
        return out;
    }

    static int[][] connectivity(ByteBuffer b, int base, int bits, int[] cursor, int faceLimit) throws IOException {
        int[] ops = new int[16], offsets = new int[4], pending = new int[4], loops = new int[4];
        int n = 0, splits = 0, open = 0, loop = 0;
        while (true) {
            if (n + 1 >= faceLimit) throw new IOException("Invalid CSG physics counts");
            int op = bit(b, base, bits, cursor[0]++) == 0 ? 0 : 1 + bit(b, base, bits, cursor[0]++) * 2 + bit(b, base, bits, cursor[0]++);
            if (n == ops.length) ops = Arrays.copyOf(ops, n * 2);
            ops[n++] = op;
            if (op == 0) loop--;
            else if (op == 1) {
                loop--;
                if (open == pending.length) { pending = Arrays.copyOf(pending, open * 2); loops = Arrays.copyOf(loops, open * 2); }
                if (splits == offsets.length) offsets = Arrays.copyOf(offsets, splits * 2);
                pending[open] = splits++; loops[open++] = loop;
            } else if (op == 4) {
                loop += 3;
                if (open == 0) break;
                open--; offsets[pending[open]] = loop - loops[open] - 2;
            } else loop++;
        }
        if (loop != 3) throw new IOException("Invalid CSG hull boundary");
        int[] prev = new int[n + 3], next = new int[n + 3], label = new int[n + 3], stack = new int[splits + 1];
        for (int i = 0; i < 3; i++) { prev[i] = (i + 2) % 3; next[i] = (i + 1) % 3; label[i] = i; }
        int nodes = 3, vertex = 2, split = 0, top = 0;
        int[][] out = new int[n + 1][];
        out[0] = new int[] {0, 1, 2};
        for (int i = 0; i < n; i++) {
            int g = stack[top], from = label[prev[g]], to = label[g], third;
            switch (ops[i]) {
                case 0 -> {
                    third = ++vertex;
                    int a = nodes++; label[a] = vertex; prev[a] = prev[g]; next[a] = g; next[prev[g]] = a; prev[g] = a;
                }
                case 2 -> {
                    third = label[next[g]];
                    next[prev[g]] = next[g]; prev[next[g]] = prev[g]; stack[top] = next[g];
                }
                case 3 -> {
                    third = label[prev[prev[g]]];
                    prev[g] = prev[prev[g]]; next[prev[g]] = g;
                }
                case 4 -> { third = label[next[g]]; top--; }
                default -> {
                    int d = next[g], skip = offsets[split++];
                    if (skip < 0 || skip > n) throw new IOException("Invalid CSG hull split");
                    for (int k = 0; k < skip; k++) d = next[d];
                    third = label[d];
                    int a = nodes++; label[a] = label[d]; prev[a] = prev[g]; next[a] = next[d]; next[prev[g]] = a; prev[next[d]] = a;
                    stack[top] = a; prev[g] = d; next[d] = g; stack[++top] = g;
                }
            }
            out[i + 1] = new int[] {seed(from), seed(to), seed(third)};
        }
        if (n + 1 != 2 * (vertex + 1) - 4) throw new IOException("Invalid CSG hull topology");
        return out;
    }

    static int seed(int label) { return label < 3 ? 2 - label : label; }

    static int bit(ByteBuffer b, int base, int bits, int k) throws IOException {
        if (k >= bits) throw new IOException("Truncated CSG connectivity");
        int shift = k < (bits & ~31) ? 31 - (k & 31) : (bits & 31) - 1 - (k & 31);
        return b.getInt(base + (k >>> 5 << 2)) >>> shift & 1;
    }

    static Geometry geometry(float[][] v, int[][] f, float[][] colors, List<Hull> hulls) throws IOException {
        if (v.length == 0 || f.length == 0) throw new IOException("Empty CSG mesh");
        for (int[] face : f) {
            float[] a = v[face[0]], c = v[face[1]], d = v[face[2]];
            float x = (c[1]-a[1])*(d[2]-a[2])-(c[2]-a[2])*(d[1]-a[1]);
            float y = (c[2]-a[2])*(d[0]-a[0])-(c[0]-a[0])*(d[2]-a[2]);
            float z = (c[0]-a[0])*(d[1]-a[1])-(c[1]-a[1])*(d[0]-a[0]);
            for (int index : face) if (v[index][3] == 0 && v[index][4] == 0 && v[index][5] == 0) { v[index][3] = x; v[index][4] = y; v[index][5] = z; }
        }
        for (float[] vertex : v) { float n = (float) Math.sqrt(vertex[3]*vertex[3]+vertex[4]*vertex[4]+vertex[5]*vertex[5]); if (n > 1e-8) for (int j = 3; j < 6; j++) vertex[j] /= n; }
        return new Geometry(new RbxMesh(v, f), colors, List.copyOf(hulls));
    }

    static int[][] faces(ByteBuffer b, int ni, int nv) throws IOException {
        if (ni % 3 != 0) throw new IOException("Invalid CSG index count"); need(b, ni * 4L);
        int[][] faces = new int[ni / 3][3];
        for (int[] f : faces) for (int j = 0; j < 3; j++) f[j] = count(b, nv - 1);
        return faces;
    }

    static int count(ByteBuffer b, int max) throws IOException { int n = b.getInt(); if (n < 0 || n > max) throw new IOException("CSG count exceeds limit"); return n; }
    static float finite(float f) throws IOException { if (!Float.isFinite(f) || Math.abs(f) > 1e9f) throw new IOException("Invalid CSG coordinate"); return f; }
    static void need(ByteBuffer b, long n) throws IOException { if (n < 0 || n > b.remaining()) throw new IOException("Truncated CSG data"); }
    static void skip(ByteBuffer b, int n) throws IOException { need(b, n); b.position(b.position() + n); }
    static int index(byte[] data, String text) { byte[] s = text.getBytes(StandardCharsets.US_ASCII); outer: for (int i = 0; i <= Math.min(32, data.length - s.length); i++) { for (int j = 0; j < s.length; j++) if (data[i+j] != s[j]) continue outer; return i; } return -1; }
}
