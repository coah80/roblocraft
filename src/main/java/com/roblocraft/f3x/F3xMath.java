package com.roblocraft.f3x;

import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class F3xMath {
    public static final double STUD = .36;
    public enum Axes { GLOBAL, LOCAL, LAST }
    public enum Pivot { CENTER, LOCAL, LAST }
    public static double snap(double value, double increment) {
        if (!Double.isFinite(value) || !Double.isFinite(increment) || increment <= 0) throw new IllegalArgumentException("Invalid increment");
        return Math.ceil(value / increment - .5) * increment;
    }
    public static Vector3d direction(int axis, Axes mode, Quaterniond own, Quaterniond focus) {
        Vector3d v = new Vector3d().setComponent(axis, 1);
        return mode == Axes.GLOBAL ? v : (mode == Axes.LOCAL ? own : focus).transform(v);
    }
    public record Resize(Vector3d size, Vector3d center) {}
    public static Resize resize(Vector3d size, Vector3d center, Quaterniond rotation, int axis, int sign, double distance, boolean both) {
        var next = new Vector3d(size);
        double delta = Math.max(.2 - size.get(axis), distance * (both ? 2 : 1));
        next.setComponent(axis, size.get(axis) + delta);
        var position = new Vector3d(center);
        if (!both) position.add(rotation.transform(new Vector3d().setComponent(axis, sign * delta / 2)));
        return new Resize(next, position);
    }
    public static Vector3d orbit(Vector3d center, Vector3d pivot, Quaterniond turn) {
        return turn.transform(new Vector3d(center).sub(pivot)).add(pivot);
    }
    public static final class ShiftRelease {
        private boolean held, used;
        public void press() { if (!held) { held = true; used = false; } }
        public void use() { if (held) used = true; }
        public boolean release() { boolean toggle = held && !used; held = false; used = false; return toggle; }
        public void reset() { held = used = false; }
    }
}
