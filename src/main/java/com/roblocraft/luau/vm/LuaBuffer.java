package com.roblocraft.luau.vm;

public final class LuaBuffer {
    public final byte[] data;

    public LuaBuffer(int len) {
        this.data = new byte[len];
    }
}
