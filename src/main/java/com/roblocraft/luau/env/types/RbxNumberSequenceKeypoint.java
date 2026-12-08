package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxNumberSequenceKeypoint {
    public final float time;
    public final float value;
    public final float envelope;

    static final Meta.Type<RbxNumberSequenceKeypoint> TYPE =
        new Meta.Type<>("NumberSequenceKeypoint", RbxTypes.TAG_NUMBERSEQUENCEKEYPOINT, RbxNumberSequenceKeypoint.class);

    public RbxNumberSequenceKeypoint(float time, float value, float envelope) {
        this.time = time;
        this.value = value;
        this.envelope = envelope;
    }

    public static RbxNumberSequenceKeypoint from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxNumberSequenceKeypoint check(LuaState L, int idx) {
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
        return o instanceof RbxNumberSequenceKeypoint k && k.time == time && k.value == value && k.envelope == envelope;
    }

    @Override
    public int hashCode() {
        return Meta.hash(time, value, envelope);
    }

    @Override
    public String toString() {
        return Meta.g6(time) + " " + Meta.g6(value) + " " + Meta.g6(envelope) + " ";
    }

    static {
        TYPE.props("Time", "Value", "Envelope");
        TYPE.tostring(RbxNumberSequenceKeypoint::toString);
        TYPE.getter((L, k, key) -> {
            switch (key) {
                case "Time" -> L.lua_pushnumber(k.time);
                case "Value" -> L.lua_pushnumber(k.value);
                case "Envelope" -> L.lua_pushnumber(k.envelope);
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
            new RbxNumberSequenceKeypoint(Meta.num(l, 1), Meta.num(l, 2), Meta.optNum(l, 3, 0f)).push(l);
            return 1;
        });
        Meta.global(L, "NumberSequenceKeypoint");
    }
}
