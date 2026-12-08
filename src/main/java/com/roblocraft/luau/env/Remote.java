package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;
import java.util.function.Consumer;

public final class Remote extends Instance {
    public final boolean unreliable;
    public final boolean function;
    public Object serverInvoke;
    public Object clientInvoke;
    public final ArrayList<Wait> waits = new ArrayList<>();

    public static final class Wait {
        public final int id;
        public final Player player;
        public final Object[] args;
        public final LuaState thread;
        public final double deadline;
        public final int bytes;
        public boolean done;

        public Wait(int id, Player player, Object[] args, LuaState thread, double deadline, int bytes) {
            this.id = id;
            this.player = player;
            this.args = args;
            this.thread = thread;
            this.deadline = deadline;
            this.bytes = bytes;
        }
    }

    Remote(RbxEnv env, ClassDesc cls, boolean unreliable, boolean function) {
        super(env, cls);
        this.unreliable = unreliable;
        this.function = function;
    }

    @Override
    protected int memorySize() {
        int n = waits == null ? 0 : waits.size();
        return 1024 + n * 128;
    }

    @Override
    protected void onDestroyed() {
        Remotes.failRemote(env, this);
    }

    @Override
    protected void traceExtra(Consumer<Object> marker) {
        if (serverInvoke != null) marker.accept(serverInvoke);
        if (clientInvoke != null) marker.accept(clientInvoke);
        for (Wait w : waits) {
            if (w.thread != null) marker.accept(w.thread);
            if (w.args == null) continue;
            for (Object a : w.args) if (a != null) marker.accept(Wire.lua(a));
        }
    }
}
