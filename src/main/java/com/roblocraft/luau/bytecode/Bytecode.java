package com.roblocraft.luau.bytecode;

import java.util.Arrays;

public final class Bytecode {
    private Bytecode() {
    }

    public static final int LOP_NOP = 0;
    public static final int LOP_BREAK = 1;
    public static final int LOP_LOADNIL = 2;
    public static final int LOP_LOADB = 3;
    public static final int LOP_LOADN = 4;
    public static final int LOP_LOADK = 5;
    public static final int LOP_MOVE = 6;
    public static final int LOP_GETGLOBAL = 7;
    public static final int LOP_SETGLOBAL = 8;
    public static final int LOP_GETUPVAL = 9;
    public static final int LOP_SETUPVAL = 10;
    public static final int LOP_CLOSEUPVALS = 11;
    public static final int LOP_GETIMPORT = 12;
    public static final int LOP_GETTABLE = 13;
    public static final int LOP_SETTABLE = 14;
    public static final int LOP_GETTABLEKS = 15;
    public static final int LOP_SETTABLEKS = 16;
    public static final int LOP_GETTABLEN = 17;
    public static final int LOP_SETTABLEN = 18;
    public static final int LOP_NEWCLOSURE = 19;
    public static final int LOP_NAMECALL = 20;
    public static final int LOP_CALL = 21;
    public static final int LOP_RETURN = 22;
    public static final int LOP_JUMP = 23;
    public static final int LOP_JUMPBACK = 24;
    public static final int LOP_JUMPIF = 25;
    public static final int LOP_JUMPIFNOT = 26;
    public static final int LOP_JUMPIFEQ = 27;
    public static final int LOP_JUMPIFLE = 28;
    public static final int LOP_JUMPIFLT = 29;
    public static final int LOP_JUMPIFNOTEQ = 30;
    public static final int LOP_JUMPIFNOTLE = 31;
    public static final int LOP_JUMPIFNOTLT = 32;
    public static final int LOP_ADD = 33;
    public static final int LOP_SUB = 34;
    public static final int LOP_MUL = 35;
    public static final int LOP_DIV = 36;
    public static final int LOP_MOD = 37;
    public static final int LOP_POW = 38;
    public static final int LOP_ADDK = 39;
    public static final int LOP_SUBK = 40;
    public static final int LOP_MULK = 41;
    public static final int LOP_DIVK = 42;
    public static final int LOP_MODK = 43;
    public static final int LOP_POWK = 44;
    public static final int LOP_AND = 45;
    public static final int LOP_OR = 46;
    public static final int LOP_ANDK = 47;
    public static final int LOP_ORK = 48;
    public static final int LOP_CONCAT = 49;
    public static final int LOP_NOT = 50;
    public static final int LOP_MINUS = 51;
    public static final int LOP_LENGTH = 52;
    public static final int LOP_NEWTABLE = 53;
    public static final int LOP_DUPTABLE = 54;
    public static final int LOP_SETLIST = 55;
    public static final int LOP_FORNPREP = 56;
    public static final int LOP_FORNLOOP = 57;
    public static final int LOP_FORGLOOP = 58;
    public static final int LOP_FORGPREP_INEXT = 59;
    public static final int LOP_FASTCALL3 = 60;
    public static final int LOP_FORGPREP_NEXT = 61;
    public static final int LOP_NATIVECALL = 62;
    public static final int LOP_GETVARARGS = 63;
    public static final int LOP_DUPCLOSURE = 64;
    public static final int LOP_PREPVARARGS = 65;
    public static final int LOP_LOADKX = 66;
    public static final int LOP_JUMPX = 67;
    public static final int LOP_FASTCALL = 68;
    public static final int LOP_COVERAGE = 69;
    public static final int LOP_CAPTURE = 70;
    public static final int LOP_SUBRK = 71;
    public static final int LOP_DIVRK = 72;
    public static final int LOP_FASTCALL1 = 73;
    public static final int LOP_FASTCALL2 = 74;
    public static final int LOP_FASTCALL2K = 75;
    public static final int LOP_FORGPREP = 76;
    public static final int LOP_JUMPXEQKNIL = 77;
    public static final int LOP_JUMPXEQKB = 78;
    public static final int LOP_JUMPXEQKN = 79;
    public static final int LOP_JUMPXEQKS = 80;
    public static final int LOP_IDIV = 81;
    public static final int LOP_IDIVK = 82;
    public static final int LOP_GETUDATAKS = 83;
    public static final int LOP_SETUDATAKS = 84;
    public static final int LOP_NAMECALLUDATA = 85;
    public static final int LOP_NEWCLASSMEMBER = 86;
    public static final int LOP_CALLFB = 87;
    public static final int LOP_CMPPROTO = 88;
    public static final int LOP_FASTPCALL = 89;
    public static final int LOP_NEWCLASS = 90;
    public static final int LOP__COUNT = 91;

