package com.roblocraft.luau.vm;

public final class LFunc {
    private LFunc() {}

    public static Closure luaF_newLclosure(LuaState L, int nelems, LuaTable e, Proto p) {
        Closure c = new Closure();
        c.isC = false;
        c.env = e;
        c.nupvalues = nelems;
        c.stacksize = p.maxstacksize;
        c.preload = false;
        c.p = p;
        c.upvals = nelems == 0 ? Closure.NO_UPVALS : new Object[nelems];
        L.global.alloc(LuaGC.SIZEOF_CLOSURE + (long) LMem.SIZEOF_TVALUE * nelems);
        return c;
    }

    public static Closure luaF_newCclosure(LuaState L, int nelems, LuaTable e) {
        Closure c = new Closure();
        c.isC = true;
        c.env = e;
        c.nupvalues = nelems;
        c.stacksize = Lua.LUA_MINSTACK;
        c.upvals = nelems == 0 ? Closure.NO_UPVALS : new Object[nelems];
        L.global.alloc(LuaGC.SIZEOF_CLOSURE + (long) LMem.SIZEOF_TVALUE * nelems);
        return c;
    }

    public static UpVal luaF_findupval(LuaState L, int level) {
        UpVal prev = null;
        UpVal p = L.openupval;
        while (p != null && p.idx >= level) {
            if (p.idx == level) return p;
            prev = p;
            p = p.threadnext;
        }
        UpVal uv = new UpVal();
        uv.L = L;
        uv.idx = level;
        uv.open = true;
        uv.threadnext = p;
        if (prev == null) L.openupval = uv;
        else prev.threadnext = uv;
        L.global.alloc(LuaGC.SIZEOF_UPVAL);
        return uv;
    }

    public static void luaF_close(LuaState L, int level) {
        UpVal uv;
        while ((uv = L.openupval) != null && uv.idx >= level) {
            L.openupval = uv.threadnext;
            uv.value = L.stack[uv.idx];
            uv.open = false;
            uv.threadnext = null;
            uv.L = null;
        }
    }
}
