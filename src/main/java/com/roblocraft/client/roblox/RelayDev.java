package com.roblocraft.client.roblox;

import com.roblocraft.roblox.BuiltAvatar;
import com.roblocraft.roblox.relay.BundleCodec;
import com.roblocraft.roblox.relay.RelayLimits;
import com.roblocraft.roblox.RbxMesh;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

/**
 * Dev-only attack probe for the avatar relay (reached through the MpControl harness, never in a normal run): crafts malformed, oversized and abusive bundles and sends them
 * through the real upload path as this player's own avatar, so the server's validation can be watched refusing them.
 */
public final class RelayDev {
    private RelayDev() {}

    private static final float[] MARK = {0.1f, 0.2f, 0.3f};

    /** A tiny valid R6 avatar (one triangle with a 1x1 texture) whose first vertex carries recognisable floats for the corruptors below. */
    private static BuiltAvatar tiny(long userId, boolean r15) {
        var image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffff00ff);
        float[][] vertices = {{MARK[0], MARK[1], MARK[2], 0, 1, 0, .5f, .5f, 0}, {1, 0, 0, 0, 1, 0, 0, 0, 0}, {0, 1, 0, 0, 1, 0, 1, 1, 0}};
        var mesh = new RbxMesh(vertices, new int[][] {{0, 1, 2}});
        return new BuiltAvatar(userId, "ab".repeat(32), "FULL", false, List.of(new BuiltAvatar.Piece(0, mesh, "", image, 0xffffff, new Matrix4f())));
    }

    private static byte[] inflate(byte[] wire) throws IOException {
        var in = new InflaterInputStream(new ByteArrayInputStream(wire, 5, wire.length - 5));
        return in.readAllBytes();
    }
    private static byte[] deflate(byte[] raw) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(new byte[] {'R', 'B', 'A', 'V', 1});
        try (var d = new DeflaterOutputStream(out)) { d.write(raw); }
        return out.toByteArray();
    }
    private static int find(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++) { for (int j = 0; j < needle.length; j++) if (haystack[i + j] != needle[j]) continue outer; return i; }
        return -1;
    }
    private static byte[] floatBytes(float f) { return java.nio.ByteBuffer.allocate(4).putFloat(f).array(); }

    /** One of: garbage, bomb, truncated, flipped, hashlie, oversize, badchunks, nan, extent, badface, badpng, pngbomb, pixels, thirdparty, burst, valid. */
    public static String inject(String kind) throws IOException {
        if (kind.startsWith("clip-")) return injectClip(kind.substring(5));
        var mc = Minecraft.getInstance();
        long own = UsernameClient.userId(mc.player.getUUID());
        if (own <= 0) return "no resolved Roblox user yet";
        boolean r15 = false;
        byte[] valid = BundleCodec.encode(tiny(own, r15));
        byte[] bytes = valid;
        String announced = null;
        int size = -1, chunks = -1;
        boolean burst = false;
        long userId = own;
        switch (kind) {
            case "valid" -> { }
            case "garbage" -> { var rnd = new byte[6000]; new Random(7).nextBytes(rnd); bytes = new byte[rnd.length + 5]; System.arraycopy(new byte[] {'R', 'B', 'A', 'V', 1}, 0, bytes, 0, 5); System.arraycopy(rnd, 0, bytes, 5, rnd.length); }
            case "bomb" -> {
                // a valid header followed by 160 MB of zeros: tiny on the wire, 1.7 times the inflate limit
                var out = new ByteArrayOutputStream();
                out.write(new byte[] {'R', 'B', 'A', 'V', 1});
                try (var d = new DeflaterOutputStream(out, new Deflater(9))) { d.write(inflate(valid)); byte[] zeros = new byte[1 << 20]; for (int i = 0; i < 160; i++) d.write(zeros); }
                bytes = out.toByteArray();
            }
            case "truncated" -> bytes = Arrays.copyOf(valid, valid.length / 2);
            case "flipped" -> { bytes = valid.clone(); bytes[bytes.length / 2] ^= 0x55; }
            case "hashlie" -> announced = BundleCodec.sha256(new byte[] {1, 2, 3});
            case "oversize" -> { size = 200 * 1024 * 1024; chunks = RelayLimits.chunks(size); }
            case "badchunks" -> chunks = RelayLimits.chunks(valid.length) + 5;
            case "nan" -> bytes = patch(valid, floatBytes(MARK[0]), floatBytes(Float.NaN));
            case "extent" -> bytes = patch(valid, floatBytes(MARK[0]), floatBytes(3000f));
            case "badface" -> {
                byte[] raw = inflate(valid);
                byte[] faces = {0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 2};
                int at = find(raw, faces);
                if (at < 0) return "could not locate the face block";
                raw[at + 11] = 99;
                bytes = deflate(raw);
            }
            case "badpng" -> {
                byte[] raw = inflate(valid);
                int at = find(raw, "IDAT".getBytes());
                if (at < 0) return "could not locate the png";
                raw[at + 5] ^= 0x33;
                bytes = deflate(raw);
            }
            case "pngbomb" -> bytes = withImages(valid, List.of(png(60000, 60000)));
            case "pixels" -> bytes = withImages(valid, List.of(png(4096, 4096), png(4096, 4096), png(4096, 4096), png(4096, 4096)));
            case "thirdparty" -> { userId = 4_242_424_242L; bytes = BundleCodec.encode(tiny(userId, r15)); }
            case "burst" -> { burst = true; bytes = BundleCodec.encode(bigTiny(own)); }
            default -> { return "unknown kind " + kind; }
        }
        RelayClient.devUpload(userId, r15, bytes, announced, size, chunks, burst);
        return kind + ": queued " + bytes.length + " bytes for user " + userId;
    }

    /** A valid bundle padded with random textures so that it spans many chunks (for the burst test). */
    private static BuiltAvatar bigTiny(long userId) {
        var image = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);
        var rnd = new Random(3);
        for (int y = 0; y < 1024; y++) for (int x = 0; x < 1024; x++) image.setRGB(x, y, rnd.nextInt() | 0xff000000);
        var base = tiny(userId, false);
        return new BuiltAvatar(userId, base.hash(), "FULL", false, List.of(new BuiltAvatar.Piece(0, base.pieces().get(0).mesh(), "", image, 0xffffff, new Matrix4f())));
    }

    private static byte[] patch(byte[] wire, byte[] from, byte[] to) throws IOException {
        byte[] raw = inflate(wire);
        int at = find(raw, from);
        if (at < 0) throw new IOException("marker not found");
        System.arraycopy(to, 0, raw, at, to.length);
        return deflate(raw);
    }

    /** A structurally valid PNG (correct chunk CRCs) with the given dimensions and garbage pixel data. */
    private static byte[] png(int width, int height) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        var header = new ByteArrayOutputStream();
        var h = new DataOutputStream(header);
        h.writeInt(width); h.writeInt(height); h.writeByte(8); h.writeByte(6); h.writeByte(0); h.writeByte(0); h.writeByte(0);
        chunk(out, "IHDR", header.toByteArray());
        chunk(out, "IDAT", new byte[] {0x78, (byte) 0x9c, 3, 0, 0, 0, 0, 1});
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }
    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        var d = new DataOutputStream(out);
        d.writeInt(data.length);
        byte[] t = type.getBytes();
        d.write(t);
        d.write(data);
        var crc = new CRC32();
        crc.update(t);
        crc.update(data);
        d.writeInt((int) crc.getValue());
    }

    /** Replaces the image table of a valid tiny bundle with the given images (every piece reference stays on image 0). */
    private static byte[] withImages(byte[] valid, List<byte[]> images) throws IOException {
        byte[] raw = inflate(valid);
        // header: rig(1) userId(8) tier(1) flags(1) utf(2+64) then u16 image count, then the one image (int length + bytes)
        int at = 1 + 8 + 1 + 1 + 2 + 64;
        int oldCount = ((raw[at] & 255) << 8) | (raw[at + 1] & 255);
        int oldLength = java.nio.ByteBuffer.wrap(raw, at + 2, 4).getInt();
        if (oldCount != 1) throw new IOException("unexpected image table");
        var out = new ByteArrayOutputStream();
        var d = new DataOutputStream(out);
        d.write(raw, 0, at);
        d.writeShort(images.size());
        for (byte[] image : images) { d.writeInt(image.length); d.write(image); }
        int rest = at + 2 + 4 + oldLength;
        d.write(raw, rest, raw.length - rest);
        return deflate(out.toByteArray());
    }

    private static final long PROBE_ASSET = 9_990_000_000L;

    private static byte[] clipPayload(float position, int tick1, float tangent, float qz, float qw, int claimedKeys, int joints, float length, boolean unsorted, boolean duplicate, int mode) throws IOException {
        var raw = new ByteArrayOutputStream();
        var out = new DataOutputStream(raw);
        out.writeByte(1);
        out.writeUTF("probe");
        out.writeBoolean(false);
        out.writeFloat(length);
        out.writeByte(2);
        out.writeShort(joints);
        for (int j = 0; j < joints; j++) {
            out.writeUTF(duplicate ? "Head" : "Joint" + j);
            out.writeByte(0);
            out.writeByte(1 | 64);
            int n = claimedKeys > 0 ? claimedKeys : 2;
            out.writeInt(n);
            if (claimedKeys > 0) continue;
            out.writeInt(unsorted ? 2400 : 0); out.writeInt(unsorted ? 0 : tick1);
            out.writeByte(mode); out.writeByte(mode);
            out.writeFloat(0); out.writeFloat(position);
            out.writeFloat(0); out.writeFloat(0);
            out.writeFloat(tangent); out.writeFloat(0);
            out.writeInt(2);
            out.writeInt(0); out.writeInt(2400);
            out.writeByte(1); out.writeByte(1);
            out.writeFloat(0); out.writeFloat(0); out.writeFloat(0); out.writeFloat(1);
            out.writeFloat(0); out.writeFloat(0); out.writeFloat(qz); out.writeFloat(qw);
            out.writeFloat(0); out.writeFloat(0);
            out.writeFloat(0); out.writeFloat(0);
        }
        if (claimedKeys > 0) return raw.toByteArray();
        out.writeShort(1);
        out.writeUTF("JawDrop");
        out.writeInt(1);
        out.writeInt(0);
        out.writeByte(0);
        out.writeFloat(.5f);
        out.writeFloat(0);
        out.writeFloat(0);
        return raw.toByteArray();
    }

    private static byte[] clipWire(byte[] payload) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(new byte[] {'R', 'B', 'A', 'C', 1});
        try (var d = new DeflaterOutputStream(out, new Deflater(9))) { d.write(payload); }
        return out.toByteArray();
    }

    private static byte[] bigClip() throws IOException {
        var raw = new ByteArrayOutputStream();
        var out = new DataOutputStream(raw);
        var rnd = new Random(11);
        out.writeByte(1);
        out.writeUTF("probe big");
        out.writeBoolean(false);
        out.writeFloat(12f);
        out.writeByte(2);
        out.writeShort(6);
        for (int j = 0; j < 6; j++) {
            out.writeUTF("Joint" + j);
            out.writeByte(0);
            out.writeByte(8);
            int n = 25_000;
            out.writeInt(n);
            for (int i = 0; i < n; i++) out.writeInt(i);
            for (int i = 0; i < n; i++) out.writeByte(1);
            for (int i = 0; i < n; i++) out.writeFloat((rnd.nextFloat() - .5f) * 6f);
            for (int i = 0; i < n; i++) out.writeFloat(0);
            for (int i = 0; i < n; i++) out.writeFloat(0);
        }
        out.writeShort(0);
        return clipWire(raw.toByteArray());
    }

    public static String injectClip(String kind) throws IOException {
        var mc = Minecraft.getInstance();
        long own = UsernameClient.userId(mc.player.getUUID());
        if (own <= 0) return "no resolved Roblox user yet";
        long asset = PROBE_ASSET + Math.abs(kind.hashCode() % 1000);
        long owner = own;
        byte[] payload = clipPayload(1f, 2400, 0f, 0f, 1f, 0, 1, 1f, false, false, 2);
        byte[] valid = clipWire(payload);
        byte[] bytes = valid;
        String announced = null;
        int size = -1, chunks = -1;
        boolean burst = false;
        switch (kind) {
            case "valid" -> { }
            case "garbage" -> { var rnd = new byte[6000]; new Random(7).nextBytes(rnd); bytes = new byte[rnd.length + 5]; System.arraycopy(new byte[] {'R', 'B', 'A', 'C', 1}, 0, bytes, 0, 5); System.arraycopy(rnd, 0, bytes, 5, rnd.length); }
            case "bomb" -> {
                var out = new ByteArrayOutputStream();
                out.write(new byte[] {'R', 'B', 'A', 'C', 1});
                try (var d = new DeflaterOutputStream(out, new Deflater(9))) { d.write(payload); byte[] zeros = new byte[1 << 20]; for (int i = 0; i < 160; i++) d.write(zeros); }
                bytes = out.toByteArray();
            }
            case "truncated" -> bytes = Arrays.copyOf(valid, valid.length / 2);
            case "flipped" -> { bytes = valid.clone(); bytes[bytes.length / 2] ^= 0x55; }
            case "hashlie" -> announced = BundleCodec.sha256(new byte[] {1, 2, 3});
            case "oversize" -> { size = 20 * 1024 * 1024; chunks = RelayLimits.chunks(size); }
            case "badchunks" -> chunks = RelayLimits.chunks(valid.length) + 5;
            case "nan" -> bytes = clipWire(clipPayload(Float.NaN, 2400, 0f, 0f, 1f, 0, 1, 1f, false, false, 2));
            case "range" -> bytes = clipWire(clipPayload(5000f, 2400, 0f, 0f, 1f, 0, 1, 1f, false, false, 2));
            case "unsorted" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 1, 1f, true, false, 2));
            case "overshoot" -> bytes = clipWire(clipPayload(60f, 2400, 100000f, 0f, 1f, 0, 1, 1f, false, false, 2));
            case "quat" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 5f, 5f, 0, 1, 1f, false, false, 2));
            case "keys" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 100_000, 1, 1f, false, false, 2));
            case "joints" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 65, 1f, false, false, 2));
            case "duplicate" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 2, 1f, false, true, 2));
            case "length" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 1, 1e9f, false, false, 2));
            case "short" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 1, .2f, false, false, 2));
            case "mode" -> bytes = clipWire(clipPayload(1f, 2400, 0f, 0f, 1f, 0, 1, 1f, false, false, 9));
            case "thirdparty" -> owner = 4_242_424_242L;
            case "burst" -> { burst = true; bytes = bigClip(); }
            case "big" -> bytes = bigClip();
            default -> { return "unknown kind " + kind; }
        }
        RelayClient.devUploadClip(asset, owner, bytes, announced, size, chunks, burst);
        return "clip-" + kind + ": queued " + bytes.length + " bytes for asset " + asset + " owner " + owner;
    }
}
