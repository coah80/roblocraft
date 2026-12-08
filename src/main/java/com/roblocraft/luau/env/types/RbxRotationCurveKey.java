package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;

public final class RbxRotationCurveKey {
    public float time;
    public RbxCFrame value;
    public RbxEnumItem interpolation;
    public float left;
    public float right;

    static final Meta.Type<RbxRotationCurveKey> TYPE =
        new Meta.Type<>("RotationCurveKey", RbxTypes.TAG_ROTATIONCURVEKEY, RbxRotationCurveKey.class);

    public RbxRotationCurveKey(float time, RbxCFrame value, RbxEnumItem interpolation, float left, float right) {
        this.time = time;
        this.value = value;
        this.interpolation = interpolation;
        this.left = left;
        this.right = right;
    }

    public static RbxRotationCurveKey from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxRotationCurveKey check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxRotationCurveKey to(LuaState L, int idx) {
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

    static RbxCFrame coerce(LuaState L, int idx) {
        RbxCFrame c = RbxCFrame.from(L.luaA_toobject(idx));
        if (c == null) return RbxCFrame.IDENTITY;
        float[] q = c.quaternion();
        return RbxCFrame.fromQuaternion(0f, 0f, 0f, q[0], q[1], q[2], q[3]);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxRotationCurveKey k && k.time == time && k.value.equals(value)
            && k.interpolation == interpolation && k.left == left && k.right == right;
    }

    @Override
    public int hashCode() {
        return (Meta.hash(time, left, right) * 31 + value.hashCode()) * 31 + interpolation.value;
    }

    @Override
    public String toString() {
        return "{" + interpolation.name + ", " + Meta.f(time) + ", " + value + ", " + Meta.f(left) + ", " + Meta.f(right)
            + "}";
    }

    static {
        TYPE.props("Time", "Value", "Interpolation", "LeftTangent", "RightTangent");
        TYPE.tostring(RbxRotationCurveKey::toString);
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__index", L -> {
            RbxRotationCurveKey self = TYPE.to(L, 1);
            String key = L.lua_type(2) == Lua.LUA_TSTRING ? L.lua_tostring(2) : null;
            if (self != null && key != null) {
                switch (key) {
                    case "Time" -> {
                        L.lua_pushnumber(self.time);
                        return 1;
                    }
                    case "Value" -> {
                        self.value.push(L);
                        return 1;
                    }
                    case "Interpolation" -> {
                        self.interpolation.push(L);
                        return 1;
                    }
                    case "LeftTangent" -> {
                        L.lua_pushnumber(self.left);
                        return 1;
                    }
                    case "RightTangent" -> {
                        L.lua_pushnumber(self.right);
                        return 1;
                    }
                }
            }
            L.luaL_errorPlain("'%s' is not a valid member of RotationCurveKey", key != null ? key : Meta.keyName(L, 2));
            return 0;
        });
        TYPE.meta("__newindex", L -> {
            RbxRotationCurveKey self = TYPE.to(L, 1);
            String key = L.lua_type(2) == Lua.LUA_TSTRING ? L.lua_tostring(2) : null;
            if (self != null && key != null) {
                switch (key) {
                    case "Time" -> {
                        self.time = (float) L.luaL_checknumber(3);
                        return 0;
                    }
                    case "Value" -> {
                        self.value = coerce(L, 3);
                        return 0;
                    }
                    case "Interpolation" -> {
                        self.interpolation = interp(L, 3);
                        return 0;
                    }
                    case "LeftTangent" -> {
                        self.left = (float) L.luaL_checknumber(3);
                        return 0;
                    }
                    case "RightTangent" -> {
                        self.right = (float) L.luaL_checknumber(3);
                        return 0;
                    }
                }
            }
            L.luaL_errorPlain("'%s' is not a valid member of RotationCurveKey", key != null ? key : Meta.keyName(L, 2));
            return 0;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            new RbxRotationCurveKey((float) l.lua_tonumber(1), coerce(l, 2), interp(l, 3), 0f, 0f).push(l);
            return 1;
        });
        Meta.global(L, "RotationCurveKey");
    }
}
