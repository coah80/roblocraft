package com.roblocraft.luau.lib;

import static com.roblocraft.luau.vm.Lua.*;

import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LDo;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaDebug;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import java.nio.charset.StandardCharsets;

public final class BaseLib {
    private BaseLib() {}

    public static void defaultPrintSink(LuaState L, String line) {
        byte[] b = line.getBytes(StandardCharsets.ISO_8859_1);
        synchronized (System.out) {
            System.out.write(b, 0, b.length);
            System.out.write('\n');
            System.out.flush();
        }
    }

    private static int luaB_print(LuaState L) {
        int n = L.lua_gettop();
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= n; i++) {
            String s = L.luaL_tolstring(i);
            if (i > 1) sb.append('\t');
            sb.append(s);
            L.lua_pop(1);
        }
        if (L.global.printSink != null) L.global.printSink.accept(L, sb.toString());
        else defaultPrintSink(L, sb.toString());
        return 0;
    }

    private static boolean isspace(char c) {
        return c == ' ' || (c >= 9 && c <= 13);
    }

    private static int digitval(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'z') return c - 'a' + 10;
        if (c >= 'A' && c <= 'Z') return c - 'A' + 10;
        return 99;
    }

    private static double ulltod(long n) {
        if (n >= 0) return (double) n;
        return (double) ((n >>> 1) | (n & 1)) * 2.0;
    }

    private static int luaB_tonumber(LuaState L) {
        int base = L.luaL_optinteger(2, 10);
        if (base == 10) {
            boolean[] isnum = new boolean[1];
            double n = L.lua_tonumberx(1, isnum);
            if (isnum[0]) {
                L.lua_pushnumber(n);
                return 1;
            }
            L.luaL_checkany(1);
        } else {
            String s1 = L.luaL_checkstring(1);
            L.luaL_argcheck(2 <= base && base <= 36, 2, "base out of range");
            int nul = s1.indexOf('\0');
            if (nul >= 0) s1 = s1.substring(0, nul);
            int len = s1.length();
            int p = 0;
            while (p < len && isspace(s1.charAt(p))) p++;
            boolean neg = false;
            if (p < len && (s1.charAt(p) == '+' || s1.charAt(p) == '-')) {
                neg = s1.charAt(p) == '-';
                p++;
            }
            if (base == 16 && p + 2 < len && s1.charAt(p) == '0' && (s1.charAt(p + 1) == 'x' || s1.charAt(p + 1) == 'X')
                && digitval(s1.charAt(p + 2)) < 16) {
                p += 2;
            }
            int digitsStart = p;
            long n = 0;
            boolean overflow = false;
            while (p < len) {
                int d = digitval(s1.charAt(p));
                if (d >= base) break;
                if (!overflow) {
                    long hi = Long.divideUnsigned(-1L, base);
                    long rem = Long.remainderUnsigned(-1L, base);
                    if (Long.compareUnsigned(n, hi) > 0 || (n == hi && d > rem)) {
                        overflow = true;
                        n = -1L;
                    } else {
                        n = n * base + d;
                    }
                }
                p++;
            }
            if (p != digitsStart) {
                if (!overflow && neg) n = -n;
                int s2 = p;
                while (s2 < len && isspace(s1.charAt(s2))) s2++;
                if (s2 == len) {
                    L.lua_pushnumber(ulltod(n));
                    return 1;
                }
            }
        }
        L.lua_pushnil();
        return 1;
    }

    private static int luaB_error(LuaState L) {
        int level = L.luaL_optinteger(2, 1);
        L.lua_settop(1);
        if (L.lua_isstring(1) && level > 0) {
            L.luaL_where(level);
            L.lua_pushvalue(1);
            L.lua_concat(2);
        }
        L.lua_error();
        return 0;
    }

    private static int luaB_getmetatable(LuaState L) {
        L.luaL_checkany(1);
        if (L.lua_getmetatable(1) == 0) {
            L.lua_pushnil();
            return 1;
        }
        L.luaL_getmetafield(1, "__metatable");
        return 1;
    }

    private static int luaB_setmetatable(LuaState L) {
        int t = L.lua_type(2);
        L.luaL_checktype(1, LUA_TTABLE);
        L.luaL_argexpected(t == LUA_TNIL || t == LUA_TTABLE, 2, "nil or table");
        if (L.luaL_getmetafield(1, "__metatable") != 0) L.luaL_error("cannot change a protected metatable");
        L.lua_settop(2);
        L.lua_setmetatable(1);
        return 1;
    }

    private static void getfunc(LuaState L, boolean opt) {
        if (L.lua_isfunction(1)) {
            L.lua_pushvalue(1);
        } else {
            LuaDebug ar = new LuaDebug();
            int level = opt ? L.luaL_optinteger(1, 1) : L.luaL_checkinteger(1);
            L.luaL_argcheck(level >= 0, 1, "level must be non-negative");
            if (L.lua_getinfo(level, "f", ar) == 0) L.luaL_argerror(1, "invalid level");
            if (L.lua_isnil(-1)) L.luaL_error("no function environment for tail call at level %d", level);
        }
    }

    private static int luaB_getfenv(LuaState L) {
        if (L.lua_type(1) == LUA_TNUMBER && L.lua_tonumber(1) == 0) {
            L.lua_pushnumber(1);
            L.lua_replace(1);
        }
        getfunc(L, true);
        if (L.lua_iscfunction(-1)) L.lua_pushvalue(LUA_GLOBALSINDEX);
        else L.lua_getfenv(-1);
        L.lua_setsafeenv(-1, false);
        return 1;
    }

    private static int luaB_setfenv(LuaState L) {
        L.luaL_checktype(2, LUA_TTABLE);
        getfunc(L, false);
        L.lua_pushvalue(2);
        L.lua_setsafeenv(-1, false);
        if (L.lua_isnumber(1) && L.lua_tonumber(1) == 0) {
            L.lua_pushthread();
            L.lua_insert(-2);
            L.lua_setfenv(-2);
            return 0;
        } else if (L.lua_iscfunction(-2) || L.lua_setfenv(-2) == 0) {
            L.luaL_error("'setfenv' cannot change environment of given object");
        }
        return 1;
    }

    private static int luaB_rawequal(LuaState L) {
        L.luaL_checkany(1);
        L.luaL_checkany(2);
        L.lua_pushboolean(L.lua_rawequal(1, 2));
        return 1;
    }

    private static int luaB_rawget(LuaState L) {
        L.luaL_checktype(1, LUA_TTABLE);
        L.luaL_checkany(2);
        L.lua_settop(2);
        L.lua_rawget(1);
        return 1;
    }

    private static int luaB_rawset(LuaState L) {
        L.luaL_checktype(1, LUA_TTABLE);
        L.luaL_checkany(2);
        L.luaL_checkany(3);
        L.lua_settop(3);
        L.lua_rawset(1);
        return 1;
    }

    private static int luaB_rawlen(LuaState L) {
        int tt = L.lua_type(1);
        L.luaL_argcheck(tt == LUA_TTABLE || tt == LUA_TSTRING, 1, "table or string expected");
        int len = L.lua_objlen(1);
        L.lua_pushinteger(len);
        return 1;
    }

    private static int luaB_gcinfo(LuaState L) {
        L.lua_pushinteger(L.lua_gc(LUA_GCCOUNT, 0));
        return 1;
    }

    private static int luaB_type(LuaState L) {
        L.luaL_checkany(1);
        L.lua_pushstring(L.lua_typename(L.lua_type(1)));
        return 1;
    }

    private static int luaB_typeof(LuaState L) {
        L.luaL_checkany(1);
        L.lua_pushstring(L.luaL_typename(1));
        return 1;
    }

    public static int luaB_next(LuaState L) {
        L.luaL_checktype(1, LUA_TTABLE);
        L.lua_settop(2);
        if (L.lua_next(1) != 0) {
            return 2;
        } else {
            L.lua_pushnil();
            return 1;
        }
    }

    private static int luaB_pairs(LuaState L) {
        L.luaL_checktype(1, LUA_TTABLE);
        L.lua_pushvalue(lua_upvalueindex(1));
        L.lua_pushvalue(1);
        L.lua_pushnil();
        return 3;
    }

    public static int luaB_inext(LuaState L) {
        int i = L.luaL_checkinteger(2);
        L.luaL_checktype(1, LUA_TTABLE);
        i++;
        L.lua_pushinteger(i);
        L.lua_rawgeti(1, i);
        return L.lua_isnil(-1) ? 0 : 2;
    }

    private static int luaB_ipairs(LuaState L) {
        L.luaL_checktype(1, LUA_TTABLE);
        L.lua_pushvalue(lua_upvalueindex(1));
        L.lua_pushvalue(1);
        L.lua_pushinteger(0);
        return 3;
    }

    private static int luaB_assert(LuaState L) {
        L.luaL_checkany(1);
        if (!L.lua_toboolean(1)) L.luaL_error("%s", L.luaL_optstring(2, "assertion failed!"));
        return L.lua_gettop();
    }

    private static int luaB_select(LuaState L) {
        int n = L.lua_gettop();
        String s;
        if (L.lua_type(1) == LUA_TSTRING && (s = L.lua_tostring(1)).length() > 0 && s.charAt(0) == '#') {
            L.lua_pushinteger(n - 1);
            return 1;
        } else {
            int i = L.luaL_checkinteger(1);
            if (i < 0) i = n + i;
            else if (i > n) i = n;
            L.luaL_argcheck(1 <= i, 1, "index out of range");
            return n - i;
        }
    }

    private static int luaB_pcally(LuaState L) {
        L.luaL_checkany(1);
        return L.lua_pcallyieldable(L.lua_gettop() - 1, LUA_MULTRET, 0);
    }

    private static int luaB_pcallcont(LuaState L, int status) {
        LDo.luaD_checkstack(L, 1);

        if (status == 0) {
            int base = L.base;
            int top = L.top;
            Object[] st = L.stack;

            for (int q = top; q > base; q--) st[q] = st[q - 1];

            st[base] = Boolean.TRUE;
            L.top = top + 1;

            return L.top - base;
        } else {
            int top = L.top;
            Object[] st = L.stack;

            st[top] = st[top - 1];

            st[top - 1] = Boolean.FALSE;
            L.top = top + 1;

            return 2;
        }
    }

    private static int luaB_xpcally(LuaState L) {
        L.luaL_checktype(2, LUA_TFUNCTION);

        L.lua_pushvalue(1);
        L.lua_pushvalue(2);
        L.lua_replace(1);
        L.lua_replace(2);

        return L.lua_pcallyieldable(L.lua_gettop() - 2, LUA_MULTRET, 1);
    }

    private static int luaB_xpcallcont(LuaState L, int status) {
        if (status == 0) {
            int base = L.base;

            L.stack[base] = Boolean.TRUE;

            return L.top - base;
        } else {
            LDo.luaD_checkstack(L, 1);

            int top = L.top;
            Object[] st = L.stack;

            st[top] = st[top - 1];

            st[top - 1] = Boolean.FALSE;
            L.top = top + 1;

            return 2;
        }
    }

    private static int luaB_tostring(LuaState L) {
        L.luaL_checkany(1);
        L.luaL_tolstring(1);
        return 1;
    }

    private static int luaB_newproxy(LuaState L) {
        int t = L.lua_type(1);
        L.luaL_argexpected(t == LUA_TNONE || t == LUA_TNIL || t == LUA_TBOOLEAN, 1, "nil or boolean");

        boolean needsmt = L.lua_toboolean(1);

        L.lua_newuserdatatagged(null, UTAG_PROXY);

        if (needsmt) {
            L.lua_newtable();
            L.lua_setmetatable(-2);
        }

        return 1;
    }

    private static final LuaReg[] base_funcs = {
        new LuaReg("assert", BaseLib::luaB_assert),
        new LuaReg("error", BaseLib::luaB_error),
        new LuaReg("gcinfo", BaseLib::luaB_gcinfo),
        new LuaReg("getfenv", BaseLib::luaB_getfenv),
        new LuaReg("getmetatable", BaseLib::luaB_getmetatable),
        new LuaReg("next", BaseLib::luaB_next),
        new LuaReg("newproxy", BaseLib::luaB_newproxy),
        new LuaReg("print", BaseLib::luaB_print),
        new LuaReg("rawequal", BaseLib::luaB_rawequal),
        new LuaReg("rawget", BaseLib::luaB_rawget),
        new LuaReg("rawset", BaseLib::luaB_rawset),
        new LuaReg("rawlen", BaseLib::luaB_rawlen),
        new LuaReg("select", BaseLib::luaB_select),
        new LuaReg("setfenv", BaseLib::luaB_setfenv),
        new LuaReg("setmetatable", BaseLib::luaB_setmetatable),
        new LuaReg("tonumber", BaseLib::luaB_tonumber),
        new LuaReg("tostring", BaseLib::luaB_tostring),
        new LuaReg("type", BaseLib::luaB_type),
        new LuaReg("typeof", BaseLib::luaB_typeof),
    };

    private static void auxopen(LuaState L, String name, LuaCFunction f, LuaCFunction u) {
        L.lua_pushcfunction(u, null);
        L.lua_pushcclosurek(f, name, 1, null);
        L.lua_setfield(-2, name);
    }

    public static int luaopen_base(LuaState L) {
        L.lua_pushvalue(LUA_GLOBALSINDEX);
        L.lua_setglobal("_G");

        L.luaL_register("_G", base_funcs);
        L.lua_pushliteral("Luau");
        L.lua_setglobal("_VERSION");

        auxopen(L, "ipairs", BaseLib::luaB_ipairs, BaseLib::luaB_inext);
        auxopen(L, "pairs", BaseLib::luaB_pairs, BaseLib::luaB_next);

        L.lua_pushcclosurek(BaseLib::luaB_pcally, "pcall", 0, BaseLib::luaB_pcallcont);

        L.global.builtinPcall = (Closure) L.luaA_toobject(-1);

        L.lua_setfield(-2, "pcall");

        L.lua_pushcclosurek(BaseLib::luaB_xpcally, "xpcall", 0, BaseLib::luaB_xpcallcont);

        L.global.builtinXpcall = (Closure) L.luaA_toobject(-1);

        L.lua_setfield(-2, "xpcall");

        return 1;
    }
}
