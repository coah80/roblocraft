package com.roblocraft.luau.dev.conformance;

import static com.roblocraft.luau.dev.conformance.Ctx.CHECK;
import static com.roblocraft.luau.dev.conformance.Ctx.REQUIRE;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;
import java.util.HashMap;
import java.util.Map;

public final class Helpers {
    private Helpers() {}

    public static final int kTagVec2 = 12;
    public static final int kTagVertex = 13;
    public static final int kInt64Tag = 1;

    public static final class Vec2 {
        public float x;
        public float y;
    }

    public static final class Vertex {
        public float[] pos = new float[3];
        public float[] normal = new float[3];
        public float[] uv = new float[2];

        void assign(Vertex o) {
            System.arraycopy(o.pos, 0, pos, 0, 3);
            System.arraycopy(o.normal, 0, normal, 0, 3);
            System.arraycopy(o.uv, 0, uv, 0, 2);
        }
    }

    static final int SIZEOF_VEC2 = 8;
    static final int SIZEOF_VERTEX = 32;

    static float sqrtf(float v) {
        return (float) Math.sqrt(v);
    }

    static void lua_pushvector3(LuaState L, float x, float y, float z) {
        L.lua_pushvector(x, y, z);
    }

    public static int lua_vector_dot(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        L.lua_pushnumber(a.x * b.x + a.y * b.y + a.z * b.z);
        return 1;
    }

    public static int lua_vector_cross(LuaState L) {
        LuaVector a = L.luaL_checkvector(1);
        LuaVector b = L.luaL_checkvector(2);
        L.lua_pushvector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
        return 1;
    }

    public static int lua_vector_index(LuaState L) {
        LuaVector v = L.luaL_checkvector(1);
        String name = L.luaL_checkstring(2);

        if (name.equals("Magnitude")) {
            L.lua_pushnumber(sqrtf(v.x * v.x + v.y * v.y + v.z * v.z));
            return 1;
        }

        if (name.equals("Unit")) {
            float invSqrt = 1.0f / sqrtf(v.x * v.x + v.y * v.y + v.z * v.z);
            L.lua_pushvector(v.x * invSqrt, v.y * invSqrt, v.z * invSqrt);
            return 1;
        }

        if (name.equals("Dot")) {
            L.lua_pushcfunction(Helpers::lua_vector_dot, "Dot");
            return 1;
        }

        L.luaL_error("%s is not a valid member of vector", name);
        return 0;
    }

    public static int lua_vector_namecall(LuaState L) {
        String str = L.lua_namecallatom();
        if (str != null) {
            if (str.equals("Dot")) return lua_vector_dot(L);
            if (str.equals("Cross")) return lua_vector_cross(L);
        }

        L.luaL_error("%s is not a valid method of vector", L.luaL_checkstring(1));
        return 0;
    }

    public static void setupVectorHelpers(LuaState L) {
        L.lua_pushvector(0.0f, 0.0f, 0.0f);
        L.luaL_newmetatable("vector");

        L.lua_pushstring("__index");
        L.lua_pushcfunction(Helpers::lua_vector_index, null);
        L.lua_settable(-3);

        L.lua_pushstring("__namecall");
        L.lua_pushcfunction(Helpers::lua_vector_namecall, null);
        L.lua_settable(-3);

        L.lua_setreadonly(-1, true);
        L.lua_setmetatable(-2);
        L.lua_pop(1);
    }

    public static Vec2 lua_vec2_push(LuaState L) {
        Vec2 data = new Vec2();
        L.lua_newuserdatatagged(data, kTagVec2);

        L.lua_getuserdatametatable(kTagVec2);
        L.lua_setmetatable(-2);

        return data;
    }

    public static Vec2 lua_vec2_get(LuaState L, int idx) {
        return (Vec2) L.luaL_checkudatatagged(idx, kTagVec2);
    }

