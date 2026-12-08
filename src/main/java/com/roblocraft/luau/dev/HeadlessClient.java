package com.roblocraft.luau.dev;

import com.roblocraft.luau.env.Camera;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.LiveView;
import com.roblocraft.luau.env.Mouse;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Scheduler;
import com.roblocraft.luau.env.Script;
import com.roblocraft.luau.env.ScriptRuntime;
import com.roblocraft.luau.env.Snap;
import com.roblocraft.luau.env.types.RbxVector2;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;

final class HeadlessClient implements LiveView {
    private final RbxEnv env;

    HeadlessClient(RbxEnv env, int inset) {
        this.env = env;
        env.client = true;
        env.loadingScripts = true;
        env.snapshotReady = false;
        env.guiInset = inset;
        env.view = this;
    }

    Player spawn(EnvCli.FakePlayer host) {
        Player player = env.players().addPlayer(host);
        env.localPlayer = player;
        env.localName = host.name();
        host.onRespawn = () -> env.post(() -> {
            env.players().removeCharacter(player);
            host.health = host.max;
            host.alive = true;
            env.players().spawnCharacter(player);
        });
        env.players().grantPlayerScripts(player);
        env.players().spawnCharacter(player);
        return player;
    }

    void start() {
        ArrayList<Instance> ordered = new ArrayList<>();
        ordered.add(env.localPlayer);
        env.localPlayer.descendants(ordered);
        Instance first = env.service("ReplicatedFirst");
        ordered.add(first);
        first.descendants(ordered);
        HashSet<Instance> early = new HashSet<>(ordered);
        ArrayList<Instance> rest = new ArrayList<>();
        env.descendants(rest);
        rest.removeIf(i -> early.contains(i) || !Snap.visible(i, env.localPlayer));
        rest.sort(Comparator.comparingInt(Snap::depth));
        ordered.addAll(rest);
        env.loadingScripts = false;
        env.suppressScriptStart = false;
        env.deferScripts = true;
        for (Instance i : ordered) {
            if (i instanceof Script script && ScriptRuntime.clientExecutable(script)) ScriptRuntime.parented(script);
        }
        env.deferScripts = false;
        ScriptRuntime.flush(env);
        env.snapshotReady = true;
        ScriptRuntime.flush(env);
        Snap.loaded(env);
    }

    void frame() {
        GuiClasses.pollHover(env);
        env.input.beginFrame(env);
        Camera camera = env.currentCamera();
        if (camera != null) camera(camera);
        env.pushZoom();
        Instance run = env.service("RunService");
        var signal = run.eventIfExists("RenderStepped");
        if (signal != null) signal.fire(Scheduler.FRAME);
        for (RbxEnv.RenderStep step : new ArrayList<>(env.renderSteps)) {
            var thread = env.scheduler.newThread(step.owner);
            thread.pushvalueRaw(step.fn);
            thread.lua_pushnumber(Scheduler.FRAME);
            env.scheduler.resume(thread, 1);
        }
    }

    @Override
    public RbxVector2 viewport() { return new RbxVector2(2376, 1153); }
    @Override public com.roblocraft.luau.env.types.RbxRect topbarInset(int inset) { return inset==0?new com.roblocraft.luau.env.types.RbxRect(0,0,viewport().x,0):new com.roblocraft.luau.env.types.RbxRect(164,0,viewport().x,inset); }

    @Override
    public void camera(Camera camera) {}

    @Override
    public void zoom(double min, double max) {}

    @Override
    public void cursor(String behavior, boolean icon) {}

    @Override
    public Mouse.Pick mouse() { return null; }
}
