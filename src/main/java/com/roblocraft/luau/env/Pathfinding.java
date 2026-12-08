package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxPathWaypoint;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

final class Pathfinding {
    private Pathfinding() {}

    private static final PathSolver.Params DEFAULTS = new PathSolver.Params(1, 5, true, false, 4, Map.of());
    private static final double MAX_REQUEST = 3000;

    public static final class PathInst extends Instance {
        PathSolver.Params params = DEFAULTS;
        ArrayList<RbxPathWaypoint> waypoints = new ArrayList<>();
        String status = "NoPath";
        final TreeSet<Integer> blocked = new TreeSet<>();
        PathInst(RbxEnv env, ClassDesc cls) { super(env, cls); }
        @Override protected int memorySize() { return 256; }
        @Override protected Instance cloneCopy() { return null; }
    }

    static final java.util.WeakHashMap<Instance, Double> CUTOFFS = new java.util.WeakHashMap<>();

    private static double floatField(Args a, LuaTable t, String name, double fallback) {
        Object v = t.getstr(name);
        if (v == null) return fallback;
        if (v instanceof Double d) return d;
        throw a.fail("Unable to cast %s to float", RbxEnv.typeName(a.L, v));
    }

    private static boolean boolField(Args a, LuaTable t, String name, boolean fallback) {
        Object v = t.getstr(name);
        if (v == null) return fallback;
        if (v instanceof Boolean b) return b;
        if (v instanceof Double d) return d != 0;
        throw a.fail("Unable to cast %s to bool", RbxEnv.typeName(a.L, v));
    }

    private static PathSolver.Params params(Args a) {
        if (!a.has(1) || a.get(1) == null) return DEFAULTS;
        if (!(a.get(1) instanceof LuaTable t)) throw a.fail("Unable to cast %s to Dictionary", RbxEnv.typeName(a.L, a.get(1)));
        if (t.getnum(1) != null) throw a.fail("Unable to cast Array to Dictionary");
        Map<String, Double> costs = Map.of();
        Object rawCosts = t.getstr("Costs");
        if (rawCosts != null) {
            if (!(rawCosts instanceof LuaTable c)) throw a.fail("Unable to cast %s to Dictionary", RbxEnv.typeName(a.L, rawCosts));
            costs = new HashMap<>();
            Object[] kv = new Object[2];
            for (int it = 0; (it = c.rawiter(it, kv)) >= 0; ) {
                if (!(kv[0] instanceof String key)) continue;
                if (!(kv[1] instanceof Double value)) throw a.fail("The cost for " + key + " should be a number.");
                costs.put(key, value);
            }
        }
        double spacing = floatField(a, t, "WaypointSpacing", 4);
        return new PathSolver.Params(floatField(a, t, "AgentRadius", 1), floatField(a, t, "AgentHeight", 5), boolField(a, t, "AgentCanJump", true), boolField(a, t, "AgentCanClimb", false), spacing <= .1 ? .1 : spacing, costs);
    }

