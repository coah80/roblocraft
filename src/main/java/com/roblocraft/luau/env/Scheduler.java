package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.PriorityQueue;
import java.util.Set;

public final class Scheduler {
    public static final double FRAME = 0.05;
    public static final int SUBFRAMES = 3;
    public static final double SUBFRAME = FRAME / SUBFRAMES;
    public int subframes = SUBFRAMES;
    public double frameDt() { return FRAME / subframes; }
    public static final double LEGACY_MIN_WAIT = 0.029;
    public static final int MAX_DEFERRED_DEPTH = 10;
    public static final long STEP_BUDGET_NANOS = 30_000_000L;

    final RbxEnv env;
    double gameTime;
    long frame;
    long sequence;
    final PriorityQueue<Waiter> waiters = new PriorityQueue<>((a, b) -> a.wake != b.wake ? Double.compare(a.wake, b.wake) : Long.compare(a.seq, b.seq));
    final ArrayDeque<Deferred> deferred = new ArrayDeque<>();
    final Set<LuaState> suspended = Collections.newSetFromMap(new IdentityHashMap<>());
    final IdentityHashMap<LuaState, ThreadInfo> threads = new IdentityHashMap<>();
    final IdentityHashMap<LuaState, Integer> running = new IdentityHashMap<>();
    final IdentityHashMap<LuaState, java.util.function.BiConsumer<LuaState, Integer>> completion = new IdentityHashMap<>();
    int deferredDepth;
    boolean draining;
    final PriorityQueue<Timer> timers = new PriorityQueue<>((a, b) -> a.due != b.due ? Double.compare(a.due, b.due) : Long.compare(a.seq, b.seq));

    record Timer(double due, long seq, Runnable action) {}

    record Owner(Script script, int generation) {}

    void addTimer(double due, Runnable action) {
        timers.add(new Timer(due, sequence++, action));
    }

    void cancelOwnedBy(Script script) {
        for (LuaState T : new ArrayList<>(threads.keySet())) {
            if (scriptOf(T) == script) cancel(T);
        }
    }

    boolean stale(LuaState T) {
        return T.lua_getthreaddata() instanceof Owner o && o.generation != o.script.generation;
    }

    Scheduler(RbxEnv env) {
        this.env = env;
        env.L.global.cb.userthread = (parent, child) -> child.lua_setthreaddata(parent.lua_getthreaddata());
    }

    static final class Waiter {
        final LuaState thread;
        final double wake;
        final double start;
        final long seq;
        final int kind;
        final Object fn;
        final Object[] args;
        boolean cancelled;

        Waiter(LuaState thread, double wake, double start, long seq, int kind, Object fn, Object[] args) {
            this.thread = thread;
            this.wake = wake;
            this.start = start;
            this.seq = seq;
            this.kind = kind;
            this.fn = fn;
            this.args = args;
        }
    }

    static final int WAIT_TASK = 0, WAIT_LEGACY = 1, WAIT_CALL = 2, WAIT_LEGACY_CALL = 3;

    static final class Deferred {
        final LuaState thread;
        final Object fn;
        final Object[] args;
        final RbxSignal.Connection connection;
        final int depth;

        Deferred(LuaState thread, Object fn, Object[] args, RbxSignal.Connection connection, int depth) {
            this.thread = thread;
            this.fn = fn;
            this.args = args;
            this.connection = connection;
            this.depth = depth;
        }
    }

    static final class ThreadInfo {
        Script script;
        Instance actor;
        Waiter waiter;
        boolean cancelled;
    }

    public double gameTime() {
        return gameTime;
    }

    public LuaState newThread(Script script) {
        return open(script, false, false);
    }

    public LuaState inheritThread(Script script) {
        return open(script, ParallelLuau.isParallel(env.currentThread()), true);
    }

    LuaState open(Script script, boolean parallel, boolean inheritActor) {
        LuaState L = env.L;
        LuaState T = L.lua_newthread();
        L.lua_pop(1);
        if (script != null) T.lua_setthreaddata(new Owner(script, script.generation));
        ThreadInfo info = new ThreadInfo();
        info.script = script;
        LuaState cur = env.currentThread();
        if (inheritActor || (script != null && script.module)) info.actor = ParallelLuau.threadActor(env, cur);
        else info.actor = ParallelLuau.ancestorActor(script);
        threads.put(T, info);
        if (parallel) ParallelLuau.mark(env, T);
        return T;
    }