    static int lua_vec2(LuaState L) {
        double x = L.luaL_checknumber(1);
        double y = L.luaL_checknumber(2);

        Vec2 data = lua_vec2_push(L);

        data.x = (float) x;
        data.y = (float) y;

        return 1;
    }

    static int lua_vec2_dot(LuaState L, Vec2 self) {
        Vec2 b = lua_vec2_get(L, 2);

        L.lua_pushnumber(self.x * b.x + self.y * b.y);
        return 1;
    }

    static int lua_vec2_min(LuaState L, Vec2 self) {
        Vec2 b = lua_vec2_get(L, 2);

        Vec2 data = lua_vec2_push(L);

        data.x = self.x < b.x ? self.x : b.x;
        data.y = self.y < b.y ? self.y : b.y;

        return 1;
    }

    static int lua_vec2_clone(LuaState L, Vec2 self) {
        Vec2 r = lua_vec2_push(L);
        r.x = self.x;
        r.y = self.y;
        return 1;
    }

    static int lua_vec2_reenter(LuaState L, Vec2 self) {
        L.lua_getglobal("reenterCallback");
        REQUIRE(L.lua_isfunction(-1), "lua_isfunction(L, -1)", 623);
        L.lua_pcall(0, 0, 0);

        L.lua_pushnumber(self.x + self.y);
        return 1;
    }

    static int lua_vec2_index(LuaState L) {
        Vec2 v = lua_vec2_get(L, 1);
        String name = L.luaL_checkstring(2);

        if (name.equals("X")) {
            L.lua_pushnumber(v.x);
            return 1;
        }

        if (name.equals("Y")) {
            L.lua_pushnumber(v.y);
            return 1;
        }

        if (name.equals("Magnitude")) {
            L.lua_pushnumber(sqrtf(v.x * v.x + v.y * v.y));
            return 1;
        }

        if (name.equals("Unit")) {
            float invSqrt = 1.0f / sqrtf(v.x * v.x + v.y * v.y);

            Vec2 data = lua_vec2_push(L);

            data.x = v.x * invSqrt;
            data.y = v.y * invSqrt;
            return 1;
        }

        if (name.equals("sizeof")) {
            L.lua_pushnumber(SIZEOF_VEC2);
            return 1;
        }

        L.luaL_error("%s is not a valid member of vector", name);
        return 0;
    }

    static int lua_vec2_newindex(LuaState L) {
        Vec2 v = lua_vec2_get(L, 1);
        String name = L.luaL_checkstring(2);
        double value = L.luaL_checknumber(3);

        if (name.equals("X")) v.x = (float) value;
        else if (name.equals("Y")) v.y = (float) value;
        else L.luaL_error("%s is not a writable member of vec2", name);

        return 0;
    }

    static int lua_vec2_namecall(LuaState L) {
        String str = L.lua_namecallatom();
        if (str != null) {
            Vec2 self = lua_vec2_get(L, 1);

            if (str.equals("Dot")) return lua_vec2_dot(L, self);
            if (str.equals("Min")) return lua_vec2_min(L, self);
            if (str.equals("Clone")) return lua_vec2_clone(L, self);
            if (str.equals("Reenter")) return lua_vec2_reenter(L, self);
        }

        L.luaL_error("%s is not a valid method of vector", L.luaL_checkstring(1));
        return 0;
    }

    static Vertex lua_vertex_push(LuaState L) {
        Vertex data = new Vertex();
        L.lua_newuserdatatagged(data, kTagVertex);

        L.lua_getuserdatametatable(kTagVertex);
        L.lua_setmetatable(-2);

        return data;
    }

    static Vertex lua_vertex_get(LuaState L, int idx) {
        Vertex a = (Vertex) L.lua_touserdatatagged(idx, kTagVertex);

        if (a != null) return a;

        L.luaL_typeerror(idx, "vertex");
        return null;
    }

