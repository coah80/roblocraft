package com.roblocraft.luau.vm;

public final class Lua {
    private Lua() {}

    public static final int LUA_MULTRET = -1;

    public static final int LUAI_MAXCSTACK = 8000;
    public static final int LUAI_MAXCALLS = 20000;
    public static final int LUAI_MAXCCALLS = 200;
    public static final int LUA_MINSTACK = 20;
    public static final int LUA_IDSIZE = 256;
    public static final int LUA_BUFFERSIZE = 512;
    public static final int LUA_UTAG_LIMIT = 128;
    public static final int LUA_LUTAG_LIMIT = 128;
    public static final int LUA_MAXCAPTURES = 32;
    public static final int UTAG_PROXY = LUA_UTAG_LIMIT + 1;
    public static final int UTAG_IDTOR = LUA_UTAG_LIMIT;
    public static final int LUA_VECTOR_SIZE = 3;

    public static final int LUA_REGISTRYINDEX = -LUAI_MAXCSTACK - 2000;
    public static final int LUA_ENVIRONINDEX = -LUAI_MAXCSTACK - 2001;
    public static final int LUA_GLOBALSINDEX = -LUAI_MAXCSTACK - 2002;

    public static int lua_upvalueindex(int i) {
        return LUA_GLOBALSINDEX - i;
    }

    public static boolean lua_ispseudo(int i) {
        return i <= LUA_REGISTRYINDEX;
    }

    public static final int LUA_OK = 0;
    public static final int LUA_YIELD = 1;
    public static final int LUA_ERRRUN = 2;
    public static final int LUA_ERRSYNTAX = 3;
    public static final int LUA_ERRMEM = 4;
    public static final int LUA_ERRERR = 5;
    public static final int LUA_BREAK = 6;

    public static final int LUA_CORUN = 0;
    public static final int LUA_COSUS = 1;
    public static final int LUA_CONOR = 2;
    public static final int LUA_COFIN = 3;
    public static final int LUA_COERR = 4;

    public static final int LUA_TNONE = -1;
    public static final int LUA_TNIL = 0;
    public static final int LUA_TBOOLEAN = 1;
    public static final int LUA_TLIGHTUSERDATA = 2;
    public static final int LUA_TNUMBER = 3;
    public static final int LUA_TVECTOR = 4;
    public static final int LUA_TSTRING = 5;
    public static final int LUA_TTABLE = 6;
    public static final int LUA_TFUNCTION = 7;
    public static final int LUA_TUSERDATA = 8;
    public static final int LUA_TTHREAD = 9;
    public static final int LUA_TBUFFER = 10;
    public static final int LUA_T_COUNT = 11;

    public static final String[] luaT_typenames = {
        "nil", "boolean", "userdata", "number", "vector", "string", "table", "function", "userdata", "thread", "buffer"
    };

    public static final int LUA_GCSTOP = 0;
    public static final int LUA_GCRESTART = 1;
    public static final int LUA_GCCOLLECT = 2;
    public static final int LUA_GCCOUNT = 3;
    public static final int LUA_GCCOUNTB = 4;
    public static final int LUA_GCISRUNNING = 5;
    public static final int LUA_GCSTEP = 6;
    public static final int LUA_GCSETGOAL = 7;
    public static final int LUA_GCSETSTEPMUL = 8;
    public static final int LUA_GCSETSTEPSIZE = 9;
    public static final int LUA_GCISPAUSED = 10;

    public static final int LUA_NOREF = -1;
    public static final int LUA_REFNIL = 0;

    public static final int TM_INDEX = 0;
    public static final int TM_NEWINDEX = 1;
    public static final int TM_MODE = 2;
    public static final int TM_NAMECALL = 3;
    public static final int TM_CALL = 4;
    public static final int TM_ITER = 5;
    public static final int TM_LEN = 6;
    public static final int TM_EQ = 7;
    public static final int TM_ADD = 8;
    public static final int TM_SUB = 9;
    public static final int TM_MUL = 10;
    public static final int TM_DIV = 11;
    public static final int TM_IDIV = 12;
    public static final int TM_MOD = 13;
    public static final int TM_POW = 14;
    public static final int TM_UNM = 15;
    public static final int TM_LT = 16;
    public static final int TM_LE = 17;
    public static final int TM_CONCAT = 18;
    public static final int TM_TYPE = 19;
    public static final int TM_METATABLE = 20;
    public static final int TM_N = 21;

    public static final String[] luaT_eventname = {
        "__index", "__newindex", "__mode", "__namecall", "__call", "__iter", "__len", "__eq", "__add", "__sub",
        "__mul", "__div", "__idiv", "__mod", "__pow", "__unm", "__lt", "__le", "__concat", "__type", "__metatable"
    };

    public static final int EXTRA_STACK = 5;
    public static final int BASIC_CI_SIZE = 8;
    public static final int BASIC_STACK_SIZE = 2 * LUA_MINSTACK;

    public static final int LUA_CALLINFO_RETURN = 1;
    public static final int LUA_CALLINFO_HANDLE = 2;
    public static final int LUA_CALLINFO_NATIVE = 4;
    public static final int LUA_CALLINFO_OPYIELD = 8;
    public static final int LUA_CALLINFO_PCALL = 16;

    public static final int PCRLUA = 0;
    public static final int PCRC = 1;
    public static final int PCRYIELD = 2;
    public static final int C_CALL_YIELD = -1;
    public static final int SCHEDULED_REENTRY = 0x7f;

    public static final String LUA_MEMERRMSG = "not enough memory";
    public static final String LUA_ERRERRMSG = "error in error handling";
}
