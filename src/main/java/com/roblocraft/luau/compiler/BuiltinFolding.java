package com.roblocraft.luau.compiler;

import com.roblocraft.luau.vm.CMath;

import com.roblocraft.luau.ast.AstNameTable;
import com.roblocraft.luau.bytecode.Bytecode;

public class BuiltinFolding {
    private static final double kPi = 3.14159265358979323846;
    private static final double kRadDeg = kPi / 180.0;
    private static final double kNan = Double.NaN;
    private static final double kE = 2.71828182845904523536;
    private static final double kPhi = 1.61803398874989484820;
    private static final double kSqrt2 = 1.41421356237309504880;
    private static final double kTau = 6.28318530717958647692;
    private static final int kStringCharFoldLimit = 128;

    private BuiltinFolding() {
    }

    public static ConstantFolding.Constant foldBuiltin(AstNameTable stringTable, int bfid, ConstantFolding.Constant[] args, int count, boolean vectorDoublePrecision) {
        if (bfid == Bytecode.LBF_MATH_ABS) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(CMath.fabs(args[0].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_ACOS) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.acos(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_ASIN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.asin(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_ATAN2) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crtAtan2(args[0].valueNumber, args[1].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_ATAN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.atan(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_CEIL) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.ceil(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_COSH) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.cosh(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_COS) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.cos(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_DEG) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(ConstantFolding.numDiv(args[0].valueNumber, kRadDeg));
            }
        } else if (bfid == Bytecode.LBF_MATH_EXP) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.exp(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_FLOOR) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.floor(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_FMOD) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crtFmod(args[0].valueNumber, args[1].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_LDEXP) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.ldexp(args[0].valueNumber, doubleToInt32(args[1].valueNumber))));
            }
        } else if (bfid == Bytecode.LBF_MATH_LOG10) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.log10(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_LOG) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.log(args[0].valueNumber)));
            } else if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                if (args[1].valueNumber == 2.0) {
                    return cnum(crt(args[0].valueNumber, log2(args[0].valueNumber)));
                } else if (args[1].valueNumber == 10.0) {
                    return cnum(crt(args[0].valueNumber, CMath.log10(args[0].valueNumber)));
                } else {
                    return cnum(ConstantFolding.numDiv(crt(args[0].valueNumber, CMath.log(args[0].valueNumber)), crt(args[1].valueNumber, CMath.log(args[1].valueNumber))));
                }
            }
        } else if (bfid == Bytecode.LBF_MATH_MAX) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                double r = args[0].valueNumber;
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    double a = args[i].valueNumber;
                    r = (a > r) ? a : r;
                }
                return cnum(r);
            }
        } else if (bfid == Bytecode.LBF_MATH_MIN) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                double r = args[0].valueNumber;
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    double a = args[i].valueNumber;
                    r = (a < r) ? a : r;
                }
                return cnum(r);
            }
        } else if (bfid == Bytecode.LBF_MATH_POW) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(ConstantFolding.numPow(args[0].valueNumber, args[1].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_RAD) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(ConstantFolding.numMul(args[0].valueNumber, kRadDeg));
            }
        } else if (bfid == Bytecode.LBF_MATH_SINH) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.sinh(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_SIN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.sin(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_SQRT) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.sqrt(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_TANH) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.tanh(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_MATH_TAN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, CMath.tan(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_BIT32_ARSHIFT) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int u = bit32(args[0].valueNumber);
                int s = doubleToInt32(args[1].valueNumber);
                if (Integer.compareUnsigned(s, 32) < 0) {
                    return cnum(u32(u >> s));
                }
            }
        } else if (bfid == Bytecode.LBF_BIT32_BAND) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                int r = bit32(args[0].valueNumber);
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    r &= bit32(args[i].valueNumber);
                }
                return cnum(u32(r));
            }
        } else if (bfid == Bytecode.LBF_BIT32_BNOT) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(u32(~bit32(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_BIT32_BOR) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                int r = bit32(args[0].valueNumber);
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    r |= bit32(args[i].valueNumber);
                }
                return cnum(u32(r));
            }
        } else if (bfid == Bytecode.LBF_BIT32_BXOR) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                int r = bit32(args[0].valueNumber);
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    r ^= bit32(args[i].valueNumber);
                }
                return cnum(u32(r));
            }
        } else if (bfid == Bytecode.LBF_BIT32_BTEST) {
            if (count >= 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                int r = bit32(args[0].valueNumber);
                for (int i = 1; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    r &= bit32(args[i].valueNumber);
                }
                return cbool(r != 0);
            }
        } else if (bfid == Bytecode.LBF_BIT32_EXTRACT) {
            if (count >= 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number && (count == 2 || args[2].type == ConstantFolding.Constant.Type.Type_Number)) {
                int u = bit32(args[0].valueNumber);
                int f = doubleToInt32(args[1].valueNumber);
                int w = count == 2 ? 1 : doubleToInt32(args[2].valueNumber);
                if (f >= 0 && w > 0 && f + w <= 32) {
                    int m = ~(0xfffffffe << (w - 1));
                    return cnum(u32((u >>> f) & m));
                }
            }
        } else if (bfid == Bytecode.LBF_BIT32_LROTATE) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int u = bit32(args[0].valueNumber);
                int s = doubleToInt32(args[1].valueNumber);
                return cnum(u32((u << (s & 31)) | (u >>> ((32 - s) & 31))));
            }
        } else if (bfid == Bytecode.LBF_BIT32_LSHIFT) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int u = bit32(args[0].valueNumber);
                int s = doubleToInt32(args[1].valueNumber);
                if (Integer.compareUnsigned(s, 32) < 0) {
                    return cnum(u32(u << s));
                }
            }
        } else if (bfid == Bytecode.LBF_BIT32_REPLACE) {
            if (count >= 3 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number && args[2].type == ConstantFolding.Constant.Type.Type_Number && (count == 3 || args[3].type == ConstantFolding.Constant.Type.Type_Number)) {
                int n = bit32(args[0].valueNumber);
                int v = bit32(args[1].valueNumber);
                int f = doubleToInt32(args[2].valueNumber);
                int w = count == 3 ? 1 : doubleToInt32(args[3].valueNumber);
                if (f >= 0 && w > 0 && f + w <= 32) {
                    int m = ~(0xfffffffe << (w - 1));
                    return cnum(u32((n & ~(m << f)) | ((v & m) << f)));
                }
            }
        } else if (bfid == Bytecode.LBF_BIT32_RROTATE) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int u = bit32(args[0].valueNumber);
                int s = doubleToInt32(args[1].valueNumber);
                return cnum(u32((u >>> (s & 31)) | (u << ((32 - s) & 31))));
            }
        } else if (bfid == Bytecode.LBF_BIT32_RSHIFT) {
            if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int u = bit32(args[0].valueNumber);
                int s = doubleToInt32(args[1].valueNumber);
                if (Integer.compareUnsigned(s, 32) < 0) {
                    return cnum(u32(u >>> s));
                }
            }
        } else if (bfid == Bytecode.LBF_TYPE) {
            if (count == 1 && args[0].type != ConstantFolding.Constant.Type.Type_Unknown) {
                return ctype(args[0]);
            }
        } else if (bfid == Bytecode.LBF_STRING_BYTE) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_String) {
                if (args[0].stringLength > 0) {
                    return cnum((double) (args[0].valueString.charAt(0) & 0xFF));
                }
            } else if (count == 2 && args[0].type == ConstantFolding.Constant.Type.Type_String && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                int i = doubleToInt32(args[1].valueNumber);
                if (i > 0 && Integer.compareUnsigned(i, args[0].stringLength) <= 0) {
                    return cnum((double) (args[0].valueString.charAt(i - 1) & 0xFF));
                }
            }
        } else if (bfid == Bytecode.LBF_STRING_CHAR) {
            if (count < kStringCharFoldLimit) {
                char[] buf = new char[kStringCharFoldLimit];
                for (int i = 0; i < count; i++) {
                    if (args[i].type != ConstantFolding.Constant.Type.Type_Number) {
                        return cvar();
                    }
                    int ch = doubleToInt32(args[i].valueNumber);
                    if ((ch & 0xFF) != ch) {
                        return cvar();
                    }
                    buf[i] = (char) ch;
                }
                if (count == 0) {
                    return cstring("");
                }
                String built = new String(buf, 0, count);
                String name = stringTable.getOrAdd(built);
                return cstring(name, count);
            }
        } else if (bfid == Bytecode.LBF_STRING_LEN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_String) {
                return cnum((double) args[0].stringLength);
            }
        } else if (bfid == Bytecode.LBF_TYPEOF) {
            if (count == 1 && args[0].type != ConstantFolding.Constant.Type.Type_Unknown) {
                return ctypeof(args[0]);
            }
        } else if (bfid == Bytecode.LBF_STRING_SUB) {
            if (count >= 2 && args[0].type == ConstantFolding.Constant.Type.Type_String && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                if (count >= 3 && args[2].type != ConstantFolding.Constant.Type.Type_Number) {
                    return cvar();
                }
                String str = args[0].valueString;
                int len = args[0].stringLength;
                int start = doubleToInt32(args[1].valueNumber);
                int end = count >= 3 ? doubleToInt32(args[2].valueNumber) : len;
                if (start < 0) {
                    start += len + 1;
                }
                if (end < 0) {
                    end += len + 1;
                }
                if (end < 1) {
                    return cstring("");
                }
                start = start < 1 ? 1 : start;
                end = end > len ? len : end;
                if (start <= end) {
                    int n = end - start + 1;
                    String name = stringTable.getOrAdd(str.substring(start - 1, start - 1 + n));
                    return cstring(name, n);
                }
                return cstring("");
            }
        } else if (bfid == Bytecode.LBF_MATH_CLAMP) {
            if (count == 3 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number && args[2].type == ConstantFolding.Constant.Type.Type_Number) {
                double min = args[1].valueNumber;
                double max = args[2].valueNumber;
                if (min <= max) {
                    double v = args[0].valueNumber;
                    v = v < min ? min : v;
                    v = v > max ? max : v;
                    return cnum(v);
                }
            }
        } else if (bfid == Bytecode.LBF_MATH_SIGN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                double v = args[0].valueNumber;
                return cnum(v > 0.0 ? 1.0 : v < 0.0 ? -1.0 : 0.0);
            }
        } else if (bfid == Bytecode.LBF_MATH_ROUND) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cnum(crt(args[0].valueNumber, cRound(args[0].valueNumber)));
            }
        } else if (bfid == Bytecode.LBF_VECTOR) {
            if (count >= 2 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number) {
                if (vectorDoublePrecision) {
                    if (count == 2) {
                        return cvectord(args[0].valueNumber, args[1].valueNumber, 0.0, 0.0);
                    } else if (count == 3 && args[2].type == ConstantFolding.Constant.Type.Type_Number) {
                        return cvectord(args[0].valueNumber, args[1].valueNumber, args[2].valueNumber, 0.0);
                    } else if (count == 4 && args[2].type == ConstantFolding.Constant.Type.Type_Number && args[3].type == ConstantFolding.Constant.Type.Type_Number) {
                        return cvectord(args[0].valueNumber, args[1].valueNumber, args[2].valueNumber, args[3].valueNumber);
                    }
                } else {
                    if (count == 2) {
                        return cvectorf((float) args[0].valueNumber, (float) args[1].valueNumber, 0.0f, 0.0f);
                    } else if (count == 3 && args[2].type == ConstantFolding.Constant.Type.Type_Number) {
                        return cvectorf((float) args[0].valueNumber, (float) args[1].valueNumber, (float) args[2].valueNumber, 0.0f);
                    } else if (count == 4 && args[2].type == ConstantFolding.Constant.Type.Type_Number && args[3].type == ConstantFolding.Constant.Type.Type_Number) {
                        return cvectorf((float) args[0].valueNumber, (float) args[1].valueNumber, (float) args[2].valueNumber, (float) args[3].valueNumber);
                    }
                }
            }
        } else if (bfid == Bytecode.LBF_MATH_LERP) {
            if (count == 3 && args[0].type == ConstantFolding.Constant.Type.Type_Number && args[1].type == ConstantFolding.Constant.Type.Type_Number && args[2].type == ConstantFolding.Constant.Type.Type_Number) {
                double a = args[0].valueNumber;
                double b = args[1].valueNumber;
                double t = args[2].valueNumber;
                double v = (t == 1.0) ? b : ConstantFolding.numAdd(a, ConstantFolding.numMulLeftFirst(ConstantFolding.numSub(b, a), t));
                return cnum(v);
            }
        } else if (bfid == Bytecode.LBF_MATH_ISNAN) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cbool(Double.isNaN(args[0].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_ISINF) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                return cbool(Double.isInfinite(args[0].valueNumber));
            }
        } else if (bfid == Bytecode.LBF_MATH_ISFINITE) {
            if (count == 1 && args[0].type == ConstantFolding.Constant.Type.Type_Number) {
                double x = args[0].valueNumber;
                return cbool(!Double.isNaN(x) && !Double.isInfinite(x));
            }
        }
        return cvar();
    }

    public static ConstantFolding.Constant foldBuiltinMath(String index) {
        if (nameIs(index, "pi")) {
            return cnum(kPi);
        }
        if (nameIs(index, "huge")) {
            return cnum(Double.POSITIVE_INFINITY);
        }
        if (nameIs(index, "nan")) {
            return cnum(kNan);
        }
        if (nameIs(index, "e")) {
            return cnum(kE);
        }
        if (nameIs(index, "phi")) {
            return cnum(kPhi);
        }
        if (nameIs(index, "sqrt2")) {
            return cnum(kSqrt2);
        }
        if (nameIs(index, "tau")) {
            return cnum(kTau);
        }
        return cvar();
    }

    static int doubleToInt32(double v) {
        return CMath.num2int(v);
    }

    static long doubleToInt64(double v) {
        return CMath.num2long(v);
    }

    private static int bit32(double v) {
        return (int) doubleToInt64(v);
    }

    private static double u32(int v) {
        return (double) (v & 0xffffffffL);
    }

    static double crt(double x, double r) {
        if (x != x)
            return x;
        if (r != r)
            return Double.longBitsToDouble(ConstantFolding.kDefaultNaNBits);
        return r;
    }

    static double crtAtan2(double y, double x) {
        if (x != x)
            return x;
        if (y != y)
            return y;
        return CMath.atan2(y, x);
    }

    static double crtFmod(double x, double y) {
        if (y != y)
            return y;
        if (x != x)
            return x;
        if (Double.isInfinite(x))
            return Double.longBitsToDouble(x < 0 ? 0xfff8000000000000L : 0x7ff8000000000000L);
        if (y == 0.0)
            return Double.longBitsToDouble(0x7ff8000000000000L);
        return x % y;
    }

    private static double log2(double x) {
        return CMath.log2(x);
    }

    private static double cRound(double x) {
        return CMath.round(x);
    }

    private static boolean nameIs(String name, String literal) {
        return name != null && name.equals(literal);
    }

    private static ConstantFolding.Constant cvar() {
        return new ConstantFolding.Constant();
    }

    private static ConstantFolding.Constant cbool(boolean v) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_Boolean;
        res.valueBoolean = v;
        return res;
    }

    private static ConstantFolding.Constant cnum(double v) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_Number;
        res.valueNumber = v;
        return res;
    }

    private static ConstantFolding.Constant cvectorf(float x, float y, float z, float w) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_Vectorf;
        res.valueVectorf[0] = x;
        res.valueVectorf[1] = y;
        res.valueVectorf[2] = z;
        res.valueVectorf[3] = w;
        return res;
    }

    private static ConstantFolding.Constant cvectord(double x, double y, double z, double w) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_Vectord;
        res.valueVectord[0] = x;
        res.valueVectord[1] = y;
        res.valueVectord[2] = z;
        res.valueVectord[3] = w;
        return res;
    }

    private static ConstantFolding.Constant cstring(String v) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_String;
        res.stringLength = v.length();
        res.valueString = v;
        return res;
    }

    private static ConstantFolding.Constant cstring(String v, int len) {
        ConstantFolding.Constant res = new ConstantFolding.Constant();
        res.type = ConstantFolding.Constant.Type.Type_String;
        res.stringLength = len;
        res.valueString = v;
        return res;
    }

    private static ConstantFolding.Constant ctype(ConstantFolding.Constant c) {
        switch (c.type) {
            case Type_Nil:
                return cstring("nil");
            case Type_Boolean:
                return cstring("boolean");
            case Type_Number:
                return cstring("number");
            case Type_Integer:
                return cstring("integer");
            case Type_Vectorf:
            case Type_Vectord:
                return cstring("vector");
            case Type_String:
                return cstring("string");
            default:
                return cvar();
        }
    }

    private static ConstantFolding.Constant ctypeof(ConstantFolding.Constant c) {
        switch (c.type) {
            case Type_Nil:
                return cstring("nil");
            case Type_Boolean:
                return cstring("boolean");
            case Type_Number:
                return cstring("number");
            case Type_Integer:
                return cstring("integer");
            case Type_Vectorf:
            case Type_Vectord:
                return cvar();
            case Type_String:
                return cstring("string");
            default:
                return cvar();
        }
    }
}