    public static final int LBC_VERSION_MIN = 3;
    public static final int LBC_VERSION_MAX = 14;
    public static final int LBC_VERSION_TARGET = 9;
    public static final int LBC_VERSION_CLASSES = 100;
    public static final int LBC_TYPE_VERSION_MIN = 1;
    public static final int LBC_TYPE_VERSION_MAX = 3;
    public static final int LBC_TYPE_VERSION_TARGET = 3;
    public static final int LBC_CONSTANT_NIL = 0;
    public static final int LBC_CONSTANT_BOOLEAN = 1;
    public static final int LBC_CONSTANT_NUMBER = 2;
    public static final int LBC_CONSTANT_STRING = 3;
    public static final int LBC_CONSTANT_IMPORT = 4;
    public static final int LBC_CONSTANT_TABLE = 5;
    public static final int LBC_CONSTANT_CLOSURE = 6;
    public static final int LBC_CONSTANT_VECTOR = 7;
    public static final int LBC_CONSTANT_TABLE_WITH_CONSTANTS = 8;
    public static final int LBC_CONSTANT_INTEGER = 9;
    public static final int LBC_CONSTANT_CLASS_SHAPE = 10;
    public static final int LBC_CONSTANT_VECTORD = 11;
    public static final int LBC_CONSTANT__COUNT = 12;

    public static final int LBC_TYPE_NIL = 0;
    public static final int LBC_TYPE_BOOLEAN = 1;
    public static final int LBC_TYPE_NUMBER = 2;
    public static final int LBC_TYPE_STRING = 3;
    public static final int LBC_TYPE_TABLE = 4;
    public static final int LBC_TYPE_FUNCTION = 5;
    public static final int LBC_TYPE_THREAD = 6;
    public static final int LBC_TYPE_USERDATA = 7;
    public static final int LBC_TYPE_VECTOR = 8;
    public static final int LBC_TYPE_BUFFER = 9;
    public static final int LBC_TYPE_INTEGER = 10;
    public static final int LBC_TYPE_ANY = 15;
    public static final int LBC_TYPE_TAGGED_USERDATA_BASE = 64;
    public static final int LBC_TYPE_TAGGED_USERDATA_END = 64 + 32;
    public static final int LBC_TYPE_OPTIONAL_BIT = 1 << 7;
    public static final int LBC_TYPE_INVALID = 256;

