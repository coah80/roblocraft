package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxColorSequenceKeypoint {
    public final float time;
    public final RbxColor3 value;

    static final Meta.Type<RbxColorSequenceKeypoint> TYPE =
        new Meta.Type<>("ColorSequenceKeypoint", RbxTypes.TAG_COLORSEQUENCEKEYPOINT, RbxColorSequenceKeypoint.class);

    public RbxColorSequenceKeypoint(float time, RbxColor3 value) {
        this.time = time;
        this.value = value;
    }

    public static RbxColorSequenceKeypoint from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxColorSequenceKeypoint check(LuaState L, int idx) {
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
        return o instanceof RbxColorSequenceKeypoint k && k.time == time && k.value.equals(value);
    }

    @Override
    public int hashCode() {
        return Meta.hash(time) * 31 + value.hashCode();
    }

    @Override
    public String toString() {
        return Meta.g6(time) + " " + Meta.g6(value.r) + " " + Meta.g6(value.g) + " " + Meta.g6(value.b) + " 0 ";
    }

    static {
        TYPE.props("Time", "Value");
        TYPE.tostring(RbxColorSequenceKeypoint::toString);
        TYPE.getter((L, k, key) -> {
            switch (key) {
                case "Time" -> L.lua_pushnumber(k.time);
                case "Value" -> k.value.push(L);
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
            float t = Meta.num(l, 1);
            RbxColor3 color = RbxColor3.to(l, 2);
            if (color == null) l.luaL_errorPlain("could not parse arg #2 to ColorSequenceKeypoint.new(), Color3 expected.");
            new RbxColorSequenceKeypoint(t, color).push(l);
            return 1;
        });
        Meta.global(L, "ColorSequenceKeypoint");
    }
}