    static int lua_vertex(LuaState L) {
        LuaVector pos = L.luaL_checkvector(1);
        LuaVector normal = L.luaL_checkvector(2);
        Vec2 uv = lua_vec2_get(L, 3);

        Vertex data = lua_vertex_push(L);

        data.pos[0] = pos.x;
        data.pos[1] = pos.y;
        data.pos[2] = pos.z;
        data.normal[0] = normal.x;
        data.normal[1] = normal.y;
        data.normal[2] = normal.z;
        data.uv[0] = uv.x;
        data.uv[1] = uv.y;

        return 1;
    }

    static int lua_vertex_clone(LuaState L, Vertex self) {
        Vertex r = lua_vertex_push(L);
        r.assign(self);
        return 1;
    }

    static int lua_vertex_index(LuaState L) {
        Vertex v = lua_vertex_get(L, 1);
        String name = L.luaL_checkstring(2);

        if (name.equals("pos")) {
            lua_pushvector3(L, v.pos[0], v.pos[1], v.pos[2]);
            return 1;
        }

        if (name.equals("normal")) {
            lua_pushvector3(L, v.normal[0], v.normal[1], v.normal[2]);
            return 1;
        }

        if (name.equals("uv")) {
            Vec2 uv = lua_vec2_push(L);
            uv.x = v.uv[0];
            uv.y = v.uv[1];
            return 1;
        }

        if (name.equals("sizeof")) {
            L.lua_pushnumber(SIZEOF_VERTEX);
            return 1;
        }

        L.luaL_error("%s is not a valid member of vertex", name);
        return 0;
    }

    static int lua_vertex_newindex(LuaState L) {
        Vertex v = lua_vertex_get(L, 1);
        String name = L.luaL_checkstring(2);

        if (name.equals("pos")) {
            LuaVector pos = L.luaL_checkvector(3);
            v.pos[0] = pos.x;
            v.pos[1] = pos.y;
            v.pos[2] = pos.z;
        } else if (name.equals("normal")) {
            LuaVector normal = L.luaL_checkvector(3);
            v.normal[0] = normal.x;
            v.normal[1] = normal.y;
            v.normal[2] = normal.z;
        } else if (name.equals("uv")) {
            Vec2 uv = lua_vec2_get(L, 3);
            v.uv[0] = uv.x;
            v.uv[1] = uv.y;
        } else {
            L.luaL_error("%s is not a writable member of vertex", name);
        }

        return 0;
    }

    static int lua_vertex_namecall(LuaState L) {
        String str = L.lua_namecallatom();
        if (str != null) {
            Vertex self = lua_vertex_get(L, 1);

            if (str.equals("Clone")) return lua_vertex_clone(L, self);
        }

        L.luaL_error("%s is not a valid method of vertex", L.luaL_checkstring(1));
        return 0;
    }

