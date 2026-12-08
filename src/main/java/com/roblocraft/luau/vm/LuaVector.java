package com.roblocraft.luau.vm;

public final class LuaVector {
    public final float x;
    public final float y;
    public final float z;

    public LuaVector(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public LuaVector(double x, double y, double z) {
        this((float) x, (float) y, (float) z);
    }

    public boolean veceq(LuaVector o) {
        return x == o.x && y == o.y && z == o.z;
    }

    public boolean hasNaN() {
        return x != x || y != y || z != z;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof LuaVector v && veceq(v);
    }

    @Override
    public int hashCode() {
        int a = Float.floatToRawIntBits(x) == 0x80000000 ? 0 : Float.floatToRawIntBits(x);
        int b = Float.floatToRawIntBits(y) == 0x80000000 ? 0 : Float.floatToRawIntBits(y);
        int c = Float.floatToRawIntBits(z) == 0x80000000 ? 0 : Float.floatToRawIntBits(z);
        a ^= a >>> 17;
        b ^= b >>> 17;
        c ^= c >>> 17;
        return (a * 73856093) ^ (b * 19349663) ^ (c * 83492791);
    }
}
