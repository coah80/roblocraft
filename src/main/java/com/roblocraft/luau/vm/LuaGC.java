package com.roblocraft.luau.vm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.function.Consumer;

public final class LuaGC {
    private LuaGC() {}

    public interface Traceable {
        void luaTrace(Consumer<Object> marker);
    }

    public static final int GCSpause = 0;
    public static final int GCSrunning = 1;

    public static final long SIZEOF_TABLE = 56;
    public static final long SIZEOF_CLOSURE = 40;
    public static final long SIZEOF_UPVAL = 40;
    public static final long SIZEOF_UDATA = 16;
    public static final long SIZEOF_THREAD = 176;
    public static final long SIZEOF_CALLINFO = 48;
    public static final long SIZEOF_PROTO = 120;

    public static long sizestring(String s) {
        return LMem.SIZEOF_TSTRING_HEADER + s.length() + 1;
    }

    public static boolean needsGC(GlobalState g) {
        return g.totalbytes >= g.GCthreshold;
    }

    public static void checkGC(LuaState L) {
        GlobalState g = L.global;
        if (g.totalbytes >= g.GCthreshold && !g.collecting) luaC_step(L, true);
    }

    public static void checkMemory(GlobalState g) {
        if (g.collecting) return;
        LuaState main = g.mainthread;
        if (main == null) return;
        finishcycle(main, null);
        if (g.memlimit > 0 && g.totalbytes > g.memlimit) throw new LuaException(Lua.LUA_ERRMEM);
    }

    public static long fullgc(LuaState L) {
        GlobalState g = L.global;
        finishcycle(g.mainthread, L);
        return g.totalbytes;
    }

    private static long stepwork(GlobalState g) {
        long stepsize = (long) g.gcstepsize << 10;
        long work = stepsize * g.gcstepmul / 100;
        return work > 0 ? work : 1;
    }

    public static long luaC_step(LuaState L, boolean assist) {
        GlobalState g = L.global;
        if (g.collecting) return 0;
        long work = stepwork(g);
        if (assist) {
            finishcycle(g.mainthread, L);
            return work;
        }
        if (g.gcstate == GCSpause) {
            g.gcstate = GCSrunning;
            g.cycleremaining = g.totalbytes;
        }
        g.cycleremaining -= work;
        if (g.cycleremaining <= 0) finishcycle(g.mainthread, L);
        return work;
    }

    private static void finishcycle(LuaState main, LuaState current) {
        GlobalState g = main.global;
        long live = collect(main, current);
        g.totalbytes = live;
        g.gcendtimestamp = LuaState.lua_clock();
        g.gcendtotalsizebytes = live;
        g.gcstate = GCSpause;
        g.cycleremaining = 0;
        if (g.GCthreshold != Long.MAX_VALUE) {
            long goal = live / 100 * g.gcgoal;
            g.GCthreshold = Math.max(goal, live + stepwork(g));
        }
    }

    private static final class Marker {
        final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        final ArrayDeque<Object> work = new ArrayDeque<>();
        final ArrayList<LuaTable> weak = new ArrayList<>();
        long bytes;
        final GlobalState g;
        final Consumer<Object> markfn = this::mark;

        Marker(GlobalState g) {
            this.g = g;
        }

        void mark(Object o) {
            if (o == null || o instanceof Double || o instanceof Boolean || o instanceof LuaVector || o instanceof LightUserdata) return;
            if (o instanceof String s) {
                if (seen.put(o, Boolean.TRUE) == null) bytes += sizestring(s);
                return;
            }
            if (seen.put(o, Boolean.TRUE) == null) work.add(o);
        }

        boolean iscleared(Object o) {
            if (o instanceof String) {
                mark(o);
                return false;
            }
            if (o instanceof LuaTable || o instanceof Closure || o instanceof Userdata || o instanceof LuaState || o instanceof LuaBuffer)
                return !seen.containsKey(o);
            return false;
        }

        String mode(LuaTable h) {
            LuaTable mt = h.metatable;
            if (mt == null) return null;
            Object m = mt.getstr(g.tmname[Lua.TM_MODE]);
            return m instanceof String s ? s : null;
        }

        void drain() {
            while (!work.isEmpty()) {
                Object o = work.poll();
                if (o instanceof LuaTable h) traverseTable(h);
                else if (o instanceof Closure c) traverseClosure(c);
                else if (o instanceof Userdata u) {
                    bytes += SIZEOF_UDATA + u.len;
                    if (u.tag < Lua.LUA_UTAG_LIMIT && g.udatamark[u.tag] != null) g.udatamark[u.tag].call(g.mainthread, u.data);
                    mark(u.metatable);
                    if (u.data instanceof Traceable t) t.luaTrace(markfn);
                    else if (u.data instanceof Object[] arr) for (Object x : arr) mark(x);
                } else if (o instanceof LuaBuffer b) bytes += LMem.SIZEOF_BUFFER_HEADER + b.data.length;
                else if (o instanceof LuaState th) traverseThread(th);
                else if (o instanceof Proto p) traverseProto(p);
                else if (o instanceof UpVal uv) {
                    bytes += SIZEOF_UPVAL;
                    mark(uv.get());
                } else if (o instanceof Traceable t) t.luaTrace(markfn);
            }
        }

