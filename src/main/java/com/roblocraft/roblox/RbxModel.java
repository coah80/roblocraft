package com.roblocraft.roblox;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

public final class RbxModel {
    private static final int FILE_LIMIT = 8 * 1024 * 1024, EXPANDED_LIMIT = 32 * 1024 * 1024, NODE_LIMIT = 100_000;

    public static final class Limits {
        public static final Limits COMPACT = new Limits(FILE_LIMIT, EXPANDED_LIMIT, NODE_LIMIT);
        public static final Limits LARGE = new Limits(256 * 1024 * 1024, 1024L * 1024 * 1024, 2_000_000);
        public final int fileBytes;
        public final long expandedBytes;
        public final int nodes;

        Limits(int fileBytes, long expandedBytes, int nodes) {
            this.fileBytes = fileBytes;
            this.expandedBytes = expandedBytes;
            this.nodes = nodes;
        }
    }

    public static final class Node {
        public String className;
        public Map<String, Object> properties = new LinkedHashMap<>();
        public Node parent;
        /** The referent id of a binary model file (what Beam and Trail attachment properties point at), -1 when unknown. */
        public int ref = -1;
        public String referentId;
        public Set<String> byteStrings = new HashSet<>();
        public Set<String> byteColors = new HashSet<>();
        public Map<String, Integer> propTypes = new HashMap<>();
        public Map<String, String> xmlTags = new HashMap<>();
        public List<Node> children = new ArrayList<>();
        public Node(String className) { this.className = className; }
        public String name() { return Objects.toString(properties.get("Name"), "?"); }
    }

