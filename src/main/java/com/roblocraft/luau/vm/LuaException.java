package com.roblocraft.luau.vm;

public final class LuaException extends RuntimeException {
    public final int status;

    public LuaException(int status) {
        super(null, null, false, false);
        this.status = status;
    }

    @Override
    public String getMessage() {
        return "lua_exception status " + status;
    }
}