    public static final int LBF_NONE = 0;
    public static final int LBF_ASSERT = 1;
    public static final int LBF_MATH_ABS = 2;
    public static final int LBF_MATH_ACOS = 3;
    public static final int LBF_MATH_ASIN = 4;
    public static final int LBF_MATH_ATAN2 = 5;
    public static final int LBF_MATH_ATAN = 6;
    public static final int LBF_MATH_CEIL = 7;
    public static final int LBF_MATH_COSH = 8;
    public static final int LBF_MATH_COS = 9;
    public static final int LBF_MATH_DEG = 10;
    public static final int LBF_MATH_EXP = 11;
    public static final int LBF_MATH_FLOOR = 12;
    public static final int LBF_MATH_FMOD = 13;
    public static final int LBF_MATH_FREXP = 14;
    public static final int LBF_MATH_LDEXP = 15;
    public static final int LBF_MATH_LOG10 = 16;
    public static final int LBF_MATH_LOG = 17;
    public static final int LBF_MATH_MAX = 18;
    public static final int LBF_MATH_MIN = 19;
    public static final int LBF_MATH_MODF = 20;
    public static final int LBF_MATH_POW = 21;
    public static final int LBF_MATH_RAD = 22;
    public static final int LBF_MATH_SINH = 23;
    public static final int LBF_MATH_SIN = 24;
    public static final int LBF_MATH_SQRT = 25;
    public static final int LBF_MATH_TANH = 26;
    public static final int LBF_MATH_TAN = 27;
    public static final int LBF_BIT32_ARSHIFT = 28;
    public static final int LBF_BIT32_BAND = 29;
    public static final int LBF_BIT32_BNOT = 30;
    public static final int LBF_BIT32_BOR = 31;
    public static final int LBF_BIT32_BXOR = 32;
    public static final int LBF_BIT32_BTEST = 33;
    public static final int LBF_BIT32_EXTRACT = 34;
    public static final int LBF_BIT32_LROTATE = 35;
    public static final int LBF_BIT32_LSHIFT = 36;
    public static final int LBF_BIT32_REPLACE = 37;
    public static final int LBF_BIT32_RROTATE = 38;
    public static final int LBF_BIT32_RSHIFT = 39;
    public static final int LBF_TYPE = 40;
    public static final int LBF_STRING_BYTE = 41;
    public static final int LBF_STRING_CHAR = 42;
    public static final int LBF_STRING_LEN = 43;
    public static final int LBF_TYPEOF = 44;
    public static final int LBF_STRING_SUB = 45;
    public static final int LBF_MATH_CLAMP = 46;
    public static final int LBF_MATH_SIGN = 47;
    public static final int LBF_MATH_ROUND = 48;
    public static final int LBF_RAWSET = 49;
    public static final int LBF_RAWGET = 50;
    public static final int LBF_RAWEQUAL = 51;
    public static final int LBF_TABLE_INSERT = 52;
    public static final int LBF_TABLE_UNPACK = 53;
    public static final int LBF_VECTOR = 54;
    public static final int LBF_BIT32_COUNTLZ = 55;
    public static final int LBF_BIT32_COUNTRZ = 56;
    public static final int LBF_SELECT_VARARG = 57;
    public static final int LBF_RAWLEN = 58;
    public static final int LBF_BIT32_EXTRACTK = 59;
    public static final int LBF_GETMETATABLE = 60;
    public static final int LBF_SETMETATABLE = 61;
    public static final int LBF_TONUMBER = 62;
    public static final int LBF_TOSTRING = 63;
    public static final int LBF_BIT32_BYTESWAP = 64;
    public static final int LBF_BUFFER_READI8 = 65;
    public static final int LBF_BUFFER_READU8 = 66;
    public static final int LBF_BUFFER_WRITEU8 = 67;
    public static final int LBF_BUFFER_READI16 = 68;
    public static final int LBF_BUFFER_READU16 = 69;
    public static final int LBF_BUFFER_WRITEU16 = 70;
    public static final int LBF_BUFFER_READI32 = 71;
    public static final int LBF_BUFFER_READU32 = 72;
    public static final int LBF_BUFFER_WRITEU32 = 73;
    public static final int LBF_BUFFER_READF32 = 74;
    public static final int LBF_BUFFER_WRITEF32 = 75;
    public static final int LBF_BUFFER_READF64 = 76;
    public static final int LBF_BUFFER_WRITEF64 = 77;
    public static final int LBF_VECTOR_MAGNITUDE = 78;
    public static final int LBF_VECTOR_NORMALIZE = 79;
    public static final int LBF_VECTOR_CROSS = 80;
    public static final int LBF_VECTOR_DOT = 81;
    public static final int LBF_VECTOR_FLOOR = 82;
    public static final int LBF_VECTOR_CEIL = 83;
    public static final int LBF_VECTOR_ABS = 84;
    public static final int LBF_VECTOR_SIGN = 85;
    public static final int LBF_VECTOR_CLAMP = 86;
    public static final int LBF_VECTOR_MIN = 87;
    public static final int LBF_VECTOR_MAX = 88;
    public static final int LBF_MATH_LERP = 89;
    public static final int LBF_VECTOR_LERP = 90;
    public static final int LBF_MATH_ISNAN = 91;
    public static final int LBF_MATH_ISINF = 92;
    public static final int LBF_MATH_ISFINITE = 93;
    public static final int LBF_INTEGER_CREATE = 94;
    public static final int LBF_INTEGER_TONUMBER = 95;
    public static final int LBF_INTEGER_NEG = 96;
    public static final int LBF_INTEGER_ADD = 97;
    public static final int LBF_INTEGER_SUB = 98;
    public static final int LBF_INTEGER_MUL = 99;
    public static final int LBF_INTEGER_DIV = 100;
    public static final int LBF_INTEGER_MIN = 101;
    public static final int LBF_INTEGER_MAX = 102;
    public static final int LBF_INTEGER_REM = 103;
    public static final int LBF_INTEGER_IDIV = 104;
    public static final int LBF_INTEGER_UDIV = 105;
    public static final int LBF_INTEGER_UREM = 106;
    public static final int LBF_INTEGER_MOD = 107;
    public static final int LBF_INTEGER_CLAMP = 108;
    public static final int LBF_INTEGER_BAND = 109;
    public static final int LBF_INTEGER_BOR = 110;
    public static final int LBF_INTEGER_BNOT = 111;
    public static final int LBF_INTEGER_BXOR = 112;
    public static final int LBF_INTEGER_LT = 113;
    public static final int LBF_INTEGER_LE = 114;
    public static final int LBF_INTEGER_ULT = 115;
    public static final int LBF_INTEGER_ULE = 116;
    public static final int LBF_INTEGER_GT = 117;
    public static final int LBF_INTEGER_GE = 118;
    public static final int LBF_INTEGER_UGT = 119;
    public static final int LBF_INTEGER_UGE = 120;
    public static final int LBF_INTEGER_LSHIFT = 121;
    public static final int LBF_INTEGER_RSHIFT = 122;
    public static final int LBF_INTEGER_ARSHIFT = 123;
    public static final int LBF_INTEGER_LROTATE = 124;
    public static final int LBF_INTEGER_RROTATE = 125;
    public static final int LBF_INTEGER_EXTRACT = 126;
    public static final int LBF_INTEGER_BTEST = 127;
    public static final int LBF_INTEGER_COUNTRZ = 128;
    public static final int LBF_INTEGER_COUNTLZ = 129;
    public static final int LBF_INTEGER_BSWAP = 130;
    public static final int LBF_BUFFER_READINTEGER = 131;
    public static final int LBF_BUFFER_WRITEINTEGER = 132;

