package com.roblocraft.luau.vm;

public final class UpVal {
    public LuaState L;
    public int idx;
    public Object value;
    public boolean open;
    public UpVal threadnext;

    public Object get() {
        return open ? L.stack[idx] : value;
    }

    public void set(Object v) {
        if (open) L.stack[idx] = v;
        else value = v;
    }
}
