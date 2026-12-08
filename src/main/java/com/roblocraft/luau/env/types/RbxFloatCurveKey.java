package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;

public final class RbxFloatCurveKey {
    public float time;
    public float value;
    public RbxEnumItem interpolation;
    public Float left;
    public Float right;

    static final Meta.Type<RbxFloatCurveKey> TYPE =
        new Meta.Type<>("FloatCurveKey", RbxTypes.TAG_FLOATCURVEKEY, RbxFloatCurveKey.class);

    public RbxFloatCurveKey(float time, float value, RbxEnumItem interpolation, Float left, Float right) {
        this.time = time;
        this.value = value;
        this.interpolation = interpolation;
        this.left = left;
        this.right = right;
    }

    public static RbxFloatCurveKey from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxFloatCurveKey check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxFloatCurveKey to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    static RbxEnumItem interp(LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) return RbxEnumItem.get("KeyInterpolationMode", "Cubic");
        RbxEnumItem it = RbxEnumItem.from(L.luaA_toobject(idx));
        if (it == null || !it.isA("KeyInterpolationMode")) L.luaL_error("Invalid value for enum 'KeyInterpolationMode'");
        return it;
    }

    static Float optTangent(LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) return null;
        return (float) L.luaL_checknumber(idx);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxFloatCurveKey k && k.time == time && k.value == value && k.interpolation == interpolation
            && (k.left == null ? left == null : k.left.equals(left))
            && (k.right == null ? right == null : k.right.equals(right));
    }

    @Override
    public int hashCode() {
        int h = Meta.hash(time, value) * 31 + interpolation.value;
        h = h * 31 + (left == null ? 0 : Float.hashCode(left));
        h = h * 31 + (right == null ? 0 : Float.hashCode(right));
        return h;
    }

    @Override
    public String toString() {
        return "{" + interpolation.name + ", " + Meta.f(time) + ", " + Meta.f(value) + ", "
            + (left == null ? "nil" : Meta.f(left)) + ", " + (right == null ? "nil" : Meta.f(right)) + "}";
    }

    static {
        TYPE.props("Time", "Value", "Interpolation", "LeftTangent", "RightTangent");
        TYPE.tostring(RbxFloatCurveKey::toString);
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__index", L -> {
            RbxFloatCurveKey self = TYPE.to(L, 1);
            String key = L.lua_type(2) == Lua.LUA_TSTRING ? L.lua_tostring(2) : null;
            if (self != null && key != null) {
                switch (key) {
                    case "Time" -> {
                        L.lua_pushnumber(self.time);
                        return 1;
                    }
                    case "Value" -> {
                        L.lua_pushnumber(self.value);
                        return 1;
                    }
                    case "Interpolation" -> {
                        self.interpolation.push(L);
                        return 1;
                    }
                    case "LeftTangent" -> {
                        if (self.left == null) L.lua_pushnil();
                        else L.lua_pushnumber(self.left);
                        return 1;
                    }
                    case "RightTangent" -> {
                        if (self.right == null) L.lua_pushnil();
                        else L.lua_pushnumber(self.right);
                        return 1;
                    }
                }
            }
            L.luaL_errorPlain("'%s' is not a valid member of FloatCurveKey", key != null ? key : Meta.keyName(L, 2));
            return 0;
        });
        TYPE.meta("__newindex", L -> {
            RbxFloatCurveKey self = TYPE.to(L, 1);
            String key = L.lua_type(2) == Lua.LUA_TSTRING ? L.lua_tostring(2) : null;
            if (self != null && key != null) {
                switch (key) {
                    case "Time" -> {
                        self.time = (float) L.luaL_checknumber(3);
                        return 0;
                    }
                    case "Value" -> {
                        self.value = (float) L.luaL_checknumber(3);
                        return 0;
                    }
                    case "Interpolation" -> {
                        self.interpolation = interp(L, 3);
                        return 0;
                    }
                    case "LeftTangent" -> {
                        self.left = optTangent(L, 3);
                        return 0;
                    }
                    case "RightTangent" -> {
                        self.right = optTangent(L, 3);
                        return 0;
                    }
                }
            }
            L.luaL_errorPlain("'%s' is not a valid member of FloatCurveKey", key != null ? key : Meta.keyName(L, 2));
            return 0;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            new RbxFloatCurveKey((float) l.lua_tonumber(1), (float) l.lua_tonumber(2), interp(l, 3), null, null).push(l);
            return 1;
        });
        Meta.global(L, "FloatCurveKey");
    }
}
