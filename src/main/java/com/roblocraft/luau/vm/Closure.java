package com.roblocraft.luau.vm;

public final class Closure {
    public boolean isC;
    public int nupvalues;
    public int stacksize;
    public boolean preload;
    public LuaTable env;

    public LuaCFunction f;
    public LuaContinuation cont;
    public String debugname;

    public Proto p;
    public Object[] upvals;

    public static final Object[] NO_UPVALS = new Object[0];
}
