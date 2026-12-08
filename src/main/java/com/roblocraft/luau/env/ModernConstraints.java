package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.physics.RigidBox;
import com.roblocraft.physics.SolverLinks;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

final class ModernConstraints {
    static final int CAP = 256;

    static final class State {
        final IdentityHashMap<Instance, SolverLinks.Link> live = new IdentityHashMap<>();
        final IdentityHashMap<SolverLinks.Link, PhysicsWorld> worldOf = new IdentityHashMap<>();
        boolean capWarned;
    }

    static final IdentityHashMap<RbxEnv, State> states = new IdentityHashMap<>();

    private ModernConstraints() {}

    public static void close(RbxEnv env) {
        State st = states.remove(env);
        if (st == null) return;
        for (Instance s : new ArrayList<>(st.live.keySet())) release(st, s, true);
    }

    static State state(RbxEnv env) {
        return states.computeIfAbsent(env, k -> new State());
    }

    static void step(Joints js) {
        PhysicsWorld world = js.world();
        State st = state(js.env);
        List<Instance> found = js.env.instancesOf("RigidConstraint","PlaneConstraint","TorsionSpringConstraint","UniversalConstraint");
        IdentityHashMap<Instance, Boolean> seen = new IdentityHashMap<>();
        int used = 0;
        for (Instance s : found) {
            String kind = kind(s);
            if (kind == null || s.destroyed()) continue;
            seen.put(s, Boolean.TRUE);
            FxInstance a0 = att(s, "Attachment0");
            FxInstance a1 = att(s, "Attachment1");
            boolean enabled = !Boolean.FALSE.equals(s.gen.get("Enabled"));
            BasePart p0 = a0 == null ? null : a0.part();
            BasePart p1 = a1 == null ? null : a1.part();
            RigidBox b0 = js.bodyOf(p0);
            RigidBox b1 = js.bodyOf(p1);
            boolean ok = enabled && s.parent() != null && a0 != null && a1 != null && !a0.destroyed() && !a1.destroyed()
                && (p0 == null || b0 != null) && (p1 == null || b1 != null) && (b0 != null || b1 != null) && world != null;
            SolverLinks.Link link = st.live.get(s);
            if (!ok) {
                release(st, s, true);
                continue;
            }
            if (link == null) {
                if (used >= CAP || st.live.size() >= CAP || !js.budget()) {
                    if (used >= CAP || st.live.size() >= CAP) {
                        if (!st.capWarned) {
                            st.capWarned = true;
                            js.env.output.warn("Too many constraints", null);
                        }
                    }
                    active(s, false);
                    continue;
                }
                link = create(kind);
                st.live.put(s, link);
            } else if (!js.budget()) {
                release(st, s, true);
                continue;
            }
            used++;
            place(link, a0, true, b0);
            place(link, a1, false, b1);
            link.bind();
            push(kind, s, link);
            PhysicsWorld old = st.worldOf.get(link);
            if (old != null && old != world) old.removeLink(link);
            world.addLink(link);
            st.worldOf.put(link, world);
            if (b0 != null) b0.wake();
            if (b1 != null) b1.wake();
            active(s, true);
            if ("TorsionSpringConstraint".equals(kind)) s.gen.put("CurrentAngle", Math.toDegrees(link.current));
        }
        ArrayList<Instance> drop = new ArrayList<>();
        for (Instance s : st.live.keySet()) if (!seen.containsKey(s) || s.destroyed() || s.parent() == null || s.env != js.env) drop.add(s);
        for (Instance s : drop) release(st, s, true);
        if (st.live.isEmpty()) states.remove(js.env, st);
    }

    static void release(State st, Instance s, boolean mark) {
        SolverLinks.Link link = st.live.remove(s);
        if (link != null) {
            PhysicsWorld w = st.worldOf.remove(link);
            if (w != null) w.removeLink(link);
            link.a = link.b = null;
            link.sa = link.sb = null;
        }
        if (mark && s != null && !s.destroyed()) active(s, false);
    }

    static void active(Instance s, boolean on) {
        Object old = s.gen.get("Active");
        if (old instanceof Boolean b && b == on) return;
        s.gen.put("Active", on);
        s.changed("Active");
    }

    static String kind(Instance s) {
        if (s.isA("RigidConstraint")) return "RigidConstraint";
        if (s.isA("PlaneConstraint")) return "PlaneConstraint";
        if (s.isA("TorsionSpringConstraint")) return "TorsionSpringConstraint";
        if (s.isA("UniversalConstraint")) return "UniversalConstraint";
        return null;
    }

    static SolverLinks.Link create(String kind) {
        return switch (kind) {
            case "PlaneConstraint" -> new SolverLinks.PlaneLock();
            case "TorsionSpringConstraint" -> new SolverLinks.TorsionSpring();
            case "UniversalConstraint" -> new SolverLinks.UniversalJoint();
            default -> new SolverLinks.RigidLock();
        };
    }

    static FxInstance att(Instance s, String name) {
        Object v = s.gen.get(name);
        return v instanceof FxInstance f ? f : null;
    }

    static void place(SolverLinks.Link l, FxInstance a, boolean first, RigidBox body) {
        RbxCFrame w = a.worldFrame();
        double[] pos = first ? l.wa : l.wb;
        double[] x = first ? l.xwa : l.xwb, y = first ? l.ywa : l.ywb, z = first ? l.zwa : l.zwb;
        pos[0] = w.x;
        pos[1] = w.y;
        pos[2] = w.z;
        x[0] = w.r00; x[1] = w.r10; x[2] = w.r20;
        y[0] = w.r01; y[1] = w.r11; y[2] = w.r21;
        z[0] = w.r02; z[1] = w.r12; z[2] = w.r22;
        if (first) l.a = body;
        else l.b = body;
    }

    static Object value(Instance s, String name) {
        if (s.gen.containsKey(name)) return s.gen.get(name);
        Object member = s.cls.member(name);
        if (!(member instanceof ClassDesc.Property p) || p.getter == null) return null;
        Object v = p.getter.get(s.env, s);
        if (v instanceof Number || v instanceof Boolean || v instanceof LuaVector || v instanceof String || v instanceof RbxCFrame) return v;
        RbxEnumItem item = RbxEnumItem.from(v);
        if (item != null) return item;
        Instance i = Instance.from(v);
        return i != null ? i : v;
    }

    static double num(Instance s, String name) {
        Object v = value(s, name);
        if (!(v instanceof Number n)) return 0;
        double d = n.doubleValue();
        if (!s.gen.containsKey(name) && d == 0 && "MaxTorque".equals(name) && s.isA("TorsionSpringConstraint")) return Double.POSITIVE_INFINITY;
        return d;
    }

    static boolean flag(Instance s, String name) {
        Object v = value(s, name);
        return v instanceof Boolean b && b;
    }

    static void push(String kind, Instance s, SolverLinks.Link link) {
        if (link instanceof SolverLinks.TorsionSpring t) {
            t.stiffness = num(s, "Stiffness");
            t.damping = num(s, "Damping");
            t.maxTorque = num(s, "MaxTorque");
            t.maxAngle = Math.toRadians(num(s, "MaxAngle"));
            t.restitution = num(s, "Restitution");
            t.limits = flag(s, "LimitsEnabled") || flag(s, "LimitEnabled");
        } else if (link instanceof SolverLinks.UniversalJoint u) {
            u.limits = flag(s, "LimitsEnabled");
            u.maxAngle = Math.toRadians(num(s, "MaxAngle"));
            u.restitution = num(s, "Restitution");
        }
    }
}
