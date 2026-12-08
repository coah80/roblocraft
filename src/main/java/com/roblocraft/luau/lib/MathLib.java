package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.CMath;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class MathLib {
    private static final double LUAU_PI = 3.14159265358979323846;
    private static final double RADIANS_PER_DEGREE = LUAU_PI / 180.0;
    private static final double LUAU_E = 2.71828182845904523536;
    private static final double LUAU_PHI = 1.61803398874989484820;
    private static final double LUAU_SQRT2 = 1.41421356237309504880;
    private static final double LUAU_TAU = 6.28318530717958647692;
    private static final long PCG32_INC = 105;

    private static final int[] K_PERLIN_HASH = {
        151, 160, 137, 91, 90, 15, 131, 13, 201, 95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142, 8, 99, 37, 240, 21, 10, 23,
        190, 6, 148, 247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117, 35, 11, 32, 57, 177, 33, 88, 237, 149, 56, 87, 174, 20,
        125, 136, 171, 168, 68, 175, 74, 165, 71, 134, 139, 48, 27, 166, 77, 146, 158, 231, 83, 111, 229, 122, 60, 211, 133, 230, 220, 105, 92,
        41, 55, 46, 245, 40, 244, 102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89, 18, 169, 200, 196, 135, 130,
        116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226, 250, 124, 123, 5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207,
        206, 59, 227, 47, 16, 58, 17, 182, 189, 28, 42, 223, 183, 170, 213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43,
        172, 9, 129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104, 218, 246, 97, 228, 251, 34, 242, 193, 238, 210, 144,
        12, 191, 179, 162, 241, 81, 51, 145, 235, 249, 14, 239, 107, 49, 192, 214, 31, 181, 199, 106, 157, 184, 84, 204, 176, 115, 121, 50, 45,
        127, 4, 150, 254, 138, 236, 205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180, 151
    };

    private static final float[][] K_PERLIN_GRAD = {
        {1, 1, 0},
        {-1, 1, 0},
        {1, -1, 0},
        {-1, -1, 0},
        {1, 0, 1},
        {-1, 0, 1},
        {1, 0, -1},
        {-1, 0, -1},
        {0, 1, 1},
        {0, -1, 1},
        {0, 1, -1},
        {0, -1, -1},
        {1, 1, 0},
        {0, -1, 1},
        {-1, 1, 0},
        {0, -1, -1}
    };

    private MathLib() {}

    private static int pcg32_random(LuaState L) {
        long oldstate = L.global.rngstate;
        L.global.rngstate = oldstate * 6364136223846793005L + (PCG32_INC | 1);
        int xorshifted = (int) (((oldstate >>> 18) ^ oldstate) >>> 27);
        int rot = (int) (oldstate >>> 59);
        return (xorshifted >>> rot) | (xorshifted << ((-rot) & 31));
    }

    private static void pcg32_seed(LuaState L, long seed) {
        L.global.rngstate = 0;
        pcg32_random(L);
        L.global.rngstate += seed;
        pcg32_random(L);
    }

    private static int math_abs(LuaState L) {
        L.lua_pushnumber(CMath.fabs(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_sin(LuaState L) {
        L.lua_pushnumber(CMath.sin(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_sinh(LuaState L) {
        L.lua_pushnumber(CMath.sinh(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_cos(LuaState L) {
        L.lua_pushnumber(CMath.cos(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_cosh(LuaState L) {
        L.lua_pushnumber(CMath.cosh(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_tan(LuaState L) {
        L.lua_pushnumber(CMath.tan(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_tanh(LuaState L) {
        L.lua_pushnumber(CMath.tanh(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_asin(LuaState L) {
        L.lua_pushnumber(CMath.asin(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_acos(LuaState L) {
        L.lua_pushnumber(CMath.acos(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_atan(LuaState L) {
        L.lua_pushnumber(CMath.atan(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_atan2(LuaState L) {
        double a = L.luaL_checknumber(1);
        L.lua_pushnumber(CMath.atan2(a, L.luaL_checknumber(2)));
        return 1;
    }

    private static int math_ceil(LuaState L) {
        L.lua_pushnumber(CMath.ceil(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_floor(LuaState L) {
        L.lua_pushnumber(CMath.floor(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_fmod(LuaState L) {
        double a = L.luaL_checknumber(1);
        L.lua_pushnumber(CMath.fmod(a, L.luaL_checknumber(2)));
        return 1;
    }

    private static int math_modf(LuaState L) {
        double[] ip = new double[1];
        double fp = CMath.modf(L.luaL_checknumber(1), ip);
        L.lua_pushnumber(ip[0]);
        L.lua_pushnumber(fp);
        return 2;
    }

    private static int math_sqrt(LuaState L) {
        L.lua_pushnumber(CMath.sqrt(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_pow(LuaState L) {
        double a = L.luaL_checknumber(1);
        L.lua_pushnumber(CMath.pow(a, L.luaL_checknumber(2)));
        return 1;
    }

    private static int math_log(LuaState L) {
        double x = L.luaL_checknumber(1);
        double res;
        if (L.lua_isnoneornil(2)) res = CMath.log(x);
        else {
            double base = L.luaL_checknumber(2);
            if (base == 2.0) res = CMath.log2(x);
            else if (base == 10.0) res = CMath.log10(x);
            else res = CMath.log(x) / CMath.log(base);
        }
        L.lua_pushnumber(res);
        return 1;
    }

    private static int math_log10(LuaState L) {
        L.lua_pushnumber(CMath.log10(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_exp(LuaState L) {
        L.lua_pushnumber(CMath.exp(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_deg(LuaState L) {
        L.lua_pushnumber(L.luaL_checknumber(1) / RADIANS_PER_DEGREE);
        return 1;
    }

    private static int math_rad(LuaState L) {
        L.lua_pushnumber(L.luaL_checknumber(1) * RADIANS_PER_DEGREE);
        return 1;
    }

    private static int math_frexp(LuaState L) {
        int[] e = new int[1];
        L.lua_pushnumber(CMath.frexp(L.luaL_checknumber(1), e));
        L.lua_pushinteger(e[0]);
        return 2;
    }

    private static int math_ldexp(LuaState L) {
        int e = L.luaL_checkinteger(2);
        double x = L.luaL_checknumber(1);
        L.lua_pushnumber(CMath.ldexp(x, e));
        return 1;
    }

    private static int math_min(LuaState L) {
        int n = L.lua_gettop();
        double dmin = L.luaL_checknumber(1);
        for (int i = 2; i <= n; i++) {
            double d = L.luaL_checknumber(i);
            if (d < dmin) dmin = d;
        }
        L.lua_pushnumber(dmin);
        return 1;
    }

    private static int math_max(LuaState L) {
        int n = L.lua_gettop();
        double dmax = L.luaL_checknumber(1);
        for (int i = 2; i <= n; i++) {
            double d = L.luaL_checknumber(i);
            if (d > dmax) dmax = d;
        }
        L.lua_pushnumber(dmax);
        return 1;
    }

    private static double u64todouble(long v) {
        return (double) (v >>> 1) * 2.0 + (v & 1L);
    }

    private static int math_random(LuaState L) {
        switch (L.lua_gettop()) {
            case 0 -> {
                long rl = Integer.toUnsignedLong(pcg32_random(L));
                long rh = Integer.toUnsignedLong(pcg32_random(L));
                double rd = CMath.ldexp(u64todouble(rl | (rh << 32)), -64);
                L.lua_pushnumber(rd);
            }
            case 1 -> {
                int u = L.luaL_checkinteger(1);
                L.luaL_argcheck(1 <= u, 1, "interval is empty");
                long x = Integer.toUnsignedLong(u) * Integer.toUnsignedLong(pcg32_random(L));
                int r = (int) (1 + (x >>> 32));
                L.lua_pushinteger(r);
            }
            case 2 -> {
                int l = L.luaL_checkinteger(1);
                int u = L.luaL_checkinteger(2);
                L.luaL_argcheck(l <= u, 2, "interval is empty");
                int ul = u - l;
                L.luaL_argcheck(Integer.compareUnsigned(ul, 0xFFFFFFFF) < 0, 2, "interval is too large");
                long x = Integer.toUnsignedLong(ul + 1) * Integer.toUnsignedLong(pcg32_random(L));
                int r = l + (int) (x >>> 32);
                L.lua_pushinteger(r);
            }
            default -> L.luaL_error("wrong number of arguments");
        }
        return 1;
    }

    private static int math_randomseed(LuaState L) {
        int seed = L.luaL_checkinteger(1);
        pcg32_seed(L, seed);
        return 0;
    }

    private static float perlin_fade(float t) {
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float perlin_lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static float perlin_grad(int hash, float x, float y, float z) {
        float[] g = K_PERLIN_GRAD[hash & 15];
        return g[0] * x + g[1] * y + g[2] * z;
    }

    private static int f2i(float f) {
        if (f >= -2147483648.0f && f < 2147483648.0f) return (int) f;
        return Integer.MIN_VALUE;
    }

    private static float perlin(float x, float y, float z) {
        float xflr = CMath.floorf(x);
        float yflr = CMath.floorf(y);
        float zflr = CMath.floorf(z);
        int xi = f2i(xflr) & 255;
        int yi = f2i(yflr) & 255;
        int zi = f2i(zflr) & 255;
        float xf = x - xflr;
        float yf = y - yflr;
        float zf = z - zflr;
        float u = perlin_fade(xf);
        float v = perlin_fade(yf);
        float w = perlin_fade(zf);
        int[] p = K_PERLIN_HASH;
        int a = (p[xi] + yi) & 255;
        int aa = (p[a] + zi) & 255;
        int ab = (p[a + 1] + zi) & 255;
        int b = (p[xi + 1] + yi) & 255;
        int ba = (p[b] + zi) & 255;
        int bb = (p[b + 1] + zi) & 255;
        float la = perlin_lerp(u, perlin_grad(p[aa], xf, yf, zf), perlin_grad(p[ba], xf - 1, yf, zf));
        float lb = perlin_lerp(u, perlin_grad(p[ab], xf, yf - 1, zf), perlin_grad(p[bb], xf - 1, yf - 1, zf));
        float la1 = perlin_lerp(u, perlin_grad(p[aa + 1], xf, yf, zf - 1), perlin_grad(p[ba + 1], xf - 1, yf, zf - 1));
        float lb1 = perlin_lerp(u, perlin_grad(p[ab + 1], xf, yf - 1, zf - 1), perlin_grad(p[bb + 1], xf - 1, yf - 1, zf - 1));
        return perlin_lerp(w, perlin_lerp(v, la, lb), perlin_lerp(v, la1, lb1));
    }

    private static int math_noise(LuaState L) {
        boolean[] nx = new boolean[1];
        boolean[] ny = new boolean[1];
        boolean[] nz = new boolean[1];
        double x = L.lua_tonumberx(1, nx);
        double y = L.lua_tonumberx(2, ny);
        double z = L.lua_tonumberx(3, nz);
        L.luaL_argexpected(nx[0], 1, "number");
        L.luaL_argexpected(ny[0] || L.lua_isnoneornil(2), 2, "number");
        L.luaL_argexpected(nz[0] || L.lua_isnoneornil(3), 3, "number");
        double r = perlin((float) x, (float) y, (float) z);
        L.lua_pushnumber(r);
        return 1;
    }

    private static int math_clamp(LuaState L) {
        double v = L.luaL_checknumber(1);
        double min = L.luaL_checknumber(2);
        double max = L.luaL_checknumber(3);
        L.luaL_argcheck(min <= max, 3, "max must be greater than or equal to min");
        L.lua_pushnumber(CMath.clampd(v, min, max));
        return 1;
    }

    private static int math_sign(LuaState L) {
        double v = L.luaL_checknumber(1);
        L.lua_pushnumber(CMath.signd(v));
        return 1;
    }

    private static int math_round(LuaState L) {
        L.lua_pushnumber(CMath.round(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_map(LuaState L) {
        double x = L.luaL_checknumber(1);
        double inmin = L.luaL_checknumber(2);
        double inmax = L.luaL_checknumber(3);
        double outmin = L.luaL_checknumber(4);
        double outmax = L.luaL_checknumber(5);
        double result = outmin + (x - inmin) * (outmax - outmin) / (inmax - inmin);
        L.lua_pushnumber(result);
        return 1;
    }

    private static int math_lerp(LuaState L) {
        double a = L.luaL_checknumber(1);
        double b = L.luaL_checknumber(2);
        double t = L.luaL_checknumber(3);
        L.lua_pushnumber(CMath.lerpd(a, b, t));
        return 1;
    }

    private static int math_isnan(LuaState L) {
        L.lua_pushboolean(Double.isNaN(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_isinf(LuaState L) {
        L.lua_pushboolean(Double.isInfinite(L.luaL_checknumber(1)));
        return 1;
    }

    private static int math_isfinite(LuaState L) {
        double x = L.luaL_checknumber(1);
        L.lua_pushboolean(!Double.isNaN(x) && !Double.isInfinite(x));
        return 1;
    }

    private static final LuaReg[] mathlib = {
        new LuaReg("abs", MathLib::math_abs),
        new LuaReg("acos", MathLib::math_acos),
        new LuaReg("asin", MathLib::math_asin),
        new LuaReg("atan2", MathLib::math_atan2),
        new LuaReg("atan", MathLib::math_atan),
        new LuaReg("ceil", MathLib::math_ceil),
        new LuaReg("cosh", MathLib::math_cosh),
        new LuaReg("cos", MathLib::math_cos),
        new LuaReg("deg", MathLib::math_deg),
        new LuaReg("exp", MathLib::math_exp),
        new LuaReg("floor", MathLib::math_floor),
        new LuaReg("fmod", MathLib::math_fmod),
        new LuaReg("frexp", MathLib::math_frexp),
        new LuaReg("ldexp", MathLib::math_ldexp),
        new LuaReg("log10", MathLib::math_log10),
        new LuaReg("log", MathLib::math_log),
        new LuaReg("max", MathLib::math_max),
        new LuaReg("min", MathLib::math_min),
        new LuaReg("modf", MathLib::math_modf),
        new LuaReg("pow", MathLib::math_pow),
        new LuaReg("rad", MathLib::math_rad),
        new LuaReg("random", MathLib::math_random),
        new LuaReg("randomseed", MathLib::math_randomseed),
        new LuaReg("sinh", MathLib::math_sinh),
        new LuaReg("sin", MathLib::math_sin),
        new LuaReg("sqrt", MathLib::math_sqrt),
        new LuaReg("tanh", MathLib::math_tanh),
        new LuaReg("tan", MathLib::math_tan),
        new LuaReg("noise", MathLib::math_noise),
        new LuaReg("clamp", MathLib::math_clamp),
        new LuaReg("sign", MathLib::math_sign),
        new LuaReg("round", MathLib::math_round),
        new LuaReg("map", MathLib::math_map),
        new LuaReg("lerp", MathLib::math_lerp),
        new LuaReg("isnan", MathLib::math_isnan),
        new LuaReg("isinf", MathLib::math_isinf),
        new LuaReg("isfinite", MathLib::math_isfinite),
    };

    public static int luaopen_math(LuaState L) {
        long seed = System.identityHashCode(L) & 0xffffffffL;
        seed ^= System.currentTimeMillis() / 1000L;
        seed ^= Double.doubleToRawLongBits(LuaState.lua_clock());
        pcg32_seed(L, seed);
        L.luaL_register("math", mathlib);
        L.lua_pushnumber(LUAU_PI);
        L.lua_setfield(-2, "pi");
        L.lua_pushnumber(Double.POSITIVE_INFINITY);
        L.lua_setfield(-2, "huge");
        L.lua_pushnumber(Double.NaN);
        L.lua_setfield(-2, "nan");
        L.lua_pushnumber(LUAU_E);
        L.lua_setfield(-2, "e");
        L.lua_pushnumber(LUAU_PHI);
        L.lua_setfield(-2, "phi");
        L.lua_pushnumber(LUAU_SQRT2);
        L.lua_setfield(-2, "sqrt2");
        L.lua_pushnumber(LUAU_TAU);
        L.lua_setfield(-2, "tau");
        return 1;
    }
}
