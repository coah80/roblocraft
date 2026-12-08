package com.roblocraft.luau.vm;

@FunctionalInterface
public interface LuaCFunction {
    int call(LuaState L);
}