    public static void setupUserdataHelpers(LuaState L) {
        L.lua_newtable();

        L.lua_pushvalue(-1);
        L.lua_setuserdatametatable(kTagVec2);

        L.lua_pushliteral("vec2");
        L.lua_setfield(-2, "__type");

        L.lua_pushcfunction(Helpers::lua_vec2_index, null);
        L.lua_setfield(-2, "__index");

        L.lua_pushcfunction(Helpers::lua_vec2_newindex, null);
        L.lua_setfield(-2, "__newindex");

        L.lua_pushcfunction(Helpers::lua_vec2_namecall, null);
        L.lua_setfield(-2, "__namecall");

        L.lua_pushcclosurek(l -> {
            Vec2 a = lua_vec2_get(l, 1);
            Vec2 b = lua_vec2_get(l, 2);
            Vec2 data = lua_vec2_push(l);

            data.x = a.x + b.x;
            data.y = a.y + b.y;

            return 1;
        }, null, 0, null);
        L.lua_setfield(-2, "__add");

        L.lua_pushcclosurek(l -> {
            Vec2 a = lua_vec2_get(l, 1);
            Vec2 b = lua_vec2_get(l, 2);
            Vec2 data = lua_vec2_push(l);

            data.x = a.x - b.x;
            data.y = a.y - b.y;

            return 1;
        }, null, 0, null);
        L.lua_setfield(-2, "__sub");

        L.lua_pushcclosurek(l -> {
            Vec2 a = lua_vec2_get(l, 1);
            Vec2 b = lua_vec2_get(l, 2);
            Vec2 data = lua_vec2_push(l);

            data.x = a.x * b.x;
            data.y = a.y * b.y;

            return 1;
        }, null, 0, null);
        L.lua_setfield(-2, "__mul");

        L.lua_pushcclosurek(l -> {
            Vec2 a = lua_vec2_get(l, 1);
            Vec2 b = lua_vec2_get(l, 2);
            Vec2 data = lua_vec2_push(l);

            data.x = a.x / b.x;
            data.y = a.y / b.y;

            return 1;
        }, null, 0, null);
        L.lua_setfield(-2, "__div");

        L.lua_pushcclosurek(l -> {
            Vec2 a = lua_vec2_get(l, 1);
            Vec2 data = lua_vec2_push(l);

            data.x = -a.x;
            data.y = -a.y;

            return 1;
        }, null, 0, null);
        L.lua_setfield(-2, "__unm");

        L.lua_setreadonly(-1, true);

        L.lua_pushcfunction(Helpers::lua_vec2, "vec2");
        L.lua_setglobal("vec2");

        L.lua_pop(1);

        L.lua_newtable();

        L.lua_pushvalue(-1);
        L.lua_setuserdatametatable(kTagVertex);

        L.lua_pushcfunction(Helpers::lua_vertex_index, null);
        L.lua_setfield(-2, "__index");

        L.lua_pushcfunction(Helpers::lua_vertex_newindex, null);
        L.lua_setfield(-2, "__newindex");

        L.lua_pushcfunction(Helpers::lua_vertex_namecall, null);
        L.lua_setfield(-2, "__namecall");

        L.lua_setreadonly(-1, true);

        L.lua_pushcfunction(Helpers::lua_vertex, "vertex");
        L.lua_setglobal("vertex");

        L.lua_pop(1);

        L.lua_gc(Lua.LUA_GCCOLLECT, 0);
    }

    static final int DS_X = 1;
    static final int DS_Y = 2;
    static final int DS_Magnitude = 3;
    static final int DS_Unit = 4;
    static final int DS_Dot = 5;
    static final int DS_Min = 6;
    static final int DS_Clone = 7;
    static final int DS_Reenter = 8;
    static final int DS_Pos = 9;
    static final int DS_Normal = 10;
    static final int DS_UV = 11;
    static final int DS_Sizeof = 12;

    static final Map<String, Integer> nameToDirectSlot = Map.ofEntries(
        Map.entry("X", DS_X),
        Map.entry("Y", DS_Y),
        Map.entry("Magnitude", DS_Magnitude),
        Map.entry("Unit", DS_Unit),
        Map.entry("Dot", DS_Dot),
        Map.entry("Min", DS_Min),
        Map.entry("Clone", DS_Clone),
        Map.entry("Reenter", DS_Reenter),
        Map.entry("pos", DS_Pos),
        Map.entry("normal", DS_Normal),
        Map.entry("uv", DS_UV),
        Map.entry("sizeof", DS_Sizeof)
    );

    public static final Map<String, Integer> nameToAtom = new HashMap<>();
    public static int nextAtomId = 1;
    public static final Map<Integer, Integer> atomToDirectSlot = new HashMap<>();

    public static int getOrCreateAtom(String name) {
        Integer it = nameToAtom.get(name);
        if (it != null) return it;

        Integer slot = nameToDirectSlot.get(name);
        if (slot != null) {
            nameToAtom.put(name, nextAtomId);
            atomToDirectSlot.put(nextAtomId, slot);

            return nextAtomId++;
        }

        return -1;
    }