    void release(LuaState T) {
        threads.remove(T);
        completion.remove(T);
        ParallelLuau.unmark(env, T);
    }

    ThreadInfo info(LuaState T) {
        ThreadInfo i = threads.get(T);
        if (i == null) {
            i = new ThreadInfo();
            threads.put(T, i);
        }
        return i;
    }

    public Script scriptOf(LuaState T) {
        ThreadInfo i = threads.get(T);
        if (i != null && i.script != null) return i.script;
        if (T.lua_getthreaddata() instanceof Owner o) return o.script;
        if (T.gt != null && T.gt.getstr("script") instanceof com.roblocraft.luau.vm.Userdata u && u.data instanceof Script s) return s;
        return null;
    }

    public LuaState spawnCall(Object fn, Object[] args) {
        return spawnCall(env.currentScript(), fn, args, ParallelLuau.isParallel(env.currentThread()), ParallelLuau.threadActor(env, env.currentThread()));
    }

    public LuaState spawnCall(Script owner, Object fn, Object[] args) {
        return spawnCall(owner, fn, args, false, null);
    }

    public LuaState spawnCall(Script owner, Object fn, Object[] args, boolean parallel, Instance actor) {
        LuaState T = open(owner, parallel, false);
        if (actor != null || owner != null && owner.module) threads.get(T).actor = actor;
        T.pushvalueRaw(fn);
        for (Object a : args) T.pushvalueRaw(a);
        resume(T, args.length);
        return T;
    }

    void deferCall(RbxSignal.Connection c, Object fn, Object[] args) {
        LuaState T = open(c.owner, c.parallel, false);
        if (c.boundActor != null || c.owner != null && c.owner.module) threads.get(T).actor = c.boundActor;
        T.pushvalueRaw(fn);
        for (Object a : args) T.pushvalueRaw(a);
        deferred.add(new Deferred(T, fn, args, c, deferredDepth + 1));
        suspended.add(T);
    }

    public LuaState deferFunction(Object fn, Object[] args) {
        Script owner = env.currentScript();
        LuaState T = inheritThread(owner);
        T.pushvalueRaw(fn);
        for (Object a : args) T.pushvalueRaw(a);
        deferred.add(new Deferred(T, fn, args, null, deferredDepth + 1));
        suspended.add(T);
        return T;
    }

    void deferResume(LuaState T, Object[] args) {
        deferred.add(new Deferred(T, null, args, null, deferredDepth + 1));
        suspended.add(T);
    }

    public void onComplete(LuaState T, java.util.function.BiConsumer<LuaState, Integer> done) {
        completion.put(T, done);
    }

    public void resumeWith(LuaState T, Object[] args) {
        if (T.status != Lua.LUA_YIELD) return;
        for (Object a : args) T.pushvalueRaw(a);
        resume(T, args.length);
    }

    public boolean profiling;
    public final IdentityHashMap<Script, long[]> activity = new IdentityHashMap<>();
    long nestedNanos;

