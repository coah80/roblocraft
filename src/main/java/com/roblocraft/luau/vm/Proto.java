package com.roblocraft.luau.vm;

public final class Proto {
    public int nups;
    public int numparams;
    public int is_vararg;
    public int maxstacksize;
    public int flags;

    public Object[] k = new Object[0];
    public int[] code = new int[0];
    public Proto[] p = new Proto[0];

    public byte[] lineinfo;
    public int[] abslineinfo;
    public int linegaplog2;
    public LocVar[] locvars = new LocVar[0];
    public String[] upvalues = new String[0];
    public String source;
    public String debugname;
    public byte[] debuginsn;

    public int linedefined;
    public int bytecodeid;
    public int funid;
}
