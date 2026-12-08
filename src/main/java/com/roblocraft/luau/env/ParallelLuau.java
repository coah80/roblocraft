package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxContent;
import com.roblocraft.luau.env.types.RbxTypes;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaBuffer;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.UpVal;
import com.roblocraft.luau.vm.Userdata;
import com.roblocraft.luau.vm.LuaGC;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class ParallelLuau {
    static final int BIND_CAP = 128;
    static final int QUEUE_CAP = 64;
    static final int TABLE_CAP = 256;
    static final int ENTRY_CAP = 4096;
    static final int ARG_CAP = 32;
    static final int ARG_BYTES = 65536;
    static final int TAG = 90;
    static final Map<String, String> SAFETY = loadSafety();
    static final WeakHashMap<LuaState, java.lang.ref.WeakReference<RbxEnv>> OWNERS = new WeakHashMap<>();

    public static final class Vm {
        final IdentityHashMap<LuaState, Boolean> phase = new IdentityHashMap<>();
        final IdentityHashMap<LuaState, Instance> coroutineActors = new IdentityHashMap<>();
        final LinkedHashMap<String, Shared> registry = new LinkedHashMap<>();
        final ArrayList<Mail> mail = new ArrayList<>();
        final IdentityHashMap<Instance, LinkedHashMap<String, RbxSignal>> bindings = new IdentityHashMap<>();
        final ArrayList<java.lang.ref.WeakReference<Shared>> made = new ArrayList<>();
        final ArrayList<Userdata> building = new ArrayList<>();
        ArrayList<Mail> delivering;
        LuaTable meta;
        int tables;
        boolean dtor;
        boolean closed;
    }

    private ParallelLuau() {}

    public static void install(RbxEnv env) {
        Vm vm = env.parallel;
        if (!vm.dtor) {
            env.L.lua_setuserdatadtor(TAG, (l, data) -> { if (data instanceof Shared s) s.release(); });
            vm.dtor = true;
        }
        LuaTable meta = meta(env);
        vm.meta = meta;
        LuaState L = env.L;
        L.lua_newtable();
        reg(L, "new", l -> create(env, l));
        reg(L, "clone", l -> copyCall(env, l, false));
        reg(L, "cloneAndFreeze", l -> copyCall(env, l, true));
        reg(L, "clear", l -> clear(l));
        reg(L, "increment", l -> increment(l));
        reg(L, "update", l -> update(l));
        reg(L, "isFrozen", l -> frozen(l));
        reg(L, "size", l -> size(l));
        L.lua_setglobal("SharedTable");
        ClassDesc actor = env.cls("Actor");
        if (actor != null) {
            actor.method("BindToMessage", (e, s, a) -> bind(e, s, a, false));
            actor.method("BindToMessageParallel", (e, s, a) -> bind(e, s, a, true));
            actor.method("SendMessage", ParallelLuau::send);
        }
        ClassDesc reg = env.cls("SharedTableRegistry");
        if (reg != null) {
            reg.method("GetSharedTable", ParallelLuau::getShared);
            reg.method("SetSharedTable", ParallelLuau::setShared);
        }
        hookCoroutine(env);
        env.addFrameHook(() -> deliver(env));
    }

    public static void close(RbxEnv env) {
        Vm vm = env.parallel;
        vm.closed = true;
        vm.building.clear();
        for (Mail m : vm.mail) if (m.bytes != 0) env.L.global.charge(-m.bytes);
        vm.mail.clear();
        for (java.lang.ref.WeakReference<Shared> ref : vm.made) {
            Shared s = ref.get();
            if (s != null) s.release();
        }
        vm.made.clear();
        vm.registry.clear();
        for (LinkedHashMap<String, RbxSignal> topics : vm.bindings.values()) {
            for (RbxSignal s : topics.values()) s.disconnectAll();
        }
        vm.bindings.clear();
        vm.delivering = null;
        for (LuaState l : new ArrayList<>(vm.phase.keySet())) unmark(env, l);
        vm.phase.clear();
        vm.coroutineActors.clear();
        vm.meta = null;
    }

    public static void roots(RbxEnv env, java.util.Collection<Object> out) {
        Vm vm = env.parallel;
        sweepMade(vm);
        prune(env);
        out.addAll(vm.building);
        if (vm.meta != null) out.add(vm.meta);
        for (Shared s : vm.registry.values()) if (s.ud != null) out.add(s.ud);
        for (LinkedHashMap<String, RbxSignal> topics : vm.bindings.values()) {
            for (RbxSignal sig : topics.values()) {
                out.add(sig.userdata());
                for (RbxSignal.Connection c : sig.connections) if (c.connected && c.fn != null) out.add(c.fn);
            }
        }
        rootMail(env, vm.mail, out);
        rootMail(env, vm.delivering, out);
    }

    static void rootMail(RbxEnv env, List<Mail> mail, java.util.Collection<Object> out) {
        if (mail == null) return;
        for (Mail m : mail) {
            if (m.actor != null) out.add(m.actor.userdata(env));
            if (m.args == null) continue;
            for (Object a : m.args) if (a != null) out.add(a);
        }
    }

    public static void destroyed(Instance actor) {
        if (actor == null) return;
        LinkedHashMap<String, RbxSignal> topics = actor.env.parallel.bindings.remove(actor);
        if (topics != null) for (RbxSignal s : topics.values()) s.disconnectAll();
        dropMail(actor.env, actor);
    }

    public static void retarget(Instance actor) {
        if (actor == null || inDataModel(actor.env, actor)) return;
        dropMail(actor.env, actor);
    }

    public static boolean isParallel(LuaState l) {
        if (l == null) return false;
        var owner = OWNERS.get(l);
        RbxEnv env = owner == null ? null : owner.get();
        return env != null && Boolean.TRUE.equals(env.parallel.phase.get(l));
    }

    public static void mark(RbxEnv env, LuaState l) {
        if (l == null || env.parallel.closed) return;
        env.parallel.phase.put(l, Boolean.TRUE);
        OWNERS.put(l, new java.lang.ref.WeakReference<>(env));
    }

    public static void unmark(RbxEnv env, LuaState l) {
        if (l == null) return;
        env.parallel.phase.remove(l);
        OWNERS.remove(l);
    }

    public static boolean checkRead(LuaState l, Instance self, String name) {
        if (!isParallel(l)) return true;
        if ("U".equals(safety(self.cls, name, 'P'))) {
            l.luaL_error("Property %s.%s is not safe to read in parallel", self.cls.name, name);
            return false;
        }
        return true;
    }

    public static boolean checkWrite(LuaState l, Instance self, String name) {
        if (!isParallel(l)) return true;
        if (!"S".equals(safety(self.cls, name, 'P'))) {
            l.luaL_error("Property %s.%s is not safe to write in parallel", self.cls.name, name);
            return false;
        }
        return true;
    }

    public static boolean checkCall(LuaState l, Instance self, String name) {
        if (!isParallel(l)) return true;
        if (!"S".equals(safety(self.cls, name, 'F'))) {
            l.luaL_error("Function %s.%s is not safe to call in parallel", self.cls.name, name);
            return false;
        }
        return true;
    }

    public static boolean checkEvent(LuaState l, Instance self, String name) {
        if (!isParallel(l)) return true;
        if (!"S".equals(safety(self.cls, name, 'E'))) {
            l.luaL_error("Event %s.%s is not safe to access in parallel", self.cls.name, name);
            return false;
        }
        return true;
    }

    public static int desynchronize(RbxEnv env, LuaState l) {
        if (scriptActor(env, l) == null) {
            l.luaL_errorPlain("task.desynchronize() may only be called from a script that is a descendant of an Actor");
            return 0;
        }
        if (isParallel(l)) return 0;
        mark(env, l);
        return env.scheduler.waitTask(l, 0, Scheduler.WAIT_TASK);
    }

    public static int synchronize(RbxEnv env, LuaState l) {
        if (scriptActor(env, l) == null) {
            l.luaL_errorPlain("task.synchronize() may only be called from a script that is a descendant of an Actor");
            return 0;
        }
        if (!isParallel(l)) return 0;
        unmark(env, l);
        return env.scheduler.waitTask(l, 0, Scheduler.WAIT_TASK);
    }

    public static Instance ancestorActor(Instance s) {
        for (Instance p = s; p != null; p = p.parent()) if (p.isA("Actor")) return p;
        return null;
    }

    public static Instance threadActor(RbxEnv env, LuaState l) {
        if (l == null) return null;
        Scheduler.ThreadInfo info = env.scheduler.threads.get(l);
        if (info != null && info.actor != null) return info.actor;
        return env.parallel.coroutineActors.get(l);
    }

    static Instance scriptActor(RbxEnv env, LuaState l) {
        return ancestorActor(env.scheduler.scriptOf(l));
    }

    public static String connectParallelError(RbxEnv env, LuaState l, Script script, boolean moduleBound) {
        if (script == null) return "Function Event.ConnectParallel can only be used inside scripts";
        if (script.module) {
            if (!moduleBound) return "A module script may only connect in parallel if this instantiation of the script was required by a script associated with an actor.";
            return null;
        }
        Instance thread = threadActor(env, l);
        Instance owned = ancestorActor(script);
        if (owned == null && thread == null) return "Scripts that connect in parallel must be rooted under an Actor.";
        if (owned != null && thread == null) return "The currently executing script thread is not associated with an Actor even though the script is parented to an Actor. This may indicate the current thread was created prior to the script being parented under an Actor.";
        if (owned == null && thread != null) return "The currently executing script thread is associated with an Actor however the script is not parented to an Actor. This may indicate the script attempted to connect after it was destroyed or had its Parent set to nil.";
        if (owned != thread) return "The currently executing script thread is associated with an Actor that is different from the script's Actor. This may indicate the current thread was created prior to the script being parented under its current Actor.";
        return null;
    }

    static void inherit(RbxEnv env, LuaState from, LuaState to) {
        if (to == null) return;
        if (isParallel(from)) mark(env, to);
        Instance actor = threadActor(env, from);
        if (actor != null) env.parallel.coroutineActors.put(to, actor);
    }

    static boolean inDataModel(RbxEnv env, Instance s) {
        for (Instance p = s; p != null; p = p.parent()) if (p == env.game) return true;
        return false;
    }

    static int bind(RbxEnv env, Instance self, Args a, boolean parallel) {
        Instance mine = scriptActor(env, a.L);
        if (mine != self) {
            a.L.luaL_error(parallel
                ? "Calling BindToMessageParallel on an Actor is only allowed in scripts that are a descendent of that Actor"
                : "Calling BindToMessage on an Actor is only allowed in scripts that are a descendent of that Actor");
            return 0;
        }
        String topic = a.string(1);
        Object fn = a.get(2);
        if (a.L.lua_type(a.first + 1) != Lua.LUA_TFUNCTION) throw a.fail("Attempt to connect failed: Passed value is not a function");
        int n = 0;
        for (LinkedHashMap<String, RbxSignal> topics : env.parallel.bindings.values()) {
            for (RbxSignal r : topics.values()) n += r.connections.size();
        }
        if (n >= BIND_CAP) throw a.fail("Too many message bindings");
        LinkedHashMap<String, RbxSignal> topics = env.parallel.bindings.computeIfAbsent(self, k -> new LinkedHashMap<>());
        RbxSignal sig = topics.get(topic);
        if (sig == null) {
            sig = new RbxSignal(env, topic);
            topics.put(topic, sig);
        }
        RbxSignal.Connection c = sig.connect(fn, false);
        c.parallel = parallel;
        c.boundActor = self;
        a.L.pushvalueRaw(c.userdata());
        return 1;
    }

    static int send(RbxEnv env, Instance self, Args a) {
        if (!inDataModel(env, self)) {
            a.L.luaL_error("Actor:SendMessage may only be called on Actors attached to the DataModel.");
            return 0;
        }
        String topic = a.string(1);
        int extra = Math.max(0, a.L.lua_gettop() - 2);
        if (extra > ARG_CAP) throw a.fail("Too many message arguments");
        Object[] args = new Object[extra];
        long bytes = 32L * extra;
        for (int i = 0; i < args.length; i++) {
            args[i] = a.L.luaA_toobject(3 + i);
            if (args[i] instanceof String s) bytes += (long) s.length() * 2L;
        }
        if (bytes > ARG_BYTES) throw a.fail("Actor message is too large");
        int queued = 0;
        for (Mail m : env.parallel.mail) if (m.actor == self) queued++;
        if (queued >= QUEUE_CAP) throw a.fail("Actor message queue is full");
        env.L.global.charge(bytes);
        Mail m = new Mail();
        m.actor = self;
        m.topic = topic;
        m.args = args;
        m.bytes = bytes;
        env.parallel.mail.add(m);
        return 0;
    }

    static void deliver(RbxEnv env) {
        Vm vm = env.parallel;
        if (vm.closed || env.closed) return;
        sweep(env);
        if (vm.mail.isEmpty()) return;
        ArrayList<Mail> batch = new ArrayList<>(vm.mail);
        vm.mail.clear();
        vm.delivering = batch;
        try {
            for (Mail m : batch) {
                if (m.bytes != 0) env.L.global.charge(-m.bytes);
                if (m.actor == null || m.actor.destroyed() || m.topic == null || !inDataModel(env, m.actor)) continue;
                LinkedHashMap<String, RbxSignal> topics = vm.bindings.get(m.actor);
                RbxSignal sig = topics == null ? null : topics.get(m.topic);
                if (sig != null) sig.fire(m.args);
            }
        } finally {
            vm.delivering = null;
        }
    }

    static void prune(RbxEnv env) {
        Vm vm = env.parallel;
        ArrayList<Instance> drop = new ArrayList<>();
        for (Map.Entry<Instance, LinkedHashMap<String, RbxSignal>> e : vm.bindings.entrySet()) {
            if (e.getKey().destroyed()) {
                for (RbxSignal s : e.getValue().values()) s.disconnectAll();
                drop.add(e.getKey());
                continue;
            }
            e.getValue().entrySet().removeIf(t -> !t.getValue().hasListeners());
            if (e.getValue().isEmpty()) drop.add(e.getKey());
        }
        for (Instance a : drop) vm.bindings.remove(a);
    }

    static void dropMail(RbxEnv env, Instance actor) {
        if (env.parallel.mail.isEmpty()) return;
        ArrayList<Mail> keep = new ArrayList<>();
        for (Mail m : env.parallel.mail) {
            if (m.actor == actor) {
                if (m.bytes != 0) env.L.global.charge(-m.bytes);
            } else keep.add(m);
        }
        env.parallel.mail.clear();
        env.parallel.mail.addAll(keep);
    }

    static void sweepMade(Vm vm) {
        int w = 0;
        ArrayList<java.lang.ref.WeakReference<Shared>> made = vm.made;
        for (int i = 0; i < made.size(); i++) {
            java.lang.ref.WeakReference<Shared> ref = made.get(i);
            Shared s = ref.get();
            if (s != null && !s.released) made.set(w++, ref);
        }
        if (w < made.size()) made.subList(w, made.size()).clear();
    }

    static void sweep(RbxEnv env) {
        Vm vm = env.parallel;
        if (vm.phase.isEmpty() && vm.coroutineActors.isEmpty()) return;
        ArrayList<LuaState> dead = new ArrayList<>();
        for (LuaState l : vm.phase.keySet()) if (finished(env, l)) dead.add(l);
        for (LuaState l : vm.coroutineActors.keySet()) if (!dead.contains(l) && finished(env, l)) dead.add(l);
        for (LuaState l : dead) {
            unmark(env, l);
            vm.coroutineActors.remove(l);
        }
    }

    static boolean finished(RbxEnv env, LuaState l) {
        if (env.scheduler.threads.containsKey(l)) return false;
        int st = env.L.lua_costatus(l);
        return st == Lua.LUA_COFIN || st == Lua.LUA_COERR;
    }

    static void reg(LuaState L, String name, com.roblocraft.luau.vm.LuaCFunction f) {
        L.lua_pushcfunction(f, name);
        L.lua_setfield(-2, name);
    }

    static void hookCoroutine(RbxEnv env) {
        LuaState L = env.L;
        L.lua_getglobal("coroutine");
        hook(env, "create", true);
        hook(env, "wrap", false);
        L.lua_pop(1);
    }

    static void hook(RbxEnv env, String name, boolean threadResult) {
        LuaState L = env.L;
        L.lua_getfield(-1, name);
        Object original = L.luaA_toobject(-1);
        L.lua_pop(1);
        L.lua_pushcfunction(l -> {
            if (l.lua_type(1) != com.roblocraft.luau.vm.Lua.LUA_TFUNCTION) {
                if (l.lua_gettop() < 1) l.luaL_error("missing argument #1 to '%s' (function expected)", name);
                l.luaL_error("invalid argument #1 to '%s' (function expected, got %s)", name, RbxEnv.typeName(l, l.luaA_toobject(1)));
                return 0;
            }
            int n = l.lua_gettop();
            l.pushvalueRaw(original);
            for (int i = 1; i <= n; i++) l.lua_pushvalue(i);
            l.lua_call(n, 1);
            if (threadResult) {
                Object th = l.luaA_toobject(-1);
                if (th instanceof LuaState co) inherit(env, l, co);
            } else if (l.lua_getupvalue(-1, 1) != null) {
                Object th = l.luaA_toobject(-1);
                if (th instanceof UpVal uv) th = uv.get();
                if (th instanceof LuaState co) inherit(env, l, co);
                l.lua_pop(1);
            }
            return 1;
        }, name);
        L.lua_setfield(-2, name);
    }

    static LuaTable meta(RbxEnv env) {
        LuaState L = env.L;
        L.lua_newtable();
        L.lua_pushcfunction(l -> index(l), "__index");
        L.lua_setfield(-2, "__index");
        L.lua_pushcfunction(l -> write(l), "__newindex");
        L.lua_setfield(-2, "__newindex");
        L.lua_pushcfunction(ParallelLuau::iter, "__iter");
        L.lua_setfield(-2, "__iter");
        L.lua_pushstring("SharedTable");
        L.lua_setfield(-2, "__type");
        L.lua_pushstring("The metatable is locked");
        L.lua_setfield(-2, "__metatable");
        L.lua_setreadonly(-1, true);
        LuaTable t = (LuaTable) L.luaA_toobject(-1);
        L.lua_pop(1);
        return t;
    }

    static int create(RbxEnv env, LuaState l) {
        if (!l.lua_isnoneornil(1) && l.lua_type(1) != Lua.LUA_TTABLE) {
            l.luaL_error("invalid argument #1 to 'new' (table expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(1)));
            return 0;
        }
        int mark = env.parallel.building.size();
        try {
            IdentityHashMap<LuaTable, Shared> seen = new IdentityHashMap<>();
            IdentityHashMap<LuaTable, Boolean> active = new IdentityHashMap<>();
            Shared s = blank(env, l);
            if (!l.lua_isnoneornil(1)) {
                LuaTable table = (LuaTable) l.luaA_toobject(1);
                active.put(table, Boolean.TRUE);
                try {
                    fill(env, l, s, table, seen, active);
                } finally {
                    active.remove(table);
                }
                seen.put(table, s);
            }
            s.recount();
            l.pushvalueRaw(s.ud);
            return 1;
        } finally {
            trimBuild(env.parallel, mark);
        }
    }

    static Shared blank(RbxEnv env, LuaState l) {
        Vm vm = env.parallel;
        if (vm.tables >= TABLE_CAP) {
            l.luaL_error("SharedTable limit reached");
            return null;
        }
        sweepMade(vm);
        Shared s = new Shared(env);
        Userdata ud = l.lua_newuserdatatagged(s, TAG);
        ud.metatable = vm.meta;
        ud.len = 64;
        vm.building.add(ud);
        l.lua_pop(1);
        s.ud = ud;
        vm.tables++;
        vm.made.add(new java.lang.ref.WeakReference<>(s));
        return s;
    }

    static void trimBuild(Vm vm, int mark) {
        if (mark < vm.building.size()) vm.building.subList(mark, vm.building.size()).clear();
    }

    static void fill(RbxEnv env, LuaState l, Shared dest, LuaTable table, IdentityHashMap<LuaTable, Shared> seen, IdentityHashMap<LuaTable, Boolean> active) {
        l.pushvalueRaw(table);
        l.lua_pushnil();
        while (l.lua_next(-2) != 0) {
            Object key = l.luaA_toobject(-2);
            Object value = l.luaA_toobject(-1);
            Object k = keyOf(l, key);
            if (k == null) return;
            if (dest.map.size() >= ENTRY_CAP) {
                l.luaL_error("SharedTable limit reached");
                return;
            }
            dest.map.put(k, convert(env, l, value, seen, active));
            l.lua_pop(1);
        }
        l.lua_pop(1);
    }

    static Object convert(RbxEnv env, LuaState l, Object value, IdentityHashMap<LuaTable, Shared> seen, IdentityHashMap<LuaTable, Boolean> active) {
        if (value instanceof LuaTable t) {
            if (active.containsKey(t)) {
                l.luaL_error("Cannot convert a cyclic table to a SharedTable");
                return null;
            }
            Shared done = seen.get(t);
            if (done != null) return done.ud;
            Shared nested = blank(env, l);
            if (nested == null) return null;
            active.put(t, Boolean.TRUE);
            try {
                fill(env, l, nested, t, seen, active);
            } finally {
                active.remove(t);
            }
            seen.put(t, nested);
            nested.recount();
            return nested.ud;
        }
        if (!allowed(value)) {
            l.luaL_errorPlain("%ss can not be stored in a SharedTable", capital(rejectName(l, value)));
            return null;
        }
        return value;
    }

    static Shared shared(LuaState l, int idx) {
        Object o = l.luaA_toobject(idx);
        if (o instanceof Userdata u && u.data instanceof Shared s) return s;
        return null;
    }

    static Shared need(LuaState l, String name) {
        Shared s = shared(l, 1);
        if (s == null) l.luaL_error("invalid argument #1 to '%s' (SharedTable expected, got %s)", name, RbxEnv.typeName(l, l.luaA_toobject(1)));
        return s;
    }

    static int index(LuaState l) {
        Shared s = shared(l, 1);
        if (s == null) {
            l.luaL_errorPlain("Expected ':' not '.' calling member function");
            return 0;
        }
        Object k = keyOf(l, l.luaA_toobject(2));
        if (k == null) return 0;
        Object v = s.map.get(k);
        if (v == null) return 0;
        l.pushvalueRaw(v);
        return 1;
    }

    static int write(LuaState l) {
        Shared s = shared(l, 1);
        if (s == null) {
            l.luaL_errorPlain("Expected ':' not '.' calling member function");
            return 0;
        }
        if (s.frozen) {
            l.luaL_errorPlain("SharedTable is frozen");
            return 0;
        }
        Object k = keyOf(l, l.luaA_toobject(2));
        if (k == null) return 0;
        Object v = l.luaA_toobject(3);
        store(l, s, k, v);
        return 0;
    }

    static void store(LuaState l, Shared s, Object k, Object v) {
        if (v == null) {
            s.map.remove(k);
            s.recount();
            return;
        }
        if (v instanceof LuaTable) {
            l.luaL_errorPlain("%ss can not be stored in a SharedTable", "Table");
            return;
        }
        if (!allowed(v)) {
            l.luaL_errorPlain("%ss can not be stored in a SharedTable", capital(rejectName(l, v)));
            return;
        }
        if (!s.map.containsKey(k) && s.map.size() >= ENTRY_CAP) {
            l.luaL_error("SharedTable limit reached");
            return;
        }
        s.map.put(k, v);
        s.recount();
    }

    static int iter(LuaState l) {
        l.lua_pushcfunction(ParallelLuau::next, "next");
        l.lua_pushvalue(1);
        l.lua_pushnil();
        return 3;
    }

    static int next(LuaState l) {
        Shared s = shared(l, 1);
        if (s == null) return 0;
        Object prev = l.lua_isnoneornil(2) ? null : keyOf(l, l.luaA_toobject(2));
        boolean take = prev == null;
        Object found = null;
        for (Object k : s.map.keySet()) {
            if (take) { found = k; break; }
            if (k.equals(prev)) take = true;
        }
        if (found == null) return 0;
        l.pushvalueRaw(found);
        l.pushvalueRaw(s.map.get(found));
        return 2;
    }

    static int copyCall(RbxEnv env, LuaState l, boolean freeze) {
        Shared s = need(l, freeze ? "cloneAndFreeze" : "clone");
        if (s == null) return 0;
        boolean deep = !l.lua_isnoneornil(2) && l.lua_toboolean(2);
        int mark = env.parallel.building.size();
        try {
            Userdata ud = copy(env, l, s, freeze, deep, new IdentityHashMap<>());
            if (ud == null) return 0;
            l.pushvalueRaw(ud);
            return 1;
        } finally {
            trimBuild(env.parallel, mark);
        }
    }

    static Userdata copy(RbxEnv env, LuaState l, Shared s, boolean freeze, boolean deep, IdentityHashMap<Shared, Userdata> seen) {
        Userdata have = seen.get(s);
        if (have != null) return have;
        Shared c = blank(env, l);
        if (c == null) return null;
        seen.put(s, c.ud);
        for (Map.Entry<Object, Object> e : s.map.entrySet()) {
            Object v = e.getValue();
            if (deep && v instanceof Userdata u && u.data instanceof Shared n) {
                Userdata nested = copy(env, l, n, freeze, true, seen);
                if (nested == null) return null;
                v = nested;
            }
            c.map.put(e.getKey(), v);
        }
        c.frozen = freeze;
        c.recount();
        return c.ud;
    }

    static int clear(LuaState l) {
        Shared s = need(l, "clear");
        if (s == null) return 0;
        if (s.frozen) {
            l.luaL_errorPlain("SharedTable is frozen");
            return 0;
        }
        s.map.clear();
        s.recount();
        return 0;
    }

    static int frozen(LuaState l) {
        Shared s = need(l, "isFrozen");
        if (s == null) return 0;
        l.lua_pushboolean(s.frozen);
        return 1;
    }

    static int size(LuaState l) {
        Shared s = need(l, "size");
        if (s == null) return 0;
        l.lua_pushnumber(s.map.size());
        return 1;
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    static int increment(LuaState l) {
        Shared s = need(l, "increment");
        if (s == null) return 0;
        if (s.frozen) {
            l.luaL_errorPlain("SharedTable is frozen");
            return 0;
        }
        Object k = keyOf(l, l.luaA_toobject(2));
        if (k == null) return 0;
        Object cur = s.map.get(k);
        if (cur == null) {
            l.luaL_error("Unable to increment the value for key \"%s\" because it does not exist in the SharedTable.", String.valueOf(k));
            return 0;
        }
        if (!(cur instanceof Double)) {
            l.luaL_error("Unable to increment the value for key \"%s\" because it is not a number value.", String.valueOf(k));
            return 0;
        }
        double add = l.lua_isnoneornil(3) ? 1 : l.lua_tonumber(3);
        double next = (Double) cur + add;
        s.map.put(k, next);
        l.lua_pushnumber((Double) cur);
        return 1;
    }

    static int update(LuaState l) {
        Shared s = need(l, "update");
        if (s == null) return 0;
        if (s.frozen) {
            l.luaL_error("SharedTable is frozen");
            return 0;
        }
        Object k = keyOf(l, l.luaA_toobject(2));
        if (k == null) return 0;
        if (l.lua_type(3) != Lua.LUA_TFUNCTION) {
            l.luaL_error("Third argument to SharedTable::Update should be a function.");
            return 0;
        }
        l.lua_pushvalue(3);
        Object cur = s.map.get(k);
        if (cur == null) l.lua_pushnil();
        else l.pushvalueRaw(cur);
        l.lua_call(1, 1);
        Object v = l.luaA_toobject(-1);
        if (v != null && !allowed(v)) {
            l.luaL_errorPlain("%ss can not be stored in a SharedTable", capital(rejectName(l, v)));
            return 0;
        }
        if (v == null) s.map.remove(k);
        else {
            if (!s.map.containsKey(k) && s.map.size() >= ENTRY_CAP) {
                l.luaL_error("SharedTable limit reached");
                return 0;
            }
            s.map.put(k, v);
        }
        s.recount();
        return 1;
    }

    static Object keyOf(LuaState l, Object key) {
        if (key instanceof String s) return s;
        if (key instanceof Double d) {
            if (d < 0 || d >= 4294967296.0 || d != Math.floor(d)) {
                l.luaL_error("Numeric SharedTable keys must be nonnegative integers less than 2^32");
                return null;
            }
            return d;
        }
        l.luaL_error("SharedTable keys can only be strings or numbers.");
        return null;
    }

    static boolean allowed(Object v) {
        if (v instanceof Boolean || v instanceof Double || v instanceof String || v instanceof LuaVector) return true;
        if (!(v instanceof Userdata u)) return false;
        if (u.data instanceof Shared) return true;
        if (u.data instanceof RbxContent c) return c.object == null;
        int t = u.tag;
        if (t == RbxEnv.TAG_INSTANCE) return false;
        return t == RbxTypes.TAG_VECTOR2 || t == RbxTypes.TAG_CFRAME || t == RbxTypes.TAG_COLOR3 || t == RbxTypes.TAG_BRICKCOLOR
            || t == RbxTypes.TAG_UDIM || t == RbxTypes.TAG_UDIM2 || t == RbxTypes.TAG_RAY || t == RbxTypes.TAG_NUMBERRANGE
            || t == RbxTypes.TAG_NUMBERSEQUENCE || t == RbxTypes.TAG_NUMBERSEQUENCEKEYPOINT || t == RbxTypes.TAG_COLORSEQUENCE
            || t == RbxTypes.TAG_COLORSEQUENCEKEYPOINT || t == RbxTypes.TAG_TWEENINFO || t == RbxTypes.TAG_ENUMITEM
            || t == RbxTypes.TAG_RECT || t == RbxTypes.TAG_FONT || t == RbxTypes.TAG_CONTENT || t == RbxTypes.TAG_FLOATCURVEKEY
            || t == RbxTypes.TAG_ROTATIONCURVEKEY || t == RbxTypes.TAG_AXES;
    }

    static String rejectName(LuaState l, Object v) {
        if (v instanceof LuaTable) return "table";
        if (v instanceof Closure) return "function";
        if (v instanceof LuaState) return "thread";
        if (v instanceof LuaBuffer) return "buffer";
        if (v instanceof Userdata u && (u.tag == RbxEnv.TAG_INSTANCE || u.data instanceof Instance)) return "Instance";
        String name = RbxEnv.typeName(l, v);
        if (name.endsWith("s")) return name.substring(0, name.length() - 1);
        return name;
    }

    static int getShared(RbxEnv env, Instance self, Args a) {
        String name = a.string(1);
        Shared s = env.parallel.registry.get(name);
        if (s == null || s.ud == null) {
            a.L.lua_pushnil();
            return 1;
        }
        a.L.pushvalueRaw(s.ud);
        return 1;
    }

    static int setShared(RbxEnv env, Instance self, Args a) {
        String name = a.string(1);
        Object v = a.get(2);
        if (v == null) {
            env.parallel.registry.remove(name);
            return 0;
        }
        if (!(v instanceof Userdata u) || !(u.data instanceof Shared s) || s.env != env) throw a.fail("SharedTable expected");
        if (env.parallel.registry.size() >= TABLE_CAP && !env.parallel.registry.containsKey(name)) throw a.fail("SharedTable limit reached");
        env.parallel.registry.put(name, s);
        return 0;
    }

    static String safety(ClassDesc cls, String name, char kind) {
        for (ClassDesc c = cls; c != null; c = c.superclass) {
            String v = SAFETY.get(c.name + "\0" + name + "\0" + kind);
            if (v != null) return v;
        }
        return null;
    }

    static Map<String, String> loadSafety() {
        HashMap<String, String> map = new HashMap<>();
        try (InputStream in = ParallelLuau.class.getResourceAsStream("/assets/roblocraft/luau/threadsafety.tsv")) {
            if (in == null) throw new IllegalStateException("missing threadsafety.tsv");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                int a = line.indexOf('\t');
                int b = line.indexOf('\t', a + 1);
                int c = line.indexOf('\t', b + 1);
                if (a < 0 || b < 0 || c < 0) continue;
                map.put(line.substring(0, a) + "\0" + line.substring(a + 1, b) + "\0" + line.charAt(b + 1), line.substring(c + 1));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return map;
    }

    static final class Shared implements LuaGC.Traceable {
        final RbxEnv env;
        final Map<Object, Object> map = new LinkedHashMap<>();
        Userdata ud;
        boolean frozen;
        boolean released;
        long accounted;

        Shared(RbxEnv env) { this.env = env; }

        void recount() {
            long next = 64;
            for (Map.Entry<Object, Object> e : map.entrySet()) {
                next += 48;
                if (e.getKey() instanceof String s) next += (long) s.length() * 2L;
                if (e.getValue() instanceof String s) next += (long) s.length() * 2L;
            }
            long delta = next - accounted;
            if (delta != 0) env.L.global.charge(delta);
            accounted = next;
            if (ud != null) ud.len = (int) Math.min(Integer.MAX_VALUE, next);
        }

        void release() {
            if (released) return;
            released = true;
            if (accounted != 0) env.L.global.charge(-accounted);
            accounted = 0;
            env.parallel.tables = Math.max(0, env.parallel.tables - 1);
            ud = null;
        }

        public void luaTrace(java.util.function.Consumer<Object> marker) {
            for (Object v : map.values()) marker.accept(v);
        }
    }

    static final class Mail {
        Instance actor;
        String topic;
        Object[] args;
        long bytes;
    }
}
