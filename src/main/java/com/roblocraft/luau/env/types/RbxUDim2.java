package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxUDim2 {
    public final RbxUDim x;
    public final RbxUDim y;

    public static final RbxUDim2 ZERO = new RbxUDim2(RbxUDim.ZERO, RbxUDim.ZERO);

    static final Meta.Type<RbxUDim2> TYPE = new Meta.Type<>("UDim2", RbxTypes.TAG_UDIM2, RbxUDim2.class);

    public RbxUDim2(RbxUDim x, RbxUDim y) {
        this.x = x;
        this.y = y;
    }

    public RbxUDim2(float xScale, int xOffset, float yScale, int yOffset) {
        this(new RbxUDim(xScale, xOffset), new RbxUDim(yScale, yOffset));
    }

    public static RbxUDim2 from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxUDim2 check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxUDim2 opt(LuaState L, int idx, RbxUDim2 def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxUDim2 to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    public RbxUDim2 lerp(RbxUDim2 o, float t) {
        return new RbxUDim2(x.lerp(o.x, t), y.lerp(o.y, t));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxUDim2 u && u.x.equals(x) && u.y.equals(y);
    }

    @Override
    public int hashCode() {
        return x.hashCode() * 31 + y.hashCode();
    }

    @Override
    public String toString() {
        return "{" + x + "}, {" + y + "}";
    }

    static {
        TYPE.props("X", "Y", "Width", "Height");
        TYPE.tostring(RbxUDim2::toString);
        TYPE.getter((L, u, key) -> {
            switch (key) {
                case "X", "Width" -> u.x.push(L);
                case "Y", "Height" -> u.y.push(L);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, u) -> {
            RbxUDim2 g = check(L, 1);
            u.lerp(g, Meta.castFloat(L, 2)).push(L);
            return 1;
        }, "Lerp", "lerp");
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__add", L -> {
            RbxUDim2 a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "UDim2");
            if (b == null) return Meta.arithArg(L, 2, "UDim2");
            new RbxUDim2(a.x.add(b.x), a.y.add(b.y)).push(L);
            return 1;
        });
        TYPE.meta("__sub", L -> {
            RbxUDim2 a = to(L, 1), b = to(L, 2);
            if (a == null) return Meta.arithArg(L, 1, "UDim2");
            if (b == null) return Meta.arithArg(L, 2, "UDim2");
            new RbxUDim2(a.x.sub(b.x), a.y.sub(b.y)).push(L);
            return 1;
        });
        TYPE.meta("__unm", L -> {
            RbxUDim2 a = check(L, 1);
            new RbxUDim2(new RbxUDim(-a.x.scale, -a.x.offset), new RbxUDim(-a.y.scale, -a.y.offset)).push(L);
            return 1;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 3);
        Meta.reg(L, "new", l -> {
            RbxUDim ux = RbxUDim.to(l, 1);
            if (ux != null) {
                new RbxUDim2(ux, RbxUDim.check(l, 2)).push(l);
                return 1;
            }
            new RbxUDim2(Meta.loose(l, 1), RbxUDim.optOffset(l, 2), Meta.loose(l, 3), RbxUDim.optOffset(l, 4)).push(l);
            return 1;
        });
        Meta.reg(L, "fromScale", l -> {
            new RbxUDim2(Meta.loose(l, 1), 0, Meta.loose(l, 2), 0).push(l);
            return 1;
        });
        Meta.reg(L, "fromOffset", l -> {
            new RbxUDim2(0f, RbxUDim.optOffset(l, 1), 0f, RbxUDim.optOffset(l, 2)).push(l);
            return 1;
        });
        Meta.global(L, "UDim2");
    }
}
