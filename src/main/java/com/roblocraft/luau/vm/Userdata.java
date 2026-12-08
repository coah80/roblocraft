package com.roblocraft.luau.vm;

public final class Userdata {
    public Object data;
    public int tag;
    public int len;
    public LuaTable metatable;
    public LuaDestructor dtor;
}
