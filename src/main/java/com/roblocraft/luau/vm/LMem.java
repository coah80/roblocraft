package com.roblocraft.luau.vm;

public final class LMem {
    private LMem() {}

    public static final int SIZEOF_TVALUE = 16;
    public static final int SIZEOF_LUANODE = 32;
    public static final int SIZEOF_TSTRING_HEADER = 24;
    public static final int SIZEOF_BUFFER_HEADER = 16;

    public static void check(LuaState L, long nbytes) {
        if (L == null) return;
        long limit = L.global.reallocLimit;
        if (limit > 0 && nbytes > limit) LDo.luaD_throw(L, Lua.LUA_ERRMEM);
    }

    public static boolean fits(LuaState L, long nbytes) {
        if (L == null) return true;
        long limit = L.global.reallocLimit;
        return limit <= 0 || nbytes <= limit;
    }

    public static void checkstring(LuaState L, long len) {
        check(L, SIZEOF_TSTRING_HEADER + len + 1);
    }
}
