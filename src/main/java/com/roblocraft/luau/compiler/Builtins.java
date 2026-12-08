package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Ast;
import com.roblocraft.luau.ast.AstNameTable;
import com.roblocraft.luau.bytecode.Bytecode;

import java.util.IdentityHashMap;
import java.util.Map;

public class Builtins {
    public static class Builtin {
        public String object;
        public String method;

        public Builtin() {
        }

        public Builtin(String object, String method) {
            this.object = object;
            this.method = method;
        }

        public boolean empty() {
            return object == null && method == null;
        }

        public boolean isGlobal(String name) {
            return object == null && method != null && method.equals(name);
        }

        public boolean isMethod(String table, String name) {
            return object != null && method != null && object.equals(table) && method.equals(name);
        }
    }

    public static class BuiltinInfo {
        public static final int Flag_NoneSafe = 1 << 0;
        public int params;
        public int results;
        public int flags;

        public BuiltinInfo() {
        }

        public BuiltinInfo(int params, int results) {
            this(params, results, 0);
        }

        public BuiltinInfo(int params, int results, int flags) {
            this.params = params;
            this.results = results;
            this.flags = flags;
        }
    }

    public static Builtin getBuiltin(Ast.AstExpr node, Map<String, ValueTracking.Global> globals, IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables) {
        Ast.AstExprLocal local = node.as(Ast.AstExprLocal.class);
        if (local != null) {
            ValueTracking.Variable v = variables.get(local.local);
            return v != null && !v.written && v.init != null ? getBuiltin(v.init, globals, variables) : new Builtin();
        }
        Ast.AstExprIndexName index = node.as(Ast.AstExprIndexName.class);
        if (index != null) {
            Ast.AstExprLocal objectLocal = index.expr.as(Ast.AstExprLocal.class);
            if (objectLocal != null) {
                ValueTracking.Variable v = variables.get(objectLocal.local);
                if (v != null && !v.written && v.init != null) {
                    Ast.AstExprGlobal object = null;
                    Ast.AstExprGlobal global = v.init.as(Ast.AstExprGlobal.class);
                    if (global != null) {
                        object = global;
                    } else {
                        Ast.AstExprBinary cond = v.init.as(Ast.AstExprBinary.class);
                        if (cond != null && cond.op == Ast.AstExprBinary.Op.Or) {
                            object = cond.left.as(Ast.AstExprGlobal.class);
                        }
                    }
                    if (object != null) {
                        return ValueTracking.getGlobalState(globals, object.name) == ValueTracking.Global.Default ? new Builtin(object.name, index.index) : new Builtin();
                    }
                }
            }
            Ast.AstExprGlobal object = index.expr.as(Ast.AstExprGlobal.class);
            if (object != null) {
                return ValueTracking.getGlobalState(globals, object.name) == ValueTracking.Global.Default ? new Builtin(object.name, index.index) : new Builtin();
            }
            return new Builtin();
        }
        Ast.AstExprGlobal global = node.as(Ast.AstExprGlobal.class);
        if (global != null) {
            return ValueTracking.getGlobalState(globals, global.name) == ValueTracking.Global.Default ? new Builtin(null, global.name) : new Builtin();
        }
        return new Builtin();
    }

    public static void analyzeBuiltins(
        IdentityHashMap<Ast.AstExprCall, Integer> result,
        Map<String, ValueTracking.Global> globals,
        IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables,
        CompileOptions options,
        Ast.AstNode root,
        AstNameTable names
    ) {
        BuiltinVisitor visitor = new BuiltinVisitor(result, globals, variables, options, names);
        root.visit(visitor);
    }

