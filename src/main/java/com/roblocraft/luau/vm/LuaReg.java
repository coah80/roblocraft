package com.roblocraft.luau.vm;

public final class LuaReg {
    public final String name;
    public final LuaCFunction func;

    public LuaReg(String name, LuaCFunction func) {
        this.name = name;
        this.func = func;
    }
}
