package com.roblocraft.luau.env;

import java.util.ArrayList;

public final class ScriptRuntime {
    private ScriptRuntime() {}

    public static boolean clientExecutable(Script s) {
        if (s.module) return false;
        if (s.cls.isA("LocalScript")) return true;
        return "Client".equals(s.runContext);
    }

    public static boolean runsHere(Script s) {
        RbxEnv e = s.env;
        if (s.module || s.disabled || s.destroyed() || s.console) return false;
        for (Instance p = s.parent; p != null; p = p.parent) if (p instanceof HopperBin && !s.cls.isA("LocalScript")) return false;
        if (e.client) {
            if (!clientExecutable(s)) return false;
            if ("Client".equals(s.runContext) && !s.cls.isA("LocalScript")) return replicated(s);
            return localPlace(s);
        }
        if (s.cls.isA("LocalScript") || "Client".equals(s.runContext)) return false;
        if (!s.cls.name.equals("Script")) return false;
        if ("Server".equals(s.runContext)) return s.parent != null && (serverPlace(s) || Snap.rooted(s));
        return serverPlace(s);
    }

    static boolean serverPlace(Script s) {
        for (Instance p = s.parent; p != null; p = p.parent) {
            if (p instanceof HopperBin) return false;
            if (p instanceof BackpackItem b && b.owner() != null) return true;
            if (p instanceof Workspace || p.className().equals("ServerScriptService")) return true;
        }
        return false;
    }

    static boolean replicated(Script s) {
        for (Instance p = s; p != null; p = p.parent) {
            String n = p.className();
            if (n.equals("ServerStorage") || n.equals("ServerScriptService") || n.equals("DataStoreService")) return false;
        }
        return s.inDataModel();
    }

    static boolean localPlace(Script s) {
        Player local = s.env.localPlayer;
        for (Instance p = s.parent; p != null; p = p.parent) {
            if (p.className().equals("ReplicatedFirst")) return true;
            if (p instanceof Model m && m.characterPlayer != null && m.characterPlayer == local) return true;
            String n = p.className();
            if ((n.equals("PlayerScripts") || n.equals("PlayerGui") || n.equals("Backpack")) && p.parent == local) return true;
        }
        return false;
    }

    public static void parented(Instance root) {
        consider(root);
        for (Instance c : new ArrayList<>(root.children)) parented(c);
    }

    static void consider(Instance i) {
        if (!(i instanceof Script s) || s.module || s.env.loadingScripts) return;
        if (s.started && !runsHere(s)) {
            s.stop();
            s.started = false;
            s.env.pendingScripts.remove(s);
            return;
        }
        if (s.started || !runsHere(s)) return;
        if (s.env.deferScripts || (!s.env.snapshotReady && !underFirst(s))) {
            if (!s.env.pendingScripts.contains(s)) s.env.pendingScripts.add(s);
            return;
        }
        start(s);
    }

    public static void disabled(Script s) {
        if (s.module) return;
        if (s.disabled) {
            if (s.started) s.stop();
            s.env.pendingScripts.remove(s);
            return;
        }
        if (s.started) {
            s.env.runScript(s, s.source);
            return;
        }
        consider(s);
    }

    public static void sourceChanged(Script s) {
        if (!s.env.client || !clientExecutable(s) || !s.started) return;
        s.stop();
        s.started = false;
        consider(s);
    }

    public static void contextChanged(Script s) {
        if (s.started && !runsHere(s)) {
            s.stop();
            s.started = false;
            s.env.pendingScripts.remove(s);
        }
        consider(s);
    }

    public static void flush(RbxEnv env) {
        ArrayList<Script> batch = new ArrayList<>(env.pendingScripts);
        env.pendingScripts.clear();
        for (Script s : batch) {
            if (s.destroyed() || s.started) continue;
            if (!env.snapshotReady && env.client && !underFirst(s)) {
                env.pendingScripts.add(s);
                continue;
            }
            if (runsHere(s)) start(s);
        }
    }

    static boolean underFirst(Script s) {
        for (Instance p = s.parent; p != null; p = p.parent)
            if (p.className().equals("ReplicatedFirst")) return true;
        return false;
    }

    static Instance starterContainer(Script s) {
        for (Instance p = s.parent; p != null; p = p.parent) {
            String n = p.className();
            if (n.equals("StarterPlayerScripts") || n.equals("StarterCharacterScripts") || n.equals("StarterGui") || n.equals("StarterPack")) return p;
        }
        return null;
    }

    static void start(Script s) {
        if (s.source == null || s.source.isEmpty() || s.destroyed() || s.disabled || s.started) return;
        Instance container = s.env.client && "Client".equals(s.runContext) && !s.cls.isA("LocalScript") ? starterContainer(s) : null;
        if (container != null) s.env.output.warn("Warning: The script '" + s.name() + "' with a non-legacy RunContext is parented to a container '" + container.name()
            + "', which will cause it to run multiple times. To avoid unintended behavior, consider setting the RunContext to 'Legacy', disabling the script, or moving it to a different location.", null);
        s.started = true;
        try {
            s.env.runScript(s, s.source);
        } catch (RuntimeException ex) {
            s.started = false;
            s.env.output.warn("Script could not start: " + s.fullName() + " (" + ex.getMessage() + ")", s);
        }
    }
}
