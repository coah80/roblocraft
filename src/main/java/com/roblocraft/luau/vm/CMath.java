package com.roblocraft.luau.vm;

public final class CMath {
    private static final long EXP_MASK = 0x7ff0000000000000L;
    private static final long FRAC_MASK = 0x000fffffffffffffL;
    private static final double INV_LN2_HI = 0x1.71547652b82fep+0;
    private static final double INV_LN2_LO = 0x1.777d0ffda0d24p-56;
    private static final int LOG_TERMS = 24;
    private static final double[] ODD_INV_HI = new double[LOG_TERMS];
    private static final double[] ODD_INV_LO = new double[LOG_TERMS];

    static {
        for (int i = 0; i < LOG_TERMS; i++) {
            double d = 2 * i + 1;
            double h = 1.0 / d;
            ODD_INV_HI[i] = h;
            ODD_INV_LO[i] = Math.fma(-h, d, 1.0) / d;
        }
    }

    private CMath() {}

    public static int num2int(double d) {
        if (d > -2147483649.0 && d < 2147483648.0) return (int) d;
        return Integer.MIN_VALUE;
    }

    public static long num2long(double d) {
        if (d >= -9.223372036854775808E18 && d < 9.223372036854775808E18) return (long) d;
        return Long.MIN_VALUE;
    }

    public static int num2unsigned(double d) {
        return (int) num2long(d);
    }

    public static double fabs(double x) {
        return Math.abs(x);
    }

    public static double floor(double x) {
        return Math.floor(x);
    }

    public static double ceil(double x) {
        return Math.ceil(x);
    }

    public static double sqrt(double x) {
        return Math.sqrt(x);
    }

    public static double trunc(double x) {
        return x < 0.0 ? Math.ceil(x) : Math.floor(x);
    }

    public static double round(double x) {
        if (!(Math.abs(x) < 0x1p52)) return x;
        double t = trunc(x);
        double diff = x - t;
        if (diff >= 0.5) t += 1.0;
        else if (diff <= -0.5) t -= 1.0;
        return t;
    }

    public static double fmod(double x, double y) {
        return x % y;
    }

    public static double modf(double x, double[] ip) {
        if (Double.isNaN(x)) {
            ip[0] = x;
            return x;
        }
        if (Double.isInfinite(x)) {
            ip[0] = x;
            return Math.copySign(0.0, x);
        }
        double i = trunc(x);
        ip[0] = i;
        return Math.copySign(x - i, x);
    }

    public static double frexp(double x, int[] e) {
        if (x == 0.0) {
            e[0] = 0;
            return x;
        }
        if (Double.isNaN(x) || Double.isInfinite(x)) {
            e[0] = -1;
            return x;
        }
        long bits = Double.doubleToRawLongBits(x);
        int adj = 0;
        if ((bits & EXP_MASK) == 0) {
            bits = Double.doubleToRawLongBits(x * 0x1p54);
            adj = -54;
        }
        int field = (int) ((bits & EXP_MASK) >>> 52);
        e[0] = field - 1022 + adj;
        return Double.longBitsToDouble((bits & ~EXP_MASK) | (1022L << 52));
    }

    public static double ldexp(double x, int n) {
        if (x == 0.0 || Double.isNaN(x) || Double.isInfinite(x) || n == 0) return x;
        long bits = Double.doubleToRawLongBits(x);
        int adj = 0;
        if ((bits & EXP_MASK) == 0) {
            bits = Double.doubleToRawLongBits(x * 0x1p54);
            adj = -54;
        }
        long ex = ((bits & EXP_MASK) >>> 52) - 1023 + adj;
        long target = ex + n;
        if (target > 1023) return Math.copySign(Double.POSITIVE_INFINITY, x);
        if (target >= -1022) return Double.longBitsToDouble((bits & ~EXP_MASK) | ((target + 1023) << 52));
        if (target < -2044) return Math.copySign(0.0, x);
        double m = Double.longBitsToDouble((bits & ~EXP_MASK) | ((target + 1022 + 1023) << 52));
        return m * 0x1p-1022;
    }

    public static double pow(double x, double y) {
        if (y == 0.0) return 1.0;
        if (x == 1.0) return 1.0;
        if (x == -1.0 && Double.isInfinite(y)) return 1.0;
        return Math.pow(x, y);
    }

    public static double exp(double x) {
        return Math.exp(x);
    }

    public static double log(double x) {
        return Math.log(x);
    }

    public static double log10(double x) {
        return Math.log10(x);
    }

