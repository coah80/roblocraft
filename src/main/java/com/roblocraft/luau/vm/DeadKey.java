package com.roblocraft.luau.vm;

public final class DeadKey {
    public final Object ref;

    DeadKey(Object ref) {
        this.ref = ref;
    }

    static boolean collectable(Object o) {
        return o instanceof String || o instanceof LuaTable || o instanceof Closure || o instanceof Userdata || o instanceof LuaState
            || o instanceof LuaBuffer;
    }

    boolean matches(Object key) {
        if (!collectable(key)) return false;
        if (ref instanceof String s) return key instanceof String t && s.equals(t);
        return ref == key;
    }
}