    public static BuiltinInfo getBuiltinInfo(int bfid) {
        if (bfid == Bytecode.LBF_NONE) {
            return new BuiltinInfo(-1, -1);
        }
        if (bfid == Bytecode.LBF_ASSERT) {
            return new BuiltinInfo(-1, -1);
        }
        if (bfid == Bytecode.LBF_MATH_ABS || bfid == Bytecode.LBF_MATH_ACOS || bfid == Bytecode.LBF_MATH_ASIN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_ATAN2) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_ATAN || bfid == Bytecode.LBF_MATH_CEIL || bfid == Bytecode.LBF_MATH_COSH || bfid == Bytecode.LBF_MATH_COS || bfid == Bytecode.LBF_MATH_DEG || bfid == Bytecode.LBF_MATH_EXP || bfid == Bytecode.LBF_MATH_FLOOR) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_FMOD) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_FREXP) {
            return new BuiltinInfo(1, 2, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_LDEXP) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_LOG10) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_LOG) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_MATH_MAX || bfid == Bytecode.LBF_MATH_MIN) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_MATH_MODF) {
            return new BuiltinInfo(1, 2, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_POW) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_RAD || bfid == Bytecode.LBF_MATH_SINH || bfid == Bytecode.LBF_MATH_SIN || bfid == Bytecode.LBF_MATH_SQRT || bfid == Bytecode.LBF_MATH_TANH || bfid == Bytecode.LBF_MATH_TAN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BIT32_ARSHIFT) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BIT32_BAND) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_BNOT) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BIT32_BOR || bfid == Bytecode.LBF_BIT32_BXOR || bfid == Bytecode.LBF_BIT32_BTEST) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_EXTRACT) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_LROTATE || bfid == Bytecode.LBF_BIT32_LSHIFT) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BIT32_REPLACE) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_RROTATE || bfid == Bytecode.LBF_BIT32_RSHIFT) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_TYPE) {
            return new BuiltinInfo(1, 1);
        }
        if (bfid == Bytecode.LBF_STRING_BYTE) {
            return new BuiltinInfo(-1, -1);
        }
        if (bfid == Bytecode.LBF_STRING_CHAR) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_STRING_LEN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_TYPEOF) {
            return new BuiltinInfo(1, 1);
        }
        if (bfid == Bytecode.LBF_STRING_SUB) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_MATH_CLAMP) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_SIGN || bfid == Bytecode.LBF_MATH_ROUND) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_RAWSET) {
            return new BuiltinInfo(3, 1);
        }
        if (bfid == Bytecode.LBF_RAWGET || bfid == Bytecode.LBF_RAWEQUAL) {
            return new BuiltinInfo(2, 1);
        }
        if (bfid == Bytecode.LBF_TABLE_INSERT) {
            return new BuiltinInfo(-1, 0);
        }
        if (bfid == Bytecode.LBF_TABLE_UNPACK) {
            return new BuiltinInfo(-1, -1);
        }
        if (bfid == Bytecode.LBF_VECTOR) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_COUNTLZ || bfid == Bytecode.LBF_BIT32_COUNTRZ) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_SELECT_VARARG) {
            return new BuiltinInfo(-1, -1);
        }
        if (bfid == Bytecode.LBF_RAWLEN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BIT32_EXTRACTK) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_GETMETATABLE) {
            return new BuiltinInfo(1, 1);
        }
        if (bfid == Bytecode.LBF_SETMETATABLE) {
            return new BuiltinInfo(2, 1);
        }
        if (bfid == Bytecode.LBF_TONUMBER) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_TOSTRING) {
            return new BuiltinInfo(1, 1);
        }
        if (bfid == Bytecode.LBF_BIT32_BYTESWAP) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BUFFER_READI8 || bfid == Bytecode.LBF_BUFFER_READU8 || bfid == Bytecode.LBF_BUFFER_READI16 || bfid == Bytecode.LBF_BUFFER_READU16 || bfid == Bytecode.LBF_BUFFER_READI32 || bfid == Bytecode.LBF_BUFFER_READU32 || bfid == Bytecode.LBF_BUFFER_READF32 || bfid == Bytecode.LBF_BUFFER_READF64) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BUFFER_WRITEU8 || bfid == Bytecode.LBF_BUFFER_WRITEU16 || bfid == Bytecode.LBF_BUFFER_WRITEU32 || bfid == Bytecode.LBF_BUFFER_WRITEF32 || bfid == Bytecode.LBF_BUFFER_WRITEF64 || bfid == Bytecode.LBF_BUFFER_WRITEINTEGER) {
            return new BuiltinInfo(3, 0, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_BUFFER_READINTEGER) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_VECTOR_MAGNITUDE || bfid == Bytecode.LBF_VECTOR_NORMALIZE) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_VECTOR_CROSS || bfid == Bytecode.LBF_VECTOR_DOT) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_VECTOR_FLOOR || bfid == Bytecode.LBF_VECTOR_CEIL || bfid == Bytecode.LBF_VECTOR_ABS || bfid == Bytecode.LBF_VECTOR_SIGN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_VECTOR_CLAMP) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_VECTOR_MIN || bfid == Bytecode.LBF_VECTOR_MAX) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_VECTOR_LERP) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_LERP) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_ISNAN) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_ISINF) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_MATH_ISFINITE) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_INTEGER_BAND || bfid == Bytecode.LBF_INTEGER_BOR || bfid == Bytecode.LBF_INTEGER_BXOR || bfid == Bytecode.LBF_INTEGER_BTEST || bfid == Bytecode.LBF_INTEGER_MIN || bfid == Bytecode.LBF_INTEGER_MAX) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_INTEGER_EXTRACT) {
            return new BuiltinInfo(-1, 1);
        }
        if (bfid == Bytecode.LBF_INTEGER_BNOT || bfid == Bytecode.LBF_INTEGER_BSWAP || bfid == Bytecode.LBF_INTEGER_NEG || bfid == Bytecode.LBF_INTEGER_COUNTLZ || bfid == Bytecode.LBF_INTEGER_COUNTRZ || bfid == Bytecode.LBF_INTEGER_TONUMBER || bfid == Bytecode.LBF_INTEGER_CREATE) {
            return new BuiltinInfo(1, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_INTEGER_CLAMP) {
            return new BuiltinInfo(3, 1, BuiltinInfo.Flag_NoneSafe);
        }
        if (bfid == Bytecode.LBF_INTEGER_ADD || bfid == Bytecode.LBF_INTEGER_SUB || bfid == Bytecode.LBF_INTEGER_DIV || bfid == Bytecode.LBF_INTEGER_REM || bfid == Bytecode.LBF_INTEGER_UDIV || bfid == Bytecode.LBF_INTEGER_UREM || bfid == Bytecode.LBF_INTEGER_MOD || bfid == Bytecode.LBF_INTEGER_MUL || bfid == Bytecode.LBF_INTEGER_IDIV || bfid == Bytecode.LBF_INTEGER_LT || bfid == Bytecode.LBF_INTEGER_LE || bfid == Bytecode.LBF_INTEGER_ULT || bfid == Bytecode.LBF_INTEGER_ULE || bfid == Bytecode.LBF_INTEGER_GT || bfid == Bytecode.LBF_INTEGER_GE || bfid == Bytecode.LBF_INTEGER_UGT || bfid == Bytecode.LBF_INTEGER_UGE || bfid == Bytecode.LBF_INTEGER_LSHIFT || bfid == Bytecode.LBF_INTEGER_RSHIFT || bfid == Bytecode.LBF_INTEGER_ARSHIFT || bfid == Bytecode.LBF_INTEGER_LROTATE || bfid == Bytecode.LBF_INTEGER_RROTATE) {
            return new BuiltinInfo(2, 1, BuiltinInfo.Flag_NoneSafe);
        }
        throw new IllegalStateException();
    }

    static int getBuiltinFunctionId(Builtin builtin, CompileOptions options) {
        if (builtin.isGlobal("assert")) {
            return Bytecode.LBF_ASSERT;
        }
        if (builtin.isGlobal("type")) {
            return Bytecode.LBF_TYPE;
        }
        if (builtin.isGlobal("typeof")) {
            return Bytecode.LBF_TYPEOF;
        }
        if (builtin.isGlobal("rawset")) {
            return Bytecode.LBF_RAWSET;
        }
        if (builtin.isGlobal("rawget")) {
            return Bytecode.LBF_RAWGET;
        }
        if (builtin.isGlobal("rawequal")) {
            return Bytecode.LBF_RAWEQUAL;
        }
        if (builtin.isGlobal("rawlen")) {
            return Bytecode.LBF_RAWLEN;
        }
        if (builtin.isGlobal("unpack")) {
            return Bytecode.LBF_TABLE_UNPACK;
        }
        if (builtin.isGlobal("select")) {
            return Bytecode.LBF_SELECT_VARARG;
        }
        if (builtin.isGlobal("getmetatable")) {
            return Bytecode.LBF_GETMETATABLE;
        }
        if (builtin.isGlobal("setmetatable")) {
            return Bytecode.LBF_SETMETATABLE;
        }
        if (builtin.isGlobal("tonumber")) {
            return Bytecode.LBF_TONUMBER;
        }
        if (builtin.isGlobal("tostring")) {
            return Bytecode.LBF_TOSTRING;
        }
        if (nameIs(builtin.object, "math")) {
            if (nameIs(builtin.method, "abs")) {
                return Bytecode.LBF_MATH_ABS;
            }
            if (nameIs(builtin.method, "acos")) {
                return Bytecode.LBF_MATH_ACOS;
            }
            if (nameIs(builtin.method, "asin")) {
                return Bytecode.LBF_MATH_ASIN;
            }
            if (nameIs(builtin.method, "atan2")) {
                return Bytecode.LBF_MATH_ATAN2;
            }
            if (nameIs(builtin.method, "atan")) {
                return Bytecode.LBF_MATH_ATAN;
            }
            if (nameIs(builtin.method, "ceil")) {
                return Bytecode.LBF_MATH_CEIL;
            }
            if (nameIs(builtin.method, "cosh")) {
                return Bytecode.LBF_MATH_COSH;
            }
            if (nameIs(builtin.method, "cos")) {
                return Bytecode.LBF_MATH_COS;
            }
            if (nameIs(builtin.method, "deg")) {
                return Bytecode.LBF_MATH_DEG;
            }
            if (nameIs(builtin.method, "exp")) {
                return Bytecode.LBF_MATH_EXP;
            }
            if (nameIs(builtin.method, "floor")) {
                return Bytecode.LBF_MATH_FLOOR;
            }
            if (nameIs(builtin.method, "fmod")) {
                return Bytecode.LBF_MATH_FMOD;
            }
            if (nameIs(builtin.method, "frexp")) {
                return Bytecode.LBF_MATH_FREXP;
            }
            if (nameIs(builtin.method, "ldexp")) {
                return Bytecode.LBF_MATH_LDEXP;
            }
            if (nameIs(builtin.method, "log10")) {
                return Bytecode.LBF_MATH_LOG10;
            }
            if (nameIs(builtin.method, "log")) {
                return Bytecode.LBF_MATH_LOG;
            }
            if (nameIs(builtin.method, "max")) {
                return Bytecode.LBF_MATH_MAX;
            }
            if (nameIs(builtin.method, "min")) {
                return Bytecode.LBF_MATH_MIN;
            }
            if (nameIs(builtin.method, "modf")) {
                return Bytecode.LBF_MATH_MODF;
            }
            if (nameIs(builtin.method, "pow")) {
                return Bytecode.LBF_MATH_POW;
            }
            if (nameIs(builtin.method, "rad")) {
                return Bytecode.LBF_MATH_RAD;
            }
            if (nameIs(builtin.method, "sinh")) {
                return Bytecode.LBF_MATH_SINH;
            }
            if (nameIs(builtin.method, "sin")) {
                return Bytecode.LBF_MATH_SIN;
            }
            if (nameIs(builtin.method, "sqrt")) {
                return Bytecode.LBF_MATH_SQRT;
            }
            if (nameIs(builtin.method, "tanh")) {
                return Bytecode.LBF_MATH_TANH;
            }
            if (nameIs(builtin.method, "tan")) {
                return Bytecode.LBF_MATH_TAN;
            }
            if (nameIs(builtin.method, "clamp")) {
                return Bytecode.LBF_MATH_CLAMP;
            }
            if (nameIs(builtin.method, "sign")) {
                return Bytecode.LBF_MATH_SIGN;
            }
            if (nameIs(builtin.method, "round")) {
                return Bytecode.LBF_MATH_ROUND;
            }
            if (nameIs(builtin.method, "lerp")) {
                return Bytecode.LBF_MATH_LERP;
            }
            if (nameIs(builtin.method, "isnan")) {
                return Bytecode.LBF_MATH_ISNAN;
            }
            if (nameIs(builtin.method, "isinf")) {
                return Bytecode.LBF_MATH_ISINF;
            }
            if (nameIs(builtin.method, "isfinite")) {
                return Bytecode.LBF_MATH_ISFINITE;
            }
        }
        if (nameIs(builtin.object, "bit32")) {
            if (nameIs(builtin.method, "arshift")) {
                return Bytecode.LBF_BIT32_ARSHIFT;
            }
            if (nameIs(builtin.method, "band")) {
                return Bytecode.LBF_BIT32_BAND;
            }
            if (nameIs(builtin.method, "bnot")) {
                return Bytecode.LBF_BIT32_BNOT;
            }
            if (nameIs(builtin.method, "bor")) {
                return Bytecode.LBF_BIT32_BOR;
            }
            if (nameIs(builtin.method, "bxor")) {
                return Bytecode.LBF_BIT32_BXOR;
            }
            if (nameIs(builtin.method, "btest")) {
                return Bytecode.LBF_BIT32_BTEST;
            }
            if (nameIs(builtin.method, "extract")) {
                return Bytecode.LBF_BIT32_EXTRACT;
            }
            if (nameIs(builtin.method, "lrotate")) {
                return Bytecode.LBF_BIT32_LROTATE;
            }
            if (nameIs(builtin.method, "lshift")) {
                return Bytecode.LBF_BIT32_LSHIFT;
            }
            if (nameIs(builtin.method, "replace")) {
                return Bytecode.LBF_BIT32_REPLACE;
            }
            if (nameIs(builtin.method, "rrotate")) {
                return Bytecode.LBF_BIT32_RROTATE;
            }
            if (nameIs(builtin.method, "rshift")) {
                return Bytecode.LBF_BIT32_RSHIFT;
            }
            if (nameIs(builtin.method, "countlz")) {
                return Bytecode.LBF_BIT32_COUNTLZ;
            }
            if (nameIs(builtin.method, "countrz")) {
                return Bytecode.LBF_BIT32_COUNTRZ;
            }
            if (nameIs(builtin.method, "byteswap")) {
                return Bytecode.LBF_BIT32_BYTESWAP;
            }
        }
        if (nameIs(builtin.object, "string")) {
            if (nameIs(builtin.method, "byte")) {
                return Bytecode.LBF_STRING_BYTE;
            }
            if (nameIs(builtin.method, "char")) {
                return Bytecode.LBF_STRING_CHAR;
            }
            if (nameIs(builtin.method, "len")) {
                return Bytecode.LBF_STRING_LEN;
            }
            if (nameIs(builtin.method, "sub")) {
                return Bytecode.LBF_STRING_SUB;
            }
        }
        if (nameIs(builtin.object, "table")) {
            if (nameIs(builtin.method, "insert")) {
                return Bytecode.LBF_TABLE_INSERT;
            }
            if (nameIs(builtin.method, "unpack")) {
                return Bytecode.LBF_TABLE_UNPACK;
            }
        }
        if (nameIs(builtin.object, "buffer")) {
            if (nameIs(builtin.method, "readi8")) {
                return Bytecode.LBF_BUFFER_READI8;
            }
            if (nameIs(builtin.method, "readu8")) {
                return Bytecode.LBF_BUFFER_READU8;
            }
            if (nameIs(builtin.method, "writei8") || nameIs(builtin.method, "writeu8")) {
                return Bytecode.LBF_BUFFER_WRITEU8;
            }
            if (nameIs(builtin.method, "readi16")) {
                return Bytecode.LBF_BUFFER_READI16;
            }
            if (nameIs(builtin.method, "readu16")) {
                return Bytecode.LBF_BUFFER_READU16;
            }
            if (nameIs(builtin.method, "writei16") || nameIs(builtin.method, "writeu16")) {
                return Bytecode.LBF_BUFFER_WRITEU16;
            }
            if (nameIs(builtin.method, "readi32")) {
                return Bytecode.LBF_BUFFER_READI32;
            }
            if (nameIs(builtin.method, "readu32")) {
                return Bytecode.LBF_BUFFER_READU32;
            }
            if (nameIs(builtin.method, "writei32") || nameIs(builtin.method, "writeu32")) {
                return Bytecode.LBF_BUFFER_WRITEU32;
            }
            if (nameIs(builtin.method, "readf32")) {
                return Bytecode.LBF_BUFFER_READF32;
            }
            if (nameIs(builtin.method, "writef32")) {
                return Bytecode.LBF_BUFFER_WRITEF32;
            }
            if (nameIs(builtin.method, "readf64")) {
                return Bytecode.LBF_BUFFER_READF64;
            }
            if (nameIs(builtin.method, "writef64")) {
                return Bytecode.LBF_BUFFER_WRITEF64;
            }
        }
        if (nameIs(builtin.object, "vector")) {
            if (nameIs(builtin.method, "create")) {
                return Bytecode.LBF_VECTOR;
            }
            if (nameIs(builtin.method, "magnitude")) {
                return Bytecode.LBF_VECTOR_MAGNITUDE;
            }
            if (nameIs(builtin.method, "normalize")) {
                return Bytecode.LBF_VECTOR_NORMALIZE;
            }
            if (nameIs(builtin.method, "cross")) {
                return Bytecode.LBF_VECTOR_CROSS;
            }
            if (nameIs(builtin.method, "dot")) {
                return Bytecode.LBF_VECTOR_DOT;
            }
            if (nameIs(builtin.method, "floor")) {
                return Bytecode.LBF_VECTOR_FLOOR;
            }
            if (nameIs(builtin.method, "ceil")) {
                return Bytecode.LBF_VECTOR_CEIL;
            }
            if (nameIs(builtin.method, "abs")) {
                return Bytecode.LBF_VECTOR_ABS;
            }
            if (nameIs(builtin.method, "sign")) {
                return Bytecode.LBF_VECTOR_SIGN;
            }
            if (nameIs(builtin.method, "clamp")) {
                return Bytecode.LBF_VECTOR_CLAMP;
            }
            if (nameIs(builtin.method, "min")) {
                return Bytecode.LBF_VECTOR_MIN;
            }
            if (nameIs(builtin.method, "max")) {
                return Bytecode.LBF_VECTOR_MAX;
            }
            if (nameIs(builtin.method, "lerp")) {
                return Bytecode.LBF_VECTOR_LERP;
            }
        }
        if (options.vectorCtor != null) {
            if (options.vectorLib != null) {
                if (builtin.isMethod(options.vectorLib, options.vectorCtor)) {
                    return Bytecode.LBF_VECTOR;
                }
            } else if (builtin.isGlobal(options.vectorCtor)) {
                return Bytecode.LBF_VECTOR;
            }
        }
        return -1;
    }

    private static boolean nameIs(String name, String literal) {
        return name != null && name.equals(literal);
    }

    private static final class BuiltinVisitor extends Ast.AstVisitor {
        final IdentityHashMap<Ast.AstExprCall, Integer> result;
        final boolean[] builtinIsDisabled = new boolean[256];
        final Map<String, ValueTracking.Global> globals;
        final IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables;
        final CompileOptions options;
        final AstNameTable names;

        BuiltinVisitor(
            IdentityHashMap<Ast.AstExprCall, Integer> result,
            Map<String, ValueTracking.Global> globals,
            IdentityHashMap<Ast.AstLocal, ValueTracking.Variable> variables,
            CompileOptions options,
            AstNameTable names
        ) {
            this.result = result;
            this.globals = globals;
            this.variables = variables;
            this.options = options;
            this.names = names;
            if (options.disabledBuiltins != null) {
                for (String entry : options.disabledBuiltins) {
                    if (entry == null) {
                        break;
                    }
                    int dot = entry.indexOf('.');
                    if (dot >= 0) {
                        String library = names.getWithType(entry, dot).name;
                        String method = names.get(entry.substring(dot + 1));
                        if (library != null && method != null && ValueTracking.getGlobalState(globals, method) == ValueTracking.Global.Default) {
                            int bfid = getBuiltinFunctionId(new Builtin(library, method), options);
                            if (bfid >= 0 && bfid < builtinIsDisabled.length) {
                                builtinIsDisabled[bfid] = true;
                            }
                        }
                    } else {
                        String method = names.get(entry);
                        if (method != null && ValueTracking.getGlobalState(globals, method) == ValueTracking.Global.Default) {
                            int bfid = getBuiltinFunctionId(new Builtin(null, method), options);
                            if (bfid >= 0 && bfid < builtinIsDisabled.length) {
                                builtinIsDisabled[bfid] = true;
                            }
                        }
                    }
                }
            }
        }

        @Override
        public boolean visit(Ast.AstExprCall node) {
            Builtin builtin = node.self ? new Builtin() : getBuiltin(node.func, globals, variables);
            if (builtin.empty()) {
                return true;
            }
            int bfid = getBuiltinFunctionId(builtin, options);
            if (bfid >= 0 && bfid < builtinIsDisabled.length && builtinIsDisabled[bfid]) {
                bfid = -1;
            }
            if (bfid == Bytecode.LBF_SELECT_VARARG && !(node.args.size() == 2 && node.args.get(1).is(Ast.AstExprVarargs.class))) {
                bfid = -1;
            }
            if (bfid >= 0) {
                result.put(node, bfid);
            }
            return true;
        }
    }
}
