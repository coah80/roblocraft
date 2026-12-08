package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class RbxRay {
    public final LuaVector origin;
    public final LuaVector direction;

    static final Meta.Type<RbxRay> TYPE = new Meta.Type<>("Ray", RbxTypes.TAG_RAY, RbxRay.class);

    public RbxRay(LuaVector origin, LuaVector direction) {
        this.origin = origin;
        this.direction = direction;
    }

    public static RbxRay from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxRay check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxRay opt(LuaState L, int idx, RbxRay def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxRay to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    public RbxRay unit() {
        return new RbxRay(origin, RbxVector3.unit(direction));
    }

    public LuaVector closestPoint(LuaVector p) {
        float dx = p.x - origin.x, dy = p.y - origin.y, dz = p.z - origin.z;
        float t = (direction.x * dx + direction.y * dy + direction.z * dz)
            / (direction.x * direction.x + direction.y * direction.y + direction.z * direction.z);
        if (t < 0) return origin;
        return RbxVector3.add(origin, RbxVector3.scale(direction, t));
    }

    public float distance(LuaVector p) {
        return RbxVector3.magnitude(RbxVector3.sub(closestPoint(p), p));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxRay r && r.origin.veceq(origin) && r.direction.veceq(direction);
    }

    @Override
    public int hashCode() {
        return Meta.hash(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z);
    }

    @Override
    public String toString() {
        return "{" + Meta.g(origin.x) + ", " + Meta.g(origin.y) + ", " + Meta.g(origin.z) + "}, {" + Meta.g(direction.x) + ", "
            + Meta.g(direction.y) + ", " + Meta.g(direction.z) + "}";
    }

    static {
        TYPE.props("Origin", "Direction", "Unit", "unit");
        TYPE.tostring(RbxRay::toString);
        TYPE.getter((L, r, key) -> {
            switch (key) {
                case "Origin" -> RbxVector3.push(L, r.origin);
                case "Direction" -> RbxVector3.push(L, r.direction);
                case "Unit", "unit" -> r.unit().push(L);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, r) -> {
            RbxVector3.push(L, r.closestPoint(RbxVector3.check(L, 1)));
            return 1;
        }, "ClosestPoint");
        TYPE.method((L, r) -> {
            L.lua_pushnumber(r.distance(RbxVector3.check(L, 1)));
            return 1;
        }, "Distance");
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            LuaVector o = RbxVector3.opt(l, 1, RbxVector3.ZERO);
            LuaVector d = RbxVector3.opt(l, 2, RbxVector3.ZERO);
            new RbxRay(o, d).push(l);
            return 1;
        });
        Meta.global(L, "Ray");
    }
}
