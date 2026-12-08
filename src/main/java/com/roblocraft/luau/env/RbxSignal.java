package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.function.Consumer;

public final class RbxSignal {
    public String cap;
    static final int SIGNAL_BYTES = 64;
    static final int CONNECTION_BYTES = 96;

    public final RbxEnv env;
    public final String name;
    final ArrayList<Connection> connections = new ArrayList<>();
    final ArrayList<LuaState> waiting = new ArrayList<>();
    Userdata ud;
    public Runnable onFirstConnect;

    public RbxSignal(RbxEnv env, String name) {
        this.env = env;
        this.name = name;
    }

    public static final class Connection {
        final RbxSignal signal;
        final Object fn;
        final boolean once;
        final Script owner;
        boolean connected = true;
        public boolean parallel;
        public Instance boundActor;
        Userdata ud;

        Connection(RbxSignal signal, Object fn, boolean once, Script owner) {
            this.signal = signal;
            this.fn = fn;
            this.once = once;
            this.owner = owner;
            if (owner != null) owner.connections.add(this);
        }

        public void disconnect() {
            if (!connected) return;
            connected = false;
            signal.connections.remove(this);
            signal.sizeChanged();
            if (owner != null) owner.connections.remove(this);
        }

        public boolean connected() {
            return connected;
        }

        Userdata userdata() {
            if (ud == null) {
                ud = new Userdata();
                ud.data = this;
                ud.tag = RbxEnv.TAG_CONNECTION;
                ud.metatable = signal.env.connectionMeta;
            }
            return ud;
        }
    }

    public Userdata userdata() {
        if (ud == null) {
            ud = new Userdata();
            ud.data = this;
            ud.tag = RbxEnv.TAG_SIGNAL;
            ud.metatable = env.signalMeta;
            ud.len = SIGNAL_BYTES + CONNECTION_BYTES * connections.size();
        }
        return ud;
    }

    void sizeChanged() {
        if (ud != null) ud.len = SIGNAL_BYTES + CONNECTION_BYTES * connections.size();
    }

    public boolean hasListeners() {
        return !connections.isEmpty() || !waiting.isEmpty();
    }

    public Connection connect(Object fn, boolean once) {
        return connect(fn, once, env.currentScript());
    }

    public Connection connect(Object fn, boolean once, Script owner) {
        LuaState running = env.currentThread();
        if (running != null) env.checkInstanceRoom(running);
        Connection c = new Connection(this, fn, once, owner);
        boolean first = connections.isEmpty();
        connections.add(c);
        sizeChanged();
        env.L.global.charge(CONNECTION_BYTES);
        if (first && onFirstConnect != null) onFirstConnect.run();
        return c;
    }

    public void addWaiter(LuaState thread) {
        waiting.add(thread);
    }

    public void fire(Object... rawArgs) {
        if (connections.isEmpty() && waiting.isEmpty()) return;
        Object[] args = new Object[rawArgs.length];
        for (int i = 0; i < rawArgs.length; i++) args[i] = rawArgs[i] instanceof Instance inst ? inst.userdata(env) : rawArgs[i];
        ArrayList<Connection> snapshot = new ArrayList<>(connections);
        ArrayList<LuaState> waiters = new ArrayList<>(waiting);
        waiting.clear();
        boolean deferred = env.deferredSignals(name);
        env.afterReplication(() -> deliver(snapshot, waiters, args, deferred));
    }

    void deliver(ArrayList<Connection> snapshot, ArrayList<LuaState> waiters, Object[] args, boolean deferred) {
        for (int i = snapshot.size() - 1; i >= 0; i--) {
            Connection c = snapshot.get(i);
            if (!c.connected) continue;
            if (c.once) c.disconnect();
            if (deferred) env.scheduler.deferCall(c, c.fn, args);
            else env.scheduler.spawnCall(c.owner, c.fn, args, c.parallel, c.boundActor);
        }
        for (LuaState t : waiters) {
            if (deferred) env.scheduler.deferResume(t, args);
            else env.scheduler.resumeWith(t, args);
        }
    }

    public void disconnectAll() {
        for (Connection c : new ArrayList<>(connections)) c.disconnect();
        waiting.clear();
    }

    void trace(Consumer<Object> marker) {
        if (!connections.isEmpty()) marker.accept(userdata());
        for (Connection c : connections) marker.accept(c.fn);
        for (LuaState t : waiting) marker.accept(t);
    }
}