    /** Property types the parser skipped (type id and property name), for diagnosing assets. */
    public static final Set<String> UNKNOWN = ConcurrentHashMap.newKeySet();
    public static List<Node> all(List<Node> roots) {
        List<Node> result = new ArrayList<>();
        Deque<Node> stack = new ArrayDeque<>();
        for (int i = roots.size() - 1; i >= 0; i--) stack.push(roots.get(i));
        Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!stack.isEmpty()) {
            Node n = stack.pop();
            if (!seen.add(n)) continue;
            result.add(n);
            for (int i = n.children.size() - 1; i >= 0; i--) stack.push(n.children.get(i));
        }
        return result;
    }

    public static final class Parsed {
        public final List<Node> roots;
        public final long expanded;

        Parsed(List<Node> roots, long expanded) {
            this.roots = roots;
            this.expanded = expanded;
        }
    }

    public static List<Node> parse(byte[] data) throws IOException {
        return parseStats(data).roots;
    }

    public static Parsed parseStats(byte[] data) throws IOException {
        return parseStats(data, Limits.COMPACT);
    }

    public static Parsed parseStats(byte[] data, Limits limits) throws IOException {
        if (data.length > limits.fileBytes) throw new IOException("Model exceeds " + limits.fileBytes / (1024 * 1024) + " MB");
        try {
            if (data.length >= 8 && new String(data, 0, 8, StandardCharsets.US_ASCII).equals("<roblox!")) {
                if (data.length >= 16 && data[14] == 13 && data[15] == 10) {
                    byte[] fixed = new byte[data.length]; int n = 0;
                    for (int i = 0; i < data.length; i++) {
                        if (data[i] == 13 && i + 1 < data.length && data[i + 1] == 10) continue;
                        fixed[n++] = data[i];
                    }
                    data = Arrays.copyOf(fixed, n);
                }
                return binary(data, limits);
            }
            return new Parsed(xml(data, limits), data.length);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new IOException("Invalid model", e);
        }
    }

    private static Parsed binary(byte[] data, Limits limits) throws IOException {
        byte[] magic = {(byte) 0x89, (byte) 0xff, 13, 10, 26, 10};
        if (data.length < 32 || !Arrays.equals(Arrays.copyOfRange(data, 8, 14), magic)) throw new IOException("Invalid binary model signature");
        Reader r = new Reader(data); r.take(14);
        if (r.u16() != 0) throw new IOException("Unsupported model version");
        int nodeLimit = limits.nodes, expandedLimit = (int) Math.min(limits.expandedBytes, Integer.MAX_VALUE);
        r.count(nodeLimit); r.count(nodeLimit); r.take(8);
        Map<Integer, int[]> types = new HashMap<>(); Map<Integer, Node> shapes = new HashMap<>(); Map<Integer, Node> nodes = new LinkedHashMap<>();
        List<int[]> parenting = new ArrayList<>(); List<String> shared = new ArrayList<>(); long total = 0;
        while (r.remaining() > 0) {
            String kind = new String(r.take(4), StandardCharsets.US_ASCII);
            int compressed = r.count(limits.fileBytes), expanded = r.count(expandedLimit); r.take(4);
            total += expanded;
            if (total > limits.expandedBytes) throw new IOException("Model exceeds " + limits.expandedBytes / (1024 * 1024) + " MB expanded");
            byte[] payload = r.take(compressed == 0 ? expanded : compressed);
            Reader c = new Reader(compressed == 0 ? payload : inflate(payload, expanded, expandedLimit));
            c.maxStr = expandedLimit;
            switch (kind) {
                case "META" -> { int n = c.count(nodeLimit); for (int i = 0; i < n; i++) { c.string(); c.string(); } }
                case "SSTR" -> {
                    c.i32(); int n = c.count(nodeLimit);
                    for (int i = 0; i < n; i++) { c.take(16); shared.add(new String(c.take(c.count(expandedLimit)), StandardCharsets.ISO_8859_1)); }
                }
                case "INST" -> {
                    int tid = c.i32(); String cls = c.string(); c.u8(); int n = c.count(nodeLimit);
                    if ((long) nodes.size() + n > nodeLimit || types.containsKey(tid)) throw new IOException("Invalid instance count/type");
                    int[] refs = refs(c, n); types.put(tid, refs);
                    Node shape = new Node(cls); shapes.put(tid, shape);
                    for (int ref : refs) { var created = new Node(cls); created.ref = ref; created.propTypes = shape.propTypes; created.byteColors = shape.byteColors; created.byteStrings = shape.byteStrings; created.xmlTags = shape.xmlTags; if (ref < 0 || nodes.putIfAbsent(ref, created) != null) throw new IOException("Duplicate/invalid referent"); }
                }
                case "PROP" -> {
                    int tid = c.i32(); String name = c.string(); int type = c.u8(); int[] refs = types.get(tid);
                    if (refs == null) throw new IOException("Unknown property class");
                    Object[] values = properties(c, refs.length, type, name, shared, limits);
                    if (values == null && UNKNOWN.size() < 256) UNKNOWN.add(type + ":" + name);
                    if (values != null) {
                        Node shape = shapes.get(tid);
                        shape.propTypes.put(name, type);
                        if (type == 26) shape.byteColors.add(name);
                        if (type == 28 || type == 29 || type == 1 && blobString(name)) shape.byteStrings.add(name);
                        for (int i = 0; i < refs.length; i++) nodes.get(refs[i]).properties.put(name, values[i]);
                    }
                }
                case "PRNT" -> {
                    if (c.u8() != 0) throw new IOException("Unsupported parent version");
                    int n = c.count(nodeLimit); int[] children = refs(c, n), parents = refs(c, n);
                    for (int i = 0; i < n; i++) parenting.add(new int[]{children[i], parents[i]});
                    if (parenting.size() > nodeLimit) throw new IOException("Excess parent entries");
                }
                case "END\0" -> { return new Parsed(attach(nodes, parenting), total); }
                default -> { }
            }
        }
        return new Parsed(attach(nodes, parenting), total);
    }

    private static List<Node> attach(Map<Integer, Node> nodes, List<int[]> pairs) throws IOException {
        Set<Node> assigned = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int[] pair : pairs) {
            Node child = nodes.get(pair[0]), parent = nodes.get(pair[1]);
            if (child == null || pair[1] >= 0 && parent == null || !assigned.add(child)) throw new IOException("Invalid parent referent");
            child.parent = parent;
            if (parent != null) parent.children.add(child);
        }
        List<Node> roots = new ArrayList<>();
        for (int[] pair : pairs) if (pair[1] == -1) roots.add(nodes.get(pair[0]));
        for (Node node : nodes.values()) if (node.parent == null && !roots.contains(node)) roots.add(node);
        if (all(roots).size() != nodes.size()) throw new IOException("Cyclic model hierarchy");
        return roots;
    }

    private static String pooled(Map<String, String> pool, String value) {
        if (value.length() < 64) return value;
        String kept = pool.putIfAbsent(value, value);
        return kept == null ? value : kept;
    }

    private static Object[] properties(Reader r, int n, int type, String name, List<String> shared, Limits limits) throws IOException {
        int expandedLimit = (int) Math.min(limits.expandedBytes, Integer.MAX_VALUE), nodeLimit = limits.nodes;
        Object[] out = new Object[n];
        switch (type) {
            // Binary blobs (hidden surface removal data) must keep their bytes, so they are read as Latin-1.
            case 1 -> {
                boolean blob = blobString(name);
                Map<String, String> pool = blob ? new HashMap<>() : null;
                for (int i = 0; i < n; i++) out[i] = blob ? pooled(pool, new String(r.take(r.count(expandedLimit)), StandardCharsets.ISO_8859_1)) : r.string(expandedLimit);
            }
            case 2 -> { for (int i = 0; i < n; i++) out[i] = r.u8() != 0; }
            case 3, 11, 18, 19, 27 -> {
                long[] vals = interleaved(r, n, type == 27 ? 8 : 4); long acc = 0;
                for (int i = 0; i < n; i++) {
                    long v = vals[i];
                    if (type == 3 || type == 19 || type == 27) v = (v >>> 1) ^ -(v & 1);
                    if (type == 19) { acc += v; v = acc; }
                    out[i] = v;
                }
            }
            case 4 -> { double[] vals = floats(r, n); for (int i = 0; i < n; i++) out[i] = vals[i]; }
            case 5 -> { for (int i = 0; i < n; i++) out[i] = r.f64(); }
            case 6, 7 -> {
                double[] x = floats(r, n), y = type == 7 ? floats(r, n) : null;
                long[] a = interleaved(r, n, 4), b = type == 7 ? interleaved(r, n, 4) : null;
                for (int i = 0; i < n; i++) out[i] = type == 6 ? new double[]{x[i], zigzag(a[i])} : new double[]{x[i], zigzag(a[i]), y[i], zigzag(b[i])};
            }
            case 8 -> {
                for (int i = 0; i < n; i++) { double[] v = new double[6]; for (int j = 0; j < 6; j++) v[j] = r.f32(); out[i] = v; }
            }
            case 15 -> {
                for (int i = 0; i < n; i++) out[i] = new double[] {(short) r.u16(), (short) r.u16()};
            }
            case 20 -> {
                for (int i = 0; i < n; i++) out[i] = new double[] {(short) r.u16(), (short) r.u16(), (short) r.u16()};
            }
            case 9, 10 -> { for (int i = 0; i < n; i++) out[i] = r.u8(); }
            case 12, 13, 14, 26 -> {
                int dimensions = type == 13 ? 2 : 3; double[][] values = new double[dimensions][];
                for (int j = 0; j < dimensions; j++) {
                    values[j] = new double[n];
                    if (type == 26) for (int i = 0; i < n; i++) values[j][i] = r.u8();
                    else values[j] = floats(r, n);
                }
                for (int i = 0; i < n; i++) { double[] v = new double[dimensions]; for (int j = 0; j < dimensions; j++) v[j] = values[j][i]; out[i] = v; }
            }
            case 16 -> {
                double[][] rotations = new double[n][];
                for (int i = 0; i < n; i++) rotations[i] = readRotation(r, true);
                double[] x = floats(r, n), y = floats(r, n), z = floats(r, n);
                for (int i = 0; i < n; i++) { double[] v = new double[12]; v[0] = x[i]; v[1] = y[i]; v[2] = z[i]; System.arraycopy(rotations[i], 0, v, 3, 9); out[i] = v; }
            }
            case 17 -> {
                double[][] rotations = new double[n][];
                for (int i = 0; i < n; i++) {
                    int id = r.u8();
                    rotations[i] = id == 0 ? quaternion(r.f32(), r.f32(), r.f32(), r.f32()) : rotation(id);
                }
                double[] x = floats(r, n), y = floats(r, n), z = floats(r, n);
                for (int i = 0; i < n; i++) {
                    double[] v = new double[12];
                    v[0] = x[i]; v[1] = y[i]; v[2] = z[i];
                    System.arraycopy(rotations[i], 0, v, 3, 9);
                    out[i] = v;
                }
            }
            // NumberSequence: per value a count, then (time, value, envelope) triples. ColorSequence: (time, r, g, b, unused) groups. NumberRange: (min, max). All plain little endian floats.
            case 21, 22 -> {
                int width = type == 21 ? 3 : 5;
                for (int i = 0; i < n; i++) {
                    int count = r.count(1024); double[] v = new double[count * width];
                    for (int k = 0; k < v.length; k++) v[k] = r.f32();
                    out[i] = v;
                }
            }
            case 23 -> { for (int i = 0; i < n; i++) out[i] = new double[]{r.f32(), r.f32()}; }
            case 24 -> {
                double[] a = floats(r, n), b = floats(r, n), c = floats(r, n), d = floats(r, n);
                for (int i = 0; i < n; i++) out[i] = new double[] {a[i], b[i], c[i], d[i]};
            }
            case 25 -> {
                for (int i = 0; i < n; i++) {
                    int flags = r.u8();
                    if ((flags & 1) == 0) { out[i] = null; continue; }
                    int width = (flags & 2) == 0 ? 5 : 6;
                    double[] v = new double[width];
                    for (int j = 0; j < width; j++) v[j] = r.f32();
                    out[i] = v;
                }
            }
            case 28 -> {
                if (r.remaining() < n * 4) return null;
                long[] idx = interleaved(r, n, 4);
                for (int i = 0; i < n; i++) {
                    int id = (int) idx[i];
                    out[i] = id >= 0 && id < shared.size() ? shared.get(id) : "";
                }
            }
            case 29 -> {
                Map<String, String> pool = new HashMap<>();
                for (int i = 0; i < n; i++) out[i] = pooled(pool, new String(r.take(r.count(expandedLimit)), StandardCharsets.ISO_8859_1));
            }
            case 30 -> {
                if (r.remaining() < 1 || r.u8() != 0x10) return null;
                double[][] rotations = new double[n][];
                for (int i = 0; i < n; i++) rotations[i] = readRotation(r, false);
                double[] x = floats(r, n), y = floats(r, n), z = floats(r, n);
                if (r.remaining() < 1 || r.u8() != 0x02) return null;
                for (int i = 0; i < n; i++) {
                    boolean present = r.u8() != 0;
                    if (!present) { out[i] = null; continue; }
                    double[] v = new double[12];
                    v[0] = x[i]; v[1] = y[i]; v[2] = z[i];
                    System.arraycopy(rotations[i], 0, v, 3, 9);
                    out[i] = v;
                }
            }
            case 31 -> {
                if (r.remaining() < n * 16L) return null;
                byte[] raw = r.take(n * 16);
                for (int i = 0; i < n; i++) {
                    byte[] value = new byte[16];
                    for (int j = 0; j < 16; j++) value[j] = raw[j * n + i];
                    ByteBuffer id = ByteBuffer.wrap(value).order(ByteOrder.BIG_ENDIAN);
                    out[i] = Integer.toUnsignedString(id.getInt()) + ":" + Integer.toUnsignedString(id.getInt()) + ":" + id.getLong();
                }
            }
            case 32 -> {
                for (int i = 0; i < n; i++) {
                    String family = r.string();
                    int weight = r.u16();
                    int style = r.u8();
                    String face = r.string();
                    out[i] = new String[] {family, Integer.toString(weight), Integer.toString(style), face};
                }
            }
            case 33 -> {
                if (r.remaining() < n * 8L) return null;
                long[] vals = interleaved(r, n, 8);
                for (int i = 0; i < n; i++) out[i] = vals[i];
            }
            // Content: a source type per value (1 is a URI), then the URI strings of those values.
            case 34 -> {
                long[] kinds = interleaved(r, n, 4);
                int uriCount = r.count(nodeLimit);
                String[] uris = new String[uriCount];
                for (int i = 0; i < uriCount; i++) uris[i] = r.string();
                int objectCount = r.count(nodeLimit);
                int[] objects = refs(r, objectCount);
                int externalCount = r.count(nodeLimit);
                refs(r, externalCount);
                int uri = 0, object = 0;
                for (int i = 0; i < n; i++) {
                    long kind = zigzag(kinds[i]);
                    if (kind == 1) {
                        if (uri >= uris.length) throw new IOException("Invalid Content URI count");
                        out[i] = uris[uri++];
                    } else if (kind == 2) {
                        if (object >= objects.length) throw new IOException("Invalid Content referent count");
                        out[i] = objects[object++];
                    } else out[i] = "";
                }
            }
            // PhysicalProperties (type 25) has per-instance layouts that vary by file version (a mode byte of 2 carries no floats) and no avatar code reads it.
            default -> { return null; }
        }
        return out;
    }

    static boolean blobString(String name) {
        if (name.endsWith("BinaryString") || name.equals("CollisionGroupData") || name.equals("MeshData") || name.equals("PhysicsData") || name.equals("ChildData") || name.equals("SerializedCSGTree")) return true;
        return name.equals("HSRData") || name.equals("ValuesAndTimes") || name.equals("AttributesSerialize") || name.equals("Tags") || name.equals("Source")
            || name.equals("SmoothGrid") || name.equals("PhysicsGrid") || name.equals("MaterialColors") || name.equals("ClusterGridV3") || name.equals("Materials");
    }

    private static double[] readRotation(Reader r, boolean round) throws IOException {
        int id = r.u8();
        if (id == 0) {
            double[] m = new double[9];
            for (int j = 0; j < 9; j++) m[j] = round ? rounded(r.f32(), 100_000) : r.f32();
            return m;
        }
        return rotation(id);
    }

    private static double[] quaternion(float x, float y, float z, float w) {
        double xx = x * x, yy = y * y, zz = z * z;
        double xy = x * y, xz = x * z, yz = y * z;
        double wx = w * x, wy = w * y, wz = w * z;
        return new double[] {
            1 - 2 * (yy + zz), 2 * (xy - wz), 2 * (xz + wy),
            2 * (xy + wz), 1 - 2 * (xx + zz), 2 * (yz - wx),
            2 * (xz - wy), 2 * (yz + wx), 1 - 2 * (xx + yy)
        };
    }

    private static double[] rotation(int id) throws IOException {
        int[][] axes = {{1,0,0},{0,1,0},{0,0,1},{-1,0,0},{0,-1,0},{0,0,-1}};
        if (id < 1 || id > 36) throw new IOException("Invalid rotation id");
        int[] a = axes[(id - 1) / 6], b = axes[(id - 1) % 6];
        int[] c = {a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};
        return new double[]{a[0],b[0],c[0],a[1],b[1],c[1],a[2],b[2],c[2]};
    }

    private static long zigzag(long n) { return (n >>> 1) ^ -(n & 1); }
    private static double rounded(double n, double scale) { return Double.isFinite(n) && Math.abs(n) < 1e12 ? Math.rint(n * scale) / scale : n; }
    private static long[] interleaved(Reader r, int n, int width) throws IOException {
        byte[] data = r.take(n * width); long[] out = new long[n];
        for (int i = 0; i < n; i++) for (int j = 0; j < width; j++) out[i] = out[i] << 8 | (data[j * n + i] & 255L);
        return out;
    }
    private static double[] floats(Reader r, int n) throws IOException {
        long[] raw = interleaved(r, n, 4); double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = rounded(Float.intBitsToFloat(Integer.rotateRight((int) raw[i], 1)), 1_000_000);
        return out;
    }
    private static int[] refs(Reader r, int n) throws IOException {
        long[] raw = interleaved(r, n, 4); int[] out = new int[n]; long acc = 0;
        for (int i = 0; i < n; i++) { acc += zigzag(raw[i]); if (acc < Integer.MIN_VALUE || acc > Integer.MAX_VALUE) throw new IOException("Referent overflow"); out[i] = (int) acc; }
        return out;
    }

    private static byte[] inflate(byte[] data, int size, long limit) throws IOException {
        if (data.length >= 4 && (data[0] & 255) == 0x28 && (data[1] & 255) == 0xB5 && (data[2] & 255) == 0x2F && (data[3] & 255) == 0xFD) {
            if (size < 0 || size > limit) throw new IOException("Invalid ZSTD output size");
            byte[] out = new byte[size];
            int wrote = new io.airlift.compress.zstd.ZstdDecompressor().decompress(data, 0, data.length, out, 0, size);
            if (wrote != size) throw new IOException("Invalid ZSTD output size");
            return out;
        }
        return lz4(data, size);
    }

    private static byte[] lz4(byte[] data, int size) throws IOException {
        Reader r = new Reader(data); byte[] out = new byte[size]; int pos = 0;
        while (r.remaining() > 0) {
            int token = r.u8(), literals = token >>> 4;
            if (literals == 15) { int extra; do { extra = r.u8(); if ((long) literals + extra > size) throw new IOException("Invalid LZ4 literals"); literals += extra; } while (extra == 255); }
            if (literals > size - pos) throw new IOException("LZ4 output overflow");
            byte[] bytes = r.take(literals); System.arraycopy(bytes, 0, out, pos, literals); pos += literals;
            if (r.remaining() == 0) break;
            int offset = r.u16(); if (offset == 0 || offset > pos) throw new IOException("Invalid LZ4 offset");
            int length = (token & 15) + 4;
            if ((token & 15) == 15) { int extra; do { extra = r.u8(); if ((long) length + extra > size) throw new IOException("Invalid LZ4 match"); length += extra; } while (extra == 255); }
            if (length > size - pos) throw new IOException("LZ4 output overflow");
            for (int i = 0; i < length; i++) { out[pos] = out[pos - offset]; pos++; }
        }
        if (pos != size) throw new IOException("Invalid LZ4 output size");
        return out;
    }

    private static List<Node> xml(byte[] data, Limits limits) throws IOException {
        try {
            String text = new String(data, StandardCharsets.UTF_8);
            var bad = java.util.regex.Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(text);
            text = bad.replaceAll(m -> {
                String value = m.group(1);
                try { long c = Long.parseLong(value.startsWith("x") ? value.substring(1) : value, value.startsWith("x") ? 16 : 10); return c == 9 || c == 10 || c == 13 || c >= 32 ? m.group() : ""; }
                catch (NumberFormatException e) { return m.group(); }
            });
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""); f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false); f.setExpandEntityReferences(false);
            var builder = f.newDocumentBuilder();
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override public void fatalError(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException { throw e; }
            });
            Element root = builder.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
            if (!root.getTagName().equals("roblox")) throw new IOException("Invalid model XML root");
            String version = root.getAttribute("version");
            if (version != null && !version.isEmpty() && !version.equals("4")) throw new IOException("Unsupported model XML version");
            Map<String, String> shared = new HashMap<>();
            for (Element section : elements(root, "SharedStrings")) for (Element s : elements(section, "SharedString")) {
                String md5 = s.getAttribute("md5");
                String body = s.getTextContent() == null ? "" : s.getTextContent().trim();
                try { shared.put(md5, new String(java.util.Base64.getMimeDecoder().decode(body), StandardCharsets.ISO_8859_1)); }
                catch (IllegalArgumentException e) { shared.put(md5, body); }
            }
            List<Node> roots = new ArrayList<>();
            record Pending(Element element, Node parent) {}
            Deque<Pending> pending = new ArrayDeque<>();
            List<Element> items = elements(root, "Item");
            for (int i = items.size() - 1; i >= 0; i--) pending.push(new Pending(items.get(i), null));
            int count = 0;
            while (!pending.isEmpty()) {
                if (++count > limits.nodes) throw new IOException("Model exceeds node limit");
                Pending p = pending.pop(); Node n = new Node(p.element.getAttribute("class").intern()); n.parent = p.parent;
                n.referentId = p.element.getAttribute("referent");
                if (n.parent == null) roots.add(n); else n.parent.children.add(n);
                for (Element props : elements(p.element, "Properties")) for (Element v : elements(props, null)) {
                    try {
                        Object value = xmlValue(v, shared);
                        String tag = v.getTagName().intern();
                        if (value != null || "bool".equals(tag)) {
                            String name = v.getAttribute("name").intern();
                            n.properties.put(name, value);
                            n.xmlTags.put(name, tag);
                            if (tag.equals("Color3uint8")) n.byteColors.add(name);
                            if (tag.equals("BinaryString") || tag.equals("SharedString")) n.byteStrings.add(name);
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                items = elements(p.element, "Item");
                for (int i = items.size() - 1; i >= 0; i--) pending.push(new Pending(items.get(i), n));
            }
            return roots;
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("Invalid model XML", e); }
    }

    private static List<Element> elements(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        for (var n = parent.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element e && (tag == null || e.getTagName().equals(tag))) out.add(e);
        return out;
    }

    private static Object xmlValue(Element e, Map<String, String> shared) {
        String text = e.getTextContent();
        return switch (e.getTagName()) {
            case "BinaryString" -> {
                String trimmed = text == null ? "" : text.trim();
                try { yield new String(java.util.Base64.getMimeDecoder().decode(trimmed), StandardCharsets.ISO_8859_1); }
                catch (IllegalArgumentException ex) { yield text; }
            }
            case "SharedString" -> {
                String key = text == null ? "" : text.trim();
                yield shared.getOrDefault(key, key);
            }
            case "Ref" -> text == null ? "" : text.trim();
            case "string", "ProtectedString" -> text;
            case "Content" -> {
                var url = elements(e, "url");
                if (url.isEmpty()) url = elements(e, "uri");
                yield url.isEmpty() ? "" : url.getFirst().getTextContent();
            }
            case "bool" -> text.equals("true");
            case "int", "int64", "int16", "token", "BrickColor", "SecurityCapabilities" -> Long.parseLong(text.isBlank() ? "0" : text.trim());
            case "Vector2int16", "Vector3int16" -> childDoubles(e);
            case "Rect" -> rectValue(e);
            case "Ray" -> rayValue(e);
            case "Faces" -> (double) facesValue(e, new String[] {"Front", "Bottom", "Left", "Back", "Top", "Right"});
            case "Axes" -> (double) facesValue(e, new String[] {"X", "Y", "Z"});
            case "CoordinateFrame", "CFrame", "OptionalCoordinateFrame", "OptionalCFrame", "Quaternion" -> cframeValue(e);
            case "Font" -> fontValue(e);
            case "UniqueId" -> uniqueValue(e);
            case "float", "double" -> Double.parseDouble(text.trim());
            case "Color3uint8" -> { long c = Long.parseLong(text.trim()); yield new double[]{c >> 16 & 255, c >> 8 & 255, c & 255}; }
            case "NumberSequence", "ColorSequence", "NumberRange" -> {
                String[] words = text.trim().split("\s+"); List<Double> values = new ArrayList<>();
                for (String word : words) if (!word.isEmpty()) try { values.add(Double.parseDouble(word)); } catch (NumberFormatException x) { break; }
                double[] out = new double[values.size()]; for (int i = 0; i < out.length; i++) out[i] = values.get(i); yield out;
            }
            case "Vector2", "Vector3", "UDim", "UDim2", "Color3", "PhysicalProperties" -> {
                List<Element> parts = elements(e, null);
                if (e.getTagName().equals("Color3") && parts.isEmpty() && !text.isBlank()) {
                    try { long packed = Long.parseLong(text.trim()); yield new double[]{(packed >> 16 & 255) / 255.0, (packed >> 8 & 255) / 255.0, (packed & 255) / 255.0}; } catch (NumberFormatException x) { yield new double[]{1, 1, 1}; }
                }
                if (e.getTagName().equals("PhysicalProperties")) {
                    var custom = elements(e, "CustomPhysics");
                    if (!custom.isEmpty() && !custom.getFirst().getTextContent().equals("true")) yield null;
                    parts = parts.stream().filter(v -> !v.getTagName().equals("CustomPhysics")).toList();
                }
                double[] values = new double[parts.size()];
                for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(parts.get(i).getTextContent());
                yield values;
            }
            default -> {
                var child = e.getFirstChild();
                yield child != null && child.getNodeType() == org.w3c.dom.Node.TEXT_NODE ? child.getNodeValue() : null;
            }
        };
    }

    private static double[] childDoubles(Element e) {
        List<Element> parts = elements(e, null);
        double[] values = new double[parts.size()];
        for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(parts.get(i).getTextContent().trim());
        return values;
    }

    private static double[] rectValue(Element e) {
        Element min = first(e, "min");
        Element max = first(e, "max");
        if (min != null && max != null) {
            double[] a = childDoubles(min), b = childDoubles(max);
            return new double[] {at(a, 0), at(a, 1), at(b, 0), at(b, 1)};
        }
        return childDoubles(e);
    }

    private static double[] rayValue(Element e) {
        Element origin = first(e, "origin");
        Element direction = first(e, "direction");
        if (origin != null && direction != null) {
            double[] a = childDoubles(origin), b = childDoubles(direction);
            return new double[] {at(a, 0), at(a, 1), at(a, 2), at(b, 0), at(b, 1), at(b, 2)};
        }
        return childDoubles(e);
    }

    private static int facesValue(Element e, String[] names) {
        String text = e.getTextContent() == null ? "" : e.getTextContent().trim();
        if (elements(e, null).isEmpty() && !text.isEmpty()) {
            try { return Integer.parseInt(text); } catch (NumberFormatException ignored) { return 0; }
        }
        int bits = 0;
        for (int i = 0; i < names.length; i++) {
            Element c = first(e, names[i]);
            if (c != null && c.getTextContent().trim().equals("true")) bits |= 1 << i;
        }
        return bits;
    }

    private static Object cframeValue(Element e) {
        if (e.getTagName().equals("OptionalCoordinateFrame") && elements(e, null).isEmpty()) return null;
        Element inner = first(e, "CFrame");
        if (inner == null) inner = first(e, "CoordinateFrame");
        Element src = inner == null ? e : inner;
        Element qx = first(src, "QX");
        if (qx != null) {
            double x = num(first(src, "X")), y = num(first(src, "Y")), z = num(first(src, "Z"));
            double[] m = quaternion((float) num(qx), (float) num(first(src, "QY")), (float) num(first(src, "QZ")), (float) num(first(src, "QW")));
            double[] v = new double[12];
            v[0] = x; v[1] = y; v[2] = z;
            System.arraycopy(m, 0, v, 3, 9);
            return v;
        }
        List<Element> parts = elements(src, null);
        double[] values = new double[parts.size()];
        for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(parts.get(i).getTextContent().trim());
        return values;
    }

    private static String[] fontValue(Element e) {
        return new String[] {
            text(first(e, "Family")),
            text(first(e, "Weight")),
            text(first(e, "Style")),
            text(first(e, "CachedFaceId"))
        };
    }

    private static String uniqueValue(Element e) {
        Element index = first(e, "Index");
        if (index == null) return e.getTextContent() == null ? "" : e.getTextContent().trim();
        return text(index) + ":" + text(first(e, "Time")) + ":" + text(first(e, "Random"));
    }

    private static Element first(Element e, String tag) {
        if (e == null) return null;
        for (Element c : elements(e, tag)) return c;
        return null;
    }

    private static double num(Element e) {
        if (e == null || e.getTextContent() == null || e.getTextContent().isBlank()) return 0;
        return Double.parseDouble(e.getTextContent().trim());
    }

    private static String text(Element e) {
        return e == null || e.getTextContent() == null ? "" : e.getTextContent().trim();
    }

    private static double at(double[] v, int i) {
        return v != null && i < v.length ? v[i] : 0;
    }

    private static final class Reader {
        final ByteBuffer b;
        Reader(byte[] data) { b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN); }
        int remaining() { return b.remaining(); }
        byte[] take(int n) throws IOException { if (n < 0 || n > b.remaining()) throw new IOException("Truncated model"); byte[] out = new byte[n]; b.get(out); return out; }
        int u8() throws IOException { return take(1)[0] & 255; }
        int u16() throws IOException { byte[] v = take(2); return (v[0] & 255) | (v[1] & 255) << 8; }
        int i32() throws IOException { if (remaining() < 4) throw new IOException("Truncated model"); return b.getInt(); }
        int count(int limit) throws IOException { int n = i32(); if (n < 0 || n > limit) throw new IOException("Model count exceeds limit"); return n; }
        int maxStr = EXPANDED_LIMIT;
        String string() throws IOException { return string(maxStr); }
        String string(int limit) throws IOException { return new String(take(count(limit)), StandardCharsets.UTF_8); }
        float f32() throws IOException { return Float.intBitsToFloat(i32()); }
        double f64() throws IOException { if (remaining() < 8) throw new IOException("Truncated model"); return b.getDouble(); }
    }
}
