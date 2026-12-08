package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public record RbxRegion3(LuaVector min, LuaVector max) {
    static final Meta.Type<RbxRegion3> TYPE = new Meta.Type<>("Region3", 40, RbxRegion3.class);

    public static RbxRegion3 check(LuaState l, int i) { return TYPE.check(l, i); }
    public static RbxRegion3 from(Object value) { return TYPE.from(value); }
    public Object toLua() { return TYPE.wrap(this); }
    public LuaVector size() { return new LuaVector(max.x - min.x, max.y - min.y, max.z - min.z); }
    public RbxCFrame cframe() { return new RbxCFrame((min.x + max.x) / 2, (min.y + max.y) / 2, (min.z + max.z) / 2, 1, 0, 0, 0, 1, 0, 0, 0, 1); }
    public RbxRegion3 expand(float r) {
        return new RbxRegion3(new LuaVector((float)Math.floor(min.x / r) * r, (float)Math.floor(min.y / r) * r, (float)Math.floor(min.z / r) * r),
            new LuaVector((float)Math.ceil(max.x / r) * r, (float)Math.ceil(max.y / r) * r, (float)Math.ceil(max.z / r) * r));
    }
    static void open(LuaState l) {
        TYPE.props("CFrame", "Size").getter((a, r, k) -> {
            if (k.equals("CFrame")) a.pushvalueRaw(r.cframe().toLua());
            else if (k.equals("Size")) a.pushvalueRaw(r.size());
            else return false;
            return true;
        }).tostring(r -> r.cframe().toString() + "; " + Meta.g(r.size().x) + ", " + Meta.g(r.size().y) + ", " + Meta.g(r.size().z))
        .method((a, r) -> {
            float n = Meta.num(a, 1);
            if (!(n > 0) || !Float.isFinite(n)) a.luaL_errorPlain("Resolution has to be a positive number");
            a.pushvalueRaw(r.expand(n).toLua());
            return 1;
        }, "ExpandToGrid");
        TYPE.install(l);
        l.lua_createtable(0, 1);
        Meta.reg(l, "new", a -> { a.pushvalueRaw(new RbxRegion3(RbxVector3.opt(a, 1, RbxVector3.ZERO), RbxVector3.opt(a, 2, RbxVector3.ZERO)).toLua()); return 1; });
        Meta.global(l, "Region3");
    }
}
