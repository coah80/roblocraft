package com.roblocraft.luau.vm;

public interface LuaEmbedderGc {
    interface MarkRef {
        void call(LuaState L, int ref);
    }

    void call(LuaState L, MarkRef markref);
}
