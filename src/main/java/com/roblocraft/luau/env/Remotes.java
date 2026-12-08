package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;

public final class Remotes {
    private Remotes() {}

    public static void register(RbxEnv env, ClassDesc inst) {
        ClassDesc base = env.register(new ClassDesc("BaseRemoteEvent", inst, false, false, null));
        remote(env, base, "RemoteEvent", false, false);
        remote(env, base, "UnreliableRemoteEvent", true, false);
        remote(env, inst, "RemoteFunction", false, true);
    }

    static void remote(RbxEnv env, ClassDesc inst, String name, boolean unreliable, boolean function) {
        ClassDesc c = env.register(new ClassDesc(name, inst, true, false, e -> new Remote(e, e.cls(name), unreliable, function)));
        if (!function) {
            c.event("OnServerEvent", s -> s.event("OnServerEvent")).event("OnClientEvent", s -> s.event("OnClientEvent"));
            c.method("FireServer", (e, s, a) -> {
                if (s.inDataModel() && !e.client) throw a.fail("FireServer can only be called from the client");
                send(e, (Remote) s, null, read(a), false);
                return 0;
            }).method("FireClient", (e, s, a) -> {
                if (a.get(1) != null && Instance.from(a.get(1)) == null) throw a.fail("Unable to cast value to Object");
                if (!s.inDataModel()) {
                    send(e, (Remote) s, null, rest(a, 1), false);
                    return 0;
                }
                if (e.client) throw a.fail("FireClient can only be called from the server");
                if (a.count() < 1) throw a.fail("Argument 1 missing or nil");
                if (!(Instance.from(a.get(1)) instanceof Player player)) throw a.fail("FireClient: player argument must be a Player object");
                send(e, (Remote) s, player, rest(a, 1), false);
                return 0;
            }).method("FireAllClients", (e, s, a) -> {
                if (s.inDataModel() && e.client) throw a.fail("FireAllClients can only be called from the server");
                send(e, (Remote) s, null, read(a), true);
                return 0;
            });
        } else {
            c.members.put("OnServerInvoke", callback("OnServerInvoke", true));
            c.members.put("OnClientInvoke", callback("OnClientInvoke", false));
            c.yielding("InvokeServer", (e, s, a) -> {
                if (s.inDataModel() && !e.client) throw a.fail("InvokeServer can only be called from the client");
                return invokeOut(e, (Remote) s, null, read(a), a.L);
            }).yielding("InvokeClient", (e, s, a) -> {
                if (e.client) throw a.fail("InvokeClient can only be called from the server");
                if (a.get(1) == null) throw a.fail("Argument 1 missing or nil");
                if (Instance.from(a.get(1)) == null) throw a.fail("Unable to cast value to Object");
                if (!(Instance.from(a.get(1)) instanceof Player player)) throw a.fail("Argument 1 is invalid: expected 'Player' instance type");
                return invokeOut(e, (Remote) s, player, rest(a, 1), a.L);
            });
        }
    }

    static ClassDesc.Property callback(String name, boolean server) {
        return new ClassDesc.Property(name, "Function", (e, s) -> {
            throw e.error("%s is a callback member of RemoteFunction; you can only set the callback value, get is not available", name);
        }, (e, s, v) -> {
            Remote r = (Remote) s;
            if (server) r.serverInvoke = v;
            else r.clientInvoke = v;
            flush(e, r, server);
        }, (e, p, v) -> v instanceof com.roblocraft.luau.vm.Closure ? v : null, true, false);
    }

    static Object[] read(Args a) {
        Object[] args = new Object[a.count()];
        for (int i = 0; i < args.length; i++) args[i] = a.get(i + 1);
        return args;
    }

    static Object[] rest(Args a, int skip) {
        int n = Math.max(0, a.count() - skip);
        Object[] args = new Object[n];
        for (int i = 0; i < n; i++) args[i] = a.get(i + 1 + skip);
        return args;
    }

    static void send(RbxEnv env, Remote remote, Player player, Object[] args, boolean all) {
        byte[] body;
        try {
            body = pack(env, args, remote.unreliable ? 900 : 262144);
        } catch (com.roblocraft.luau.vm.LuaException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            env.output.warn(remote.unreliable ? "UnreliableRemoteEvent packet exceeds 900 bytes and was dropped" : "Remote call exceeds 256KB and was dropped", env.currentScript());
            return;
        }
        if (env.net == null || remote.netId == 0) return;
        env.net.fire(remote, player, all, body, remote.unreliable);
    }