    static void updateDirectSlot(int atom, int[] cachedslot) {
        Integer it = atomToDirectSlot.get(atom);
        if (it != null) cachedslot[0] = it;
    }

    public static void vec2DirectIndex(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vec2 self = (Vec2) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        switch (cachedslot[0]) {
            case DS_X -> L.lua_pushnumber(self.x);
            case DS_Y -> L.lua_pushnumber(self.y);
            case DS_Magnitude -> L.lua_pushnumber(sqrtf(self.x * self.x + self.y * self.y));
            case DS_Unit -> {
                float inv = 1.0f / sqrtf(self.x * self.x + self.y * self.y);
                Vec2 r = lua_vec2_push(L);
                r.x = self.x * inv;
                r.y = self.y * inv;
            }
            case DS_Sizeof -> L.lua_pushnumber(SIZEOF_VEC2);
            default -> L.luaL_error("%s is not a valid member of vec2", L.luaL_checkstring(2));
        }
    }

    public static void vec2DirectNewindex(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vec2 self = (Vec2) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        switch (cachedslot[0]) {
            case DS_X -> self.x = (float) L.luaL_checknumber(3);
            case DS_Y -> self.y = (float) L.luaL_checknumber(3);
            default -> L.luaL_error("%s is not a writable member of vec2", L.luaL_checkstring(2));
        }
    }

    public static int vec2DirectNamecall(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vec2 self = (Vec2) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        switch (cachedslot[0]) {
            case DS_Dot:
                return lua_vec2_dot(L, self);
            case DS_Min:
                return lua_vec2_min(L, self);
            case DS_Clone:
                return lua_vec2_clone(L, self);
            case DS_Reenter:
                return lua_vec2_reenter(L, self);
            default:
                L.luaL_error("%s is not a valid method of vec2", L.lua_namecallatom());
                return 0;
        }
    }

    public static void vertexDirectIndex(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vertex self = (Vertex) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        switch (cachedslot[0]) {
            case DS_Pos -> lua_pushvector3(L, self.pos[0], self.pos[1], self.pos[2]);
            case DS_Normal -> lua_pushvector3(L, self.normal[0], self.normal[1], self.normal[2]);
            case DS_UV -> {
                Vec2 uv = lua_vec2_push(L);
                uv.x = self.uv[0];
                uv.y = self.uv[1];
            }
            case DS_Sizeof -> L.lua_pushnumber(SIZEOF_VERTEX);
            default -> L.luaL_error("%s is not a valid member of vertex", L.luaL_checkstring(2));
        }
    }

    public static void vertexDirectNewindex(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vertex self = (Vertex) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        switch (cachedslot[0]) {
            case DS_Pos -> {
                LuaVector pos = L.luaL_checkvector(3);
                self.pos[0] = pos.x;
                self.pos[1] = pos.y;
                self.pos[2] = pos.z;
            }
            case DS_Normal -> {
                LuaVector normal = L.luaL_checkvector(3);
                self.normal[0] = normal.x;
                self.normal[1] = normal.y;
                self.normal[2] = normal.z;
            }
            case DS_UV -> {
                Vec2 uv = lua_vec2_get(L, 3);
                self.uv[0] = uv.x;
                self.uv[1] = uv.y;
            }
            default -> L.luaL_error("%s is not a writable member of vertex", L.luaL_checkstring(2));
        }
    }

    public static int vertexDirectNamecall(LuaState L, Object data, int atom, int[] cachedslot, int utag) {
        Vertex self = (Vertex) data;

        if (cachedslot[0] == 0) updateDirectSlot(atom, cachedslot);

        if (cachedslot[0] == DS_Clone) return lua_vertex_clone(L, self);
        L.luaL_error("%s is not a valid method of vertex", L.lua_namecallatom());
        return 0;
    }