    private static LuaVector vector(Args a, int n) {
        if (a.get(n) instanceof LuaVector v) return v;
        throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, a.get(n)));
    }

    private static void run(RbxEnv e, PathInst p, Args a, LuaVector start, LuaVector goal) {
        double dx = goal.x - start.x, dy = goal.y - start.y, dz = goal.z - start.z;
        if (Math.sqrt(dx * dx + dy * dy + dz * dz) > MAX_REQUEST) throw a.fail("PathfindingService: path request is too long.");
        PathGrid grid = PathGrid.of(e);
        grid.sync();
        PathSolver solver = new PathSolver(grid, p.params);
        PathSolver.Result result = solver.solve(start, goal);
        p.waypoints = result.waypoints();
        p.status = result.ok() ? "Success" : "NoPath";
        p.blocked.clear();
        if (!result.ok()) return;
        blockedInto(solver, p, p.blocked);
        grid.watch(p);
    }

    private static void blockedInto(PathSolver solver, PathInst p, TreeSet<Integer> out) {
        for (int i = 1; i < p.waypoints.size(); i++) if (solver.segmentBlocked(p.waypoints.get(i - 1).position, p.waypoints.get(i).position)) out.add(i + 1);
    }

    static void check(RbxEnv e, PathInst p) {
        RbxSignal blocked = p.eventIfExists("Blocked"), unblocked = p.eventIfExists("Unblocked");
        if ((blocked == null || !blocked.hasListeners()) && (unblocked == null || !unblocked.hasListeners())) return;
        PathGrid grid = PathGrid.of(e);
        grid.sync();
        TreeSet<Integer> now = new TreeSet<>();
        blockedInto(new PathSolver(grid, p.params), p, now);
        if (now.equals(p.blocked)) return;
        for (int i : now) if (!p.blocked.contains(i) && blocked != null) blocked.fire((double) i);
        for (int i : p.blocked) if (!now.contains(i) && unblocked != null) unblocked.fire((double) i);
        p.blocked.clear();
        p.blocked.addAll(now);
    }

    private static int afterFrame(RbxEnv e, Args a, Object... results) {
        LuaState thread = a.L;
        if (thread.lua_isyieldable() == 0) {
            for (Object r : results) a.L.pushvalueRaw(r);
            return results.length;
        }
        e.addTimer(e.scheduler.gameTime() + Scheduler.FRAME, () -> e.scheduler.resumeWith(thread, results));
        return thread.lua_yield(0);
    }

    private static int find(RbxEnv e, Args a, int required) {
        a.need(required);
        LuaVector start = vector(a, 1), goal = vector(a, 2);
        PathInst p = (PathInst) e.create("Path");
        run(e, p, a, start, goal);
        return afterFrame(e, a, p.userdata(e));
    }

    private static int occlusion(RbxEnv e, PathInst p, Args a) {
        a.need(1);
        if (!(a.get(1) instanceof Double d)) throw a.fail("Unable to cast %s to int", RbxEnv.typeName(a.L, a.get(1)));
        int n = p.waypoints.size();
        if (n == 0) return afterFrame(e, a, -1.0);
        int first = (int) Math.floor(d);
        if (first < 1 || first > n) throw a.fail("Start point value is invalid");
        PathGrid grid = PathGrid.of(e);
        grid.sync();
        PathSolver solver = new PathSolver(grid, p.params);
        for (int i = first; i < n; i++) if (solver.segmentBlocked(p.waypoints.get(i - 1).position, p.waypoints.get(i).position)) return afterFrame(e, a, (double) (i + 1));
        return afterFrame(e, a, -1.0);
    }

    static void register(RbxEnv env) {
        ClassDesc inst = env.cls("Instance");
        ClassDesc path = env.register(new ClassDesc("Path", inst, false, false, e -> new PathInst(e, e.cls("Path"))));
        path.readonly("Status", "PathStatus", (e, s) -> RbxEnumItem.get("PathStatus", ((PathInst) s).status).toLua())
            .event("Blocked", s -> s.event("Blocked"))
            .event("Unblocked", s -> s.event("Unblocked"))
            .yielding("ComputeAsync", (e, s, a) -> {
                a.need(2);
                LuaVector start = vector(a, 1), goal = vector(a, 2);
                run(e, (PathInst) s, a, start, goal);
                return afterFrame(e, a);
            })
            .yielding("CheckOcclusionAsync", (e, s, a) -> occlusion(e, (PathInst) s, a))
            .method("GetWaypoints", (e, s, a) -> {
                PathInst p = (PathInst) s;
                LuaTable t = new LuaTable(a.L, p.waypoints.size(), 0);
                for (int i = 0; i < p.waypoints.size(); i++) t.setnum(a.L, i + 1, p.waypoints.get(i).toLua());
                return a.push(t);
            })
            .method("GetPointCoordinates", (e, s, a) -> {
                PathInst p = (PathInst) s;
                LuaTable t = new LuaTable(a.L, p.waypoints.size(), 0);
                for (int i = 0; i < p.waypoints.size(); i++) t.setnum(a.L, i + 1, p.waypoints.get(i).position);
                return a.push(t);
            });
        env.register(new ClassDesc("PathfindingModifier", inst, true, false, e -> {
            Instance x = new Instance(e, e.cls("PathfindingModifier"));
            PathGrid.of(e).modifiers.add(x);
            return x;
        }));
        env.register(new ClassDesc("PathfindingLink", inst, true, false, e -> {
            Instance x = new Instance(e, e.cls("PathfindingLink"));
            PathGrid.of(e).links.add(x);
            return x;
        }));
        env.cls("PathfindingService").method("CreatePath", (e, s, a) -> {
            PathSolver.Params params = params(a);
            PathInst p = (PathInst) e.create("Path");
            p.params = params;
            return a.pushInstance(p);
        })
            .yielding("FindPathAsync", (e, s, a) -> find(e, a, 2))
            .yielding("ComputeSmoothPathAsync", (e, s, a) -> find(e, a, 3))
            .yielding("ComputeRawPathAsync", (e, s, a) -> find(e, a, 3))
            .property("EmptyCutoff", "float", (e, s) -> CUTOFFS.getOrDefault(s, 0.0), (e, s, v) -> { CUTOFFS.put(s, (Double) v); s.changed("EmptyCutoff"); }, Conv.FLOAT);
    }
}
