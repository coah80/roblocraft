package com.roblocraft.luau.vm;

public final class LString {
    private LString() {}

    private static int block(String s, int off) {
        return (s.charAt(off) & 0xff) | (s.charAt(off + 1) & 0xff) << 8 | (s.charAt(off + 2) & 0xff) << 16 | (s.charAt(off + 3) & 0xff) << 24;
    }

    public static int luaS_hash(String str) {
        int len = str.length();
        int a = 0, b = 0;
        int h = len;
        int off = 0;
        while (len >= 32) {
            a += block(str, off);
            b += block(str, off + 4);
            h += block(str, off + 8);
            a ^= h;
            a -= Integer.rotateRight(h, 14);
            b ^= a;
            b -= Integer.rotateRight(a, 11);
            h ^= b;
            h -= Integer.rotateRight(b, 25);
            off += 12;
            len -= 12;
        }
        for (int i = len; i > 0; --i)
            h ^= (h << 5) + (h >>> 2) + (str.charAt(off + i - 1) & 0xff);
        return h;
    }
}
