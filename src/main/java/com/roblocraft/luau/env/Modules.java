package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;
import java.util.IdentityHashMap;

final class Modules {
    static final int LOADING = 1, LOADED = 2, FAILED = 3;

    final RbxEnv env;
    final IdentityHashMap<Script, State> states = new IdentityHashMap<>();
    final IdentityHashMap<LuaState, Script> waitingFor = new IdentityHashMap<>();
    final java.util.HashMap<Long, Asset> assets = new java.util.HashMap<>();
    final IdentityHashMap<LuaState, Asset> assetWaiting = new IdentityHashMap<>();

    Modules(RbxEnv env) {
        this.env = env;
    }

    static final class State {
        int status;
        Object value;
        LuaState loader;
        Script requirer;
        Instance actor;
        final ArrayList<LuaState> waiters = new ArrayList<>();
    }

    static final class Asset {
        Script module;
        Instance container;
        String error;
        final ArrayList<LuaState> waiters = new ArrayList<>();
    }

    static String downloadError(long id) {
        return "Downloading asset failed for asset id " + id + ".  Is the asset id correct and is the asset type \"Model\"?";
    }

    Instance moduleActor(Script module) {
        State st = states.get(module);
        return st == null ? null : st.actor;
    }

    int requireAsset(LuaState L, double value) {
        if (ParallelLuau.isParallel(L)) {
            L.luaL_errorPlain("require can not be used during the parallel phase");
            return 0;
        }
        long id = Math.round(value);
        if (!Double.isFinite(value) || id <= 0) {
            L.luaL_errorPlain("Attempted to call require with invalid argument(s).");
            return 0;
        }
        if (env.client) {
            L.luaL_errorPlain("require(assetId) cannot be called from a client.  assetId = %lld", id);
            return 0;
        }
        if (!env.assetRequireEnabled) {
            L.luaL_errorPlain("Unable to require asset ids in this server");
            return 0;
        }
        Asset asset = assets.get(id);
        if (asset != null && asset.error != null) {
            L.luaL_errorPlain("%s", asset.error);
            return 0;
        }
        if (asset != null && asset.module != null) return require(L, asset.module);
        Globals.requireYieldable(L, "require");
        if (asset == null) {
            if (assets.size() >= Inserts.MAX_ASSETS) {
                L.luaL_errorPlain("%s", downloadError(id));
                return 0;
            }
            asset = new Asset();
            assets.put(id, asset);
            Asset pending = asset;
            if (!Inserts.request(env, id, loaded -> assetLoaded(id, pending, loaded))) {
                assets.remove(id);
                L.luaL_errorPlain("%s", downloadError(id));
                return 0;
            }
        }
        asset.waiters.add(L);
        assetWaiting.put(L, asset);
        return L.lua_yield(0);
    }

    void assetLoaded(long id, Asset asset, Inserts.Loaded loaded) {
        if (loaded == null) {
            assetFailed(asset, downloadError(id));
            return;
        }
        Inserts.realize(env, loaded, job -> {
            Instance main = job.container.findFirstChild("MainModule", false);
            if (!(main instanceof Script script) || !script.module) {
                job.container.destroy();
                assetFailed(asset, "Unable to find module for asset id " + id + ".  Does the asset have a ModuleScript named \"MainModule\"?");
                return;
            }
            asset.container = job.container;
            asset.module = script;
            ArrayList<LuaState> waiters = new ArrayList<>(asset.waiters);
            asset.waiters.clear();
            for (LuaState waiter : waiters) {
                if (env.scheduler.threads.containsKey(waiter)) env.scheduler.resumeWith(waiter, new Object[] {script.userdata(env)});
                else assetWaiting.remove(waiter);
            }
        }, reason -> assetFailed(asset, downloadError(id)));
    }

    void assetFailed(Asset asset, String error) {
        asset.error = error;
        ArrayList<LuaState> waiters = new ArrayList<>(asset.waiters);
        asset.waiters.clear();
        for (LuaState waiter : waiters) {
            assetWaiting.remove(waiter);
            if (env.scheduler.threads.containsKey(waiter)) env.scheduler.resumeError(waiter, error);
        }
    }

    void collectRoots(java.util.Collection<Object> out) {
        for (Asset asset : assets.values()) {
            if (asset.container != null) out.add(asset.container.userdata(env));
            out.addAll(asset.waiters);
        }
        for (State s : states.values()) {
            if (s.value != null) out.add(s.value);
            if (s.loader != null) out.add(s.loader);
            out.addAll(s.waiters);
        }
    }

    private boolean cycle(Script requested, LuaState requester) {
        Script cur = requested;
        IdentityHashMap<Script, Boolean> seen = new IdentityHashMap<>();
        while (cur != null && seen.put(cur, Boolean.TRUE) == null) {
            State st = states.get(cur);
            if (st == null || st.status != LOADING || st.loader == null) return false;
            if (st.loader == requester) return true;
            cur = waitingFor.get(st.loader);
        }
        return false;
    }

