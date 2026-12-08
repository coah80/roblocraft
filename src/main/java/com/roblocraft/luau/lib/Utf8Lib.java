package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaStrbuf;

public final class Utf8Lib {
    private static final int MAXUNICODE = 0x10FFFF;
    private static final int UTF8BUFFSZ = 8;
    private static final int[] LIMITS = {0xFF, 0x7F, 0x7FF, 0xFFFF};
    private static final String UTF8PATT = "[\u0000-\u007F\u00C2-\u00F4][\u0080-\u00BF]*";

    private Utf8Lib() {}

    private static int u_posrelat(int pos, int len) {
        if (pos >= 0) return pos;
        long sub = -((long) pos);
        if (Long.compareUnsigned(sub, Integer.toUnsignedLong(len)) > 0) return 0;
        return len + pos + 1;
    }

    private static int byteAt(String s, int i) {
        if (i < 0 || i >= s.length()) return 0;
        return s.charAt(i) & 0xFF;
    }

    private static boolean iscont(String s, int i) {
        return (byteAt(s, i) & 0xC0) == 0x80;
    }

    private static int utf8_decode(String s, int o, int[] val) {
        int c = byteAt(s, o);
        int res = 0;
        int end;
        if (c < 0x80) {
            res = c;
            end = o + 1;
        } else {
            int count = 0;
            while ((c & 0x40) != 0) {
                int cc = byteAt(s, o + ++count);
                if ((cc & 0xC0) != 0x80) return -1;
                res = (res << 6) | (cc & 0x3F);
                c <<= 1;
            }
            res |= (c & 0x7F) << (count * 5);
            if (count > 3 || res > MAXUNICODE || res <= LIMITS[count]) return -1;
            if (Integer.compareUnsigned(res - 0xD800, 0x800) < 0) return -1;
            end = o + count + 1;
        }
        if (val != null) val[0] = res;
        return end;
    }

    private static int utflen(LuaState L) {
        int n = 0;
        String s = L.luaL_checklstring(1);
        int len = s.length();
        int posi = u_posrelat(L.luaL_optinteger(2, 1), len);
        int posj = u_posrelat(L.luaL_optinteger(3, -1), len);
        L.luaL_argcheck(1 <= posi && --posi <= len, 2, "initial position out of string");
        L.luaL_argcheck(--posj < len, 3, "final position out of string");
        while (posi <= posj) {
            int s1 = utf8_decode(s, posi, null);
            if (s1 < 0) {
                L.lua_pushnil();
                L.lua_pushinteger(posi + 1);
                return 2;
            }
            posi = s1;
            n++;
        }
        L.lua_pushinteger(n);
        return 1;
    }

    private static int codepoint(LuaState L) {
        String s = L.luaL_checklstring(1);
        int len = s.length();
        int posi = u_posrelat(L.luaL_optinteger(2, 1), len);
        int pose = u_posrelat(L.luaL_optinteger(3, posi), len);
        L.luaL_argcheck(posi >= 1, 2, "out of range");
        L.luaL_argcheck(pose <= len, 3, "out of range");
        if (posi > pose) return 0;
        if ((long) pose - posi >= Integer.MAX_VALUE) L.luaL_error("string slice too long");
        int n = (int) ((long) pose - posi) + 1;
        L.luaL_checkstack(n, "string slice too long");
        n = 0;
        int se = pose;
        int[] code = new int[1];
        for (int p = posi - 1; p < se; ) {
            int next = utf8_decode(s, p, code);
            if (next < 0) L.luaL_error("invalid UTF-8 code");
            L.lua_pushinteger(code[0]);
            n++;
            p = next;
        }
        return n;
    }

    private static int luaO_utf8esc(char[] buff, int x) {
        int n = 1;
        if (x < 0x80) buff[UTF8BUFFSZ - 1] = (char) x;
        else {
            int mfb = 0x3f;
            do {
                buff[UTF8BUFFSZ - (n++)] = (char) (0x80 | (x & 0x3f));
                x >>>= 6;
                mfb >>>= 1;
            } while (x > mfb);
            buff[UTF8BUFFSZ - n] = (char) (((~mfb << 1) | x) & 0xFF);
        }
        return n;
    }

    private static int buffutfchar(LuaState L, int arg, char[] buff, int[] start) {
        int code = L.luaL_checkinteger(arg);
        L.luaL_argcheck(0 <= code && code <= MAXUNICODE, arg, "value out of range");
        int l = luaO_utf8esc(buff, code);
        start[0] = UTF8BUFFSZ - l;
        return l;
    }

