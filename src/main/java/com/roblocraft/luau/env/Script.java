package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;

public final class Script extends Instance {
    boolean disabled;
    String source = "";
    LuaState thread;
    boolean module;
    boolean started;
    int generation;
    public boolean console;
    String runContext = "Legacy";
    final ArrayList<RbxSignal.Connection> connections = new ArrayList<>();

    Script(RbxEnv env, ClassDesc cls) {
        super(env, cls);
        module = cls.isA("ModuleScript");
        scriptDesc = 1;
    }

    void setDisabled(boolean d) {
        if (d == disabled) return;
        disabled = d;
        changed("Disabled");
        changed("Enabled");
        if (env.client) {
            ScriptRuntime.disabled(this);
            return;
        }
        if (!module && !cls.isA("LocalScript") && !"Client".equals(runContext)) {
            if (d) {
                stop();
                started = false;
            } else considerStart();
        }
    }

    void considerStart() {
        if (env.client) { ScriptRuntime.parented(this); return; }
        if (module || !cls.name.equals("Script") || destroyed() || env.suppressScriptStart) return;
        boolean active = ScriptRuntime.runsHere(this);
        if (!active && started) {
            stop();
            started = false;
        }
        if (!active || disabled || started) return;
        started = true;
        env.runScript(this, source);
    }

    static void considerTree(Instance root) {
        if (!root.env.client && root.env.suppressScriptStart) return;
        if (root.scriptDesc == 0) return;
        if (root instanceof Script s) s.considerStart();
        for (Instance c : new ArrayList<>(root.children())) if (c.scriptDesc != 0) considerTree(c);
    }

    void stop() {
        if (module) return;
        generation++;
        if (thread != null) {
            env.scheduler.cancel(thread);
            thread = null;
        }
        env.scheduler.cancelOwnedBy(this);
        env.renderSteps.removeIf(step -> step.owner == this);
        env.input.actions.removeIf(b -> b.owner == this);
        for (RbxSignal.Connection c : new ArrayList<>(connections)) c.disconnect();
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Script s = (Script) copy;
        s.source = source;
        s.disabled = disabled;
        s.runContext = runContext;
    }

    @Override
    protected void onDestroyed() {
        stop();
    }

    public boolean running() {
        return started && !disabled && !destroyed();
    }

    static ArrayList<Script> collect(Instance root) {
        ArrayList<Instance> all = new ArrayList<>();
        root.descendants(all);
        ArrayList<Script> out = new ArrayList<>();
        for (Instance i : all) if (i instanceof Script s && !s.module && s.cls.name.equals("Script")) out.add(s);
        return out;
    }
}
