package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class LuaLibs {
    private LuaLibs() {}

    private static final LuaReg[] lualibs_NOINTEGER = {
        new LuaReg("", BaseLib::luaopen_base),
        new LuaReg("coroutine", CoLib::luaopen_coroutine),
        new LuaReg("table", TabLib::luaopen_table),
        new LuaReg("os", OsLib::luaopen_os),
        new LuaReg("string", StrLib::luaopen_string),
        new LuaReg("math", MathLib::luaopen_math),
        new LuaReg("debug", DbLib::luaopen_debug),
        new LuaReg("utf8", Utf8Lib::luaopen_utf8),
        new LuaReg("bit32", BitLib::luaopen_bit32),
        new LuaReg("buffer", BufLib::luaopen_buffer),
        new LuaReg("vector", VecLib::luaopen_vector),
    };

    public static void luaL_openlibs(LuaState L) {
        for (LuaReg lib : lualibs_NOINTEGER) {
            L.lua_pushcfunction(lib.func, null);
            L.lua_pushstring(lib.name);
            L.lua_call(1, 0);
        }
    }

    public static void openAll(LuaState L) {
        luaL_openlibs(L);
    }
}