    static int invokeOut(RbxEnv env, Remote remote, Player player, Object[] args, LuaState caller) {
        if (caller.lua_isyieldable() == 0) throw env.error("attempt to yield across metamethod/C-call boundary");
        if (env.invokeWaits.size() >= 128) throw env.error("Remote function timed out");
        byte[] body;
        try {
            body = pack(env, args, 262144);
        } catch (com.roblocraft.luau.vm.LuaException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw env.error("Remote call exceeds 256KB and was dropped");
        }
        if (remote.netId == 0) return caller.lua_yield(0);
        int id = ++env.invokeSeq;
        env.invokeWaits.put(id, caller);
        env.invokeRemotes.put(id, remote.netId);
        if (player != null) env.invokePlayers.put(id, player);
        if (env.net != null) env.net.invoke(remote, player, id, body);
        return caller.lua_yield(0);
    }

    public static byte[] pack(RbxEnv env, Object[] args) {
        return pack(env, args, 262144);
    }

    public static byte[] pack(RbxEnv env, Object[] args, int limit) {
        Wire.Buf b = new Wire.Buf();
        b.limit = limit;
        Wire.writeArgs(b, env, args);
        return b.bytes();
    }

    public static void deliver(RbxEnv env, Player sender, int remoteId, int mode, int id, boolean error, byte[] body) {
        Instance inst = env.byNet.get(remoteId);
        if (!(inst instanceof Remote remote) || remote.destroyed()) return;
        Object[] args;
        try {
            args = Wire.readArgs(new Wire.In(body), env);
        } catch (RuntimeException ex) {
            if (mode == 2) answer(env, sender, remote, id, true, new Object[] {"Remote argument decode failed"});
            return;
        }
        if (!env.client) scrub(env, sender, args);
        try {
            if (mode == 0 || mode == 1) {
                if (env.client) remote.event("OnClientEvent").fire(luaArgs(args));
                else remote.event("OnServerEvent").fire(prepend(sender, luaArgs(args)));
            } else if (mode == 2) {
                Object fn = env.client ? remote.clientInvoke : remote.serverInvoke;
                if (fn == null) {
                    if (!reserve(env, remote, body.length)) {
                        answer(env, sender, remote, id, true, new Object[] {"Remote function timed out"});
                        return;
                    }
                    remote.waits.add(new Remote.Wait(id, sender, args, null, Double.POSITIVE_INFINITY, body.length));
                    return;
                }
                run(env, remote, sender, id, fn, env.client ? args : prepend(sender, args));
            } else if (mode == 3) {
                Integer expectRemote = env.invokeRemotes.get(id);
                if (expectRemote == null || expectRemote != remoteId) return;
                if (!env.client) {
                    Player expect = env.invokePlayers.get(id);
                    if (expect == null || sender != expect) return;
                }
                LuaState t = env.invokeWaits.remove(id);
                env.invokePlayers.remove(id);
                env.invokeRemotes.remove(id);
                if (t == null || t.status != Lua.LUA_YIELD) return;
                if (error) {
                    Object msg = args.length == 0 || args[0] == null ? "error" : String.valueOf(unwrap(args[0]));
                    env.scheduler.resumeError(t, String.valueOf(msg));
                } else env.scheduler.resumeWith(t, luaArgs(args));
            }
        } finally {
            Wire.unpin(env, args);
        }
    }

    static void flush(RbxEnv env, Remote remote, boolean server) {
        if (env.client == server) return;
        Object fn = server ? remote.serverInvoke : remote.clientInvoke;
        if (fn == null) return;
        for (Remote.Wait w : new ArrayList<>(remote.waits)) {
            if (w.done || w.thread != null) continue;
            w.done = true;
            remote.waits.remove(w);
            release(env, w.bytes);
            Object[] args = env.client ? w.args : prepend(w.player, w.args);
            run(env, remote, w.player, w.id, fn, args);
        }
    }

    static void run(RbxEnv env, Remote remote, Player player, int id, Object fn, Object[] args) {
        LuaState worker = env.scheduler.newThread(null);
        worker.pushvalueRaw(fn);
        Object[] lua = luaArgs(args);
        for (Object a : lua) worker.pushvalueRaw(a);
        env.scheduler.onComplete(worker, (t, status) -> {
            if (status == Lua.LUA_OK) {
                int n = t.lua_gettop();
                Object[] out = new Object[n];
                for (int i = 0; i < n; i++) out[i] = t.luaA_toobject(i + 1);
                answer(env, player, remote, id, false, out);
            } else {
                Object o = t.lua_gettop() > 0 ? t.luaA_toobject(-1) : null;
                answer(env, player, remote, id, true, new Object[] {Output.describeError(t, o)});
            }
        });
        env.scheduler.resume(worker, lua.length);
    }