    private static int utfchar(LuaState L) {
        char[] buff = new char[UTF8BUFFSZ];
        int[] start = new int[1];
        int n = L.lua_gettop();
        if (n == 1) {
            int l = buffutfchar(L, 1, buff, start);
            L.lua_pushlstring(new String(buff, start[0], l));
        } else {
            LuaStrbuf b = L.luaL_buffinit();
            for (int i = 1; i <= n; i++) {
                int l = buffutfchar(L, i, buff, start);
                b.luaL_addlstring(new String(buff, start[0], l));
            }
            b.luaL_pushresult();
        }
        return 1;
    }

    private static int byteoffset(LuaState L) {
        String s = L.luaL_checklstring(1);
        int len = s.length();
        int n = L.luaL_checkinteger(2);
        int posi = n >= 0 ? 1 : len + 1;
        posi = u_posrelat(L.luaL_optinteger(3, posi), len);
        L.luaL_argcheck(1 <= posi && --posi <= len, 3, "position out of range");
        if (n == 0) {
            while (posi > 0 && iscont(s, posi)) posi--;
        } else {
            if (iscont(s, posi)) L.luaL_error("initial position is a continuation byte");
            if (n < 0) {
                while (n < 0 && posi > 0) {
                    do {
                        posi--;
                    } while (posi > 0 && iscont(s, posi));
                    n++;
                }
            } else {
                n--;
                while (n > 0 && posi < len) {
                    do {
                        posi++;
                    } while (iscont(s, posi));
                    n--;
                }
            }
        }
        if (n == 0) L.lua_pushinteger(posi + 1);
        else L.lua_pushnil();
        return 1;
    }

    private static int iter_aux(LuaState L) {
        String s = L.luaL_checklstring(1);
        int len = s.length();
        int n = L.lua_tointeger(2) - 1;
        if (n < 0) n = 0;
        else if (n < len) {
            n++;
            while (iscont(s, n)) n++;
        }
        if (n >= len) return 0;
        int[] code = new int[1];
        int next = utf8_decode(s, n, code);
        if (next < 0 || iscont(s, next)) L.luaL_error("invalid UTF-8 code");
        L.lua_pushinteger(n + 1);
        L.lua_pushinteger(code[0]);
        return 2;
    }

    private static int iter_codes(LuaState L) {
        L.luaL_checkstring(1);
        L.lua_pushcfunction(Utf8Lib::iter_aux, null);
        L.lua_pushvalue(1);
        L.lua_pushinteger(0);
        return 3;
    }

    private static String toUnicode(String s) {
        byte[] bytes = new byte[s.length()];
        for (int i = 0; i < s.length(); i++) bytes[i] = (byte) s.charAt(i);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String toBytes(String s) {
        byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        char[] chars = new char[bytes.length];
        for (int i = 0; i < bytes.length; i++) chars[i] = (char) (bytes[i] & 0xFF);
        return new String(chars);
    }

    private static boolean validUtf8(String s) {
        int len = s.length();
        int i = 0;
        while (i < len) {
            int next = utf8_decode(s, i, null);
            if (next < 0) return false;
            i = next;
        }
        return true;
    }

    private static int normalize(LuaState L, java.text.Normalizer.Form form) {
        String s = L.luaL_checklstring(1);
        if (!validUtf8(s)) L.luaL_error("invalid UTF-8 code");
        L.lua_pushlstring(toBytes(java.text.Normalizer.normalize(toUnicode(s), form)));
        return 1;
    }

    private static int nfcnormalize(LuaState L) {
        return normalize(L, java.text.Normalizer.Form.NFC);
    }

    private static int nfdnormalize(LuaState L) {
        return normalize(L, java.text.Normalizer.Form.NFD);
    }

    private static final LuaReg[] funcs = {
        new LuaReg("offset", Utf8Lib::byteoffset),
        new LuaReg("codepoint", Utf8Lib::codepoint),
        new LuaReg("char", Utf8Lib::utfchar),
        new LuaReg("len", Utf8Lib::utflen),
        new LuaReg("codes", Utf8Lib::iter_codes),
        new LuaReg("nfcnormalize", Utf8Lib::nfcnormalize),
        new LuaReg("nfdnormalize", Utf8Lib::nfdnormalize),
    };

    public static int luaopen_utf8(LuaState L) {
        L.luaL_register("utf8", funcs);
        L.lua_pushlstring(UTF8PATT);
        L.lua_setfield(-2, "charpattern");
        return 1;
    }
}