    Script resolvePath(LuaState L, String path) {
        Script from = caller(L);
        Instance base;
        String rest;
        if (path.startsWith("./")) {
            base = from == null ? null : from.parent;
            rest = path.substring(2);
        } else if (path.startsWith("../")) {
            base = from == null || from.parent == null ? null : from.parent.parent;
            rest = path.substring(3);
        } else if (path.startsWith("@")) {
            int slash = path.indexOf('/');
            String alias = slash < 0 ? path.substring(1) : path.substring(1, slash);
            rest = slash < 0 ? "" : path.substring(slash + 1);
            if (alias.equals("self")) base = from;
            else if (alias.equals("game")) base = env.game;
            else {
                L.luaL_errorPlain("error requiring \"%s\": @%s is not a valid alias", path, alias);
                return null;
            }
        } else {
            L.luaL_errorPlain("error requiring \"%s\": require path must start with a valid prefix: ./, ../, or @", path);
            return null;
        }
        for (String part : rest.split("/", -1)) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (base == null || base.parent == null) L.luaL_errorPlain("error requiring \"%s\": could not get parent of component \"..\"", path);
                base = base.parent;
                continue;
            }
            Instance child = base == null ? null : base.findFirstChild(part, false);
            if (child == null) L.luaL_errorPlain("error requiring \"%s\": could not resolve child component \"%s\"", path, part);
            base = child;
        }
        if (base instanceof Script s && s.module) return s;
        if (base != null && base.findFirstChild("init", false) instanceof Script init && init.module)
            L.luaL_errorPlain("Unable to require module from given path '%s': implicitly requiring a child ModuleScript named 'init' is no longer supported. Either require '%s/init' directly or convert the instance located at '%s' to a ModuleScript and use the '@self' alias to access its children.", path, path, path);
        L.luaL_errorPlain("Unable to require module from given path '%s'", path);
        return null;
    }

    Script caller(LuaState L) {
        com.roblocraft.luau.vm.LuaDebug ar = new com.roblocraft.luau.vm.LuaDebug();
        for (int level = 1; L.lua_getinfo(level, "f", ar) != 0; level++) {
            Object f = L.luaA_toobject(-1);
            L.lua_pop(1);
            if (f instanceof com.roblocraft.luau.vm.Closure c && !c.isC && c.env != null)
                return c.env.getstr("script") instanceof com.roblocraft.luau.vm.Userdata u && u.data instanceof Script s ? s : null;
        }
        return env.scheduler.scriptOf(L);
    }

    int require(LuaState L, Script module) {
        if (ParallelLuau.isParallel(L)) {
            L.luaL_errorPlain("require can not be used during the parallel phase");
            return 0;
        }
        State st = states.get(module);
        if (st != null) {
            switch (st.status) {
                case LOADED -> {
                    L.pushvalueRaw(st.value);
                    return 1;
                }
                case FAILED -> {
                    L.luaL_errorPlain("Requested module experienced an error while loading");
                    return 0;
                }
                default -> {
                    if (st.loader == L || cycle(module, L)) {
                        L.luaL_errorPlain("Requested module was required recursively");
                        return 0;
                    }
                    if (L.lua_isyieldable() == 0) {
                        L.luaL_errorPlain("attempt to yield across metamethod/C-call boundary");
                        return 0;
                    }
                    st.waiters.add(L);
                    waitingFor.put(L, module);
                    return L.lua_yield(0);
                }
            }
        }
        Object nativeValue = DefaultPlayerModule.value(env, module);
        if (nativeValue != null) {
            st = new State(); st.status = LOADED; st.value = nativeValue; states.put(module, st);
            L.pushvalueRaw(nativeValue);
            return 1;
        }
        st = new State();
        st.status = LOADING;
        st.requirer = env.scheduler.scriptOf(L);
        st.actor = ParallelLuau.threadActor(env, L);
        if (st.actor == null) st.actor = ParallelLuau.ancestorActor(st.requirer);
        states.put(module, st);
        LuaState M = env.loadChunk(module.source, "=" + module.fullName(), module);
        if (M == null) {
            st.status = FAILED;
            L.luaL_errorPlain("Requested module experienced an error while loading");
            return 0;
        }
        st.loader = M;
        env.scheduler.completion.put(M, (thread, status) -> finish(module, thread, status));
        waitingFor.put(L, module);
        try {
            env.scheduler.resume(M, 0);
        } finally {
            waitingFor.remove(L);
        }
        if (st.status == LOADED) {
            L.pushvalueRaw(st.value);
            return 1;
        }
        if (st.status == FAILED) {
            L.luaL_errorPlain(st.value instanceof String s ? s : "Requested module experienced an error while loading");
            return 0;
        }
        if (L.lua_isyieldable() == 0) {
            L.luaL_errorPlain("attempt to yield across metamethod/C-call boundary");
            return 0;
        }
        st.waiters.add(L);
        waitingFor.put(L, module);
        return L.lua_yield(0);
    }

    void finish(Script module, LuaState M, int status) {
        State st = states.get(module);
        if (st == null) return;
        st.loader = null;
        if (status == Lua.LUA_OK) {
            if (M.lua_gettop() != 1) {
                st.status = FAILED;
                st.value = "Module code did not return exactly one value";
                env.output.error("Module code did not return exactly one value", module);
            } else {
                st.status = LOADED;
                st.value = M.luaA_toobject(-1);
            }
        } else {
            st.status = FAILED;
            st.value = "Requested module experienced an error while loading";
        }
        ArrayList<LuaState> waiters = new ArrayList<>(st.waiters);
        st.waiters.clear();
        for (LuaState w : waiters) {
            waitingFor.remove(w);
            if (w.status != Lua.LUA_YIELD) continue;
            if (st.status == LOADED) {
                env.scheduler.resumeWith(w, new Object[] {st.value});
            } else {
                env.scheduler.resumeError(w, (String) st.value);
            }
        }
    }
}
