package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxRay;
import com.roblocraft.luau.vm.LuaVector;
import java.util.function.Consumer;

public final class Mouse extends Instance {
    public String icon = "";
    public Instance targetFilter;

    Mouse(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    protected int memorySize() {
        return 512;
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Mouse m = (Mouse) copy;
        m.icon = icon;
        m.targetFilter = targetFilter;
    }

    @Override
    protected void remapReferences(java.util.Map<Instance, Instance> map) {
        Instance mapped = map.get(targetFilter);
        if (mapped != null) targetFilter = mapped;
    }

    @Override
    protected void traceExtra(Consumer<Object> marker) {
        if (targetFilter != null) marker.accept(targetFilter.userdata(env));
    }

    public Pick pick() {
        Pick viewed = env.view != null ? env.view.mouse() : null;
        if (viewed != null) return viewed;
        Pick p = new Pick();
        p.hit = RbxCFrame.IDENTITY;
        p.origin = RbxCFrame.IDENTITY;
        p.unit = new RbxRay(new LuaVector(0f, 0f, 0f), new LuaVector(0f, 0f, -1f));
        p.surface = "Top";
        return p;
    }

    public static final class Pick {
        public RbxCFrame hit = RbxCFrame.IDENTITY;
        public RbxCFrame origin = RbxCFrame.IDENTITY;
        public RbxRay unit;
        public Instance target;
        public double x, y, viewX, viewY;
        public String surface = "Top";
    }
}
