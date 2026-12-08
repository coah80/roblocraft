package com.roblocraft.luau.vm;

@FunctionalInterface
public interface LuaContinuation {
    int call(LuaState L, int status);
}
