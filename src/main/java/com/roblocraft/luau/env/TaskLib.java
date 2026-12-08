package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;

final class TaskLib {
    private TaskLib() {}

    static Object[] rest(LuaState l, int from) {
        int n = Math.max(0, l.lua_gettop() - from + 1);
        Object[] out = new Object[n];
        for (int i = 0; i < n; i++) out[i] = l.luaA_toobject(from + i);
        return out;
    }

    static void open(RbxEnv env) {
        LuaState L = env.L;
        L.lua_newtable();

        reg(L, "wait", l -> {
            double t = l.luaL_optnumber(1, 0);
            Globals.requireYieldable(l, "wait");
            return env.scheduler.waitTask(l, t, Scheduler.WAIT_TASK);
        });
        reg(L, "spawn", l -> {
            int t = l.lua_type(1);
            if (t != Lua.LUA_TFUNCTION && t != Lua.LUA_TTHREAD) {
                l.luaL_error("invalid argument #1 to 'spawn' (function or thread expected)");
                return 0;
            }
            Object[] args = rest(l, 2);
            if (t == Lua.LUA_TTHREAD) {
                LuaState co = l.lua_tothread(1);
                env.scheduler.cancelWait(co);
                if (Scheduler.resumable(co)) {
                    for (Object a : args) co.pushvalueRaw(a);
                    env.scheduler.resume(co, args.length);
                }
                l.pushvalueRaw(co);
                return 1;
            }
            LuaState co = env.scheduler.spawnCall(l.luaA_toobject(1), args);
            l.pushvalueRaw(co);
            return 1;
        });
        reg(L, "defer", l -> {
            int t = l.lua_type(1);
            if (t != Lua.LUA_TFUNCTION && t != Lua.LUA_TTHREAD) {
                l.luaL_error("invalid argument #1 to 'defer' (function or thread expected)");
                return 0;
            }
            Object[] args = rest(l, 2);
            if (t == Lua.LUA_TTHREAD) {
                LuaState co = l.lua_tothread(1);
                env.scheduler.cancelWait(co);
                env.scheduler.deferResume(co, args);
                l.pushvalueRaw(co);
                return 1;
            }
            l.pushvalueRaw(env.scheduler.deferFunction(l.luaA_toobject(1), args));
            return 1;
        });
        reg(L, "delay", l -> {
            double d = l.luaL_optnumber(1, 0);
            int t = l.lua_type(2);
            if (t != Lua.LUA_TFUNCTION && t != Lua.LUA_TTHREAD) {
                l.luaL_error("invalid argument #2 to 'delay' (function or thread expected)");
                return 0;
            }
            Object[] args = rest(l, 3);
            if (t == Lua.LUA_TTHREAD) {
                LuaState co = l.lua_tothread(2);
                env.scheduler.cancelWait(co);
                env.scheduler.delayCall(d, co, co, args);
                l.pushvalueRaw(co);
                return 1;
            }
            LuaState T = env.scheduler.inheritThread(env.scheduler.scriptOf(l));
            env.scheduler.delayCall(d, T, l.luaA_toobject(2), args);
            l.pushvalueRaw(T);
            return 1;
        });
        reg(L, "cancel", l -> {
            if (l.lua_type(1) == Lua.LUA_TNONE) {
                l.luaL_error("missing argument #1 to 'cancel' (thread expected)");
                return 0;
            }
            LuaState co = l.lua_tothread(1);
            if (co == null) {
                l.luaL_error("invalid argument #1 to 'cancel' (thread expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(1)));
                return 0;
            }
            int running = l.lua_costatus(co);
            if (running == Lua.LUA_CORUN || running == Lua.LUA_CONOR) {
                l.luaL_errorPlain("cannot cancel thread");
                return 0;
            }
            env.scheduler.cancel(co);
            return 0;
        });
        reg(L, "synchronize", l -> ParallelLuau.synchronize(env, l));
        reg(L, "desynchronize", l -> ParallelLuau.desynchronize(env, l));

        LuaTable t = (LuaTable) L.luaA_toobject(-1);
        L.lua_setglobal("task");
    }

    static void reg(LuaState L, String name, com.roblocraft.luau.vm.LuaCFunction f) {
        L.lua_pushcfunction(f, name);
        L.lua_setfield(-2, name);
    }
}