    static void answer(RbxEnv env, Player player, Remote remote, int id, boolean error, Object[] args) {
        if (env.net == null) return;
        byte[] body;
        try {
            body = pack(env, args);
        } catch (com.roblocraft.luau.vm.LuaException ex) {
            body = pack(env, new Object[] {"tables cannot be cyclic"});
            error = true;
        } catch (IllegalArgumentException ex) {
            env.output.warn("Remote call exceeds 256KB and was dropped", env.currentScript());
            return;
        }
        env.net.result(remote, player, id, error, body);
    }

    public static void failPlayer(RbxEnv env, Player player) {
        for (var e : new ArrayList<>(env.invokePlayers.entrySet())) {
            if (e.getValue() != player) continue;
            LuaState t = env.invokeWaits.remove(e.getKey());
            env.invokePlayers.remove(e.getKey());
            env.invokeRemotes.remove(e.getKey());
            if (t != null && t.status == Lua.LUA_YIELD) env.scheduler.resumeError(t, "Player " + player.name + " disconnected");
        }
        ArrayList<Instance> all = new ArrayList<>();
        env.game.descendants(all);
        for (Instance i : all) {
            if (!(i instanceof Remote r)) continue;
            for (Remote.Wait w : new ArrayList<>(r.waits)) {
                if (w.player == player && !w.done) {
                    w.done = true;
                    r.waits.remove(w);
                    release(env, w.bytes);
                    answer(env, player, r, w.id, true, new Object[] {"Player " + player.name + " disconnected"});
                }
            }
        }
    }

    public static void failRemote(RbxEnv env, Remote remote) {
        for (Remote.Wait w : new ArrayList<>(remote.waits)) {
            if (w.done) continue;
            w.done = true;
            release(env, w.bytes);
            answer(env, w.player, remote, w.id, true, new Object[] {"Remote function timed out"});
        }
        remote.waits.clear();
        if (remote.netId == 0) return;
        for (var e : new ArrayList<>(env.invokeRemotes.entrySet())) {
            if (e.getValue() != remote.netId) continue;
            LuaState t = env.invokeWaits.remove(e.getKey());
            env.invokePlayers.remove(e.getKey());
            env.invokeRemotes.remove(e.getKey());
            if (t != null && t.status == com.roblocraft.luau.vm.Lua.LUA_YIELD) env.scheduler.resumeError(t, "Remote function timed out");
        }
    }

    static boolean reserve(RbxEnv env, Remote remote, int bytes) {
        if (remote.waits.size() >= 32 || env.remoteWaitCount >= 128 || env.remoteWaitBytes + bytes > 1_000_000) return false;
        env.remoteWaitCount++;
        env.remoteWaitBytes += Math.max(0, bytes);
        return true;
    }

    static void release(RbxEnv env, int bytes) {
        env.remoteWaitCount = Math.max(0, env.remoteWaitCount - 1);
        env.remoteWaitBytes = Math.max(0, env.remoteWaitBytes - Math.max(0, bytes));
    }

    static void scrub(RbxEnv env, Player viewer, Object[] args) {
        if (viewer == null) return;
        for (int i = 0; i < args.length; i++) args[i] = scrubValue(env, viewer, args[i]);
    }

    static Object scrubValue(RbxEnv env, Player viewer, Object v) {
        Object raw = v instanceof com.roblocraft.luau.vm.Userdata u ? u.data : v;
        if (raw instanceof Instance i) return Snap.visible(i, viewer) ? v : null;
        if (!(raw instanceof com.roblocraft.luau.vm.LuaTable t)) return v;
        int n = 0;
        while (n < Wire.MAX_ENTRIES && t.getnum(n + 1) != null) n++;
        if (n > 0) {
            for (int i = 1; i <= n; i++) {
                Object next = scrubValue(env, viewer, t.getnum(i));
                if (next != t.getnum(i)) t.setnum(env.L, i, next);
            }
            return v;
        }
        ArrayList<Object> keys = new ArrayList<>();
        ArrayList<Object> vals = new ArrayList<>();
        Object[] kv = new Object[2];
        for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
            keys.add(kv[0]);
            vals.add(kv[1]);
        }
        for (int i = 0; i < keys.size(); i++) {
            Object next = scrubValue(env, viewer, vals.get(i));
            if (next != vals.get(i)) t.set(env.L, keys.get(i), next);
        }
        return v;
    }

    static Object unwrap(Object v) {
        if (v instanceof com.roblocraft.luau.vm.Userdata u && u.data instanceof String s) return s;
        if (v instanceof RbxEnumItem) return v;
        return v;
    }

    static Object[] luaArgs(Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) out[i] = Wire.lua(args[i]);
        return out;
    }

    static Object[] prepend(Player player, Object[] args) {
        Object[] out = new Object[args.length + 1];
        out[0] = player == null ? null : player.userdata(player.env);
        for (int i = 0; i < args.length; i++) out[i + 1] = args[i];
        return out;
    }
}
