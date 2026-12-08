package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxUDim {
    public final float scale;
    public final int offset;

    public static final RbxUDim ZERO = new RbxUDim(0f, 0);

    static final Meta.Type<RbxUDim> TYPE = new Meta.Type<>("UDim", RbxTypes.TAG_UDIM, RbxUDim.class);

    public RbxUDim(float scale, int offset) {
        this.scale = scale;
        this.offset = offset;
    }

    public static RbxUDim from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxUDim check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxUDim opt(LuaState L, int idx, RbxUDim def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxUDim to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    static int toOffset(double d) {
        return (int) d;
    }

    static int optOffset(LuaState L, int idx) {
        return toOffset(L.lua_tonumber(idx));
    }

    public RbxUDim add(RbxUDim o) {
        return new RbxUDim(scale + o.scale, offset + o.offset);
    }

    public RbxUDim sub(RbxUDim o) {
        return new RbxUDim(scale - o.scale, offset - o.offset);
    }

    public RbxUDim lerp(RbxUDim o, float t) {
        return new RbxUDim(scale + (o.scale - scale) * t, toOffset(offset + (o.offset - offset) * t));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxUDim u && u.scale == scale && u.offset == offset;
    }

    @Override
    public int hashCode() {
        return Meta.hash(scale) * 31 + offset;
    }

    @Override
    public String toString() {
        return Meta.g(scale) + ", " + offset;
    }

    static {
        TYPE.props("Scale", "Offset");
        TYPE.tostring(RbxUDim::toString);
        TYPE.getter((L, u, key) -> {
            switch (key) {
                case "Scale" -> L.lua_pushnumber(u.scale);
                case "Offset" -> L.lua_pushnumber(u.offset);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__add", L -> {
            RbxUDim a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "UDim");
            if (b == null) return Meta.arithArg(L, 2, "UDim");
            a.add(b).push(L);
            return 1;
        });
        TYPE.meta("__sub", L -> {
            RbxUDim a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "UDim");
            if (b == null) return Meta.arithArg(L, 2, "UDim");
            a.sub(b).push(L);
            return 1;
        });
        TYPE.meta("__unm", L -> {
            RbxUDim a = check(L, 1);
            new RbxUDim(-a.scale, -a.offset).push(L);
            return 1;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            new RbxUDim(Meta.loose(l, 1), optOffset(l, 2)).push(l);
            return 1;
        });
        Meta.global(L, "UDim");
    }
}
