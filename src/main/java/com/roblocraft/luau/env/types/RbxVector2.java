package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;

public final class RbxVector2 {
    public final float x;
    public final float y;

    public static final RbxVector2 ZERO = new RbxVector2(0f, 0f);
    public static final RbxVector2 ONE = new RbxVector2(1f, 1f);
    public static final RbxVector2 X_AXIS = new RbxVector2(1f, 0f);
    public static final RbxVector2 Y_AXIS = new RbxVector2(0f, 1f);

    static final Meta.Type<RbxVector2> TYPE = new Meta.Type<>("Vector2", RbxTypes.TAG_VECTOR2, RbxVector2.class);

    public RbxVector2(float x, float y) {
        this.x = x;
        this.y = y;
    }

    public static RbxVector2 from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxVector2 check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxVector2 opt(LuaState L, int idx, RbxVector2 def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxVector2 to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    public float magnitude() {
        return (float) Math.sqrt(x * x + y * y);
    }

    public RbxVector2 unit() {
        float m = (float) Math.sqrt(x * x + y * y);
        return new RbxVector2(x / m, y / m);
    }

    public float dot(RbxVector2 o) {
        return x * o.x + y * o.y;
    }

    public float cross(RbxVector2 o) {
        return x * o.y - y * o.x;
    }

    public RbxVector2 lerp(RbxVector2 o, float t) {
        return new RbxVector2(x + (o.x - x) * t, y + (o.y - y) * t);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxVector2 v && v.x == x && v.y == y;
    }

    @Override
    public int hashCode() {
        return Meta.hash(x, y);
    }

    @Override
    public String toString() {
        return Meta.g(x) + ", " + Meta.g(y);
    }

    static {
        TYPE.props("X", "Y", "x", "y", "Magnitude", "magnitude", "Unit", "unit");
        TYPE.tostring(RbxVector2::toString);
        TYPE.getter((L, v, key) -> {
            switch (key) {
                case "X", "x" -> L.lua_pushnumber(v.x);
                case "Y", "y" -> L.lua_pushnumber(v.y);
                case "Magnitude", "magnitude" -> L.lua_pushnumber(v.magnitude());
                case "Unit", "unit" -> v.unit().push(L);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, a) -> {
            L.lua_pushnumber(a.cross(Meta.castArg(L, 1, TYPE, "Vector2")));
            return 1;
        }, "Cross");
        TYPE.method((L, a) -> {
            L.lua_pushnumber(a.dot(Meta.castArg(L, 1, TYPE, "Vector2")));
            return 1;
        }, "Dot");
        TYPE.method((L, a) -> {
            RbxVector2 b = Meta.castArg(L, 1, TYPE, "Vector2");
            a.lerp(b, Meta.castFloat(L, 2)).push(L);
            return 1;
        }, "Lerp", "lerp");
        TYPE.method((L, a) -> {
            RbxVector2 b = check(L, 1);
            boolean signed = L.lua_toboolean(2);
            float ang = (float) Math.atan2(a.cross(b), a.dot(b));
            L.lua_pushnumber(signed ? ang : Math.abs(ang));
            return 1;
        }, "Angle");
        TYPE.method((L, a) -> {
            new RbxVector2(Math.abs(a.x), Math.abs(a.y)).push(L);
            return 1;
        }, "Abs");
        TYPE.method((L, a) -> {
            new RbxVector2((float) Math.ceil(a.x), (float) Math.ceil(a.y)).push(L);
            return 1;
        }, "Ceil");
        TYPE.method((L, a) -> {
            new RbxVector2((float) Math.floor(a.x), (float) Math.floor(a.y)).push(L);
            return 1;
        }, "Floor");
        TYPE.method((L, a) -> {
            new RbxVector2(RbxVector3.sign(a.x), RbxVector3.sign(a.y)).push(L);
            return 1;
        }, "Sign");
        TYPE.method((L, a) -> {
            float x = a.x, y = a.y;
            int n = L.lua_gettop();
            for (int i = 1; i <= n; i++) {
                RbxVector2 b = check(L, i);
                if (b.x > x) x = b.x;
                if (b.y > y) y = b.y;
            }
            new RbxVector2(x, y).push(L);
            return 1;
        }, "Max");
        TYPE.method((L, a) -> {
            float x = a.x, y = a.y;
            int n = L.lua_gettop();
            for (int i = 1; i <= n; i++) {
                RbxVector2 b = check(L, i);
                if (b.x < x) x = b.x;
                if (b.y < y) y = b.y;
            }
            new RbxVector2(x, y).push(L);
            return 1;
        }, "Min");
        TYPE.method((L, a) -> {
            RbxVector2 b = check(L, 1);
            float eps = Meta.fuzzyEps(L, 2);
            L.lua_pushboolean(Math.abs(a.x - b.x) <= eps && Math.abs(a.y - b.y) <= eps);
            return 1;
        }, "FuzzyEq");
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__add", L -> {
            RbxVector2 a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "Vector2");
            if (b == null) return Meta.arithArg(L, 2, "Vector2");
            new RbxVector2(a.x + b.x, a.y + b.y).push(L);
            return 1;
        });
        TYPE.meta("__sub", L -> {
            RbxVector2 a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "Vector2");
            if (b == null) return Meta.arithArg(L, 2, "Vector2");
            new RbxVector2(a.x - b.x, a.y - b.y).push(L);
            return 1;
        });
        TYPE.meta("__mul", L -> {
            RbxVector2 a = to(L, 1), b = to(L, 2);
            if (a != null && b != null) new RbxVector2(a.x * b.x, a.y * b.y).push(L);
            else if (a != null && L.lua_type(2) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(2);
                new RbxVector2(a.x * s, a.y * s).push(L);
            } else if (b != null && L.lua_type(1) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(1);
                new RbxVector2(s * b.x, s * b.y).push(L);
            } else L.luaL_errorPlain("attempt to multiply a Vector2 with an incompatible value type or nil");
            return 1;
        });
        TYPE.meta("__div", L -> {
            RbxVector2 a = to(L, 1), b = to(L, 2);
            if (a != null && b != null) new RbxVector2(a.x / b.x, a.y / b.y).push(L);
            else if (a != null && L.lua_type(2) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(2);
                new RbxVector2(a.x / s, a.y / s).push(L);
            } else if (b != null && L.lua_type(1) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(1);
                new RbxVector2(s / b.x, s / b.y).push(L);
            } else L.luaL_errorPlain("attempt to divide a Vector2 with an incompatible value type or nil");
            return 1;
        });
        TYPE.meta("__idiv", L -> {
            RbxVector2 a = to(L, 1), b = to(L, 2);
            if (a != null && b != null) new RbxVector2((float) Math.floor(a.x / b.x), (float) Math.floor(a.y / b.y)).push(L);
            else if (a != null && L.lua_type(2) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(2);
                new RbxVector2((float) Math.floor(a.x / s), (float) Math.floor(a.y / s)).push(L);
            } else if (b != null && L.lua_type(1) == Lua.LUA_TNUMBER) {
                float s = (float) L.lua_tonumber(1);
                new RbxVector2((float) Math.floor(s / b.x), (float) Math.floor(s / b.y)).push(L);
            } else L.luaL_errorPlain("attempt to divide a Vector2 with an incompatible value type or nil");
            return 1;
        });
        TYPE.meta("__unm", L -> {
            RbxVector2 a = check(L, 1);
            new RbxVector2(-a.x, -a.y).push(L);
            return 1;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 6);
        Meta.reg(L, "new", l -> {
            new RbxVector2(Meta.loose(l, 1), Meta.loose(l, 2)).push(l);
            return 1;
        });
        ZERO.push(L);
        L.lua_setfield(-2, "zero");
        ONE.push(L);
        L.lua_setfield(-2, "one");
        X_AXIS.push(L);
        L.lua_setfield(-2, "xAxis");
        Y_AXIS.push(L);
        L.lua_setfield(-2, "yAxis");
        Meta.global(L, "Vector2");
    }
}