    public static void setupNativeHelpers(LuaState L) {
        L.lua_pushcclosurek(l -> {
            l.lua_pushboolean(false);
            return 1;
        }, "is_native", 0, null);
        L.lua_setglobal("is_native");

        L.lua_pushcclosurek(l -> {
            l.lua_pushboolean(true);
            return 1;
        }, "is_native_if_supported", 0, null);
        L.lua_setglobal("is_native_if_supported");
    }

    public static int cxxthrow(LuaState L) {
        throw new com.roblocraft.luau.vm.LuaHostException("oops");
    }

    public static int singleYield(LuaState L) {
        L.lua_pushnumber(2);

        return L.lua_yield(1);
    }

    public static int singleYieldContinuation(LuaState L, int status) {
        L.lua_pushnumber(4);
        return 1;
    }

    public static int multipleYields(LuaState L) {
        L.lua_settop(1);
        int base = L.luaL_checkinteger(1);

        int pos = 1;
        L.lua_pushinteger(pos);

        L.lua_pushinteger(base + pos);
        return L.lua_yield(1);
    }

    public static int multipleYieldsContinuation(LuaState L, int status) {
        int base = L.luaL_checkinteger(1);

        int pos = L.luaL_checkinteger(2) + 1;
        L.lua_pushinteger(pos);
        L.lua_replace(2);

        if (pos < 4) {
            L.lua_pushinteger(base + pos);
            return L.lua_yield(1);
        } else {
            L.lua_pushinteger(base + pos);
            return 1;
        }
    }

    public static int nestedMultipleYieldHelper(LuaState L) {
        int context = L.luaL_checkinteger(Lua.lua_upvalueindex(1));

        L.lua_pushinteger(100 + context);
        return L.lua_yield(1);
    }

    public static int nestedMultipleYieldHelperContinuation(LuaState L, int status) {
        int context = L.luaL_checkinteger(Lua.lua_upvalueindex(1));
        L.lua_pushinteger(110 + context);
        return 1;
    }

    public static int nestedMultipleYieldHelperNonYielding(LuaState L) {
        int context = L.luaL_checkinteger(Lua.lua_upvalueindex(1));
        L.lua_pushinteger(105 + context);
        return 1;
    }

    public static int multipleYieldsWithNestedCall(LuaState L) {
        L.lua_settop(2);
        boolean nestedShouldYield = L.luaL_checkboolean(2);

        L.lua_pushinteger(0);

        L.lua_pushnumber(5);
        if (nestedShouldYield) L.lua_pushcclosurek(Helpers::nestedMultipleYieldHelper, null, 1, Helpers::nestedMultipleYieldHelperContinuation);
        else L.lua_pushcclosurek(Helpers::nestedMultipleYieldHelperNonYielding, null, 1, null);

        return L.lua_callyieldable(0, 1);
    }

    public static int multipleYieldsWithNestedCallContinuation(LuaState L, int status) {
        int state = L.luaL_checkinteger(3);
        L.lua_pushinteger(state + 1);
        L.lua_replace(3);

        if (state == 0) {
            return L.lua_yield(L.lua_gettop() - 3);
        } else if (state == 1) {
            L.lua_pushnumber(L.luaL_checkinteger(1) + 200);
            return L.lua_yield(1);
        } else {
            L.lua_pushnumber(L.luaL_checkinteger(1) + 210);
            return 1;
        }
    }

    public static int passthroughCall(LuaState L) {
        L.lua_pushvalue(1);
        L.lua_pushvalue(2);
        L.lua_pushvalue(3);
        return L.lua_callyieldable(2, 1);
    }

    public static int passthroughCallContinuation(LuaState L, int status) {
        CHECK(L.lua_gettop() == 4, "lua_gettop(L) == 4", 1789, L.lua_gettop());
        CHECK(L.lua_tonumber(-1) == 0.5, "lua_tonumber(L, -1) == 0.5", 1790, L.lua_tonumber(-1));
        return 1;
    }