    public static double log2(double x) {
        if (Double.isNaN(x)) return x;
        if (x < 0.0) return Double.NaN;
        if (x == 0.0) return Double.NEGATIVE_INFINITY;
        if (Double.isInfinite(x)) return x;
        long bits = Double.doubleToRawLongBits(x);
        int adj = 0;
        if ((bits & EXP_MASK) == 0) {
            bits = Double.doubleToRawLongBits(x * 0x1p54);
            adj = -54;
        }
        int e = (int) ((bits & EXP_MASK) >>> 52) - 1023 + adj;
        long frac = bits & FRAC_MASK;
        if (frac == 0) return e;
        double m = Double.longBitsToDouble(frac | (1023L << 52));
        if (m > 1.4142135623730951) {
            m *= 0.5;
            e++;
        }
        double nh = m - 1.0;
        double dh = m + 1.0;
        double dl = (1.0 - (dh - m)) + (m - (dh - (dh - m)));
        double qh = nh / dh;
        double rp = Math.fma(-qh, dh, nh) - qh * dl;
        double ql = rp / dh;
        double sh = qh + ql;
        double sl = ql - (sh - qh);
        double zh = sh * sh;
        double zl = Math.fma(sh, sh, -zh) + 2.0 * sh * sl;
        double t = zh + zl;
        zl = zl - (t - zh);
        zh = t;
        double ph = ODD_INV_HI[LOG_TERMS - 1];
        double pl = ODD_INV_LO[LOG_TERMS - 1];
        for (int i = LOG_TERMS - 2; i >= 0; i--) {
            double mh = ph * zh;
            double ml = Math.fma(ph, zh, -mh) + (ph * zl + pl * zh);
            double ah = mh + ODD_INV_HI[i];
            double bb = ah - mh;
            double al = (mh - (ah - bb)) + (ODD_INV_HI[i] - bb) + ml + ODD_INV_LO[i];
            ph = ah + al;
            pl = al - (ph - ah);
        }
        double lh = sh * ph;
        double ll = Math.fma(sh, ph, -lh) + (sh * pl + sl * ph);
        t = lh + ll;
        ll = ll - (t - lh);
        lh = 2.0 * t;
        ll = 2.0 * ll;
        double rh = lh * INV_LN2_HI;
        double rl = Math.fma(lh, INV_LN2_HI, -rh) + (lh * INV_LN2_LO + ll * INV_LN2_HI);
        if (e == 0) return rh + rl;
        double sum = e + rh;
        double bv = sum - e;
        double err = (e - (sum - bv)) + (rh - bv);
        return sum + (err + rl);
    }

    public static double sin(double x) {
        return StrictMath.sin(x);
    }

    public static double cos(double x) {
        return StrictMath.cos(x);
    }

    public static double tan(double x) {
        return StrictMath.tan(x);
    }

    public static double asin(double x) {
        return StrictMath.asin(x);
    }

    public static double acos(double x) {
        return StrictMath.acos(x);
    }

    public static double atan(double x) {
        return StrictMath.atan(x);
    }

    public static double atan2(double y, double x) {
        return StrictMath.atan2(y, x);
    }

    public static double sinh(double x) {
        double a = Math.abs(x);
        if (!(a < 700.0)) return StrictMath.sinh(x);
        if (a < 1.0) {
            double m1 = Math.expm1(a);
            return Math.copySign(0.5 * (m1 + m1 / (m1 + 1.0)), x);
        }
        double e = Math.exp(a);
        return Math.copySign(0.5 * e - 0.5 / e, x);
    }

    public static double cosh(double x) {
        double a = Math.abs(x);
        if (!(a < 700.0)) return StrictMath.cosh(x);
        double e = Math.exp(a);
        return 0.5 * e + 0.5 / e;
    }

    public static double tanh(double x) {
        return StrictMath.tanh(x);
    }

    public static float fabsf(float x) {
        return Math.abs(x);
    }

    public static float floorf(float x) {
        return (float) Math.floor(x);
    }

    public static float ceilf(float x) {
        return (float) Math.ceil(x);
    }

    public static float sqrtf(float x) {
        return (float) Math.sqrt(x);
    }

    public static float signf(float v) {
        return v > 0.0f ? 1.0f : v < 0.0f ? -1.0f : 0.0f;
    }

    public static double signd(double v) {
        return v > 0.0 ? 1.0 : v < 0.0 ? -1.0 : 0.0;
    }

    public static float clampf(float v, float min, float max) {
        float r = v < min ? min : v;
        return r > max ? max : r;
    }

    public static double clampd(double v, double min, double max) {
        double r = v < min ? min : v;
        return r > max ? max : r;
    }

    public static float lerpf(float a, float b, float t) {
        return t == 1.0f ? b : a + (b - a) * t;
    }

    public static double lerpd(double a, double b, double t) {
        return t == 1.0 ? b : a + (b - a) * t;
    }
}
