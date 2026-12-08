package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class RbxVector3 {
    private RbxVector3() {}

    public static final LuaVector ZERO = new LuaVector(0f, 0f, 0f);
    public static final LuaVector ONE = new LuaVector(1f, 1f, 1f);
    public static final LuaVector X_AXIS = new LuaVector(1f, 0f, 0f);
    public static final LuaVector Y_AXIS = new LuaVector(0f, 1f, 0f);
    public static final LuaVector Z_AXIS = new LuaVector(0f, 0f, 1f);

    static final Meta.Type<LuaVector> TYPE = new Meta.Type<>("Vector3", -1, LuaVector.class);

    public static LuaVector from(Object luaValue) {
        return luaValue instanceof LuaVector v ? v : null;
    }

    public static LuaVector to(LuaState L, int idx) {
        return L.lua_tovector(idx);
    }

    public static LuaVector check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static LuaVector opt(LuaState L, int idx, LuaVector def) {
        return TYPE.opt(L, idx, def);
    }

    public static void push(LuaState L, LuaVector v) {
        L.lua_pushvector(v.x, v.y, v.z);
    }

    public static void push(LuaState L, float x, float y, float z) {
        L.lua_pushvector(x, y, z);
    }

    public static String toString(LuaVector v) {
        return Meta.f(v.x) + ", " + Meta.f(v.y) + ", " + Meta.f(v.z);
    }

    public static float dot(LuaVector a, LuaVector b) {
        return a.x * b.x + a.y * b.y + a.z * b.z;
    }

    public static LuaVector cross(LuaVector a, LuaVector b) {
        return new LuaVector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
    }

    public static float magnitude(LuaVector v) {
        return (float) Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
    }

    public static LuaVector unit(LuaVector v) {
        float m = (float) Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
        float inv = 1.0f / m;
        return new LuaVector(v.x * inv, v.y * inv, v.z * inv);
    }

    public static LuaVector add(LuaVector a, LuaVector b) {
        return new LuaVector(a.x + b.x, a.y + b.y, a.z + b.z);
    }

    public static LuaVector sub(LuaVector a, LuaVector b) {
        return new LuaVector(a.x - b.x, a.y - b.y, a.z - b.z);
    }

    public static LuaVector scale(LuaVector a, float s) {
        return new LuaVector(a.x * s, a.y * s, a.z * s);
    }

    public static LuaVector neg(LuaVector a) {
        return new LuaVector(-a.x, -a.y, -a.z);
    }

    static boolean fuzzy(float a, float b, float eps) {
        if (a == b) return true;
        float m = Math.max(1f, Math.max(Math.abs(a), Math.abs(b)));
        return Math.abs(a - b) <= eps * m;
    }

    static float sign(float v) {
        return v > 0f ? 1f : v < 0f ? -1f : 0f;
    }

    public static LuaVector fromNormalId(int value) {
        return switch (value) {
            case 0 -> new LuaVector(1f, 0f, 0f);
            case 1 -> new LuaVector(0f, 1f, 0f);
            case 2 -> new LuaVector(0f, 0f, 1f);
            case 3 -> new LuaVector(-1f, 0f, 0f);
            case 4 -> new LuaVector(0f, -1f, 0f);
            default -> new LuaVector(0f, 0f, -1f);
        };
    }

    static void open(LuaState L) {
        if (TYPE.mt == null) define();
        TYPE.install(L);
        L.lua_createtable(0, 10);
        Meta.reg(L, "new", l -> {
            l.lua_pushvector(Meta.loose(l, 1), Meta.loose(l, 2), Meta.loose(l, 3));
            return 1;
        });
        Meta.reg(L, "FromNormalId", l -> {
            RbxEnumItem it = RbxEnumItem.checkArg(l, 1, "NormalId");
            push(l, fromNormalId(it.value));
            return 1;
        });
        Meta.reg(L, "FromAxis", l -> {
            RbxEnumItem it = RbxEnumItem.checkArg(l, 1, "Axis");
            push(l, it.value == 0 ? X_AXIS : it.value == 1 ? Y_AXIS : Z_AXIS);
            return 1;
        });
        Meta.reg(L, "fromNormalId", l -> {
            RbxEnumItem it = RbxEnumItem.checkArg(l, 1, "NormalId");
            push(l, fromNormalId(it.value));
            return 1;
        });
        Meta.reg(L, "fromAxis", l -> {
            RbxEnumItem it = RbxEnumItem.checkArg(l, 1, "Axis");
            push(l, it.value == 0 ? X_AXIS : it.value == 1 ? Y_AXIS : Z_AXIS);
            return 1;
        });
        constant(L, "zero", ZERO);
        constant(L, "one", ONE);
        constant(L, "xAxis", X_AXIS);
        constant(L, "yAxis", Y_AXIS);
        constant(L, "zAxis", Z_AXIS);
        Meta.global(L, "Vector3");
    }

    private static void constant(LuaState L, String name, LuaVector v) {
        push(L, v);
        L.lua_setfield(-2, name);
    }

    private static synchronized void define() {
        if (!TYPE.props.isEmpty()) return;
        TYPE.props("X", "Y", "Z", "x", "y", "z", "Magnitude", "magnitude", "Unit", "unit");
        TYPE.getter((L, v, key) -> {
            switch (key) {
                case "X", "x" -> L.lua_pushnumber(v.x);
                case "Y", "y" -> L.lua_pushnumber(v.y);
                case "Z", "z" -> L.lua_pushnumber(v.z);
                case "Magnitude", "magnitude" -> L.lua_pushnumber(magnitude(v));
                case "Unit", "unit" -> push(L, unit(v));
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, a) -> {
            L.lua_pushnumber(dot(a, check(L, 1)));
            return 1;
        }, "Dot");
        TYPE.method((L, a) -> {
            push(L, cross(a, check(L, 1)));
            return 1;
        }, "Cross");
        TYPE.method((L, a) -> {
            LuaVector b = L.lua_tovector(1);
            if (b == null) {
                if (L.lua_isnone(1)) L.luaL_error("missing argument #2 (Vector3 expected)");
                L.luaL_error("invalid argument #2 (Vector3 expected, got %s)", L.luaL_typename(1));
            }
            if (L.lua_isnone(2)) L.luaL_error("missing argument #3 (number expected)");
            if (L.lua_type(2) != com.roblocraft.luau.vm.Lua.LUA_TNUMBER) L.luaL_error("invalid argument #3 (number expected, got %s)", L.luaL_typename(2));
            float t = (float) L.lua_tonumber(2);
            push(L, new LuaVector(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t));
            return 1;
        }, "Lerp", "lerp");
        TYPE.method((L, a) -> {
            LuaVector b = check(L, 1);
            LuaVector axis = opt(L, 2, null);
            LuaVector c = cross(a, b);
            float sinA = (float) Math.sqrt(c.x * c.x + c.y * c.y + c.z * c.z);
            float cosA = dot(a, b);
            float ang = (float) Math.atan2(sinA, cosA);
            if (axis != null && dot(c, axis) < 0f) ang = -ang;
            L.lua_pushnumber(ang);
            return 1;
        }, "Angle");
        TYPE.method((L, a) -> {
            LuaVector b = check(L, 1);
            float eps = Meta.optNum(L, 2, 1e-5f);
            L.lua_pushboolean(fuzzy(a.x, b.x, eps) && fuzzy(a.y, b.y, eps) && fuzzy(a.z, b.z, eps));
            return 1;
        }, "FuzzyEq", "isClose");
        TYPE.method((L, a) -> {
            float x = a.x, y = a.y, z = a.z;
            int n = L.lua_gettop();
            for (int i = 1; i <= n; i++) {
                LuaVector b = check(L, i);
                if (b.x > x) x = b.x;
                if (b.y > y) y = b.y;
                if (b.z > z) z = b.z;
            }
            L.lua_pushvector(x, y, z);
            return 1;
        }, "Max");
        TYPE.method((L, a) -> {
            float x = a.x, y = a.y, z = a.z;
            int n = L.lua_gettop();
            for (int i = 1; i <= n; i++) {
                LuaVector b = check(L, i);
                if (b.x < x) x = b.x;
                if (b.y < y) y = b.y;
                if (b.z < z) z = b.z;
            }
            L.lua_pushvector(x, y, z);
            return 1;
        }, "Min");
        TYPE.method((L, a) -> {
            L.lua_pushvector(Math.abs(a.x), Math.abs(a.y), Math.abs(a.z));
            return 1;
        }, "Abs");
        TYPE.method((L, a) -> {
            L.lua_pushvector((float) Math.ceil(a.x), (float) Math.ceil(a.y), (float) Math.ceil(a.z));
            return 1;
        }, "Ceil");
        TYPE.method((L, a) -> {
            L.lua_pushvector((float) Math.floor(a.x), (float) Math.floor(a.y), (float) Math.floor(a.z));
            return 1;
        }, "Floor");
        TYPE.method((L, a) -> {
            L.lua_pushvector(sign(a.x), sign(a.y), sign(a.z));
            return 1;
        }, "Sign");
    }
}