    public static int passthroughCallMoreResults(LuaState L) {
        L.lua_pushvalue(1);
        L.lua_pushvalue(2);
        L.lua_pushvalue(3);
        return L.lua_callyieldable(2, 10);
    }

    public static int passthroughCallMoreResultsContinuation(LuaState L, int status) {
        CHECK(L.lua_gettop() == 13, "lua_gettop(L) == 13", 1804, L.lua_gettop());

        for (int i = 0; i < 9; i++) {
            CHECK(L.lua_isnil(-1), "lua_isnil(L, -1)", 1808);
            L.lua_pop(1);
        }

        CHECK(L.lua_tonumber(-1) == 0.5, "lua_tonumber(L, -1) == 0.5", 1812, L.lua_tonumber(-1));
        return 1;
    }

    public static int passthroughCallArgReuse(LuaState L) {
        return L.lua_callyieldable(2, 1);
    }

    public static int passthroughCallArgReuseContinuation(LuaState L, int status) {
        CHECK(L.lua_gettop() == 1, "lua_gettop(L) == 1", 1823, L.lua_gettop());
        CHECK(L.lua_tonumber(-1) == 0.5, "lua_tonumber(L, -1) == 0.5", 1824, L.lua_tonumber(-1));
        return 1;
    }

    public static int passthroughCallVaradic(LuaState L) {
        L.luaL_checkany(1);
        return L.lua_callyieldable(L.lua_gettop() - 1, Lua.LUA_MULTRET);
    }

    public static int passthroughCallVaradicContinuation(LuaState L, int status) {
        return L.lua_gettop();
    }

    public static int passthroughCallWithState(LuaState L) {
        L.luaL_checkany(1);
        int args = L.lua_gettop() - 1;

        L.lua_pushnumber(42);
        L.lua_insert(1);

        return L.lua_callyieldable(args, Lua.LUA_MULTRET);
    }

    public static int passthroughCallWithStateContinuation(LuaState L, int status) {
        CHECK(L.luaL_checkinteger(1) == 42, "luaL_checkinteger(L, 1) == 42", 1852);

        return L.lua_gettop() - 1;
    }

    public static int pcallThenXCall(LuaState L) {
        L.luaL_checkany(1);
        L.luaL_checkany(2);

        L.luaL_checkstack(3, "pcallThenCall");
        L.lua_pushinteger(0);
        L.lua_pushinteger(0);

        L.lua_pushvalue(1);
        return L.lua_pcallyieldable(0, 1, 0);
    }

    public static int pcallThenXCallContinuation(LuaState L, int status) {
        L.luaL_checkstack(1, "pcallThenCallContinuation");

        int pcallVariant = L.lua_tointeger(Lua.lua_upvalueindex(1));
        int state = L.luaL_checkinteger(3);

        if (state == 0) {
            if (status != Lua.LUA_OK) {
                L.lua_pushinteger(-1);
                L.lua_replace(4);
            } else {
                L.lua_replace(4);
            }

            L.lua_pushinteger(1);
            L.lua_replace(3);

            L.lua_pushvalue(2);
            return pcallVariant != 0 ? L.lua_pcallyieldable(0, Lua.LUA_MULTRET, 0) : L.lua_callyieldable(0, Lua.LUA_MULTRET);
        }

        int multiplier = L.luaL_checkinteger(4);
        int value = -1;

        if (status != Lua.LUA_OK) CHECK(pcallVariant != 0, "pcallVariant", 1900);
        else value = L.lua_tointeger(-1);

        L.lua_pushinteger(multiplier * value);
        return 1;
    }

    public static int cYieldingIteratorContinuation(LuaState L, int status) {
        int index = L.luaL_checkinteger(2);
        L.lua_pushinteger(index + 1);
        L.lua_pushinteger(index + 1);
        return 2;
    }

    public static int cYieldingIterator(LuaState L) {
        int max = L.luaL_checkinteger(1);
        int index = L.luaL_checkinteger(2);

        if (index >= max) return 0;

        L.lua_pushinteger(index + 1);
        return L.lua_yield(1);
    }

