package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxRaycastParams extends QueryParams {
    boolean ignoreWater;
    float margin;
    float sizeGradient;

    static final Meta.Type<RbxRaycastParams> TYPE = new Meta.Type<>("RaycastParams", RbxTypes.TAG_RAYCASTPARAMS, RbxRaycastParams.class);

    public RbxRaycastParams() {}
    public RbxRaycastParams(Object[] excluded){filter=java.util.Arrays.stream(excluded).filter(java.util.Objects::nonNull).toArray();}
    public RbxRaycastParams(boolean respect){respectCanCollide=respect;}

    public synchronized boolean ignoreWater() {
        return ignoreWater;
    }

    public static RbxRaycastParams from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxRaycastParams check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxRaycastParams opt(LuaState L, int idx) {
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
        return "RaycastParams{IgnoreWater=" + bool(ignoreWater) + ", Margin=" + Meta.g(margin) + ", SizeGradient=" + Meta.g(sizeGradient) + ", BruteForceAllSlow=" + bool(bruteForceAllSlow)
            + ", RespectCanCollide=" + bool(respectCanCollide) + ", CollisionGroup=" + collisionGroup + ", FilterDescendantsInstances=" + filterText() + "}";
    }

    static {
        TYPE.props("FilterDescendantsInstances", "ExcludeInstances", "IncludeInstances", "FilterType", "IgnoreWater", "CollisionGroup",
            "RespectCanCollide", "BruteForceAllSlow", "Margin", "SizeGradient");
        TYPE.tostring(RbxRaycastParams::toString);
        TYPE.getter((L, p, key) -> {
            if (key.equals("IgnoreWater")) {
                L.lua_pushboolean(p.ignoreWater());
                return true;
            }
            if (key.equals("Margin")) {
                L.lua_pushnumber(p.margin);
                return true;
            }
            if (key.equals("SizeGradient")) {
                L.lua_pushnumber(p.sizeGradient);
                return true;
            }
            return p.get(L, key);
        });
        TYPE.setter((L, p, key) -> {
            if (key.equals("IgnoreWater")) {
                boolean v = L.lua_toboolean(3);
                synchronized (p) {
                    p.ignoreWater = v;
                }
                return true;
            }
            if (key.equals("Margin")) {
                p.margin = strictNumber(L);
                return true;
            }
            if (key.equals("SizeGradient")) {
                p.sizeGradient = strictNumber(L);
                return true;
            }
            return p.set(L, key);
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
            new RbxRaycastParams().push(l);
            return 1;
        });
        Meta.global(L, "RaycastParams");
    }
}
