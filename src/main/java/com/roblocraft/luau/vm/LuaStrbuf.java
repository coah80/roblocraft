package com.roblocraft.luau.vm;

public final class LuaStrbuf {
    private final LuaState L;
    public final StringBuilder sb = new StringBuilder();

    LuaStrbuf(LuaState L) {
        this.L = L;
    }

    public void luaL_addchar(char c) {
        sb.append(c);
    }

    public void luaL_addstring(String s) {
        sb.append(s);
    }

    public void luaL_addlstring(String s) {
        sb.append(s);
    }

    public void luaL_addlstring(String s, int off, int len) {
        sb.append(s, off, off + len);
    }

    public void luaL_addvalue() {
        String s = L.lua_tolstring(-1);
        if (s != null) {
            sb.append(s);
            L.lua_pop(1);
        }
    }

    public void luaL_addvalueany(int idx) {
        switch (L.lua_type(idx)) {
            case Lua.LUA_TNIL -> sb.append("nil");
            case Lua.LUA_TBOOLEAN -> sb.append(L.lua_toboolean(idx) ? "true" : "false");
            case Lua.LUA_TNUMBER -> sb.append(LObject.num2str(L.lua_tonumber(idx)));
            case Lua.LUA_TSTRING -> sb.append(L.lua_tolstring(idx));
            default -> {
                L.luaL_tolstring(idx);
                luaL_addvalue();
            }
        }
    }

    public int length() {
        return sb.length();
    }

    public void luaL_pushresult() {
        L.lua_pushlstring(sb.toString());
    }
}