    static long getInt64(LuaState L, int idx) {
        Object p = L.lua_touserdatatagged(idx, kInt64Tag);
        if (p != null) return ((long[]) p)[0];

        if (L.lua_isnumber(idx)) return L.lua_tointeger(idx);

        L.luaL_typeerror(1, "int64");
        return 0;
    }

    static void pushInt64(LuaState L, long value) {
        long[] p = new long[1];
        L.lua_newuserdatatagged(p, kInt64Tag);

        L.lua_getfield(Lua.LUA_REGISTRYINDEX, "int64");
        L.lua_setmetatable(-2);

        p[0] = value;
    }

    public static void setupInt64(LuaState L) {
        L.luaL_newmetatable("int64");

        L.lua_pushliteral("int64");
        L.lua_setfield(-2, "__type");

        L.lua_pushcfunction(l -> {
            Object p = l.luaL_checkudatatagged(1, kInt64Tag);
            String name = l.luaL_checkstring(2);

            if (name.equals("value")) {
                l.lua_pushnumber((double) ((long[]) p)[0]);
                return 1;
            }

            l.luaL_error("unknown field %s", name);
            return 0;
        }, null);
        L.lua_setfield(-2, "__index");

        L.lua_pushcfunction(l -> {
            Object p = l.luaL_checkudatatagged(1, kInt64Tag);
            String name = l.luaL_checkstring(2);

            if (name.equals("value")) {
                double value = l.luaL_checknumber(3);
                ((long[]) p)[0] = (long) value;
                return 0;
            }

            l.luaL_error("unknown field %s", name);
            return 0;
        }, null);
        L.lua_setfield(-2, "__newindex");

        L.lua_pushcfunction(l -> {
            l.lua_pushboolean(getInt64(l, 1) == getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__eq");

        L.lua_pushcfunction(l -> {
            l.lua_pushboolean(getInt64(l, 1) < getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__lt");

        L.lua_pushcfunction(l -> {
            l.lua_pushboolean(getInt64(l, 1) <= getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__le");

        L.lua_pushcfunction(l -> {
            pushInt64(l, getInt64(l, 1) + getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__add");

        L.lua_pushcfunction(l -> {
            pushInt64(l, getInt64(l, 1) - getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__sub");

        L.lua_pushcfunction(l -> {
            pushInt64(l, getInt64(l, 1) * getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__mul");

        L.lua_pushcfunction(l -> {
            pushInt64(l, getInt64(l, 1) / getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__div");

        L.lua_pushcfunction(l -> {
            pushInt64(l, (long) Math.floor((double) getInt64(l, 1) / (double) getInt64(l, 2)));
            return 1;
        }, null);
        L.lua_setfield(-2, "__idiv");

        L.lua_pushcfunction(l -> {
            pushInt64(l, getInt64(l, 1) % getInt64(l, 2));
            return 1;
        }, null);
        L.lua_setfield(-2, "__mod");

        L.lua_pushcfunction(l -> {
            pushInt64(l, (long) Math.pow((double) getInt64(l, 1), (double) getInt64(l, 2)));
            return 1;
        }, null);
        L.lua_setfield(-2, "__pow");

        L.lua_pushcfunction(l -> {
            pushInt64(l, -getInt64(l, 1));
            return 1;
        }, null);
        L.lua_setfield(-2, "__unm");

        L.lua_pushcfunction(l -> {
            long value = getInt64(l, 1);
            String str = Long.toString(value);
            l.lua_pushlstring(str);
            return 1;
        }, null);
        L.lua_setfield(-2, "__tostring");

        L.lua_pushcfunction(l -> {
            double v = l.luaL_checknumber(1);
            pushInt64(l, (long) v);
            return 1;
        }, "int64");
        L.lua_setglobal("int64");
    }
}
