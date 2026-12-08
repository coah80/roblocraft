package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;

final class Globals {
    private Globals() {}

    static void open(RbxEnv env) {
        LuaState L = env.L;

        set(L, "print", l -> {
            env.output.print(join(l), env.scheduler.scriptOf(l));
            return 0;
        });
        set(L, "warn", l -> {
            env.output.warn(join(l), env.scheduler.scriptOf(l));
            return 0;
        });
        set(L, "printidentity", l -> {
            String prefix = l.lua_isnoneornil(1) ? "Current identity is" : l.luaL_checkstring(1);
            env.output.print(prefix + " 2", env.scheduler.scriptOf(l));
            return 0;
        });
        set(L, "tick", l -> {
            java.time.Instant now = java.time.Instant.now();
            l.lua_pushnumber(now.getEpochSecond() + now.getNano() / 1e9);
            return 1;
        });
        set(L, "time", l -> {
            l.lua_pushnumber(env.scheduler.gameTime());
            return 1;
        });
        for (String name : new String[] {"elapsedTime", "ElapsedTime"}) set(L, name, l -> {
            l.lua_pushnumber(env.elapsedTime());
            return 1;
        });
        for (String name : new String[] {"wait", "Wait"}) set(L, name, l -> {
            double t = l.lua_tonumber(1);
            requireYieldable(l, "wait");
            return env.scheduler.waitTask(l, t, Scheduler.WAIT_LEGACY);
        });
        for (String name : new String[] {"delay", "Delay"}) set(L, name, l -> {
            if (l.lua_gettop() < 2) {
                l.luaL_errorPlain("delay function requires 2 arguments");
                return 0;
            }
            double t = l.lua_tonumber(1);
            if (l.lua_type(2) != Lua.LUA_TFUNCTION) return 0;
            Object fn = l.luaA_toobject(2);
            LuaState T = env.scheduler.inheritThread(env.scheduler.scriptOf(l));
            env.scheduler.delayCall(Math.max(t, Scheduler.LEGACY_MIN_WAIT), T, fn, new Object[0], Scheduler.WAIT_LEGACY_CALL);
            return 0;
        });
        for (String name : new String[] {"spawn", "Spawn"}) set(L, name, l -> {
            if (l.lua_type(1) != Lua.LUA_TFUNCTION) return 0;
            Object fn = l.luaA_toobject(1);
            LuaState T = env.scheduler.inheritThread(env.scheduler.scriptOf(l));
            env.scheduler.delayCall(Scheduler.LEGACY_MIN_WAIT, T, fn, new Object[0], Scheduler.WAIT_LEGACY_CALL);
            return 0;
        });
        L.lua_pushcclosurek(l -> {
            Object o = l.luaA_toobject(1);
            if (o instanceof Double id) return env.modules.requireAsset(l, id);
            Instance i = o instanceof String path ? env.modules.resolvePath(l, path) : Instance.from(o);
            if (!(i instanceof Script s) || !s.module) {
                l.luaL_errorPlain("Attempted to call require with invalid argument(s).");
                return 0;
            }
            env.enterCall(l);
            try {
                return env.modules.require(l, s);
            } finally {
                env.leaveCall();
            }
        }, "require", 0, (l, status) -> {
            boolean asset = env.modules.assetWaiting.remove(l) != null;
            if (status != Lua.LUA_OK) l.lua_error();
            if (!asset) return 1;
            Script module = (Script) Instance.from(l.luaA_toobject(-1));
            env.enterCall(l);
            try {
                return env.modules.require(l, module);
            } finally {
                env.leaveCall();
            }
        });
        L.lua_setglobal("require");
        set(L, "loadstring", l -> {
            if (!env.loadStringEnabled) {
                l.luaL_errorPlain("loadstring() is not available");
                return 0;
            }
            String src = l.luaL_checkstring(1);
            String chunk = l.luaL_optstring(2, src);
            byte[] bc = env.compile(src);
            if (l.luau_load(chunk, bc, 0) == 0) {
                l.lua_setsafeenv(Lua.LUA_ENVIRONINDEX, false);
                return 1;
            }
            l.lua_pushnil();
            l.lua_insert(-2);
            return 2;
        });
        set(L, "collectgarbage", l -> {
            if (l.lua_type(1) == Lua.LUA_TNONE) {
                l.luaL_error("missing argument #1 to 'collectgarbage' (string expected)");
                return 0;
            }
            String opt = l.luaL_checkstring(1);
            if (!opt.equals("count")) {
                l.luaL_error("collectgarbage must be called with 'count'; use gcinfo() instead");
                return 0;
            }
            l.lua_pushnumber(l.lua_gc(Lua.LUA_GCCOUNT, 0) + l.lua_gc(Lua.LUA_GCCOUNTB, 0) / 1024.0);
            return 1;
        });
        for (String name : new String[] {"version", "Version"}) set(L, name, l -> {
            l.lua_pushstring("0.745.0.7451137");
            return 1;
        });
        for (String name : new String[] {"settings", "PluginManager", "DebuggerManager"}) set(L, name, l -> {
            l.luaL_errorPlain("The current thread cannot call '%s' (lacking capability Plugin)", name);
            return 0;
        });
        for (String name : new String[] {"stats", "Stats"}) set(L, name, l -> {
            l.pushvalueRaw(env.game.service("Stats").userdata(env));
            return 1;
        });
        L.lua_getglobal("pcall");
        L.lua_setglobal("ypcall");
        L.lua_getglobal("debug");
        L.lua_pushcfunction(l -> {
            l.lua_pushstring(memoryCategory(env, l));
            return 1;
        }, "getmemorycategory");
        L.lua_setfield(-2, "getmemorycategory");
        L.lua_pushcfunction(l -> {
            if (l.lua_isnone(1)) l.luaL_error("missing argument #1 to 'setmemorycategory' (string expected)");
            String next = l.luaL_checkstring(1);
            l.lua_pushstring(memoryCategory(env, l));
            MEMORY_CATEGORY.put(l, next);
            return 1;
        }, "setmemorycategory");
        L.lua_setfield(-2, "setmemorycategory");
        L.lua_pushcfunction(l -> {
            MEMORY_CATEGORY.remove(l);
            return 0;
        }, "resetmemorycategory");
        L.lua_setfield(-2, "resetmemorycategory");
        for (String name : new String[] {"dumpcodesize", "dumpheap", "loadmodule"}) {
            L.lua_pushcfunction(l -> 0, name);
            L.lua_setfield(-2, name);
        }
        L.lua_pop(1);
        L.lua_getglobal("utf8");
        L.lua_pushcfunction(Globals::graphemes, "graphemes");
        L.lua_setfield(-2, "graphemes");
        L.lua_pop(1);
        set(L, "UserSettings", l -> {
            Instance settings = PlatformServices.userSettings(env);
            if (settings == null) l.lua_pushnil();
            else l.pushvalueRaw(settings.userdata(env));
            return 1;
        });

        L.lua_newtable();
        L.lua_setglobal("shared");
        L.lua_newtable();
        L.lua_setglobal("_G");

        L.pushvalueRaw(env.game.userdata(env));
        L.lua_setglobal("game");
        L.pushvalueRaw(env.game.userdata(env));
        L.lua_setglobal("Game");
        L.pushvalueRaw(env.game.workspace.userdata(env));
        L.lua_setglobal("workspace");
        L.pushvalueRaw(env.game.workspace.userdata(env));
        L.lua_setglobal("Workspace");

        TaskLib.open(env);
    }

