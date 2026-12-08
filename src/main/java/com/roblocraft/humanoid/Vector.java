package com.roblocraft.humanoid;

public record Vector(double x, double y, double z) {
    public static final Vector ZERO = new Vector(0, 0, 0);
    public Vector add(Vector v) { return new Vector(x + v.x, y + v.y, z + v.z); }
    public Vector scale(double s) { return new Vector(x * s, y * s, z * s); }
    public double length() { return Math.sqrt(x * x + y * y + z * z); }
    public double horizontalLength() { return Math.hypot(x, z); }
    public double dot(Vector v) { return x * v.x + y * v.y + z * v.z; }
    public Vector normalized() { return length() == 0 ? ZERO : scale(1 / length()); }
    public Vector flat() { return new Vector(x, 0, z); }
}
