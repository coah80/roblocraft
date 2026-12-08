package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.IdentityHashMap;

public final class Calls {
    public static final int QUEUE = 32;

    public static final class Wait {
        public final LuaState caller;
        public final Object[] args;
        public final double deadline;
        public boolean done;

        public Wait(LuaState caller, Object[] args, double deadline) {
            this.caller = caller;
            this.args = args;
            this.deadline = deadline;
        }
    }

    private Calls() {}

    public static int enqueue(RbxEnv env, Instance inst, Object[] args, LuaState caller) {
        if (caller.lua_isyieldable() == 0) {
            caller.luaL_error("attempt to yield across metamethod/C-call boundary");
            return 0;
        }
        ArrayList<Wait> queue = env.bindWaits.computeIfAbsent(inst, k -> new ArrayList<>());
        if (queue.size() >= QUEUE) {
            caller.luaL_error("BindableFunction.OnInvoke is not set");
            return 0;
        }
        queue.add(new Wait(caller, args, env.scheduler.gameTime()));
        return caller.lua_yield(0);
    }

    public static void flush(RbxEnv env, Instance inst) {
        ArrayList<Wait> queue = env.bindWaits.get(inst);
        if (queue == null || inst.callback == null) return;
        for (Wait wait : new ArrayList<>(queue)) {
            if (wait.done) continue;
            wait.done = true;
            queue.remove(wait);
            if (wait.caller != null && wait.caller.status == Lua.LUA_YIELD) start(env, inst.callback, wait.args, wait.caller);
        }
        if (queue.isEmpty()) env.bindWaits.remove(inst);
    }

    public static void drop(RbxEnv env, Instance inst) {
        env.bindWaits.remove(inst);
    }

    static final class CopyError extends RuntimeException {
        CopyError(String message) {
            super(message, null, false, false);
        }
    }

    static Object[] copyArgs(Args a) {
        Object[] args = new Object[a.count()];
        try {
            for (int i = 0; i < args.length; i++) {
                pushCopy(a.L, a.get(i + 1), new IdentityHashMap<>());
                args[i] = a.L.luaA_toobject(-1);
            }
        } catch (CopyError ex) {
            throw a.fail("%s", ex.getMessage());
        }
        return args;
    }

    static void pushCopy(LuaState l, Object v, IdentityHashMap<LuaTable, Boolean> path) {
        l.luaL_checkstack(4, "bindable value too deep");
        if (v instanceof LuaState || v instanceof Userdata u && "userdata".equals(RbxEnv.typeName(l, u))) {
            l.lua_pushnil();
            return;
        }
        if (!(v instanceof LuaTable t)) {
            l.pushvalueRaw(v);
            return;
        }
        if (path.put(t, Boolean.TRUE) != null) throw new CopyError("tables cannot be cyclic");
        l.lua_createtable(0, 0);
        if (t.getnum(1) != null) {
            int n = t.getn();
            for (int i = 1; i <= n; i++) {
                pushCopy(l, t.getnum(i), path);
                l.lua_rawseti(-2, i);
            }
        } else {
            Object[] kv = new Object[2];
            for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                l.lua_pushstring(keyText(l, kv[0]));
                pushCopy(l, kv[1], path);
                l.lua_rawset(-3);
            }
        }
        path.remove(t);
    }

    static String keyText(LuaState l, Object key) {
        if (key instanceof String s) return s;
        if (key instanceof Double d) return Long.toString((long) d.doubleValue());
        if (key instanceof Boolean || key instanceof LuaTable || key instanceof LuaState || key instanceof com.roblocraft.luau.vm.Closure) throw new CopyError("Invalid table key type used");
        Instance i = Instance.from(key);
        if (i != null) return "<Instance> (" + i.name() + ")";
        l.pushvalueRaw(key);
        String text = l.luaL_tolstring(-1);
        l.lua_pop(2);
        return "<" + RbxEnv.typeName(l, key) + "> (" + text + ")";
    }

    static final class Result {
        boolean done;
        String error;
        Object[] out = new Object[0];
    }

    static Result start(RbxEnv env, Object fn, Object[] args, LuaState caller) {
        LuaState worker = env.scheduler.newThread(env.currentScript());
        worker.pushvalueRaw(fn);
        for (Object a : args) worker.pushvalueRaw(Wire.lua(a));
        Result r = new Result();
        env.scheduler.onComplete(worker, (t, status) -> {
            r.done = true;
            if (status == Lua.LUA_OK) {
                int n = t.lua_gettop();
                Object[] out = new Object[n];
                try {
                    for (int i = 0; i < n; i++) {
                        pushCopy(t, t.luaA_toobject(i + 1), new IdentityHashMap<>());
                        out[i] = t.luaA_toobject(-1);
                    }
                    r.out = out;
                } catch (CopyError ex) {
                    r.error = ex.getMessage();
                }
            } else {
                Object o = t.lua_gettop() > 0 ? t.luaA_toobject(-1) : null;
                r.error = Output.describeError(t, o);
            }
            if (caller.status == Lua.LUA_YIELD) {
                if (status == Lua.LUA_OK && r.error == null) env.scheduler.resumeWith(caller, r.out);
                else env.scheduler.resumeError(caller, r.error == null ? "error" : r.error);
            }
        });
        env.scheduler.resume(worker, args.length);
        return r;
    }

    public static int invoke(RbxEnv env, Object fn, Object[] args, LuaState caller) {
        if (fn == null) {
            caller.luaL_error("OnInvoke is not set");
            return 0;
        }
        if (caller.lua_isyieldable() == 0) {
            caller.luaL_error("attempt to yield across metamethod/C-call boundary");
            return 0;
        }
        Result r = start(env, fn, args, caller);
        if (!r.done) return caller.lua_yield(0);
        if (r.error != null) {
            caller.lua_pushstring(r.error);
            caller.lua_error();
            return 0;
        }
        for (Object o : r.out) caller.pushvalueRaw(o);
        return r.out.length;
    }
}
