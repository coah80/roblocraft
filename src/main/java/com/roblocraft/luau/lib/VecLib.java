package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class VecLib {
    private VecLib() {}

    private static float luai_sqrtf(float v) {
        return (float) Math.sqrt(v);
    }

    private static float luai_floorf(float v) {
        return (float) Math.floor(v);
    }

    private static float luai_ceilf(float v) {
        return (float) Math.ceil(v);
    }

    private static float luai_fabsf(float v) {
        return Math.abs(v);
    }

    private static float luai_signf(float v) {
        return v > 0.0f ? 1.0f : v < 0.0f ? -1.0f : 0.0f;
    }

    private static float luai_clampf(float v, float min, float max) {
        float r = v < min ? min : v;
        return r > max ? max : r;
    }

    private static float luai_lerpf(float a, float b, float t) {
        return t == 1.0f ? b : a + (b - a) * t;
    }

    private static int vector_create(LuaState L) {
        int count = L.lua_gettop();
        double x = L.luaL_checknumber(1);
        double y = L.luaL_checknumber(2);
        double z = count >= 3 ? L.luaL_checknumber(3) : 0.0;
        L.lua_pushvector((float) x, (float) y, (float) z);
        return 1;
    }

    private static int vector_magnitude(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        L.lua_pushnumber(luai_sqrtf(v.x * v.x + v.y * v.y + v.z * v.z));
        return 1;
    }

    private static int vector_normalize(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        float invSqrt = 1.0f / luai_sqrtf(v.x * v.x + v.y * v.y + v.z * v.z);
        L.lua_pushvector(v.x * invSqrt, v.y * invSqrt, v.z * invSqrt);
        return 1;
    }

    private static int vector_cross(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        L.lua_pushvector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
        return 1;
    }

    private static int vector_dot(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        L.lua_pushnumber(a.x * b.x + a.y * b.y + a.z * b.z);
        return 1;
    }

    private static int vector_angle(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        LuaVector axis = L.luaL_optvector(3, null);
        float cx = a.y * b.z - a.z * b.y;
        float cy = a.z * b.x - a.x * b.z;
        float cz = a.x * b.y - a.y * b.x;
        float sin2 = cx * cx + cy * cy + cz * cz;
        double sinA = Math.sqrt((double) sin2);
        double cosA = a.x * b.x + a.y * b.y + a.z * b.z;
        double angle = Math.atan2(sinA, cosA);
        if (axis != null) {
            if (cx * axis.x + cy * axis.y + cz * axis.z < 0.0) angle = -angle;
        }
        L.lua_pushnumber(angle);
        return 1;
    }

    private static int vector_floor(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        L.lua_pushvector(luai_floorf(v.x), luai_floorf(v.y), luai_floorf(v.z));
        return 1;
    }

    private static int vector_ceil(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        L.lua_pushvector(luai_ceilf(v.x), luai_ceilf(v.y), luai_ceilf(v.z));
        return 1;
    }

    private static int vector_abs(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        L.lua_pushvector(luai_fabsf(v.x), luai_fabsf(v.y), luai_fabsf(v.z));
        return 1;
    }

    private static int vector_sign(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        L.lua_pushvector(luai_signf(v.x), luai_signf(v.y), luai_signf(v.z));
        return 1;
    }

    private static int vector_clamp(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        LuaVector min = L.luaL_checkvector(2);
        LuaVector max = L.luaL_checkvector(3);
        L.luaL_argcheck(min.x <= max.x, 3, "max.x must be greater than or equal to min.x");
        L.luaL_argcheck(min.y <= max.y, 3, "max.y must be greater than or equal to min.y");
        L.luaL_argcheck(min.z <= max.z, 3, "max.z must be greater than or equal to min.z");
        L.lua_pushvector(luai_clampf(v.x, min.x, max.x), luai_clampf(v.y, min.y, max.y), luai_clampf(v.z, min.z, max.z));
        return 1;
    }

    private static int vector_min(LuaState L) {
        int n = L.lua_gettop();
        LuaVector v = L.luaL_checkvector(1);
        float x = v.x;
        float y = v.y;
        float z = v.z;
        for (int i = 2; i <= n; i++) {
            LuaVector b = L.luaL_checkvector(i);
            if (b.x < x) x = b.x;
            if (b.y < y) y = b.y;
            if (b.z < z) z = b.z;
        }
        L.lua_pushvector(x, y, z);
        return 1;
    }

    private static int vector_max(LuaState L) {
        int n = L.lua_gettop();
        LuaVector v = L.luaL_checkvector(1);
        float x = v.x;
        float y = v.y;
        float z = v.z;
        for (int i = 2; i <= n; i++) {
            LuaVector b = L.luaL_checkvector(i);
            if (b.x > x) x = b.x;
            if (b.y > y) y = b.y;
            if (b.z > z) z = b.z;
        }
        L.lua_pushvector(x, y, z);
        return 1;
    }

    private static int vector_index(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        String name = L.luaL_checklstring(2);
        if (name.length() == 1) {
            int ic = (name.charAt(0) | ' ') - 'x';
            if (Integer.compareUnsigned(ic, 3) < 0) {
                float comp = ic == 0 ? v.x : ic == 1 ? v.y : v.z;
                L.lua_pushnumber(comp);
                return 1;
            }
        }
        L.luaL_error("attempt to index vector with '%s'", name);
        return 0;
    }

    private static int vector_lerp(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        float t = (float) L.luaL_checknumber(3);
        L.lua_pushvector(luai_lerpf(a.x, b.x, t), luai_lerpf(a.y, b.y, t), luai_lerpf(a.z, b.z, t));
        return 1;
    }

    private static final LuaReg[] vectorlib = {
        new LuaReg("create", VecLib::vector_create),
        new LuaReg("magnitude", VecLib::vector_magnitude),
        new LuaReg("normalize", VecLib::vector_normalize),
        new LuaReg("cross", VecLib::vector_cross),
        new LuaReg("dot", VecLib::vector_dot),
        new LuaReg("angle", VecLib::vector_angle),
        new LuaReg("floor", VecLib::vector_floor),
        new LuaReg("ceil", VecLib::vector_ceil),
        new LuaReg("abs", VecLib::vector_abs),
        new LuaReg("sign", VecLib::vector_sign),
        new LuaReg("clamp", VecLib::vector_clamp),
        new LuaReg("max", VecLib::vector_max),
        new LuaReg("min", VecLib::vector_min),
        new LuaReg("lerp", VecLib::vector_lerp),
    };

    private static void createmetatable(LuaState L) {
        L.lua_createtable(0, 1);
        L.lua_pushvector(0.0f, 0.0f, 0.0f);
        L.lua_pushvalue(-2);
        L.lua_setmetatable(-2);
        L.lua_pop(1);
        L.lua_pushcfunction(VecLib::vector_index, null);
        L.lua_setfield(-2, "__index");
        L.lua_setreadonly(-1, true);
        L.lua_pop(1);
    }

    public static int luaopen_vector(LuaState L) {
        L.luaL_register("vector", vectorlib);
        L.lua_pushvector(0.0f, 0.0f, 0.0f);
        L.lua_setfield(-2, "zero");
        L.lua_pushvector(1.0f, 1.0f, 1.0f);
        L.lua_setfield(-2, "one");
        createmetatable(L);
        return 1;
    }
}