    public static final int LCT_VAL = 0;
    public static final int LCT_REF = 1;
    public static final int LCT_UPVAL = 2;

    public static final int LPF_NATIVE_MODULE = 1 << 0;
    public static final int LPF_NATIVE_COLD = 1 << 1;
    public static final int LPF_NATIVE_FUNCTION = 1 << 2;
    public static final int LPF_INLINABLE = 1 << 3;
    public static final int LPF_USES_EXPORT = 1 << 4;

    public static final int LFT_CALLTARGET = 0;

    public static final int LUAU_INSN_FBSLOT_SEALED = 0xFFFFFFFF;

    private static final byte[] OP_LEN = new byte[LOP__COUNT];
    private static final boolean[] JUMP_D = new boolean[LOP__COUNT];
    private static final boolean[] FAST_CALL = new boolean[LOP__COUNT];
    private static final boolean[] SKIP_C = new boolean[LOP__COUNT];
    private static final boolean[] FALLTHROUGH = new boolean[LOP__COUNT];
    private static final boolean[] LOOP_JUMP = new boolean[LOP__COUNT];

    static {
        Arrays.fill(OP_LEN, (byte) 1);
        Arrays.fill(FALLTHROUGH, true);
        int[] len2 = {
            LOP_GETGLOBAL,
            LOP_SETGLOBAL,
            LOP_GETIMPORT,
            LOP_GETTABLEKS,
            LOP_SETTABLEKS,
            LOP_NAMECALL,
            LOP_JUMPIFEQ,
            LOP_JUMPIFLE,
            LOP_JUMPIFLT,
            LOP_JUMPIFNOTEQ,
            LOP_JUMPIFNOTLE,
            LOP_JUMPIFNOTLT,
            LOP_NEWTABLE,
            LOP_SETLIST,
            LOP_FORGLOOP,
            LOP_LOADKX,
            LOP_FASTCALL2,
            LOP_FASTCALL2K,
            LOP_FASTCALL3,
            LOP_JUMPXEQKNIL,
            LOP_JUMPXEQKB,
            LOP_JUMPXEQKN,
            LOP_JUMPXEQKS,
            LOP_GETUDATAKS,
            LOP_SETUDATAKS,
            LOP_NAMECALLUDATA,
            LOP_NEWCLASSMEMBER,
            LOP_CALLFB,
            LOP_CMPPROTO,
            LOP_NEWCLASS
        };
        for (int op : len2)
            OP_LEN[op] = 2;
        int[] jumpD = {
            LOP_JUMP,
            LOP_JUMPIF,
            LOP_JUMPIFNOT,
            LOP_JUMPIFEQ,
            LOP_JUMPIFLE,
            LOP_JUMPIFLT,
            LOP_JUMPIFNOTEQ,
            LOP_JUMPIFNOTLE,
            LOP_JUMPIFNOTLT,
            LOP_FORNPREP,
            LOP_FORNLOOP,
            LOP_FORGPREP,
            LOP_FORGLOOP,
            LOP_FORGPREP_INEXT,
            LOP_FORGPREP_NEXT,
            LOP_JUMPBACK,
            LOP_JUMPXEQKNIL,
            LOP_JUMPXEQKB,
            LOP_JUMPXEQKN,
            LOP_JUMPXEQKS,
            LOP_CMPPROTO
        };
        for (int op : jumpD)
            JUMP_D[op] = true;
        int[] fast = {
            LOP_FASTCALL,
            LOP_FASTCALL1,
            LOP_FASTCALL2,
            LOP_FASTCALL2K,
            LOP_FASTCALL3,
            LOP_FASTPCALL
        };
        for (int op : fast)
            FAST_CALL[op] = true;
        SKIP_C[LOP_LOADB] = true;
        FALLTHROUGH[LOP_RETURN] = false;
        FALLTHROUGH[LOP_JUMP] = false;
        FALLTHROUGH[LOP_JUMPBACK] = false;
        FALLTHROUGH[LOP_JUMPX] = false;
        FALLTHROUGH[LOP_FORGPREP] = false;
        FALLTHROUGH[LOP_FORGPREP_NEXT] = false;
        FALLTHROUGH[LOP_FORGPREP_INEXT] = false;
        LOOP_JUMP[LOP_JUMPBACK] = true;
        LOOP_JUMP[LOP_FORGLOOP] = true;
        LOOP_JUMP[LOP_FORNLOOP] = true;
    }

