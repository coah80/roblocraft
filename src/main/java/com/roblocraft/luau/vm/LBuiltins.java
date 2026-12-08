package com.roblocraft.luau.vm;

import static com.roblocraft.luau.bytecode.Bytecode.*;

public final class LBuiltins {
    private static final double RPD = 3.14159265358979323846 / 180.0;

    private LBuiltins() {}

    public static int call(LuaState L, int bfid, int res, int arg0, int nresults, int args, int nparams) {
        return switch (bfid) {
            case LBF_ASSERT -> luauF_assert(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ABS -> luauF_abs(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ACOS -> luauF_acos(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ASIN -> luauF_asin(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ATAN2 -> luauF_atan2(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ATAN -> luauF_atan(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_CEIL -> luauF_ceil(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_COSH -> luauF_cosh(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_COS -> luauF_cos(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_DEG -> luauF_deg(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_EXP -> luauF_exp(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_FLOOR -> luauF_floor(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_FMOD -> luauF_fmod(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_FREXP -> luauF_frexp(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_LDEXP -> luauF_ldexp(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_LOG10 -> luauF_log10(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_LOG -> luauF_log(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_MAX -> luauF_max(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_MIN -> luauF_min(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_MODF -> luauF_modf(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_POW -> luauF_pow(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_RAD -> luauF_rad(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_SINH -> luauF_sinh(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_SIN -> luauF_sin(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_SQRT -> luauF_sqrt(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_TANH -> luauF_tanh(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_TAN -> luauF_tan(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_ARSHIFT -> luauF_arshift(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BAND -> luauF_band(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BNOT -> luauF_bnot(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BOR -> luauF_bor(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BXOR -> luauF_bxor(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BTEST -> luauF_btest(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_EXTRACT -> luauF_extract(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_LROTATE -> luauF_lrotate(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_LSHIFT -> luauF_lshift(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_REPLACE -> luauF_replace(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_RROTATE -> luauF_rrotate(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_RSHIFT -> luauF_rshift(L, res, arg0, nresults, args, nparams);
            case LBF_TYPE -> luauF_type(L, res, arg0, nresults, args, nparams);
            case LBF_STRING_BYTE -> luauF_byte(L, res, arg0, nresults, args, nparams);
            case LBF_STRING_CHAR -> luauF_char(L, res, arg0, nresults, args, nparams);
            case LBF_STRING_LEN -> luauF_len(L, res, arg0, nresults, args, nparams);
            case LBF_TYPEOF -> luauF_typeof(L, res, arg0, nresults, args, nparams);
            case LBF_STRING_SUB -> luauF_sub(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_CLAMP -> luauF_clamp(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_SIGN -> luauF_sign(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ROUND -> luauF_round(L, res, arg0, nresults, args, nparams);
            case LBF_RAWSET -> luauF_rawset(L, res, arg0, nresults, args, nparams);
            case LBF_RAWGET -> luauF_rawget(L, res, arg0, nresults, args, nparams);
            case LBF_RAWEQUAL -> luauF_rawequal(L, res, arg0, nresults, args, nparams);
            case LBF_TABLE_INSERT -> luauF_tinsert(L, res, arg0, nresults, args, nparams);
            case LBF_TABLE_UNPACK -> luauF_tunpack(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR -> luauF_vector(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_COUNTLZ -> luauF_countlz(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_COUNTRZ -> luauF_countrz(L, res, arg0, nresults, args, nparams);
            case LBF_SELECT_VARARG -> luauF_select(L, res, arg0, nresults, args, nparams);
            case LBF_RAWLEN -> luauF_rawlen(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_EXTRACTK -> luauF_extractk(L, res, arg0, nresults, args, nparams);
            case LBF_GETMETATABLE -> luauF_getmetatable(L, res, arg0, nresults, args, nparams);
            case LBF_SETMETATABLE -> luauF_setmetatable(L, res, arg0, nresults, args, nparams);
            case LBF_TONUMBER -> luauF_tonumber(L, res, arg0, nresults, args, nparams);
            case LBF_TOSTRING -> luauF_tostring(L, res, arg0, nresults, args, nparams);
            case LBF_BIT32_BYTESWAP -> luauF_byteswap(L, res, arg0, nresults, args, nparams);
            case LBF_BUFFER_READI8 -> luauF_readint(L, res, arg0, nresults, args, nparams, 1, true);
            case LBF_BUFFER_READU8 -> luauF_readint(L, res, arg0, nresults, args, nparams, 1, false);
            case LBF_BUFFER_WRITEU8 -> luauF_writeint(L, res, arg0, nresults, args, nparams, 1);
            case LBF_BUFFER_READI16 -> luauF_readint(L, res, arg0, nresults, args, nparams, 2, true);
            case LBF_BUFFER_READU16 -> luauF_readint(L, res, arg0, nresults, args, nparams, 2, false);
            case LBF_BUFFER_WRITEU16 -> luauF_writeint(L, res, arg0, nresults, args, nparams, 2);
            case LBF_BUFFER_READI32 -> luauF_readint(L, res, arg0, nresults, args, nparams, 4, true);
            case LBF_BUFFER_READU32 -> luauF_readint(L, res, arg0, nresults, args, nparams, 4, false);
            case LBF_BUFFER_WRITEU32 -> luauF_writeint(L, res, arg0, nresults, args, nparams, 4);
            case LBF_BUFFER_READF32 -> luauF_readfp(L, res, arg0, nresults, args, nparams, 4);
            case LBF_BUFFER_WRITEF32 -> luauF_writefp(L, res, arg0, nresults, args, nparams, 4);
            case LBF_BUFFER_READF64 -> luauF_readfp(L, res, arg0, nresults, args, nparams, 8);
            case LBF_BUFFER_WRITEF64 -> luauF_writefp(L, res, arg0, nresults, args, nparams, 8);
            case LBF_VECTOR_MAGNITUDE -> luauF_vectormagnitude(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_NORMALIZE -> luauF_vectornormalize(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_CROSS -> luauF_vectorcross(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_DOT -> luauF_vectordot(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_FLOOR -> luauF_vectorfloor(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_CEIL -> luauF_vectorceil(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_ABS -> luauF_vectorabs(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_SIGN -> luauF_vectorsign(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_CLAMP -> luauF_vectorclamp(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_MIN -> luauF_vectormin(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_MAX -> luauF_vectormax(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_LERP -> luauF_lerp(L, res, arg0, nresults, args, nparams);
            case LBF_VECTOR_LERP -> luauF_vectorlerp(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ISNAN -> luauF_isnan(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ISINF -> luauF_isinf(L, res, arg0, nresults, args, nparams);
            case LBF_MATH_ISFINITE -> luauF_isfinite(L, res, arg0, nresults, args, nparams);
            default -> -1;
        };
    }

    private static int luauF_assert(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults == 0 && !LObject.isfalse(L.stack[arg0])) return 0;
        return -1;
    }

    private static int unary(LuaState L, int res, int arg0, int nresults, int nparams, java.util.function.DoubleUnaryOperator op) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double d) {
            L.stack[res] = op.applyAsDouble(d);
            return 1;
        }
        return -1;
    }

    private static int binary(LuaState L, int res, int arg0, int nresults, int args, int nparams, java.util.function.DoubleBinaryOperator op) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a && L.stack[args] instanceof Double b) {
            L.stack[res] = op.applyAsDouble(a, b);
            return 1;
        }
        return -1;
    }

    private static int luauF_abs(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::fabs);
    }

    private static int luauF_acos(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::acos);
    }

    private static int luauF_asin(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::asin);
    }

    private static int luauF_atan2(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return binary(L, res, arg0, nresults, args, nparams, CMath::atan2);
    }

    private static int luauF_atan(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::atan);
    }

    private static int luauF_ceil(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::ceil);
    }

    private static int luauF_cosh(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::cosh);
    }

    private static int luauF_cos(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::cos);
    }

    private static int luauF_deg(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double d) {
            L.stack[res] = d / RPD;
            return 1;
        }
        return -1;
    }

    private static int luauF_exp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::exp);
    }

    private static int luauF_floor(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::floor);
    }

    private static int luauF_fmod(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return binary(L, res, arg0, nresults, args, nparams, (a, b) -> a % b);
    }

    private static int luauF_frexp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 2 && L.stack[arg0] instanceof Double d) {
            int[] e = new int[1];
            double f = CMath.frexp(d, e);
            L.stack[res] = f;
            L.stack[res + 1] = (double) e[0];
            return 2;
        }
        return -1;
    }

    private static int luauF_ldexp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a && L.stack[args] instanceof Double b) {
            L.stack[res] = CMath.ldexp(a, CMath.num2int(b));
            return 1;
        }
        return -1;
    }

    private static int luauF_log10(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::log10);
    }

    private static int luauF_log(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double a1) {
            if (nparams == 1) {
                L.stack[res] = CMath.log(a1);
                return 1;
            }
            if (L.stack[args] instanceof Double a2) {
                double r;
                if (a2 == 2.0) r = CMath.log2(a1);
                else if (a2 == 10.0) r = CMath.log10(a1);
                else r = CMath.log(a1) / CMath.log(a2);
                L.stack[res] = r;
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_max(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            double r = a2 > a1 ? a2 : a1;
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r = a > r ? a : r;
            }
            L.stack[res] = r;
            return 1;
        }
        return -1;
    }

    private static int luauF_min(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            double r = a2 < a1 ? a2 : a1;
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r = a < r ? a : r;
            }
            L.stack[res] = r;
            return 1;
        }
        return -1;
    }

    private static int luauF_modf(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 2 && L.stack[arg0] instanceof Double a1) {
            double[] ip = new double[1];
            double fp = CMath.modf(a1, ip);
            L.stack[res] = ip[0];
            L.stack[res + 1] = fp;
            return 2;
        }
        return -1;
    }

    private static int luauF_pow(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return binary(L, res, arg0, nresults, args, nparams, CMath::pow);
    }

    private static int luauF_rad(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double d) {
            L.stack[res] = d * RPD;
            return 1;
        }
        return -1;
    }

    private static int luauF_sinh(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::sinh);
    }

    private static int luauF_sin(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::sin);
    }

    private static int luauF_sqrt(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::sqrt);
    }

    private static int luauF_tanh(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::tanh);
    }

    private static int luauF_tan(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        return unary(L, res, arg0, nresults, nparams, CMath::tan);
    }

    private static int num2uint(double n) {
        return CMath.num2unsigned(n);
    }

    private static double u2d(int u) {
        return (double) Integer.toUnsignedLong(u);
    }

    private static int bitMask(int w) {
        return ~(0xfffffffe << (w - 1));
    }

    private static int luauF_arshift(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int u = num2uint(a1);
            int s = CMath.num2int(a2);
            if (Integer.compareUnsigned(s, 32) < 0) {
                L.stack[res] = u2d(u >> s);
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_band(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int r = num2uint(a1) & num2uint(a2);
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r &= num2uint(a);
            }
            L.stack[res] = u2d(r);
            return 1;
        }
        return -1;
    }

    private static int luauF_bnot(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double a1) {
            L.stack[res] = u2d(~num2uint(a1));
            return 1;
        }
        return -1;
    }

    private static int luauF_bor(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int r = num2uint(a1) | num2uint(a2);
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r |= num2uint(a);
            }
            L.stack[res] = u2d(r);
            return 1;
        }
        return -1;
    }

    private static int luauF_bxor(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int r = num2uint(a1) ^ num2uint(a2);
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r ^= num2uint(a);
            }
            L.stack[res] = u2d(r);
            return 1;
        }
        return -1;
    }

    private static int luauF_btest(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int r = num2uint(a1) & num2uint(a2);
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double a)) return -1;
                r &= num2uint(a);
            }
            L.stack[res] = r != 0 ? Boolean.TRUE : Boolean.FALSE;
            return 1;
        }
        return -1;
    }

    private static int luauF_extract(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int n = num2uint(a1);
            int f = CMath.num2int(a2);
            if (nparams == 2) {
                if (Integer.compareUnsigned(f, 32) < 0) {
                    L.stack[res] = u2d((n >>> f) & 1);
                    return 1;
                }
            } else if (L.stack[args + 1] instanceof Double a3) {
                int w = CMath.num2int(a3);
                if (f >= 0 && w > 0 && w <= 32 && f <= 32 - w) {
                    int m = bitMask(w);
                    L.stack[res] = u2d((n >>> f) & m);
                    return 1;
                }
            }
        }
        return -1;
    }

    private static int luauF_lrotate(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int u = num2uint(a1);
            int s = CMath.num2int(a2);
            int r = (u << (s & 31)) | (u >>> ((32 - s) & 31));
            L.stack[res] = u2d(r);
            return 1;
        }
        return -1;
    }

    private static int luauF_lshift(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int u = num2uint(a1);
            int s = CMath.num2int(a2);
            if (Integer.compareUnsigned(s, 32) < 0) {
                L.stack[res] = u2d(u << s);
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_replace(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2 && L.stack[args + 1] instanceof Double a3) {
            int n = num2uint(a1);
            int v = num2uint(a2);
            int f = CMath.num2int(a3);
            if (nparams == 3) {
                if (Integer.compareUnsigned(f, 32) < 0) {
                    int m = 1;
                    int r = (n & ~(m << f)) | ((v & m) << f);
                    L.stack[res] = u2d(r);
                    return 1;
                }
            } else if (L.stack[args + 2] instanceof Double a4) {
                int w = CMath.num2int(a4);
                if (f >= 0 && w > 0 && w <= 32 && f <= 32 - w) {
                    int m = bitMask(w);
                    int r = (n & ~(m << f)) | ((v & m) << f);
                    L.stack[res] = u2d(r);
                    return 1;
                }
            }
        }
        return -1;
    }

    private static int luauF_rrotate(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int u = num2uint(a1);
            int s = CMath.num2int(a2);
            int r = (u >>> (s & 31)) | (u << ((32 - s) & 31));
            L.stack[res] = u2d(r);
            return 1;
        }
        return -1;
    }

    private static int luauF_rshift(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int u = num2uint(a1);
            int s = CMath.num2int(a2);
            if (Integer.compareUnsigned(s, 32) < 0) {
                L.stack[res] = u2d(u >>> s);
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_type(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1) {
            int tt = LObject.ttype(L.stack[arg0]);
            if (tt < 0 || tt >= Lua.LUA_T_COUNT) return -1;
            L.stack[res] = L.global.ttname[tt];
            return 1;
        }
        return -1;
    }

    private static int luauF_byte(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && L.stack[arg0] instanceof String ts && L.stack[args] instanceof Double di) {
            int i = CMath.num2int(di);
            int j = i;
            if (nparams >= 3) {
                Object o = L.stack[args + 1];
                j = o instanceof Double dj ? CMath.num2int(dj) : 0;
            }
            if (i >= 1 && j >= i && j <= ts.length()) {
                int c = j - i + 1;
                if (c == (nresults < 0 ? 1 : nresults)) {
                    for (int k = 0; k < c; k++) L.stack[res + k] = (double) (ts.charAt(i + k - 1) & 0xFF);
                    return c;
                }
            }
        }
        return -1;
    }

    private static int luauF_char(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams < 8 && nresults <= 1) {
            char[] buffer = new char[nparams];
            if (nparams >= 1) {
                if (!(L.stack[arg0] instanceof Double d)) return -1;
                int ch = CMath.num2int(d);
                if ((ch & 0xFF) != ch) return -1;
                buffer[0] = (char) ch;
            }
            for (int i = 2; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof Double d)) return -1;
                int ch = CMath.num2int(d);
                if ((ch & 0xFF) != ch) return -1;
                buffer[i - 1] = (char) ch;
            }
            L.stack[res] = new String(buffer);
            return 1;
        }
        return -1;
    }

    private static int luauF_len(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof String ts) {
            L.stack[res] = (double) ts.length();
            return 1;
        }
        return -1;
    }

    private static int luauF_typeof(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1) {
            L.stack[res] = LObject.objtypename(L, L.stack[arg0]);
            return 1;
        }
        return -1;
    }

    private static int luauF_sub(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof String ts && L.stack[args] instanceof Double di && L.stack[args + 1] instanceof Double dj) {
            int i = CMath.num2int(di);
            int j = CMath.num2int(dj);
            if (i >= 1 && j >= i && Integer.compareUnsigned(j - 1, ts.length()) < 0) {
                L.stack[res] = ts.substring(i - 1, j);
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_clamp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof Double v && L.stack[args] instanceof Double min && L.stack[args + 1] instanceof Double max) {
            if (min <= max) {
                L.stack[res] = CMath.clampd(v, min, max);
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_sign(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double v) {
            L.stack[res] = CMath.signd(v);
            return 1;
        }
        return -1;
    }

    private static int luauF_round(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double v) {
            L.stack[res] = CMath.round(v);
            return 1;
        }
        return -1;
    }

    private static int luauF_rawequal(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1) {
            Object a = L.stack[arg0];
            Object b = L.stack[args];
            boolean eq = a instanceof Double x ? b instanceof Double y && x.doubleValue() == y.doubleValue() : LObject.rawequal(a, b);
            L.stack[res] = eq ? Boolean.TRUE : Boolean.FALSE;
            return 1;
        }
        return -1;
    }

    private static int luauF_rawget(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaTable t) {
            Object key = L.stack[args];
            L.stack[res] = t.get(key);
            return 1;
        }
        return -1;
    }

    private static int luauF_rawset(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof LuaTable t) {
            Object key = L.stack[args];
            Object val = L.stack[args + 1];
            if (key == null) return -1;
            if (key instanceof Double d && d.doubleValue() != d.doubleValue()) return -1;
            if (key instanceof LuaVector v && v.hasNaN()) return -1;
            if (t.readonly) return -1;
            t.set(L, key, val);
            L.stack[res] = t;
            return 1;
        }
        return -1;
    }

    private static int luauF_tinsert(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams == 2 && nresults <= 0 && L.stack[arg0] instanceof LuaTable t) {
            if (t.readonly) return -1;
            Object val = L.stack[args];
            int pos = t.getn() + 1;
            t.setnum(L, pos, val);
            return 0;
        }
        return -1;
    }

    private static int luauF_tunpack(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults < 0 && L.stack[arg0] instanceof LuaTable t) {
            int n = -1;
            if (nparams == 1) n = t.getn();
            else if (nparams == 3 && L.stack[args] instanceof Double a && a.doubleValue() == 1.0 && L.stack[args + 1] instanceof Double b) n = CMath.num2int(b);
            if (n >= 0 && n <= t.array.length && L.stack_last - res >= n && n <= Lua.LUAI_MAXCSTACK - nparams) {
                Object[] array = t.array;
                for (int i = 0; i < n; i++) L.stack[res + i] = array[i];
                LDo.expandstacklimit(L, res + n);
                return n;
            }
        }
        return -1;
    }

    private static int luauF_vector(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double dx && L.stack[args] instanceof Double dy) {
            float x = dx.floatValue();
            float y = dy.floatValue();
            float z = 0f;
            if (nparams >= 3) {
                if (!(L.stack[args + 1] instanceof Double dz)) return -1;
                z = dz.floatValue();
            }
            L.stack[res] = new LuaVector(x, y, z);
            return 1;
        }
        return -1;
    }

    private static int luauF_countlz(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double a1) {
            L.stack[res] = (double) Integer.numberOfLeadingZeros(num2uint(a1));
            return 1;
        }
        return -1;
    }

    private static int luauF_countrz(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double a1) {
            L.stack[res] = (double) Integer.numberOfTrailingZeros(num2uint(a1));
            return 1;
        }
        return -1;
    }

    private static int luauF_select(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams == 1 && nresults == 1) {
            CallInfo ci = L.base_ci[L.ci];
            if (ci.p == null) return -1;
            int n = L.base - ci.func - ci.p.numparams - 1;
            Object a0 = L.stack[arg0];
            if (a0 instanceof Double d) {
                int i = CMath.num2int(d);
                if (Integer.compareUnsigned(i - 1, n) < 0) {
                    L.stack[res] = L.stack[L.base - n + (i - 1)];
                    return 1;
                }
            } else if (a0 instanceof String s && !s.isEmpty() && s.charAt(0) == '#') {
                L.stack[res] = (double) n;
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_rawlen(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1) {
            Object o = L.stack[arg0];
            if (o instanceof LuaTable h) {
                L.stack[res] = (double) h.getn();
                return 1;
            }
            if (o instanceof String ts) {
                L.stack[res] = (double) ts.length();
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_extractk(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof Double a1 && L.stack[args] instanceof Double a2) {
            int n = num2uint(a1);
            int fw = CMath.num2int(a2);
            int f = fw & 31;
            int w1 = fw >> 5;
            int m = ~(0xfffffffe << w1);
            L.stack[res] = u2d((n >>> f) & m);
            return 1;
        }
        return -1;
    }

    private static int luauF_getmetatable(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1) {
            Object o = L.stack[arg0];
            LuaTable mt;
            if (o instanceof LuaTable t) mt = t.metatable;
            else if (o instanceof Userdata u) mt = u.metatable;
            else {
                int tt = LObject.ttype(o);
                mt = tt >= 0 && tt < Lua.LUA_T_COUNT ? L.global.mt[tt] : null;
            }
            if (mt != null) {
                Object mtv = mt.getstr(L.global.tmname[Lua.TM_METATABLE]);
                if (mtv != null) {
                    L.stack[res] = mtv;
                    return 1;
                }
                L.stack[res] = mt;
                return 1;
            }
            L.stack[res] = null;
            return 1;
        }
        return -1;
    }

    private static int luauF_setmetatable(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaTable t && L.stack[args] instanceof LuaTable mt) {
            if (t.readonly || t.metatable != null) return -1;
            t.metatable = mt;
            L.stack[res] = t;
            return 1;
        }
        return -1;
    }

    private static int luauF_tonumber(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams == 1 && nresults <= 1) {
            Object o = L.stack[arg0];
            if (o instanceof Double d) {
                L.stack[res] = d;
                return 1;
            }
            if (o instanceof String s) {
                L.stack[res] = LObject.str2num(s);
                return 1;
            }
            L.stack[res] = null;
            return 1;
        }
        return -1;
    }

    private static int luauF_tostring(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1) {
            Object o = L.stack[arg0];
            if (o == null) {
                L.stack[res] = L.global.ttname[Lua.LUA_TNIL];
                return 1;
            }
            if (o instanceof Boolean b) {
                L.stack[res] = b ? "true" : "false";
                return 1;
            }
            if (o instanceof Double d) {
                L.stack[res] = LObject.num2str(d);
                return 1;
            }
            if (o instanceof String s) {
                L.stack[res] = s;
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_byteswap(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double a1) {
            int n = num2uint(a1);
            n = (n << 24) | ((n << 8) & 0xff0000) | ((n >>> 8) & 0xff00) | (n >>> 24);
            L.stack[res] = u2d(n);
            return 1;
        }
        return -1;
    }

    private static boolean outOfBounds(int offset, int len, int size) {
        return Integer.toUnsignedLong(offset) + (size - 1) >= len;
    }

    private static int readLe(byte[] data, int offset, int size) {
        int v = 0;
        for (int i = 0; i < size; i++) v |= (data[offset + i] & 0xFF) << (i * 8);
        return v;
    }

    private static void writeLe(byte[] data, int offset, int size, int u) {
        for (int i = 0; i < size; i++) data[offset + i] = (byte) (u >>> (i * 8));
    }

    private static int luauF_readint(LuaState L, int res, int arg0, int nresults, int args, int nparams, int size, boolean signed) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaBuffer b && L.stack[args] instanceof Double d) {
            int offset = CMath.num2int(d);
            byte[] data = b.data;
            if (outOfBounds(offset, data.length, size)) return -1;
            int v = readLe(data, offset, size);
            if (signed && size < 4) {
                int sign = 1 << (size * 8 - 1);
                if ((v & sign) != 0) v |= -1 << (size * 8);
            }
            L.stack[res] = !signed && size == 4 ? (double) Integer.toUnsignedLong(v) : (double) v;
            return 1;
        }
        return -1;
    }

    private static int luauF_writeint(LuaState L, int res, int arg0, int nresults, int args, int nparams, int size) {
        if (nparams >= 3 && nresults <= 0 && L.stack[arg0] instanceof LuaBuffer b && L.stack[args] instanceof Double off && L.stack[args + 1] instanceof Double incoming) {
            int offset = CMath.num2int(off);
            byte[] data = b.data;
            if (outOfBounds(offset, data.length, size)) return -1;
            writeLe(data, offset, size, CMath.num2unsigned(incoming));
            return 0;
        }
        return -1;
    }

    private static int luauF_readfp(LuaState L, int res, int arg0, int nresults, int args, int nparams, int size) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaBuffer b && L.stack[args] instanceof Double d) {
            int offset = CMath.num2int(d);
            byte[] data = b.data;
            if (outOfBounds(offset, data.length, size)) return -1;
            if (size == 4) {
                L.stack[res] = (double) Float.intBitsToFloat(readLe(data, offset, 4));
            } else {
                long bits = 0;
                for (int i = 0; i < 8; i++) bits |= (data[offset + i] & 0xFFL) << (i * 8);
                L.stack[res] = Double.longBitsToDouble(bits);
            }
            return 1;
        }
        return -1;
    }

    private static int luauF_writefp(LuaState L, int res, int arg0, int nresults, int args, int nparams, int size) {
        if (nparams >= 3 && nresults <= 0 && L.stack[arg0] instanceof LuaBuffer b && L.stack[args] instanceof Double off && L.stack[args + 1] instanceof Double incoming) {
            int offset = CMath.num2int(off);
            byte[] data = b.data;
            if (outOfBounds(offset, data.length, size)) return -1;
            if (size == 4) writeLe(data, offset, 4, Float.floatToRawIntBits(incoming.floatValue()));
            else {
                long bits = Double.doubleToRawLongBits(incoming);
                for (int i = 0; i < 8; i++) data[offset + i] = (byte) (bits >>> (i * 8));
            }
            return 0;
        }
        return -1;
    }

    private static int luauF_vectormagnitude(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            float s = v.x * v.x + v.y * v.y + v.z * v.z;
            L.stack[res] = (double) CMath.sqrtf(s);
            return 1;
        }
        return -1;
    }

    private static int luauF_vectornormalize(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            float s = v.x * v.x + v.y * v.y + v.z * v.z;
            float inv = 1.0f / CMath.sqrtf(s);
            L.stack[res] = new LuaVector(v.x * inv, v.y * inv, v.z * inv);
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorcross(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaVector a && L.stack[args] instanceof LuaVector b) {
            L.stack[res] = new LuaVector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
            return 1;
        }
        return -1;
    }

    private static int luauF_vectordot(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaVector a && L.stack[args] instanceof LuaVector b) {
            float d = a.x * b.x + a.y * b.y + a.z * b.z;
            L.stack[res] = (double) d;
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorfloor(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            L.stack[res] = new LuaVector(CMath.floorf(v.x), CMath.floorf(v.y), CMath.floorf(v.z));
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorceil(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            L.stack[res] = new LuaVector(CMath.ceilf(v.x), CMath.ceilf(v.y), CMath.ceilf(v.z));
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorabs(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            L.stack[res] = new LuaVector(CMath.fabsf(v.x), CMath.fabsf(v.y), CMath.fabsf(v.z));
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorsign(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v) {
            L.stack[res] = new LuaVector(CMath.signf(v.x), CMath.signf(v.y), CMath.signf(v.z));
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorclamp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof LuaVector v && L.stack[args] instanceof LuaVector min && L.stack[args + 1] instanceof LuaVector max) {
            if (min.x <= max.x && min.y <= max.y && min.z <= max.z) {
                L.stack[res] = new LuaVector(CMath.clampf(v.x, min.x, max.x), CMath.clampf(v.y, min.y, max.y), CMath.clampf(v.z, min.z, max.z));
                return 1;
            }
        }
        return -1;
    }

    private static int luauF_vectormin(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaVector a && L.stack[args] instanceof LuaVector b) {
            float r0 = b.x < a.x ? b.x : a.x;
            float r1 = b.y < a.y ? b.y : a.y;
            float r2 = b.z < a.z ? b.z : a.z;
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof LuaVector c)) return -1;
                r0 = c.x < r0 ? c.x : r0;
                r1 = c.y < r1 ? c.y : r1;
                r2 = c.z < r2 ? c.z : r2;
            }
            L.stack[res] = new LuaVector(r0, r1, r2);
            return 1;
        }
        return -1;
    }

    private static int luauF_vectormax(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 2 && nresults <= 1 && L.stack[arg0] instanceof LuaVector a && L.stack[args] instanceof LuaVector b) {
            float r0 = b.x > a.x ? b.x : a.x;
            float r1 = b.y > a.y ? b.y : a.y;
            float r2 = b.z > a.z ? b.z : a.z;
            for (int i = 3; i <= nparams; i++) {
                Object o = L.stack[args + (i - 2)];
                if (!(o instanceof LuaVector c)) return -1;
                r0 = c.x > r0 ? c.x : r0;
                r1 = c.y > r1 ? c.y : r1;
                r2 = c.z > r2 ? c.z : r2;
            }
            L.stack[res] = new LuaVector(r0, r1, r2);
            return 1;
        }
        return -1;
    }

