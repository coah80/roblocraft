package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnum;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaBuffer;
import io.airlift.compress.zstd.ZstdCompressor;
import io.airlift.compress.zstd.ZstdDecompressor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

final class EncodingApi {
    private static final int MIN_LEVEL = -131072, MAX_LEVEL = 22;
    private static final long[] B2_IV = {0x6a09e667f3bcc908L, 0xbb67ae8584caa73bL, 0x3c6ef372fe94f82bL, 0xa54ff53a5f1d36f1L, 0x510e527fade682d1L, 0x9b05688c2b3e6c1fL, 0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L};
    private static final int[][] B2_SIGMA = {
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15}, {14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3},
        {11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4}, {7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8},
        {9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13}, {2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9},
        {12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11}, {13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10},
        {6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5}, {10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0}};
    private static final int[] B3_IV = {0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A, 0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19};
    private static final int[] B3_PERM = {2, 6, 3, 10, 7, 0, 4, 13, 1, 11, 12, 5, 9, 14, 15, 8};
    private static final int CHUNK_START = 1, CHUNK_END = 2, PARENT = 4, ROOT = 8, CHUNK = 1024, BLOCK = 64;

    private EncodingApi() {}

    static void register(RbxEnv env) {
        ClassDesc c = env.cls("EncodingService");
        if (c == null) return;
        c.method("Base64Encode", (e, s, a) -> pushBuffer(a, Base64.getEncoder().encode(buffer(a, 1))));
        c.method("Base64Decode", (e, s, a) -> pushBuffer(a, decodeBase64(a, buffer(a, 1))));
        c.method("ComputeStringHash", (e, s, a) -> {
            a.need(2);
            byte[] digest = hash(a, a.string(1).getBytes(StandardCharsets.ISO_8859_1));
            return a.push(new String(digest, StandardCharsets.ISO_8859_1));
        });
        c.method("ComputeBufferHash", (e, s, a) -> {
            a.need(2);
            return pushBuffer(a, hash(a, buffer(a, 1)));
        });
        c.method("CompressBuffer", EncodingApi::compress);
        c.method("DecompressBuffer", EncodingApi::decompress);
        c.method("GetDecompressedBufferSize", (e, s, a) -> {
            a.need(2);
            byte[] in = buffer(a, 1);
            algorithm(a, "CompressionAlgorithm");
            long size = decompressedSize(in);
            if (size < 0) a.L.lua_pushnil();
            else a.L.lua_pushnumber((double) size);
            return 1;
        });
    }

    private static byte[] buffer(Args a, int n) {
        if (a.get(n) instanceof LuaBuffer b) return b.data;
        throw a.fail("Argument %d missing or nil", n);
    }

    private static int pushBuffer(Args a, byte[] bytes) {
        byte[] out = a.L.lua_newbuffer(bytes.length);
        System.arraycopy(bytes, 0, out, 0, bytes.length);
        return 1;
    }

    private static byte[] decodeBase64(Args a, byte[] in) {
        try {
            if (in.length % 4 != 0) throw new IllegalArgumentException();
            return Base64.getDecoder().decode(in);
        } catch (IllegalArgumentException ex) {
            throw a.fail("Base64Decode: input is not a base64 string");
        }
    }

    private static String algorithm(Args a, String enumName) {
        RbxEnumItem item = RbxEnumItem.resolve(RbxEnum.get(enumName), a.get(2));
        if (item == null) throw a.fail("Invalid value for enum %s", enumName);
        return item.name;
    }

    private static byte[] hash(Args a, byte[] in) {
        String name = algorithm(a, "HashAlgorithm");
        try {
            return switch (name) {
                case "Md5" -> MessageDigest.getInstance("MD5").digest(in);
                case "Sha1" -> MessageDigest.getInstance("SHA-1").digest(in);
                case "Sha256" -> MessageDigest.getInstance("SHA-256").digest(in);
                case "Blake2b" -> blake2b256(in);
                case "Blake3" -> blake3(in);
                default -> throw a.fail("Invalid value for enum HashAlgorithm");
            };
        } catch (NoSuchAlgorithmException ex) {
            throw a.fail("Unsupported hash algorithm %s", name);
        }
    }

    private static int compress(RbxEnv env, Instance self, Args a) {
        a.need(2);
        byte[] in = buffer(a, 1);
        algorithm(a, "CompressionAlgorithm");
        double level = a.optNumber(3, 3);
        if (level < MIN_LEVEL || level > MAX_LEVEL) throw a.fail("CompressBuffer: unsupported compression level for Zstd");
        ZstdCompressor compressor = new ZstdCompressor();
        byte[] out = new byte[compressor.maxCompressedLength(in.length)];
        int size = compressor.compress(in, 0, in.length, out, 0, out.length);
        byte[] exact = new byte[size];
        System.arraycopy(out, 0, exact, 0, size);
        return pushBuffer(a, exact);
    }

    private static long decompressedSize(byte[] in) {
        try {
            return ZstdDecompressor.getDecompressedSize(in, 0, in.length);
        } catch (RuntimeException ex) {
            return -1;
        }
    }

    private static int decompress(RbxEnv env, Instance self, Args a) {
        a.need(2);
        byte[] in = buffer(a, 1);
        algorithm(a, "CompressionAlgorithm");
        try {
            long size = decompressedSize(in);
            if (size < 0 || size > 1 << 30) throw new IllegalArgumentException();
            byte[] out = new byte[(int) size];
            int wrote = new ZstdDecompressor().decompress(in, 0, in.length, out, 0, out.length);
            if (wrote != out.length) throw new IllegalArgumentException();
            return pushBuffer(a, out);
        } catch (RuntimeException ex) {
            throw a.fail("DecompressBuffer: decompression failed - Unspecified error code");
        }
    }

    static byte[] blake2b256(byte[] in) {
        long[] h = B2_IV.clone();
        h[0] ^= 0x01010020L;
        int off = 0;
        long total = 0;
        while (in.length - off > 128) {
            total += 128;
            blake2bBlock(h, in, off, total, false);
            off += 128;
        }
        byte[] last = new byte[128];
        System.arraycopy(in, off, last, 0, in.length - off);
        total += in.length - off;
        blake2bBlock(h, last, 0, total, true);
        byte[] out = new byte[32];
        for (int i = 0; i < 32; i++) out[i] = (byte) (h[i >> 3] >>> (8 * (i & 7)));
        return out;
    }

    private static long le64(byte[] b, int o) {
        long v = 0;
        for (int i = 7; i >= 0; i--) v = v << 8 | b[o + i] & 0xFF;
        return v;
    }

    private static void mix64(long[] v, int a, int b, int c, int d, long x, long y) {
        v[a] += v[b] + x;
        v[d] = Long.rotateRight(v[d] ^ v[a], 32);
        v[c] += v[d];
        v[b] = Long.rotateRight(v[b] ^ v[c], 24);
        v[a] += v[b] + y;
        v[d] = Long.rotateRight(v[d] ^ v[a], 16);
        v[c] += v[d];
        v[b] = Long.rotateRight(v[b] ^ v[c], 63);
    }

    private static void blake2bBlock(long[] h, byte[] in, int off, long total, boolean last) {
        long[] m = new long[16], v = new long[16];
        for (int i = 0; i < 16; i++) m[i] = le64(in, off + i * 8);
        System.arraycopy(h, 0, v, 0, 8);
        System.arraycopy(B2_IV, 0, v, 8, 8);
        v[12] ^= total;
        if (last) v[14] = ~v[14];
        for (int r = 0; r < 12; r++) {
            int[] s = B2_SIGMA[r % 10];
            mix64(v, 0, 4, 8, 12, m[s[0]], m[s[1]]);
            mix64(v, 1, 5, 9, 13, m[s[2]], m[s[3]]);
            mix64(v, 2, 6, 10, 14, m[s[4]], m[s[5]]);
            mix64(v, 3, 7, 11, 15, m[s[6]], m[s[7]]);
            mix64(v, 0, 5, 10, 15, m[s[8]], m[s[9]]);
            mix64(v, 1, 6, 11, 12, m[s[10]], m[s[11]]);
            mix64(v, 2, 7, 8, 13, m[s[12]], m[s[13]]);
            mix64(v, 3, 4, 9, 14, m[s[14]], m[s[15]]);
        }
        for (int i = 0; i < 8; i++) h[i] ^= v[i] ^ v[i + 8];
    }

    private record Node(int[] chain, int[] block, long counter, int length, int flags) {
        int[] state(int extra) {
            return blake3Compress(chain, block, counter, length, flags | extra);
        }
    }

    static byte[] blake3(byte[] in) {
        int chunks = Math.max(1, (in.length + CHUNK - 1) / CHUNK);
        int[] root = node(in, 0, chunks).state(ROOT);
        byte[] out = new byte[32];
        for (int i = 0; i < 32; i++) out[i] = (byte) (root[i >> 2] >>> (8 * (i & 3)));
        return out;
    }

    private static Node node(byte[] in, int first, int count) {
        if (count == 1) return chunk(in, first);
        int left = Integer.highestOneBit(count - 1);
        int[] a = node(in, first, left).state(0), b = node(in, first + left, count - left).state(0), block = new int[16];
        System.arraycopy(a, 0, block, 0, 8);
        System.arraycopy(b, 0, block, 8, 8);
        return new Node(B3_IV, block, 0, BLOCK, PARENT);
    }

    private static int[] blockWords(byte[] in, int off, int length) {
        int[] words = new int[16];
        for (int i = 0; i < length; i++) words[i >> 2] |= (in[off + i] & 0xFF) << (8 * (i & 3));
        return words;
    }

    private static Node chunk(byte[] in, int index) {
        int start = index * CHUNK, end = Math.min(start + CHUNK, in.length), off = start, flags = CHUNK_START;
        int[] chain = B3_IV;
        while (end - off > BLOCK) {
            chain = blake3Compress(chain, blockWords(in, off, BLOCK), index, BLOCK, flags);
            flags = 0;
            off += BLOCK;
        }
        return new Node(chain, blockWords(in, off, end - off), index, end - off, flags | CHUNK_END);
    }

    private static void mix32(int[] s, int a, int b, int c, int d, int x, int y) {
        s[a] += s[b] + x;
        s[d] = Integer.rotateRight(s[d] ^ s[a], 16);
        s[c] += s[d];
        s[b] = Integer.rotateRight(s[b] ^ s[c], 12);
        s[a] += s[b] + y;
        s[d] = Integer.rotateRight(s[d] ^ s[a], 8);
        s[c] += s[d];
        s[b] = Integer.rotateRight(s[b] ^ s[c], 7);
    }

    private static int[] blake3Compress(int[] chain, int[] block, long counter, int length, int flags) {
        int[] s = new int[16], m = block.clone();
        System.arraycopy(chain, 0, s, 0, 8);
        System.arraycopy(B3_IV, 0, s, 8, 4);
        s[12] = (int) counter;
        s[13] = (int) (counter >>> 32);
        s[14] = length;
        s[15] = flags;
        for (int r = 0; r < 7; r++) {
            mix32(s, 0, 4, 8, 12, m[0], m[1]);
            mix32(s, 1, 5, 9, 13, m[2], m[3]);
            mix32(s, 2, 6, 10, 14, m[4], m[5]);
            mix32(s, 3, 7, 11, 15, m[6], m[7]);
            mix32(s, 0, 5, 10, 15, m[8], m[9]);
            mix32(s, 1, 6, 11, 12, m[10], m[11]);
            mix32(s, 2, 7, 8, 13, m[12], m[13]);
            mix32(s, 3, 4, 9, 14, m[14], m[15]);
            int[] next = new int[16];
            for (int i = 0; i < 16; i++) next[i] = m[B3_PERM[i]];
            m = next;
        }
        for (int i = 0; i < 8; i++) {
            s[i] ^= s[i + 8];
            s[i + 8] ^= chain[i];
        }
        return s;
    }
}
