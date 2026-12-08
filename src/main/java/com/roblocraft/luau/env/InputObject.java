package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaVector;

public final class InputObject extends Instance {
    public String key = "Unknown";
    public String kind = "Keyboard";
    public String state = "None";
    public LuaVector position = new LuaVector(0f, 0f, 0f);
    public LuaVector delta = new LuaVector(0f, 0f, 0f);

    @Override
    protected int memorySize() {
        return 256;
    }

    InputObject(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        InputObject o = (InputObject) copy;
        o.key = key;
        o.kind = kind;
        o.state = state;
        o.position = position;
        o.delta = delta;
    }
}
