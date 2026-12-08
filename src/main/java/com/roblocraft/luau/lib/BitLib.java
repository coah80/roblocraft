package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class BitLib {
    private BitLib() {}

    private static int trim(int x) {
        return x;
    }

    private static int mask(int n) {
        return ~((~0 << 1) << (n - 1));
    }

    private static int andaux(LuaState L) {
        int n = L.lua_gettop();
        int r = ~0;
        for (int i = 1; i <= n; i++) r &= L.luaL_checkunsigned(i);
        return trim(r);
    }

    private static int b_and(LuaState L) {
        L.lua_pushunsigned(andaux(L));
        return 1;
    }

    private static int b_test(LuaState L) {
        L.lua_pushboolean(andaux(L) != 0);
        return 1;
    }

    private static int b_or(LuaState L) {
        int n = L.lua_gettop();
        int r = 0;
        for (int i = 1; i <= n; i++) r |= L.luaL_checkunsigned(i);
        L.lua_pushunsigned(trim(r));
        return 1;
    }

    private static int b_xor(LuaState L) {
        int n = L.lua_gettop();
        int r = 0;
        for (int i = 1; i <= n; i++) r ^= L.luaL_checkunsigned(i);
        L.lua_pushunsigned(trim(r));
        return 1;
    }

    private static int b_not(LuaState L) {
        L.lua_pushunsigned(trim(~L.luaL_checkunsigned(1)));
        return 1;
    }

    private static int b_shift(LuaState L, int r, int i) {
        if (i < 0) {
            i = -i;
            r = trim(r);
            if (i >= 32) r = 0;
            else r >>>= i;
        } else {
            if (i >= 32) r = 0;
            else r <<= i;
            r = trim(r);
        }
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_lshift(LuaState L) {
        int i = L.luaL_checkinteger(2);
        return b_shift(L, L.luaL_checkunsigned(1), i);
    }

    private static int b_rshift(LuaState L) {
        int i = -L.luaL_checkinteger(2);
        return b_shift(L, L.luaL_checkunsigned(1), i);
    }

    private static int b_arshift(LuaState L) {
        int r = L.luaL_checkunsigned(1);
        int i = L.luaL_checkinteger(2);
        if (i < 0 || (r & (1 << (32 - 1))) == 0) return b_shift(L, r, -i);
        if (i >= 32) r = ~0;
        else r = trim((r >>> i) | ~(~0 >>> i));
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_rot(LuaState L, int i) {
        int r = L.luaL_checkunsigned(1);
        i &= 32 - 1;
        r = trim(r);
        if (i != 0) r = (r << i) | (r >>> (32 - i));
        L.lua_pushunsigned(trim(r));
        return 1;
    }

    private static int b_lrot(LuaState L) {
        return b_rot(L, L.luaL_checkinteger(2));
    }

    private static int b_rrot(LuaState L) {
        return b_rot(L, -L.luaL_checkinteger(2));
    }

    private static int fieldargs(LuaState L, int farg, int[] width) {
        int f = L.luaL_checkinteger(farg);
        int w = L.luaL_optinteger(farg + 1, 1);
        L.luaL_argcheck(0 <= f, farg, "field cannot be negative");
        L.luaL_argcheck(0 < w, farg + 1, "width must be positive");
        if (f + w > 32) L.luaL_error("trying to access non-existent bits");
        width[0] = w;
        return f;
    }

    private static int b_extract(LuaState L) {
        int[] width = new int[1];
        int r = L.luaL_checkunsigned(1);
        int f = fieldargs(L, 2, width);
        r = (r >>> f) & mask(width[0]);
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_replace(LuaState L) {
        int[] width = new int[1];
        int r = L.luaL_checkunsigned(1);
        int v = L.luaL_checkunsigned(2);
        int f = fieldargs(L, 3, width);
        int m = mask(width[0]);
        v &= m;
        r = (r & ~(m << f)) | (v << f);
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_countlz(LuaState L) {
        int v = L.luaL_checkunsigned(1);
        int r = 32;
        for (int i = 0; i < 32; i++) {
            if ((v & (1 << (32 - 1 - i))) != 0) {
                r = i;
                break;
            }
        }
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_countrz(LuaState L) {
        int v = L.luaL_checkunsigned(1);
        int r = 32;
        for (int i = 0; i < 32; i++) {
            if ((v & (1 << i)) != 0) {
                r = i;
                break;
            }
        }
        L.lua_pushunsigned(r);
        return 1;
    }

    private static int b_swap(LuaState L) {
        int n = L.luaL_checkunsigned(1);
        n = (n << 24) | ((n << 8) & 0xff0000) | ((n >>> 8) & 0xff00) | (n >>> 24);
        L.lua_pushunsigned(n);
        return 1;
    }

    private static final LuaReg[] bitlib = {
        new LuaReg("arshift", BitLib::b_arshift),
        new LuaReg("band", BitLib::b_and),
        new LuaReg("bnot", BitLib::b_not),
        new LuaReg("bor", BitLib::b_or),
        new LuaReg("bxor", BitLib::b_xor),
        new LuaReg("btest", BitLib::b_test),
        new LuaReg("extract", BitLib::b_extract),
        new LuaReg("lrotate", BitLib::b_lrot),
        new LuaReg("lshift", BitLib::b_lshift),
        new LuaReg("replace", BitLib::b_replace),
        new LuaReg("rrotate", BitLib::b_rrot),
        new LuaReg("rshift", BitLib::b_rshift),
        new LuaReg("countlz", BitLib::b_countlz),
        new LuaReg("countrz", BitLib::b_countrz),
        new LuaReg("byteswap", BitLib::b_swap),
    };

    public static int luaopen_bit32(LuaState L) {
        L.luaL_register("bit32", bitlib);
        return 1;
    }
}
