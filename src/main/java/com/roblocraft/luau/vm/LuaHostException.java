package com.roblocraft.luau.vm;

public final class LuaHostException extends RuntimeException {
    public LuaHostException(String message) {
        super(message, null, false, false);
    }
}
