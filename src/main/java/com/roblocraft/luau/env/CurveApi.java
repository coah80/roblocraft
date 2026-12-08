package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxFloatCurveKey;
import com.roblocraft.luau.env.types.RbxRotationCurveKey;
import com.roblocraft.luau.vm.LuaTable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

final class CurveApi {
    private static final String KEYS = "_Keys";

    private CurveApi() {}

    private record Shape<K>(String label, int firstIndex, Function<Object, K> read, ToDoubleFunction<K> time, Function<K, Object> lua) {}

    private record Marker(double time, String value) {}

    private static final Shape<RbxFloatCurveKey> FLOAT = new Shape<>("FloatCurve", 1, RbxFloatCurveKey::from, k -> k.time, RbxFloatCurveKey::toLua);
    private static final Shape<RbxRotationCurveKey> ROTATION = new Shape<>("RotationCurve", 2, RbxRotationCurveKey::from, k -> k.time, RbxRotationCurveKey::toLua);

    static void register(RbxEnv env) {
        ClassDesc floats = env.cls("FloatCurve");
        if (floats != null) {
            keyed(floats, FLOAT, "FloatCurveKey");
            floats.method("GetValueAtTime", CurveApi::floatValue);
        }
        ClassDesc rotations = env.cls("RotationCurve");
        if (rotations != null) {
            keyed(rotations, ROTATION, "RotationCurveKey");
            rotations.method("GetValueAtTime", CurveApi::rotationValue);
        }
        axes(env.cls("Vector3Curve"));
        ClassDesc euler = env.cls("EulerRotationCurve");
        if (euler != null) {
            axes(euler);
            euler.method("GetAnglesAtTime", CurveApi::axisValues);
            euler.method("GetRotationAtTime", CurveApi::eulerRotation);
        }
        markers(env.cls("MarkerCurve"));
        ClassDesc composite = env.cls("CompositeValueCurve");
        if (composite != null) {
            composite.method("GetComponentCurves", (e, s, a) -> a.push(new LuaTable(a.L, 0, 0)));
            composite.method("GetValueAtTime", (e, s, a) -> {
                a.L.lua_pushnil();
                return 1;
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static <K> List<K> keys(Instance s) {
        Object list = s.gen.get(KEYS);
        return list instanceof List<?> l ? (List<K>) l : List.of();
    }

    private static <K> void store(Instance s, List<K> keys) {
        s.gen.put(KEYS, List.copyOf(keys));
    }

    private static LuaTable pair(Args a, boolean inserted, int index) {
        LuaTable t = new LuaTable(a.L, 2, 0);
        t.setnum(a.L, 1, inserted);
        t.setnum(a.L, 2, (double) index);
        return t;
    }

    private static <K> void keyed(ClassDesc c, Shape<K> shape, String keyName) {
        c.readonly("Length", "int", (e, s) -> (double) CurveApi.<K>keys(s).size());
        c.method("GetKeys", (e, s, a) -> {
            List<K> all = keys(s);
            LuaTable t = new LuaTable(a.L, all.size(), 0);
            for (int i = 0; i < all.size(); i++) t.setnum(a.L, i + 1, shape.lua().apply(all.get(i)));
            return a.push(t);
        });
        c.method("GetKeyAtIndex", (e, s, a) -> {
            a.need(1);
            List<K> all = keys(s);
            int i = (int) a.number(1);
            if (i < shape.firstIndex() || i - shape.firstIndex() >= all.size()) throw a.fail("%s index is out of range", shape.label());
            return a.push(shape.lua().apply(all.get(i - shape.firstIndex())));
        });
        c.method("GetKeyIndicesAtTime", (e, s, a) -> {
            a.need(1);
            int[] span = span(CurveApi.<K>keys(s), shape, a.number(1));
            LuaTable t = new LuaTable(a.L, 2, 0);
            t.setnum(a.L, 1, (double) span[0]);
            t.setnum(a.L, 2, (double) span[1]);
            return a.push(t);
        });
        c.method("InsertKey", (e, s, a) -> {
            a.need(1);
            K key = shape.read().apply(a.get(1));
            if (key == null) throw a.fail("Unable to cast %s to %s", RbxEnv.typeName(a.L, a.get(1)), keyName);
            ArrayList<K> all = new ArrayList<>(CurveApi.<K>keys(s));
            double time = shape.time().applyAsDouble(key);
            int at = 0;
            while (at < all.size() && shape.time().applyAsDouble(all.get(at)) < time) at++;
            boolean replace = at < all.size() && shape.time().applyAsDouble(all.get(at)) == time;
            if (replace) all.set(at, key);
            else all.add(at, key);
            store(s, all);
            return a.push(pair(a, !replace, at));
        });
        c.method("RemoveKeyAtIndex", (e, s, a) -> {
            a.need(1);
            int removed = removeRange(a, s, CurveApi.<K>keys(s));
            return a.push((double) removed);
        });
        c.method("SetKeys", (e, s, a) -> {
            a.need(1);
            if (!(a.get(1) instanceof LuaTable list)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, a.get(1)));
            ArrayList<K> all = new ArrayList<>();
            for (int i = 1; i <= list.getn(); i++) {
                K key = shape.read().apply(list.getnum(i));
                if (key == null) throw a.fail("Variant cast failed");
                all.add(key);
            }
            all.sort(Comparator.comparingDouble(shape.time()));
            store(s, all);
            return a.push((double) all.size());
        });
    }

    private static <K> int removeRange(Args a, Instance s, List<K> all) {
        int start = (int) a.number(1), count = a.has(2) ? (int) a.number(2) : 1;
        if (start < 1) throw a.fail("Invalid argument provided: startingIndex.");
        if (count < 0) throw a.fail("Invalid argument provided: count.");
        if (start > all.size() || count == 0) return 0;
        int end = Math.min(all.size(), start - 1 + count);
        ArrayList<K> left = new ArrayList<>(all.subList(0, start - 1));
        left.addAll(all.subList(end, all.size()));
        store(s, left);
        return end - start + 1;
    }

    private static <K> int[] span(List<K> all, Shape<K> shape, double t) {
        int n = all.size();
        if (n == 0) return new int[] {0, 0};
        if (n == 1) return new int[] {1, 1};
        int i = 0;
        while (i < n - 2 && shape.time().applyAsDouble(all.get(i + 1)) <= t) i++;
        return new int[] {i + 1, i + 2};
    }

    static Double floatAt(Instance curve, double t) {
        List<RbxFloatCurveKey> all = keys(curve);
        if (all.isEmpty()) return null;
        if (t <= all.get(0).time) return (double) all.get(0).value;
        RbxFloatCurveKey last = all.get(all.size() - 1);
        if (t >= last.time) return (double) last.value;
        int[] span = span(all, FLOAT, t);
        RbxFloatCurveKey k0 = all.get(span[0] - 1), k1 = all.get(span[1] - 1);
        return hermite(k0, k1, t);
    }

    private static double hermite(RbxFloatCurveKey k0, RbxFloatCurveKey k1, double t) {
        double h = k1.time - k0.time, x = h <= 0 ? 0 : (t - k0.time) / h;
        String mode = k0.interpolation == null ? "Linear" : k0.interpolation.name;
        if ("Constant".equals(mode)) return k0.value;
        if ("Linear".equals(mode)) return k0.value + (k1.value - k0.value) * x;
        double m0 = h * (k0.right == null ? 0 : k0.right), m1 = h * (k1.left == null ? 0 : k1.left), x2 = x * x, x3 = x2 * x;
        return (2 * x3 - 3 * x2 + 1) * k0.value + (x3 - 2 * x2 + x) * m0 + (-2 * x3 + 3 * x2) * k1.value + (x3 - x2) * m1;
    }

    private static int floatValue(RbxEnv e, Instance s, Args a) {
        a.need(1);
        Double v = floatAt(s, a.number(1));
        if (v == null) a.L.lua_pushnil();
        else a.L.lua_pushnumber(v);
        return 1;
    }

    private static int rotationValue(RbxEnv e, Instance s, Args a) {
        a.need(1);
        double t = a.number(1);
        List<RbxRotationCurveKey> all = keys(s);
        if (all.isEmpty()) {
            a.L.lua_pushnil();
            return 1;
        }
        return a.push(rotationAt(all, t).toLua());
    }

    private static RbxCFrame rotationAt(List<RbxRotationCurveKey> all, double t) {
        if (t <= all.get(0).time) return all.get(0).value;
        RbxRotationCurveKey last = all.get(all.size() - 1);
        if (t >= last.time) return last.value;
        int[] span = span(all, ROTATION, t);
        RbxRotationCurveKey k0 = all.get(span[0] - 1), k1 = all.get(span[1] - 1);
        String mode = k0.interpolation == null ? "Linear" : k0.interpolation.name;
        if ("Constant".equals(mode)) return k0.value;
        double h = k1.time - k0.time, x = h <= 0 ? 0 : (t - k0.time) / h;
        if ("Cubic".equals(mode)) {
            double m0 = h * k0.right, m1 = h * k1.left, x2 = x * x, x3 = x2 * x;
            x = (x3 - 2 * x2 + x) * m0 + (-2 * x3 + 3 * x2) + (x3 - x2) * m1;
        }
        return k0.value.lerp(k1.value, (float) x);
    }

    private static Instance axis(RbxEnv e, Instance s, String name) {
        Instance have = s.findFirstChild(name, false);
        if (have != null && have.isA("FloatCurve")) return have;
        Instance made = e.create("FloatCurve");
        made.setName(name);
        made.setParent(s);
        return made;
    }

    private static void axes(ClassDesc c) {
        if (c == null) return;
        for (String name : new String[] {"X", "Y", "Z"}) c.method(name, (e, s, a) -> a.pushInstance(axis(e, s, name)));
        c.method("GetValueAtTime", CurveApi::axisValues);
    }

    private static int axisValues(RbxEnv e, Instance s, Args a) {
        a.need(1);
        double t = a.number(1);
        LuaTable out = new LuaTable(a.L, 3, 0);
        int i = 1;
        for (String name : new String[] {"X", "Y", "Z"}) {
            Instance child = s.findFirstChild(name, false);
            Double v = child != null && child.isA("FloatCurve") ? floatAt(child, t) : null;
            if (v != null) out.setnum(a.L, i, v);
            i++;
        }
        return a.push(out);
    }

    private static int eulerRotation(RbxEnv e, Instance s, Args a) {
        a.need(1);
        double t = a.number(1);
        float[] angles = new float[3];
        String[] names = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            Instance child = s.findFirstChild(names[i], false);
            Double v = child != null && child.isA("FloatCurve") ? floatAt(child, t) : null;
            angles[i] = v == null ? 0f : v.floatValue();
        }
        Object order = PlaceApis.raw(e, s, "RotationOrder");
        RbxEnumItem item = RbxEnumItem.from(order);
        return a.push(RbxCFrame.fromEulerAngles(angles[0], angles[1], angles[2], item == null ? 0 : item.value).toLua());
    }

    private static void markers(ClassDesc c) {
        if (c == null) return;
        c.readonly("Length", "int", (e, s) -> (double) CurveApi.<Marker>keys(s).size());
        c.method("GetMarkers", (e, s, a) -> {
            List<Marker> all = keys(s);
            LuaTable t = new LuaTable(a.L, all.size(), 0);
            for (int i = 0; i < all.size(); i++) t.setnum(a.L, i + 1, markerRow(a, all.get(i)));
            return a.push(t);
        });
        c.method("GetMarkerAtIndex", (e, s, a) -> {
            a.need(1);
            List<Marker> all = keys(s);
            int i = (int) a.number(1);
            if (i < 1 || i > all.size()) throw a.fail("MarkerCurve index is out of range");
            return a.push(markerRow(a, all.get(i - 1)));
        });
        c.method("InsertMarkerAtTime", (e, s, a) -> {
            a.need(2);
            Marker made = new Marker(a.number(1), a.string(2));
            ArrayList<Marker> all = new ArrayList<>(CurveApi.<Marker>keys(s));
            int at = 0;
            while (at < all.size() && all.get(at).time() < made.time()) at++;
            boolean replace = at < all.size() && all.get(at).time() == made.time();
            if (replace) all.set(at, made);
            else all.add(at, made);
            store(s, all);
            return a.push(pair(a, !replace, at));
        });
        c.method("RemoveMarkerAtIndex", (e, s, a) -> {
            a.need(1);
            return a.push((double) removeRange(a, s, CurveApi.<Marker>keys(s)));
        });
    }

    private static LuaTable markerRow(Args a, Marker m) {
        LuaTable row = new LuaTable(a.L, 0, 2);
        row.setstr(a.L, "Time", m.time());
        row.setstr(a.L, "Value", m.value());
        return row;
    }
}
