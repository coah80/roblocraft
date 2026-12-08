package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxNumberRange {
    public final float min;
    public final float max;

    static final Meta.Type<RbxNumberRange> TYPE = new Meta.Type<>("NumberRange", RbxTypes.TAG_NUMBERRANGE, RbxNumberRange.class);

    public RbxNumberRange(float min, float max) {
        this.min = min;
        this.max = max;
    }

    public static RbxNumberRange from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxNumberRange check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxNumberRange r && r.min == min && r.max == max;
    }

    @Override
    public int hashCode() {
        return Meta.hash(min, max);
    }

    @Override
    public String toString() {
        return Meta.g6(min) + " " + Meta.g6(max) + " ";
    }

    static {
        TYPE.props("Min", "Max");
        TYPE.tostring(RbxNumberRange::toString);
        TYPE.getter((L, r, key) -> {
            switch (key) {
                case "Min" -> L.lua_pushnumber(r.min);
                case "Max" -> L.lua_pushnumber(r.max);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            float a = Meta.num(l, 1);
            float b = Meta.optNum(l, 2, a);
            if (b < a) l.luaL_errorPlain("NumberRange: invalid range");
            new RbxNumberRange(a, b).push(l);
            return 1;
        });
        Meta.global(L, "NumberRange");
    }
}