    private static int luauF_lerp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof Double a && L.stack[args] instanceof Double b && L.stack[args + 1] instanceof Double t) {
            L.stack[res] = CMath.lerpd(a, b, t);
            return 1;
        }
        return -1;
    }

    private static int luauF_vectorlerp(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 3 && nresults <= 1 && L.stack[arg0] instanceof LuaVector a && L.stack[args] instanceof LuaVector b && L.stack[args + 1] instanceof Double td) {
            float t = td.floatValue();
            L.stack[res] = new LuaVector(CMath.lerpf(a.x, b.x, t), CMath.lerpf(a.y, b.y, t), CMath.lerpf(a.z, b.z, t));
            return 1;
        }
        return -1;
    }

    private static int luauF_isnan(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double x) {
            L.stack[res] = Double.isNaN(x) ? Boolean.TRUE : Boolean.FALSE;
            return 1;
        }
        return -1;
    }

    private static int luauF_isinf(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double x) {
            L.stack[res] = Double.isInfinite(x) ? Boolean.TRUE : Boolean.FALSE;
            return 1;
        }
        return -1;
    }

    private static int luauF_isfinite(LuaState L, int res, int arg0, int nresults, int args, int nparams) {
        if (nparams >= 1 && nresults <= 1 && L.stack[arg0] instanceof Double x) {
            L.stack[res] = Double.isFinite(x) ? Boolean.TRUE : Boolean.FALSE;
            return 1;
        }
        return -1;
    }
}
