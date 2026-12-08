package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Output;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Script;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class LuauConsole {
    private LuauConsole() {}

    static final int HISTORY = 500;
    static final ArrayDeque<LuauConsolePayload.Line> history = new ArrayDeque<>();
    static final Set<UUID> logSubscribers = new HashSet<>();
    static final Set<UUID> statsSubscribers = new HashSet<>();
    static long luauNanos, serverNanos, physicsNanos, replicationNanos, windowStart;
    static int ticks;

    static int type(Output.Kind kind) {
        return switch (kind) {
            case INFO -> 1;
            case WARNING -> 2;
            case ERROR -> 3;
            default -> 0;
        };
    }

    static void line(Output.Kind kind, String text) {
        if (text.length() > LuauConsolePayload.MAX_TEXT) text = text.substring(0, LuauConsolePayload.MAX_TEXT);
        LuauConsolePayload.Line line = new LuauConsolePayload.Line(type(kind), System.currentTimeMillis() / 1000, text);
        history.add(line);
        while (history.size() > HISTORY) history.poll();
        if (logSubscribers.isEmpty() || LuauServer.server == null) return;
        LuauConsolePayload payload = new LuauConsolePayload(LuauConsolePayload.LINES, List.of(line), List.of());
        for (UUID id : new ArrayList<>(logSubscribers)) {
            ServerPlayer p = LuauServer.server.getPlayerList().getPlayer(id);
            if (p == null || !LuauServer.allowed(p)) {
                logSubscribers.remove(id);
                continue;
            }
            send(p, payload);
        }
    }

    static void send(ServerPlayer p, LuauConsolePayload payload) {
        if (ServerPlayNetworking.canSend(p, LuauConsolePayload.TYPE)) ServerPlayNetworking.send(p, payload);
    }

    static void request(ServerPlayer p, LuauConsoleRequestPayload r) {
        if (!LuauServer.allowed(p)) {
            logSubscribers.remove(p.getUUID());
            statsSubscribers.remove(p.getUUID());
            return;
        }
        switch (r.action()) {
            case LuauConsoleRequestPayload.LOG_ON -> {
                logSubscribers.add(p.getUUID());
                List<LuauConsolePayload.Line> all = new ArrayList<>(history);
                if (all.isEmpty()) send(p, new LuauConsolePayload(LuauConsolePayload.HISTORY, List.of(), List.of()));
                for (int i = 0; i < all.size(); i += 50) send(p, new LuauConsolePayload(i == 0 ? LuauConsolePayload.HISTORY : LuauConsolePayload.LINES, all.subList(i, Math.min(all.size(), i + 50)), List.of()));
            }
            case LuauConsoleRequestPayload.LOG_OFF -> logSubscribers.remove(p.getUUID());
            case LuauConsoleRequestPayload.STATS_ON -> {
                statsSubscribers.add(p.getUUID());
                profile(true);
            }
            case LuauConsoleRequestPayload.STATS_OFF -> statsSubscribers.remove(p.getUUID());
            case LuauConsoleRequestPayload.RUN -> {
                String code = r.code();
                if (code.isBlank()) return;
                LuauServer.console(p.createCommandSourceStack(), code);
            }
            default -> {}
        }
    }

    static void profile(boolean on) {
        RbxEnv env = LuauServer.env;
        if (env != null) env.scheduler.profiling = on;
    }

    static void leave(UUID id) {
        logSubscribers.remove(id);
        statsSubscribers.remove(id);
    }

    static void reset() {
        logSubscribers.clear();
        statsSubscribers.clear();
        history.clear();
        ticks = 0;
        luauNanos = serverNanos = physicsNanos = replicationNanos = 0;
    }

    static void tick(long luau, long server, long replication) {
        luauNanos += luau;
        serverNanos += server;
        replicationNanos += replication;
        var manager = LuauServer.server == null ? null : com.roblocraft.parts.PhysicsParts.manager(LuauServer.server.overworld());
        if (manager != null) physicsNanos += (long) (manager.milliseconds() * 1e6);
        ticks++;
        long now = System.nanoTime();
        if (windowStart == 0) windowStart = now;
        if (now - windowStart < 1_000_000_000L) return;
        double seconds = (now - windowStart) / 1e9;
        windowStart = now;
        RbxEnv env = LuauServer.env;
        boolean any = false;
        for (UUID id : new ArrayList<>(statsSubscribers)) {
            ServerPlayer p = LuauServer.server == null ? null : LuauServer.server.getPlayerList().getPlayer(id);
            if (p == null || !LuauServer.allowed(p)) statsSubscribers.remove(id);
            else any = true;
        }
        if (env != null && env.scheduler.profiling != any) env.scheduler.profiling = any;
        List<LuauConsolePayload.Stat> stats = any && env != null ? sample(env, manager, seconds) : null;
        if (env != null && any) for (long[] a : env.scheduler.activity.values()) a[0] = a[1] = 0;
        luauNanos = serverNanos = physicsNanos = replicationNanos = 0;
        ticks = 0;
        ReplicaBus.remoteCalls = 0;
        if (stats == null) return;
        LuauConsolePayload payload = new LuauConsolePayload(LuauConsolePayload.STATS, List.of(), stats);
        for (UUID id : statsSubscribers) {
            ServerPlayer p = LuauServer.server.getPlayerList().getPlayer(id);
            if (p != null) send(p, payload);
        }
    }

    static List<LuauConsolePayload.Stat> sample(RbxEnv env, com.roblocraft.parts.PhysicsPartManager manager, double seconds) {
        List<LuauConsolePayload.Stat> out = new ArrayList<>();
        int n = Math.max(1, ticks);
        double tps = ticks / seconds;
        int parts = 0, awake = 0;
        if (manager != null) {
            parts = manager.parts().size();
            for (var b : manager.world.bodies()) if (!b.anchored && !b.sleeping && !b.frozen) awake++;
        }
        int instanceCount = env.descendantCount();
        out.add(stat("Server TPS", tps));
        out.add(stat("Server Tick Time (ms)", serverNanos / 1e6 / n));
        out.add(stat("Luau Tick Time (ms)", luauNanos / 1e6 / n));
        out.add(stat("Physics Step Time (ms)", physicsNanos / 1e6 / n));
        out.add(stat("Replication Time (ms)", replicationNanos / 1e6 / n));
        out.add(stat("Physics Parts", parts));
        out.add(stat("Physics Parts Awake", awake));
        out.add(stat("Script Memory (bytes)", env.memoryBytes()));
        out.add(stat("Instances", instanceCount));
        out.add(stat("Live Threads", env.threadCount()));
        out.add(stat("Players", LuauServer.server.getPlayerList().getPlayerCount()));
        out.add(stat("Remote Calls/s", ReplicaBus.remoteCalls / seconds));
        out.add(job("Luau Scheduler", luauNanos, n, seconds));
        out.add(job("Physics Step", physicsNanos, n, seconds));
        out.add(job("Replication", replicationNanos, n, seconds));
        Map<Script, long[]> activity = env.scheduler.activity;
        Set<String> names = new HashSet<>();
        for (var e : new ArrayList<>(activity.entrySet())) {
            Script s = e.getKey();
            if (s.destroyed() || s.console) {
                activity.remove(s);
                continue;
            }
            String name = s.fullName();
            if (name.length() > 256) name = name.substring(0, 256);
            if (!names.add(name) || out.size() >= 4000) continue;
            out.add(new LuauConsolePayload.Stat(LuauConsolePayload.GROUP_SCRIPTS, name, Math.min(100, e.getValue()[0] / (seconds * 1e9) * 100), e.getValue()[1] / seconds, 0));
        }
        return out;
    }

    static LuauConsolePayload.Stat stat(String name, double value) {
        return new LuauConsolePayload.Stat(LuauConsolePayload.GROUP_STATS, name, value, 0, 0);
    }

    static LuauConsolePayload.Stat job(String name, long nanos, int n, double seconds) {
        double step = nanos / 1e9 / n;
        return new LuauConsolePayload.Stat(LuauConsolePayload.GROUP_JOBS, name, Math.min(1, nanos / (seconds * 1e9)), ticks / seconds, step);
    }
}
