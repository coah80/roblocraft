package com.roblocraft.luau.vm;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

public final class GlobalState {
    public LuaTable registry;
    public int registryfree;
    public final LuaTable[] mt = new LuaTable[Lua.LUA_T_COUNT];
    public final String[] ttname = new String[Lua.LUA_T_COUNT];
    public final String[] tmname = new String[Lua.TM_N];
    public LuaState mainthread;
    public final LuaCallbacks cb = new LuaCallbacks();
    public final LuaTable[] udatamt = new LuaTable[Lua.LUA_UTAG_LIMIT];
    public final String[] lightuserdataname = new String[Lua.LUA_LUTAG_LIMIT];
    public long rngstate;
    public long totalbytes;
    public long memlimit;
    public long reallocLimit;
    public final LuaDestructor[] udatagc = new LuaDestructor[Lua.LUA_UTAG_LIMIT];
    public final ArrayList<Userdata> udatalist = new ArrayList<>();
    public final java.util.HashMap<String, Integer> atoms = new java.util.HashMap<>();
    public long[] ptrenckeynew = new long[8];
    public boolean ptrencactive;
    public boolean closed;
    public Object frealloc;
    public Object ud;
    public final LuaDestructor[] udatamark = new LuaDestructor[Lua.LUA_UTAG_LIMIT];
    public LuaEmbedderGc embeddergc;
    public LuaTable weakregistry;
    public int weakregistryfree;
    public int weakregistrytop;
    public double gcendtimestamp;
    public long gcendtotalsizebytes;
    public final Object[][] udatadirect = new Object[Lua.LUA_UTAG_LIMIT][];
    public long GCthreshold;
    public int gcstate;
    public long cycleremaining;
    public boolean collecting;
    public int gcgoal = 200;
    public int gcstepmul = 200;
    public int gcstepsize = 1;
    public Closure builtinPcall;
    public Closure builtinXpcall;
    public int lastprotoid;
    public long allocSinceCollect;
    public java.util.function.BiConsumer<LuaState, String> printSink;
    public java.util.function.Supplier<java.util.Collection<Object>> extraRoots;

    public void charge(long bytes) {
        totalbytes += bytes;
    }

    public void alloc(long bytes) {
        totalbytes += bytes;
        if (memlimit > 0 && totalbytes > memlimit) {
            LuaGC.checkMemory(this);
        }
    }
}
