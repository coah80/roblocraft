package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LuaDebug;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class DbLib {
    private DbLib() {}

    private static LuaState getthread(LuaState L, int[] arg) {
        if (L.lua_isthread(1)) {
            arg[0] = 1;
            return L.lua_tothread(1);
        } else {
            arg[0] = 0;
            return L;
        }
    }

    private static int db_info(LuaState L) {
        int[] argp = new int[1];
        LuaState L1 = getthread(L, argp);
        int arg = argp[0];
        int l1top = 0;

        if (L != L1) {
            L1.lua_rawcheckstack(1);

            l1top = L1.lua_gettop();
        }

        int level = 0;
        if (L.lua_isnumber(arg + 1)) {
            level = L.lua_tointeger(arg + 1);
            L.luaL_argcheck(level >= 0, arg + 1, "level can't be negative");
        } else if (arg == 0 && L.lua_isfunction(1)) {
            level = -L.lua_gettop();
        } else {
            L.luaL_argerror(arg + 1, "function or level expected");
        }

        String options = L.luaL_checkstring(arg + 2);
        int nul = options.indexOf('\0');
        if (nul >= 0) options = options.substring(0, nul);

        LuaDebug ar = new LuaDebug();
        if (L1.lua_getinfo(level, options, ar) == 0) return 0;

        int results = 0;
        boolean[] occurs = new boolean[26];

        for (int i = 0; i < options.length(); ++i) {
            char it = options.charAt(i);
            if (it >= 'a' && it - 'a' < 26) {
                if (occurs[it - 'a']) {
                    if (L != L1) L1.lua_settop(l1top);

                    L.luaL_argerror(arg + 2, "duplicate option");
                }
                occurs[it - 'a'] = true;
            }

            switch (it) {
                case 's' -> {
                    L.lua_pushstring(ar.short_src);
                    results++;
                }
                case 'l' -> {
                    L.lua_pushinteger(ar.currentline);
                    results++;
                }
                case 'n' -> {
                    L.lua_pushstring(ar.name != null ? ar.name : "");
                    results++;
                }
                case 'f' -> {
                    if (L1 == L) L.lua_pushvalue(-1 - results);
                    else L1.lua_xmove(L, 1);
                    results++;
                }
                case 'a' -> {
                    L.lua_pushinteger(ar.nparams);
                    L.lua_pushboolean(ar.isvararg);
                    results += 2;
                }
                default -> {
                    if (L != L1) L1.lua_settop(l1top);

                    L.luaL_argerror(arg + 2, "invalid option");
                }
            }
        }

        return results;
    }

    private static int db_traceback(LuaState L) {
        int[] argp = new int[1];
        LuaState L1 = getthread(L, argp);
        int arg = argp[0];
        String msg = L.luaL_optstring(arg + 1, null);
        int level = L.luaL_optinteger(arg + 2, (L == L1) ? 1 : 0);
        L.luaL_argcheck(level >= 0, arg + 2, "level can't be negative");

        L.luaL_traceback(L1, msg, level);

        return 1;
    }

    private static int db_profilebegin(LuaState L) {
        if (L.lua_type(1) != com.roblocraft.luau.vm.Lua.LUA_TSTRING && L.lua_type(1) != com.roblocraft.luau.vm.Lua.LUA_TNUMBER) L.luaL_errorPlain("debug.profilebegin(string) parameter must be string, got an unexpected type. Not opening profile block.");
        return 0;
    }

    private static int db_profileend(LuaState L) {
        return 0;
    }

    private static final LuaReg[] dblib = {
        new LuaReg("info", DbLib::db_info),
        new LuaReg("traceback", DbLib::db_traceback),
        new LuaReg("profilebegin", DbLib::db_profilebegin),
        new LuaReg("profileend", DbLib::db_profileend),
    };

    public static int luaopen_debug(LuaState L) {
        L.luaL_register("debug", dblib);
        return 1;
    }
}