    public String profileReport(int top) {
        var list = new ArrayList<>(activity.entrySet());
        list.sort((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]));
        var out = new StringBuilder();
        for (int i = 0; i < Math.min(top, list.size()); i++) {
            var e = list.get(i);
            out.append(e.getKey().fullName()).append('=').append(e.getValue()[0] / 1_000_000).append("ms/").append(e.getValue()[1]).append(' ');
        }
        for (long[] a : activity.values()) a[0] = a[1] = 0;
        return out.toString();
    }

    long profileStart() {
        if (!profiling) return 0;
        nestedNanos = 0;
        return Math.max(1, System.nanoTime());
    }

    void profileEnd(Script script, long started, long outerNested) {
        if (started == 0) return;
        long elapsed = System.nanoTime() - started;
        long self = elapsed - nestedNanos;
        nestedNanos = outerNested + elapsed;
        if (script == null) return;
        long[] a = activity.get(script);
        if (a == null) {
            if (activity.size() >= 4096) return;
            a = new long[2];
            activity.put(script, a);
        }
        a[0] += Math.max(0, self);
        a[1]++;
    }

    public void resume(LuaState T, int nargs) {
        if (stale(T)) {
            cancel(T);
            completion.remove(T);
            return;
        }
        suspended.remove(T);
        ThreadInfo info = info(T);
        info.waiter = null;
        env.enterBudget(T);
        int status;
        long outerNested = nestedNanos, started = profileStart();
        try {
            running.merge(T, 1, Integer::sum);
            try { status = T.lua_resume(null, nargs); } finally { if (running.merge(T, -1, Integer::sum) <= 0) running.remove(T); }
        } finally {
            env.leaveBudget();
            profileEnd(info.script, started, outerNested);
        }
        if ((status == Lua.LUA_YIELD || status == Lua.LUA_BREAK) && info.cancelled) {
            cancelWait(T);
            deferred.removeIf(d -> d.thread == T);
            threads.remove(T);
            completion.remove(T);
            ParallelLuau.unmark(env, T);
            T.lua_settop(0);
            T.lua_resetthread();
        } else if (status == Lua.LUA_YIELD || status == Lua.LUA_BREAK) {
            suspended.add(T);
            T.lua_settop(0);
        } else {
            if (status != Lua.LUA_OK) env.output.reportError(T, info.script);
            java.util.function.BiConsumer<LuaState, Integer> done = completion.remove(T);
            if (done != null) done.accept(T, status);
            T.lua_settop(0);
            threads.remove(T);
            ParallelLuau.unmark(env, T);
        }
        if (!draining && running.isEmpty()) drainDeferred();
    }

    public void resumeError(LuaState T, String message) {
        if (T.status != Lua.LUA_YIELD) return;
        if (stale(T)) {
            cancel(T);
            completion.remove(T);
            return;
        }
        suspended.remove(T);
        ThreadInfo info = info(T);
        info.waiter = null;
        T.lua_pushstring(message);
        env.enterBudget(T);
        int status;
        long outerNested = nestedNanos, started = profileStart();
        try {
            running.merge(T, 1, Integer::sum);
            try { status = T.lua_resumeerror(null); } finally { if (running.merge(T, -1, Integer::sum) <= 0) running.remove(T); }
        } finally {
            env.leaveBudget();
            profileEnd(info.script, started, outerNested);
        }
        if ((status == Lua.LUA_YIELD || status == Lua.LUA_BREAK) && info.cancelled) {
            cancelWait(T);
            deferred.removeIf(d -> d.thread == T);
            threads.remove(T);
            completion.remove(T);
            ParallelLuau.unmark(env, T);
            T.lua_settop(0);
            T.lua_resetthread();
        } else if (status == Lua.LUA_YIELD || status == Lua.LUA_BREAK) {
            suspended.add(T);
            T.lua_settop(0);
        } else {
            if (status != Lua.LUA_OK) env.output.reportError(T, info.script);
            java.util.function.BiConsumer<LuaState, Integer> done = completion.remove(T);
            if (done != null) done.accept(T, status);
            T.lua_settop(0);
            threads.remove(T);
            ParallelLuau.unmark(env, T);
        }
        if (!draining && running.isEmpty()) drainDeferred();
    }

    public int waitTask(LuaState T, double seconds, int kind) {
        double delay = kind == WAIT_LEGACY ? Math.max(seconds, LEGACY_MIN_WAIT) : Math.max(seconds, 0);
        if (!(delay == delay)) delay = 0;
        Waiter w = new Waiter(T, gameTime + delay, gameTime, sequence++, kind, null, null);
        waiters.add(w);
        info(T).waiter = w;
        return T.lua_yield(0);
    }

    public void delayCall(double seconds, LuaState T, Object fn, Object[] args) {
        delayCall(seconds, T, fn, args, WAIT_CALL);
    }

    void delayCall(double seconds, LuaState T, Object fn, Object[] args, int kind) {
        double delay = Math.max(seconds, 0);
        if (!(delay == delay)) delay = 0;
        if (T != fn) {
            T.pushvalueRaw(fn);
            for (Object a : args) T.pushvalueRaw(a);
        }
        Waiter w = new Waiter(T, gameTime + delay, gameTime, sequence++, kind, fn, args);
        waiters.add(w);
        info(T).waiter = w;
        suspended.add(T);
    }

    public void cancelWait(LuaState T) {
        ThreadInfo i = threads.get(T);
        if (i != null && i.waiter != null) {
            i.waiter.cancelled = true;
            i.waiter = null;
        }
        deferred.removeIf(d -> d.thread == T && d.fn == null);
    }

    public void cancel(LuaState T) {
        ThreadInfo i = threads.get(T);
        if (i != null) {
            i.cancelled = true;
            if (i.waiter != null) i.waiter.cancelled = true;
        }
        deferred.removeIf(d -> d.thread == T);
        suspended.remove(T);
        if (running.containsKey(T)) return;
        threads.remove(T);
        ParallelLuau.unmark(env, T);
        if (T.status == Lua.LUA_YIELD || T.status == Lua.LUA_OK) T.lua_resetthread();
    }

    void step() {
        frame++;
        gameTime += FRAME / subframes;
        while (!timers.isEmpty() && timers.peek().due() <= gameTime + 1e-9) timers.poll().action().run();
        ArrayList<Waiter> due = new ArrayList<>();
        while (!waiters.isEmpty() && waiters.peek().wake <= gameTime + 1e-9) due.add(waiters.poll());
        long stepStart = System.nanoTime();
        boolean ran = false;
        for (Waiter w : due) {
            if (w.cancelled) continue;
            if (ran && System.nanoTime() - stepStart > STEP_BUDGET_NANOS / subframes) {
                waiters.add(w);
                continue;
            }
            ran = true;
            LuaState T = w.thread;
            ThreadInfo info = threads.get(T);
            if (info == null || info.waiter != w) continue;
            double elapsed = gameTime - w.start;
            switch (w.kind) {
                case WAIT_TASK -> {
                    if (T.status != Lua.LUA_YIELD) continue;
                    T.lua_pushnumber(elapsed);
                    resume(T, 1);
                }
                case WAIT_LEGACY -> {
                    if (T.status != Lua.LUA_YIELD) continue;
                    T.lua_pushnumber(elapsed);
                    T.lua_pushnumber(env.elapsedTime());
                    resume(T, 2);
                }
                case WAIT_LEGACY_CALL -> {
                    T.lua_pushnumber(elapsed);
                    T.lua_pushnumber(env.elapsedTime());
                    resume(T, 2);
                }
                default -> {
                    if (w.fn instanceof LuaState co) {
                        if (!resumable(co)) continue;
                        for (Object a : w.args) co.pushvalueRaw(a);
                        resume(co, w.args.length);
                    } else {
                        resume(T, w.args.length);
                    }
                }
            }
        }
        drainDeferred();
    }

    void settle() {
        if (!draining && running.isEmpty()) drainDeferred();
    }

    void drainDeferred() {
        if (draining) return;
        draining = true;
        try {
            while (!deferred.isEmpty()) {
                Deferred d = deferred.poll();
                if (d.connection != null && !d.connection.connected && !d.connection.once) {
                    suspended.remove(d.thread);
                    threads.remove(d.thread);
                    ParallelLuau.unmark(env, d.thread);
                    continue;
                }
                if (d.depth > MAX_DEFERRED_DEPTH) {
                    suspended.remove(d.thread);
                    threads.remove(d.thread);
                    ParallelLuau.unmark(env, d.thread);
                    env.output.error("Maximum event re-entrancy depth exceeded", scriptOf(d.thread));
                    continue;
                }
                int saved = deferredDepth;
                deferredDepth = d.depth;
                try {
                    if (d.fn != null) {
                        resume(d.thread, d.args.length);
                    } else if (resumable(d.thread)) {
                        for (Object a : d.args) d.thread.pushvalueRaw(a);
                        resume(d.thread, d.args.length);
                    }
                } finally {
                    deferredDepth = saved;
                }
            }
        } finally {
            draining = false;
        }
    }

    void collectRoots(java.util.Collection<Object> out) {
        out.addAll(suspended);
        out.addAll(threads.keySet());
        for (Waiter w : waiters) {
            out.add(w.thread);
            if (w.fn != null) out.add(w.fn);
            if (w.args != null) Collections.addAll(out, w.args);
        }
        for (Deferred d : deferred) {
            out.add(d.thread);
            if (d.fn != null) out.add(d.fn);
            Collections.addAll(out, d.args);
        }
    }

    static boolean resumable(LuaState co) {
        return co.status == Lua.LUA_YIELD || co.status == Lua.LUA_OK && co.ci == 0 && co.top > co.base;
    }

    static boolean isCallable(Object o) {
        return o instanceof Closure;
    }
}