    public static int LUAU_INSN_OP(int insn) {
        return insn & 0xff;
    }

    public static int LUAU_INSN_A(int insn) {
        return (insn >>> 8) & 0xff;
    }

    public static int LUAU_INSN_B(int insn) {
        return (insn >>> 16) & 0xff;
    }

    public static int LUAU_INSN_C(int insn) {
        return (insn >>> 24) & 0xff;
    }

    public static int LUAU_INSN_D(int insn) {
        return insn >> 16;
    }

    public static int LUAU_INSN_E(int insn) {
        return insn >> 8;
    }

    public static int LUAU_INSN_AUX_A(int aux) {
        return aux & 0xff;
    }

    public static int LUAU_INSN_AUX_B(int aux) {
        return (aux >>> 8) & 0xff;
    }

    public static int LUAU_INSN_AUX_KV(int aux) {
        return aux & 0xffffff;
    }

    public static int LUAU_INSN_AUX_KB(int aux) {
        return aux & 0x1;
    }

    public static int LUAU_INSN_AUX_NOT(int aux) {
        return aux >>> 31;
    }

    public static int LUAU_INSN_AUX_KV16(int aux) {
        return aux & 0xffff;
    }

    public static int LUAU_INSN_AUX_SLOT(int aux) {
        return aux >>> 16;
    }

    public static int getOpLength(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return 1;
        return OP_LEN[op];
    }

    public static boolean isFastCall(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return false;
        return FAST_CALL[op];
    }

    public static boolean isJumpD(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return false;
        return JUMP_D[op];
    }

    public static boolean isSkipC(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return false;
        return SKIP_C[op];
    }

    public static int getJumpTarget(int insn, int pc) {
        int op = LUAU_INSN_OP(insn);
        if (isJumpD(op))
            return pc + LUAU_INSN_D(insn) + 1;
        else if (isFastCall(op))
            return pc + LUAU_INSN_C(insn) + 2;
        else if (isSkipC(op) && LUAU_INSN_C(insn) != 0)
            return pc + LUAU_INSN_C(insn) + 1;
        else if (op == LOP_JUMPX)
            return pc + LUAU_INSN_E(insn) + 1;
        else
            return -1;
    }

    public static boolean isFallthrough(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return true;
        return FALLTHROUGH[op];
    }

    public static boolean isLoopJump(int op) {
        if (op < 0 || op >= LOP__COUNT)
            return false;
        return LOOP_JUMP[op];
    }

    public static int readU8(byte[] data, int[] offset) {
        int value = data[offset[0]] & 0xff;
        offset[0]++;
        return value;
    }

    public static int readInt(byte[] data, int[] offset) {
        int o = offset[0];
        int value = (data[o] & 0xff)
            | ((data[o + 1] & 0xff) << 8)
            | ((data[o + 2] & 0xff) << 16)
            | ((data[o + 3] & 0xff) << 24);
        offset[0] = o + 4;
        return value;
    }

    public static float readFloat(byte[] data, int[] offset) {
        return Float.intBitsToFloat(readInt(data, offset));
    }

    public static double readDouble(byte[] data, int[] offset) {
        int lo = readInt(data, offset);
        int hi = readInt(data, offset);
        long bits = (lo & 0xffffffffL) | ((long) hi << 32);
        return Double.longBitsToDouble(bits);
    }

    public static long readVarInt64(byte[] data, int[] offset) {
        long result = 0;
        int shift = 0;
        int b;
        do {
            b = readU8(data, offset);
            result |= (long) (b & 127) << shift;
            shift += 7;
        } while ((b & 128) != 0);
        return result;
    }

    public static int readVarInt(byte[] data, int[] offset) {
        return (int) readVarInt64(data, offset);
    }
}
