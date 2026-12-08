package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.concurrent.atomic.AtomicLong;

public final class RbxRandom {
    private long state;

    private static final long MUL = 6364136223846793005L;
    private static final long INC = 105L;
    private static final double MAX_SEED = 9007199254740991.0;
    private static final AtomicLong ENTROPY = new AtomicLong(System.nanoTime() ^ 0x5DEECE66DL);

    static final Meta.Type<RbxRandom> TYPE = new Meta.Type<>("Random", RbxTypes.TAG_RANDOM, RbxRandom.class);

    private RbxRandom(long state, boolean raw) {
        this.state = state;
    }


    public RbxRandom(long seed) {
        state = 0;
        next32();
        state += seed;
        next32();
    }

    public static RbxRandom fromSeed(double seed) {
        if (!(Math.abs(seed) <= MAX_SEED)) seed = 0;
        return new RbxRandom((long) seed);
    }

    public static RbxRandom fromEntropy() {
        long s = ENTROPY.addAndGet(0x9E3779B97F4A7C15L) ^ System.nanoTime();
        s ^= s >>> 33;
        s *= 0xff51afd7ed558ccdL;
        s ^= s >>> 33;
        return new RbxRandom(s);
    }

    public RbxRandom copy() {
        return new RbxRandom(state, true);
    }

    public int next32() {
        long old = state;
        state = old * MUL + INC;
        int xorshifted = (int) (((old >>> 18) ^ old) >>> 27);
        int rot = (int) (old >>> 59);
        return Integer.rotateRight(xorshifted, rot);
    }

    public double nextNumber() {
        long lo = next32() & 0xFFFFFFFFL;
        long hi = next32() & 0xFFFFFFFFL;
        long bits = lo | (hi << 32);
        double d = bits >= 0 ? (double) bits : ((double) ((bits >>> 1) | (bits & 1L))) * 2.0;
        return Math.scalb(d, -64);
    }

    public double nextNumber(double min, double max) {
        if (min > max) {
            double t = min;
            min = max;
            max = t;
        }
        return min + nextNumber() * (max - min);
    }

    public long nextInteger(long min, long max) {
        if (min > max) {
            long t = min;
            min = max;
            max = t;
        }
        long range = max - min + 1;
        if (range > 0 && range <= 0x100000000L) {
            long r = next32() & 0xFFFFFFFFL;
            return min + ((range * r) >>> 32);
        }
        long lo = next32() & 0xFFFFFFFFL;
        long hi = next32() & 0xFFFFFFFFL;
        long r = lo | (hi << 32);
        if (range == 0) return min + r;
        return min + Math.unsignedMultiplyHigh(range, r);
    }

    public float[] nextUnitVector() {
        double t = (next32() & 0xFFFFFFFFL) * (2.0 * Math.PI / 4294967296.0);
        double z = (next32() & 0xFFFFFFFFL) * (2.0 / 4294967296.0) - 1.0;
        double r = Math.sqrt(Math.max(0.0, 1.0 - z * z));
        return new float[] {(float) (r * Math.cos(t)), (float) (r * Math.sin(t)), (float) z};
    }

    public static RbxRandom from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxRandom check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public String toString() {
        return "Random";
    }

    private static long intArg(LuaState L, int idx) {
        double d = L.luaL_checknumber(idx);
        if (!(Math.abs(d) < 9.2e18)) L.luaL_argerror(idx, "number is out of range");
        return (long) d;
    }

    static {
        TYPE.tostring(RbxRandom::toString);
        TYPE.method((L, r) -> {
            long a = intArg(L, 1);
            long b = intArg(L, 2);
            L.lua_pushnumber((double) r.nextInteger(a, b));
            return 1;
        }, "NextInteger");
        TYPE.method((L, r) -> {
            if (L.lua_isnoneornil(1) && L.lua_isnoneornil(2)) {
                L.lua_pushnumber(r.nextNumber());
            } else {
                double a = L.luaL_checknumber(1);
                double b = L.luaL_checknumber(2);
                L.lua_pushnumber(r.nextNumber(a, b));
            }
            return 1;
        }, "NextNumber");
        TYPE.method((L, r) -> {
            float[] v = r.nextUnitVector();
            L.lua_pushvector(v[0], v[1], v[2]);
            return 1;
        }, "NextUnitVector");
        TYPE.method((L, r) -> {
            r.copy().push(L);
            return 1;
        }, "Clone");
        TYPE.method((L, r) -> {
            L.luaL_checktype(1, Lua.LUA_TTABLE);
            if (L.lua_getreadonly(1)) L.luaL_error("attempt to modify a readonly table");
            int n = L.lua_objlen(1);
            for (int i = 1; i <= n; i++) {
                if (L.lua_rawgeti(1, i) == Lua.LUA_TNIL) L.luaL_errorPlain("Attempted to shuffle table containing nil values. This is not allowed because the table length may change.");
                L.lua_pop(1);
            }
            for (int i = n; i >= 2; i--) {
                int j = (int) r.nextInteger(1, i);
                L.lua_rawgeti(1, i);
                L.lua_rawgeti(1, j);
                L.lua_rawseti(1, i);
                L.lua_rawseti(1, j);
            }
            return 0;
        }, "Shuffle");
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            if (l.lua_isnoneornil(1)) fromEntropy().push(l);
            else fromSeed(l.luaL_checknumber(1)).push(l);
            return 1;
        });
        Meta.global(L, "Random");
    }
}
