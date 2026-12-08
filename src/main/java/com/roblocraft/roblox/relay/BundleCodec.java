package com.roblocraft.roblox.relay;

import static com.roblocraft.roblox.relay.RelayLimits.*;

import com.google.gson.*;
import com.roblocraft.roblox.AvatarPipeline;
import com.roblocraft.roblox.BuiltAvatar;
import com.roblocraft.roblox.FacsRig;
import com.roblocraft.roblox.R15Data;
import com.roblocraft.roblox.RbxMesh;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;

/**
 * The avatar relay's bundle: one built avatar (meshes, textures, layered clothing skin weights, FACS heads, PBR maps, effects, R15 rig data) as a compact binary file.
 * <pre>
 * "RBAV" version(1) deflate( rig userId tier flags buildHash | images | pieces | effects | r15 )
 * </pre>
 * {@link #parse} is the only reader. Server and clients both run it on bytes another player produced, so it enforces {@link RelayLimits} before every allocation,
 * checks every index against what it indexes and every float for finiteness, and never decodes pixels (PNGs are checked structurally: signature, chunk CRCs, dimensions).
 * {@link #build} then turns a parsed bundle back into a {@link BuiltAvatar} on a client. Nothing about an Open Cloud key is ever part of a bundle.
 */
public final class BundleCodec {
    private BundleCodec() {}

