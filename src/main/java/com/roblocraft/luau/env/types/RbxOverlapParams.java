package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxOverlapParams extends QueryParams {
    int maxParts;
    float tolerance;

    static final Meta.Type<RbxOverlapParams> TYPE = new Meta.Type<>("OverlapParams", RbxTypes.TAG_OVERLAPPARAMS, RbxOverlapParams.class);

    public RbxOverlapParams() {}

    public synchronized int maxParts() {
        return maxParts;
    }

    public synchronized float tolerance() {
        return tolerance;
    }

    public static RbxOverlapParams from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxOverlapParams check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxOverlapParams opt(LuaState L, int idx) {
        return TYPE.opt(L, idx, null);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public synchronized String toString() {
        return "OverlapParams{MaxParts=" + maxParts + ", Tolerance=" + Meta.g(tolerance) + ", BruteForceAllSlow=" + bool(bruteForceAllSlow)
            + ", RespectCanCollide=" + bool(respectCanCollide) + ", CollisionGroup=" + collisionGroup + ", FilterDescendantsInstances=" + filterText() + "}";
    }

    static {
        TYPE.props("FilterDescendantsInstances", "ExcludeInstances", "IncludeInstances", "FilterType", "MaxParts", "Tolerance",
            "CollisionGroup", "RespectCanCollide", "BruteForceAllSlow");
        TYPE.tostring(RbxOverlapParams::toString);
        TYPE.getter((L, p, key) -> {
            switch (key) {
                case "MaxParts" -> L.lua_pushnumber(p.maxParts());
                case "Tolerance" -> L.lua_pushnumber(p.tolerance());
                default -> {
                    return p.get(L, key);
                }
            }
            return true;
        });
        TYPE.setter((L, p, key) -> {
            switch (key) {
                case "MaxParts" -> {
                    int v = (int) L.lua_tonumber(3);
                    synchronized (p) {
                        p.maxParts = v;
                    }
                }
                case "Tolerance" -> {
                    float v = strictNumber(L);
                    if (v < 0f || v > 0.05f) L.luaL_errorPlain("Tolerance outside bounds: Expected 0 - 0.050000, got %s", String.format(java.util.Locale.ROOT, "%.6f", v));
                    synchronized (p) {
                        p.tolerance = v;
                    }
                }
                default -> {
                    return p.set(L, key);
                }
            }
            return true;
        });
        TYPE.method((L, p) -> {
            p.addToFilter(L);
            return 0;
        }, "AddToFilter");
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            new RbxOverlapParams().push(l);
            return 1;
        });
        Meta.global(L, "OverlapParams");
    }
}