        void traverseTable(LuaTable h) {
            bytes += SIZEOF_TABLE + LMem.SIZEOF_TVALUE * h.array.length + (h.isDummy() ? 0 : LMem.SIZEOF_LUANODE * h.nkey.length);
            if (h.metatable != null) mark(h.metatable);
            boolean weakkey = false;
            boolean weakvalue = false;
            String m = mode(h);
            if (m != null) {
                weakkey = m.indexOf('k') >= 0;
                weakvalue = m.indexOf('v') >= 0;
                if (weakkey || weakvalue) weak.add(h);
            }
            h.removeDeadEntries();
            if (weakkey && weakvalue) return;
            if (!weakvalue) for (Object v : h.array) mark(v);
            if (!h.isDummy()) {
                for (int i = 0; i < h.nkey.length; i++) {
                    if (h.nval[i] == null) continue;
                    if (!weakkey) mark(h.nkey[i]);
                    if (!weakvalue) mark(h.nval[i]);
                }
            }
        }

        void traverseClosure(Closure c) {
            bytes += SIZEOF_CLOSURE + LMem.SIZEOF_TVALUE * c.nupvalues;
            mark(c.env);
            if (!c.isC) mark(c.p);
            for (int i = 0; i < c.nupvalues; i++) mark(c.upvals[i]);
        }

        void traverseProto(Proto p) {
            bytes += SIZEOF_PROTO + 4L * p.code.length + LMem.SIZEOF_TVALUE * p.k.length + 8L * p.p.length;
            for (Object k : p.k) mark(k);
            for (Proto c : p.p) mark(c);
            mark(p.source);
            mark(p.debugname);
        }

        void traverseThread(LuaState th) {
            bytes += SIZEOF_THREAD + LMem.SIZEOF_TVALUE * th.stacksize + SIZEOF_CALLINFO * th.size_ci;
            mark(th.gt);
            mark(th.finalizers);
            for (int i = 0; i < th.top && i < th.stack.length; i++) mark(th.stack[i]);
            for (UpVal uv = th.openupval; uv != null; uv = uv.threadnext) mark(uv);
            for (int i = 0; i <= th.ci && i < th.base_ci.length; i++) {
                CallInfo ci = th.base_ci[i];
                if (ci != null && ci.p != null) mark(ci.p);
            }
        }

        void clearWeak() {
            for (LuaTable h : weak) {
                for (int i = 0; i < h.array.length; i++) {
                    if (iscleared(h.array[i])) h.array[i] = null;
                }
                if (!h.isDummy()) {
                    for (int i = 0; i < h.nkey.length; i++) {
                        if (h.nval[i] != null) {
                            if (iscleared(h.nkey[i]) || iscleared(h.nval[i])) h.nval[i] = null;
                        }
                        if (h.nval[i] == null && h.nkey[i] != null && !(h.nkey[i] instanceof DeadKey) && DeadKey.collectable(h.nkey[i]))
                            h.nkey[i] = new DeadKey(h.nkey[i]);
                    }
                }
            }
        }
    }

    private static long collect(LuaState main, LuaState current) {
        GlobalState g = main.global;
        g.collecting = true;
        try {
            Marker m = new Marker(g);
            if (g.embeddergc != null) g.embeddergc.call(main, null);
            m.mark(main);
            if (current != null) m.mark(current);
            m.mark(g.registry);
            for (LuaTable t : g.mt) m.mark(t);
            for (LuaTable t : g.udatamt) m.mark(t);
            for (String s : g.tmname) m.mark(s);
            m.mark(main.gt);
            m.mark(g.weakregistry);
            for (Object[] d : g.udatadirect) if (d != null) for (Object o : d) m.mark(o);
            if (g.builtinPcall != null) m.mark(g.builtinPcall);
            if (g.builtinXpcall != null) m.mark(g.builtinXpcall);
            if (g.extraRoots != null) for (Object o : g.extraRoots.get()) m.mark(o);
            m.drain();
            if (g.embeddergc != null) {
                LuaEmbedderGc.MarkRef markref = (l, ref) -> {
                    if (ref <= Lua.LUA_REFNIL) return;
                    Object slot = g.weakregistry.getnum(ref);
                    m.mark(slot);
                };
                g.embeddergc.call(main, markref);
                while (!m.work.isEmpty()) {
                    m.drain();
                    g.embeddergc.call(main, markref);
                }
            }
            m.clearWeak();
            ArrayList<Userdata> dead = new ArrayList<>();
            ArrayList<Userdata> list = g.udatalist;
            int w = 0;
            for (int i = 0; i < list.size(); i++) {
                Userdata u = list.get(i);
                if (m.seen.containsKey(u)) list.set(w++, u);
                else dead.add(u);
            }
            for (int i = list.size() - 1; i >= w; i--) list.remove(i);
            g.collecting = false;
            for (Userdata u : dead) freeudata(main, u);
            return m.bytes;
        } finally {
            g.collecting = false;
        }
    }

    static void freeudata(LuaState L, Userdata u) {
        if (u.tag < Lua.LUA_UTAG_LIMIT) {
            LuaDestructor dtor = L.global.udatagc[u.tag];
            if (dtor != null) dtor.call(L, u.data);
        } else if (u.tag == Lua.UTAG_IDTOR) {
            if (u.dtor != null) u.dtor.call(L, u.data);
        }
    }

    public static void freeall(LuaState L) {
        GlobalState g = L.global;
        ArrayList<Userdata> list = new ArrayList<>(g.udatalist);
        g.udatalist.clear();
        for (Userdata u : list) freeudata(L, u);
    }
}
