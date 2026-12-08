package com.roblocraft.luau.vm;

public abstract class LuaStateBase {
    public static final Object NONE = new Object();
    public static final int MAX_STACK_SIZE = 4 * 1024 * 1024;

    public GlobalState global;
    public int status;
    public boolean isactive;
    public boolean singlestep;
    public Object[] stack;
    public int top;
    public int base;
    public int stack_last;
    public int stacksize;
    public CallInfo[] base_ci;
    public int ci;
    public int size_ci;
    public int nCcalls;
    public int baseCcalls;
    public LuaTable gt;
    public UpVal openupval;
    public String namecall;
    public LuaTable finalizers;
    public Object userdata;
    public int cachedslot;
}