    private static final byte[] MAGIC = {'R', 'B', 'A', 'V'};
    private static final int VERSION = 1;
    private static final int NONE = 0xFFFF;
    private static final Set<String> KINDS = Set.of("PointLight", "SpotLight", "SurfaceLight", "ParticleEmitter", "Fire", "Smoke", "Sparkles", "Beam", "Trail");
    private static final Set<String> STOCKS = Set.of("", "r6_head");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_]{1,64}");
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final String[] TIERS = {"BASIC", "PARTIAL", "FULL"};

    public record Info(long userId, int rig, int tier, int score, int rawBytes, String buildHash) {}
    public record MeshData(float[][] vertices, int[][] faces) {}
    public record SurfaceData(float transparency, float reflectance, boolean neon, float gloss, float metalness, int glow, int normal, int specular) {}
    public record PieceData(int part, String stock, int color, float[] matrix, int texture, MeshData mesh, BuiltAvatar.Weights skin, FacsRig face, SurfaceData surface) {}
    public record EffectData(int part, float[] matrix, String kind, JsonObject props, int texture) {}
    /** A bundle that passed every check; its images are still PNG bytes. */
    public record Parsed(Info info, boolean unsupported, List<byte[]> images, List<PieceData> pieces, List<EffectData> effects, R15Data r15) {}

    public static String sha256(byte[] data) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static byte[] sha256Bytes(byte[] data) { return HexFormat.of().parseHex(sha256(data)); }

    // ---- richness ----

    /** How much of an avatar a build holds, so a key-built avatar outranks the classic fallback of the same user. Computed identically from a built avatar and from a parsed bundle. */
    public static int score(int tier, int skipped, int effects, long pieceScores) {
        long total = tier * 100_000L + pieceScores + effects * 40L - skipped * 150L;
        return (int) Math.clamp(total, 0, Integer.MAX_VALUE);
    }
    private static int pieceScore(int vertices, boolean skin, boolean face, int maps) {
        return 100 + vertices / 50 + (skin ? 400 : 0) + (face ? 1500 : 0) + 60 * maps;
    }
    private static int tierIndex(String tier) {
        for (int i = 0; i < TIERS.length; i++) if (TIERS[i].equals(tier)) return i;
        return 0;
    }
    public static int score(BuiltAvatar built) {
        long pieces = 0;
        for (var piece : built.pieces()) {
            var surface = piece.surface();
            int maps = (surface.glow() != null ? 1 : 0) + (surface.normal() != null ? 1 : 0) + (surface.specular() != null ? 1 : 0);
            pieces += pieceScore(piece.mesh() == null ? 0 : piece.mesh().vertices().length, piece.skin() != null, piece.face() != null, maps);
        }
        return score(tierIndex(built.tier()), built.isR15() ? built.r15().skipped().size() : 0, built.effects().size(), pieces);
    }

    // ---- encode ----

    /** Serializes a built avatar, then runs the same parser a receiver will, so a bundle that would be refused is never sent. */
    public static byte[] encode(BuiltAvatar built) throws IOException {
        int rig = built.isR15() ? 1 : 0;
        var images = new ArrayList<byte[]>();
        var index = new IdentityHashMap<BufferedImage, Integer>();
        var byContent = new HashMap<String, List<Integer>>();
        var pixels = new ArrayList<int[]>();
        var raw = new ByteArrayOutputStream(1 << 20);
        try (var out = new DataOutputStream(raw)) {
            out.writeByte(rig);
            out.writeLong(built.userId());
            out.writeByte(tierIndex(built.tier()));
            out.writeByte(built.unsupported() ? 1 : 0);
            out.writeUTF(built.hash());
            // images first, so pieces can point at them; shared textures are stored once
            var pieceImages = new ArrayList<int[]>();
            for (var piece : built.pieces()) {
                var surface = piece.surface();
                pieceImages.add(new int[] {image(piece.texture(), images, index, byContent, pixels), image(surface.glow(), images, index, byContent, pixels), image(surface.normal(), images, index, byContent, pixels), image(surface.specular(), images, index, byContent, pixels)});
            }
            var effectImages = new ArrayList<Integer>();
            for (var effect : built.effects()) effectImages.add(image(effect.texture(), images, index, byContent, pixels));
            out.writeShort(images.size());
            for (byte[] png : images) { out.writeInt(png.length); out.write(png); }
            out.writeShort(built.pieces().size());
            for (int p = 0; p < built.pieces().size(); p++) {
                var piece = built.pieces().get(p);
                var refs = pieceImages.get(p);
                out.writeByte(piece.part());
                out.writeUTF(piece.stock());
                out.writeInt(piece.color());
                for (float v : piece.local().get(new float[16])) out.writeFloat(v);
                out.writeShort(refs[0]);
                var surface = piece.surface();
                boolean hasSurface = !surface.plain();
                out.writeByte((piece.mesh() != null ? 1 : 0) | (piece.skin() != null ? 2 : 0) | (piece.face() != null ? 4 : 0) | (hasSurface ? 8 : 0));
                if (piece.mesh() != null) {
                    var mesh = piece.mesh();
                    out.writeInt(mesh.vertices().length);
                    out.writeInt(mesh.faces().length);
                    for (var row : mesh.vertices()) for (int j = 0; j < 9; j++) out.writeFloat(row[j]);
                    for (var row : mesh.faces()) for (int j = 0; j < 3; j++) out.writeInt(row[j]);
                }
                if (piece.skin() != null) for (int v = 0; v < piece.skin().parts().length; v++) for (int k = 0; k < 4; k++) { out.writeByte(piece.skin().parts()[v][k]); out.writeFloat(piece.skin().weights()[v][k]); }
                if (piece.face() != null) {
                    var face = new ByteArrayOutputStream();
                    try (var faceOut = new DataOutputStream(face)) { piece.face().write(faceOut); }
                    out.writeInt(face.size());
                    face.writeTo(out);
                }
                if (hasSurface) {
                    out.writeFloat(surface.transparency()); out.writeFloat(surface.reflectance()); out.writeByte(surface.neon() ? 1 : 0); out.writeFloat(surface.gloss()); out.writeFloat(surface.metalness());
                    out.writeShort(refs[1]); out.writeShort(refs[2]); out.writeShort(refs[3]);
                }
            }
            out.writeShort(built.effects().size());
            for (int e = 0; e < built.effects().size(); e++) {
                var effect = built.effects().get(e);
                out.writeByte(effect.part());
                for (float v : effect.local().get(new float[16])) out.writeFloat(v);
                out.writeUTF(effect.kind());
                writeProps(out, effect.props());
                out.writeShort(effectImages.get(e));
            }
            out.writeByte(built.isR15() ? 1 : 0);
            if (built.isR15()) {
                byte[] json = built.r15().toJson().toString().getBytes(StandardCharsets.UTF_8);
                out.writeInt(json.length);
                out.write(json);
            }
        }
        var wire = new ByteArrayOutputStream(raw.size() / 2 + 16);
        wire.write(MAGIC);
        wire.write(VERSION);
        var deflater = new Deflater(6);
        try (var out = new DeflaterOutputStream(wire, deflater, 1 << 16)) { raw.writeTo(out); }
        finally { deflater.end(); }
        byte[] bytes = wire.toByteArray();
        parse(bytes);
        return bytes;
    }

    /** Images are stored once per distinct content: R15 body parts share one skin atlas and often identical PBR maps, held as separate copies in memory. */
    private static int image(BufferedImage image, List<byte[]> images, IdentityHashMap<BufferedImage, Integer> index, Map<String, List<Integer>> byContent, List<int[]> pixels) throws IOException {
        if (image == null) return NONE;
        var known = index.get(image);
        if (known != null) return known;
        int[] argb = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        String content = image.getWidth() + "x" + image.getHeight() + ":" + Arrays.hashCode(argb);
        for (int candidate : byContent.getOrDefault(content, List.of())) {
            if (Arrays.equals(pixels.get(candidate), argb)) { index.put(image, candidate); return candidate; }
        }
        var png = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "PNG", png)) throw new IOException("PNG writer unavailable");
        if (png.size() > MAX_IMAGE_BYTES) throw new BundleException("Image over " + MAX_IMAGE_BYTES + " bytes");
        images.add(png.toByteArray());
        pixels.add(argb);
        int at = images.size() - 1;
        index.put(image, at);
        byContent.computeIfAbsent(content, k -> new ArrayList<>()).add(at);
        return at;
    }

    /** Effect properties travel as numbers, booleans and number arrays only: the renderers read nothing else, and a string cannot then break a numeric read. */
    private static void writeProps(DataOutputStream out, JsonObject props) throws IOException {
        var kept = new ArrayList<Map.Entry<String, JsonElement>>();
        for (var entry : props.entrySet()) {
            if (kept.size() >= MAX_PROPS || !KEY.matcher(entry.getKey()).matches()) continue;
            var value = entry.getValue();
            if (value.isJsonPrimitive() && (value.getAsJsonPrimitive().isNumber() || value.getAsJsonPrimitive().isBoolean())) { kept.add(entry); continue; }
            if (value.isJsonArray() && value.getAsJsonArray().size() <= MAX_PROP_ARRAY) {
                boolean numbers = true;
                for (var item : value.getAsJsonArray()) numbers &= item.isJsonPrimitive() && item.getAsJsonPrimitive().isNumber() && Double.isFinite(item.getAsDouble());
                if (numbers) kept.add(entry);
            }
        }
        out.writeByte(kept.size());
        for (var entry : kept) {
            out.writeUTF(entry.getKey());
            var value = entry.getValue();
            if (value.isJsonArray()) {
                out.writeByte(2);
                out.writeByte(value.getAsJsonArray().size());
                for (var item : value.getAsJsonArray()) out.writeDouble(item.getAsDouble());
            } else if (value.getAsJsonPrimitive().isBoolean()) { out.writeByte(1); out.writeBoolean(value.getAsBoolean()); }
            else { out.writeByte(0); out.writeDouble(value.getAsDouble()); }
        }
    }

    // ---- parse ----

    /** Bounded reader over the inflated bundle: every read draws from a byte budget that is checked before any allocation. */
    static final class Reader {
        final DataInputStream in;
        long budget;
        final long limit;
        Reader(InputStream stream) { this(stream, MAX_RAW); }
        Reader(InputStream stream, long limit) { in = new DataInputStream(stream); this.limit = limit; budget = limit; }
        void take(long bytes) throws BundleException {
            if (bytes < 0 || bytes > budget) throw new BundleException("Bundle expands past " + limit + " bytes");
            budget -= bytes;
        }
        int u8() throws IOException { take(1); return in.readUnsignedByte(); }
        int i8() throws IOException { take(1); return in.readByte(); }
        int u16() throws IOException { take(2); return in.readUnsignedShort(); }
        int i32() throws IOException { take(4); return in.readInt(); }
        long i64() throws IOException { take(8); return in.readLong(); }
        double f64() throws IOException { take(8); return in.readDouble(); }
        float f32() throws IOException { take(4); float v = in.readFloat(); if (!Float.isFinite(v)) throw new BundleException("Non-finite number"); return v; }
        boolean bool() throws IOException { return u8() != 0; }
        byte[] bytes(int length) throws IOException { take(length); byte[] data = new byte[length]; in.readFully(data); return data; }
        String utf(int maxLength) throws IOException {
            int length = u16();
            if (length > maxLength) throw new BundleException("String over " + maxLength + " bytes");
            return new String(bytes(length), StandardCharsets.UTF_8);
        }
    }

    static void check(boolean ok, String message) throws BundleException { if (!ok) throw new BundleException(message); }

    public static Parsed parse(byte[] wire) throws BundleException {
        check(wire.length >= MIN_WIRE && wire.length <= MAX_WIRE, "Bundle size out of range");
        for (int i = 0; i < MAGIC.length; i++) check(wire[i] == MAGIC[i], "Not a bundle");
        check(wire[4] == VERSION, "Unsupported bundle version");
        var inflater = new Inflater();
        try {
            var stream = new InflaterInputStream(new ByteArrayInputStream(wire, 5, wire.length - 5), inflater, 1 << 16);
            var in = new Reader(new BufferedInputStream(stream, 1 << 16));
            Parsed parsed = read(in);
            check(in.in.read() == -1, "Trailing data");
            return parsed;
        } catch (BundleException e) { throw e; }
        catch (IOException | RuntimeException e) { throw new BundleException("Malformed bundle: " + e.getClass().getSimpleName()); }
        finally { inflater.end(); }
    }

    private static Parsed read(Reader in) throws IOException {
        int rig = in.u8();
        check(rig == 0 || rig == 1, "Bad rig");
        long userId = in.i64();
        check(userId > 0, "Bad user id");
        int tier = in.u8();
        check(tier < TIERS.length, "Bad tier");
        boolean unsupported = in.u8() != 0;
        String buildHash = in.utf(64);
        check(HASH.matcher(buildHash).matches(), "Bad build hash");

        int imageCount = in.u16();
        check(imageCount <= MAX_IMAGES, "Too many images");
        var images = new ArrayList<byte[]>();
        long pixels = 0;
        for (int i = 0; i < imageCount; i++) {
            int length = in.i32();
            check(length > 0 && length <= MAX_IMAGE_BYTES, "Image size out of range");
            byte[] png = in.bytes(length);
            pixels += checkPng(png);
            check(pixels <= MAX_TOTAL_PIXELS, "Images exceed the pixel budget");
            images.add(png);
        }

        int pieceCount = in.u16();
        check(pieceCount > 0 && pieceCount <= MAX_PIECES, "Bad piece count");
        var pieces = new ArrayList<PieceData>();
        long totalVertices = 0, totalFaces = 0, pieceScores = 0;
        for (int p = 0; p < pieceCount; p++) {
            int part = in.i8();
            check(rig == 1 ? part >= BuiltAvatar.SKINNED && part < 15 : part >= 0 && part < 6, "Bad part index");
            String stock = in.utf(16);
            check(STOCKS.contains(stock), "Bad stock mesh");
            int color = in.i32() & 0xffffff;
            float[] matrix = matrix(in);
            int texture = in.u16();
            check(texture < images.size(), "Bad texture index");
            int flags = in.u8();
            check((flags & ~15) == 0, "Bad piece flags");
            MeshData mesh = null;
            int vertices = 0;
            if ((flags & 1) != 0) {
                vertices = in.i32();
                int faces = in.i32();
                check(vertices > 0 && vertices <= MAX_MESH_VERTICES && faces > 0 && faces <= MAX_MESH_FACES, "Mesh size out of range");
                totalVertices += vertices;
                totalFaces += faces;
                check(totalVertices <= MAX_TOTAL_VERTICES && totalFaces <= MAX_TOTAL_FACES, "Bundle geometry over budget");
                in.take((long) vertices * 36 + (long) faces * 12);
                float[][] v = new float[vertices][9];
                for (var row : v) for (int j = 0; j < 9; j++) { row[j] = in.in.readFloat(); check(Float.isFinite(row[j]) && Math.abs(row[j]) <= 1e4f, "Bad vertex"); }
                int[][] f = new int[faces][3];
                for (var row : f) for (int j = 0; j < 3; j++) { row[j] = in.in.readInt(); check(row[j] >= 0 && row[j] < vertices, "Bad face index"); }
                checkExtent(v, matrix);
                mesh = new MeshData(v, f);
            } else check(!stock.isEmpty(), "Piece without geometry");
            BuiltAvatar.Weights skin = null;
            if ((flags & 2) != 0) {
                check(mesh != null, "Skin without mesh");
                in.take((long) vertices * 20);
                int[][] parts = new int[vertices][4];
                float[][] weights = new float[vertices][4];
                for (int v = 0; v < vertices; v++) for (int k = 0; k < 4; k++) {
                    parts[v][k] = in.in.readUnsignedByte();
                    weights[v][k] = in.in.readFloat();
                    check(parts[v][k] < 15 && weights[v][k] >= 0 && weights[v][k] <= 1, "Bad skin weight");
                }
                skin = new BuiltAvatar.Weights(parts, weights);
            }
            check(skin == null || part == BuiltAvatar.SKINNED, "Skin on a rigid part");
            FacsRig face = null;
            if ((flags & 4) != 0) {
                check(mesh != null, "Face without mesh");
                int length = in.i32();
                check(length > 0 && length <= MAX_RAW / 4, "Face data size out of range");
                byte[] data = in.bytes(length);
                var stream = new ByteArrayInputStream(data);
                face = FacsRig.read(new DataInputStream(stream));
                check(stream.available() == 0 && face.vertexJoints.length == vertices, "Face data does not match its mesh");
            }
            SurfaceData surface = null;
            int maps = 0;
            if ((flags & 8) != 0) {
                float transparency = unit(in.f32()), reflectance = unit(in.f32());
                boolean neon = in.bool();
                float gloss = unit(in.f32()), metalness = unit(in.f32());
                int glow = in.u16(), normal = in.u16(), specular = in.u16();
                for (int ref : new int[] {glow, normal, specular}) { check(ref == NONE || ref < images.size(), "Bad map index"); if (ref != NONE) maps++; }
                surface = new SurfaceData(transparency, reflectance, neon, gloss, metalness, glow, normal, specular);
            }
            pieceScores += pieceScore(vertices, skin != null, face != null, maps);
            pieces.add(new PieceData(part, stock, color, matrix, texture, mesh, skin, face, surface));
        }

        int effectCount = in.u16();
        check(effectCount <= MAX_EFFECTS, "Too many effects");
        var effects = new ArrayList<EffectData>();
        for (int e = 0; e < effectCount; e++) {
            int part = in.i8();
            check(rig == 1 ? part >= 0 && part < 15 : part >= 0 && part < 6, "Bad effect part");
            float[] matrix = matrix(in);
            String kind = in.utf(32);
            check(KINDS.contains(kind), "Bad effect kind");
            JsonObject props = props(in);
            int texture = in.u16();
            check(texture == NONE || texture < images.size(), "Bad effect texture");
            effects.add(new EffectData(part, matrix, kind, props, texture));
        }

        R15Data r15 = null;
        if (in.u8() != 0) {
            check(rig == 1, "R15 data on an R6 bundle");
            int length = in.i32();
            check(length > 0 && length <= MAX_R15_JSON, "R15 data size out of range");
            r15 = r15(new String(in.bytes(length), StandardCharsets.UTF_8));
        } else check(rig == 0, "R15 bundle without rig data");
        int score = score(tier, r15 == null ? 0 : r15.skipped().size(), effects.size(), pieceScores);
        return new Parsed(new Info(userId, rig, tier, score, (int) (MAX_RAW - in.budget), buildHash), unsupported, List.copyOf(images), List.copyOf(pieces), List.copyOf(effects), r15);
    }

    private static float unit(float v) throws BundleException { check(v >= 0 && v <= 1, "Value outside 0..1"); return v; }

    private static float[] matrix(Reader in) throws IOException {
        float[] m = new float[16];
        for (int i = 0; i < 16; i++) { m[i] = in.f32(); check(Math.abs(m[i]) <= MAX_MATRIX, "Matrix entry out of range"); }
        return m;
    }

    /** No vertex may land farther than {@link RelayLimits#MAX_EXTENT} studs from the piece's origin (matrix is column-major). */
    private static void checkExtent(float[][] vertices, float[] m) throws BundleException {
        for (var v : vertices) {
            float x = m[0] * v[0] + m[4] * v[1] + m[8] * v[2] + m[12], y = m[1] * v[0] + m[5] * v[1] + m[9] * v[2] + m[13], z = m[2] * v[0] + m[6] * v[1] + m[10] * v[2] + m[14];
            check(Math.abs(x) <= MAX_EXTENT && Math.abs(y) <= MAX_EXTENT && Math.abs(z) <= MAX_EXTENT, "Piece reaches too far from the avatar");
        }
    }

    private static JsonObject props(Reader in) throws IOException {
        int count = in.u8();
        check(count <= MAX_PROPS, "Too many effect properties");
        var props = new JsonObject();
        for (int i = 0; i < count; i++) {
            String key = in.utf(64);
            check(KEY.matcher(key).matches(), "Bad property name");
            int type = in.u8();
            if (type == 0) { double v = in.f64(); check(Double.isFinite(v), "Non-finite number"); props.addProperty(key, v); }
            else if (type == 1) props.addProperty(key, in.bool());
            else if (type == 2) {
                int length = in.u8();
                check(length <= MAX_PROP_ARRAY, "Property array too long");
                var array = new JsonArray();
                for (int j = 0; j < length; j++) { double v = in.f64(); check(Double.isFinite(v), "Non-finite number"); array.add(v); }
                props.add(key, array);
            } else throw new BundleException("Bad property type");
        }
        return props;
    }

    // ---- R15 rig data ----

    private static double num(JsonElement e, double lo, double hi) throws BundleException {
        check(e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber(), "Expected a number");
        double v = e.getAsDouble();
        check(Double.isFinite(v) && v >= lo && v <= hi, "Number out of range");
        return v;
    }
    private static JsonArray array(JsonElement e, int length) throws BundleException {
        check(e != null && e.isJsonArray() && e.getAsJsonArray().size() == length, "Expected an array of " + length);
        return e.getAsJsonArray();
    }
    private static JsonObject object(JsonElement e) throws BundleException {
        check(e != null && e.isJsonObject(), "Expected an object");
        return e.getAsJsonObject();
    }
    private static void numbers(JsonElement e, int length, double lo, double hi) throws BundleException { for (var item : array(e, length)) num(item, lo, hi); }
    private static int depth(String json) {
        int depth = 0, max = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (quoted) { if (escaped) escaped = false; else if (c == '\\') escaped = true; else if (c == '"') quoted = false; continue; }
            if (c == '"') quoted = true;
            else if (c == '{' || c == '[') max = Math.max(max, ++depth);
            else if (c == '}' || c == ']') depth--;
        }
        return max;
    }

    /** Parses the R15 JSON only after checking its depth and every number and array shape the rig and animator index into. */
    private static R15Data r15(String json) throws BundleException {
        check(depth(json) <= 12, "R15 data nested too deeply");
        JsonObject root;
        try { root = JsonParser.parseString(json).getAsJsonObject(); }
        catch (RuntimeException e) { throw new BundleException("R15 data is not JSON"); }
        var layout = object(root.get("layout"));
        numbers(layout.get("sizes"), 48, 0, 1000);
        var scale = array(layout.get("scale"), 48);
        for (var s : scale) num(s, 0.01, 100);
        var attachments = array(layout.get("attachments"), 16);
        for (var part : attachments) {
            var map = object(part);
            check(map.size() <= 64, "Too many attachments");
            for (var entry : map.entrySet()) { check(entry.getKey().length() <= 64, "Attachment name too long"); numbers(entry.getValue(), 12, -1000, 1000); }
        }
        for (String key : new String[] {"c0", "c1"}) { var joints = array(layout.get(key), 15); for (var cframe : joints) numbers(cframe, 12, -1000, 1000); }
        var animations = object(root.get("animations"));
        check(animations.size() <= 64, "Too many animation slots");
        for (var slot : animations.entrySet()) {
            check(slot.getKey().length() <= 40, "Animation slot name too long");
            check(slot.getValue().isJsonArray() && slot.getValue().getAsJsonArray().size() <= 64, "Too many animations in a slot");
            for (var item : slot.getValue().getAsJsonArray()) { var o = object(item); num(o.get("id"), 0, 1e18); num(o.get("weight"), 0, 1000); }
        }
        var emotes = root.get("emotes");
        check(emotes != null && emotes.isJsonArray() && emotes.getAsJsonArray().size() <= 32, "Too many emotes");
        for (var item : emotes.getAsJsonArray()) {
            var o = object(item);
            num(o.get("slot"), 0, 63); num(o.get("assetId"), 0, 1e18);
            check(o.get("name") != null && o.get("name").isJsonPrimitive() && o.get("name").getAsString().length() <= 80, "Emote name too long");
        }
        var skipped = root.get("skipped");
        check(skipped != null && skipped.isJsonArray() && skipped.getAsJsonArray().size() <= 64, "Too many skipped notes");
        for (var note : skipped.getAsJsonArray()) check(note.isJsonPrimitive() && note.getAsString().length() <= 400, "Skipped note too long");
        if (root.has("mood")) num(root.get("mood"), -1e18, 1e18);
        R15Data data;
        try { data = R15Data.fromJson(root); }
        catch (RuntimeException e) { throw new BundleException("R15 data is malformed"); }
        var built = data.layout();
        check(Float.isFinite(built.height) && built.height > 0.1f && built.height < 100 && Float.isFinite(built.rootHeight) && Float.isFinite(built.headCenter), "R15 layout is degenerate");
        return data;
    }

    // ---- PNG structure ----

    /** Checks a PNG's signature, chunk layout, CRCs and dimensions without decoding pixels; returns the pixel count. */
    private static long checkPng(byte[] d) throws BundleException {
        check(d.length > 45, "PNG too short");
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        for (int i = 0; i < 8; i++) check(d[i] == signature[i], "Not a PNG");
        var crc = new CRC32();
        int offset = 8;
        long width = 0, height = 0;
        boolean header = false, data = false, end = false;
        while (offset + 12 <= d.length) {
            long length = ((d[offset] & 255L) << 24) | ((d[offset + 1] & 255) << 16) | ((d[offset + 2] & 255) << 8) | (d[offset + 3] & 255);
            check(length >= 0 && offset + 12 + length <= d.length, "PNG chunk overruns the file");
            int dataStart = offset + 8, dataEnd = (int) (dataStart + length);
            crc.reset();
            crc.update(d, offset + 4, (int) length + 4);
            long expected = ((d[dataEnd] & 255L) << 24) | ((d[dataEnd + 1] & 255) << 16) | ((d[dataEnd + 2] & 255) << 8) | (d[dataEnd + 3] & 255);
            check(crc.getValue() == expected, "PNG chunk checksum mismatch");
            String type = new String(d, offset + 4, 4, StandardCharsets.ISO_8859_1);
            if (!header) {
                check(type.equals("IHDR") && length == 13, "PNG without header");
                width = ((d[dataStart] & 255L) << 24) | ((d[dataStart + 1] & 255) << 16) | ((d[dataStart + 2] & 255) << 8) | (d[dataStart + 3] & 255);
                height = ((d[dataStart + 4] & 255L) << 24) | ((d[dataStart + 5] & 255) << 16) | ((d[dataStart + 6] & 255) << 8) | (d[dataStart + 7] & 255);
                check(width > 0 && height > 0 && width <= MAX_IMAGE_SIDE && height <= MAX_IMAGE_SIDE && width * height <= MAX_IMAGE_PIXELS, "Image dimensions exceed the limit");
                int depth = d[dataStart + 8], colorType = d[dataStart + 9];
                check((depth == 1 || depth == 2 || depth == 4 || depth == 8 || depth == 16) && (colorType == 0 || colorType == 2 || colorType == 3 || colorType == 4 || colorType == 6) && d[dataStart + 12] <= 1, "Unsupported PNG format");
                header = true;
            } else if (type.equals("IDAT")) data = true;
            else if (type.equals("IEND")) { end = true; offset = dataEnd + 4; break; }
            offset = dataEnd + 4;
        }
        check(header && data && end && offset == d.length, "PNG is truncated or has trailing data");
        return width * height;
    }

    // ---- build ----

    /** Turns a parsed bundle into the avatar a client renders; decodes the PNGs (limits re-checked by the image reader) and shares each image between the pieces that point at it. */
    public static BuiltAvatar build(Parsed parsed) throws IOException {
        var images = new BufferedImage[parsed.images().size()];
        var pieces = new ArrayList<BuiltAvatar.Piece>();
        for (var p : parsed.pieces()) {
            RbxMesh mesh = p.mesh() == null ? null : new RbxMesh(p.mesh().vertices(), p.mesh().faces());
            var surface = BuiltAvatar.Surface.NONE;
            if (p.surface() != null) {
                var s = p.surface();
                surface = new BuiltAvatar.Surface(s.transparency(), s.reflectance(), s.neon(), s.gloss(), s.metalness(), decode(parsed, images, s.glow()), decode(parsed, images, s.normal()), decode(parsed, images, s.specular()));
            }
            pieces.add(new BuiltAvatar.Piece(p.part(), mesh, p.stock(), decode(parsed, images, p.texture()), p.color(), new Matrix4f().set(p.matrix()), p.skin(), p.face(), surface));
        }
        var effects = new ArrayList<BuiltAvatar.Effect>();
        for (var e : parsed.effects()) effects.add(new BuiltAvatar.Effect(e.part(), new Matrix4f().set(e.matrix()), e.kind(), e.props(), decode(parsed, images, e.texture())));
        var info = parsed.info();
        return new BuiltAvatar(info.userId(), info.buildHash(), TIERS[info.tier()], parsed.unsupported(), List.copyOf(pieces), parsed.r15(), List.copyOf(effects));
    }

    private static BufferedImage decode(Parsed parsed, BufferedImage[] cache, int index) throws IOException {
        if (index == NONE) return null;
        if (cache[index] == null) cache[index] = AvatarPipeline.image(parsed.images().get(index));
        return cache[index];
    }
}