    static int graphemes(LuaState l) {
        String bytes = l.luaL_checkstring(1);
        int size = bytes.length();
        int from = l.luaL_optinteger(2, 1), to = l.luaL_optinteger(3, size);
        if (from < 0) from = Math.max(size + from + 1, 1);
        if (to < 0) to = size + to + 1;
        to = Math.min(to, size);
        ArrayList<int[]> spans = new ArrayList<>();
        if (from <= to) {
            byte[] raw = new byte[to - from + 1];
            for (int i = 0; i < raw.length; i++) raw[i] = (byte) bytes.charAt(from - 1 + i);
            String text = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
            java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT);
            it.setText(text);
            int start = it.first(), offset = from;
            for (int end = it.next(); end != java.text.BreakIterator.DONE; start = end, end = it.next()) {
                int width = text.substring(start, end).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                spans.add(new int[] {offset, offset + width - 1});
                offset += width;
            }
        }
        int[] at = {0};
        l.lua_pushcfunction(next -> {
            if (at[0] >= spans.size()) return 0;
            int[] span = spans.get(at[0]++);
            next.lua_pushinteger(span[0]);
            next.lua_pushinteger(span[1]);
            return 2;
        }, "graphemes");
        return 1;
    }

    static void requireYieldable(LuaState l, String fn) {
        if (l.lua_isyieldable() == 0) l.luaL_error("attempt to yield across metamethod/C-call boundary");
    }

    static String join(LuaState l) {
        int n = l.lua_gettop();
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= n; i++) {
            if (i > 1) sb.append(' ');
            sb.append(l.luaL_tolstring(i));
            l.lua_pop(1);
        }
        return sb.toString();
    }

    static void set(LuaState L, String name, LuaCFunction f) {
        L.lua_pushcfunction(f, name);
        L.lua_setglobal(name);
    }

    private static final java.util.Map<com.roblocraft.luau.vm.LuaState, String> MEMORY_CATEGORY = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static String memoryCategory(RbxEnv env, com.roblocraft.luau.vm.LuaState l) {
        String set = MEMORY_CATEGORY.get(l);
        if (set != null) return set;
        Script s = env.scheduler.scriptOf(l);
        return s == null ? "" : s.name();
    }
}
