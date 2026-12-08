package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.util.ArrayList;
import java.util.List;

public abstract class QueryParams {
    Object[] filter = new Object[0];
    Object[] exclude;
    Object[] include;
    RbxEnumItem filterType = RbxEnumItem.get("RaycastFilterType", "Exclude");
    String collisionGroup = "Default";
    boolean respectCanCollide;
    boolean bruteForceAllSlow;

    public synchronized List<Object> filterDescendantsInstances() {
        return List.of(filter);
    }

    public synchronized List<Object> excludeInstances() {
        return exclude == null ? null : List.of(exclude);
    }

    public synchronized List<Object> includeInstances() {
        return include == null ? null : List.of(include);
    }

    public synchronized RbxEnumItem filterType() {
        return filterType;
    }

    public synchronized boolean isExclude() {
        return filterType.value == 0;
    }

    public synchronized String collisionGroup() {
        return collisionGroup;
    }

    public synchronized boolean respectCanCollide() {
        return respectCanCollide;
    }

    public synchronized boolean bruteForceAllSlow() {
        return bruteForceAllSlow;
    }

    static void pushArray(LuaState L, Object[] arr) {
        L.lua_createtable(arr.length, 0);
        for (int i = 0; i < arr.length; i++) {
            L.pushvalueRaw(arr[i]);
            L.lua_rawseti(-2, i + 1);
        }
    }

    static Object[] readInstances(LuaState L, int idx, String prop) {
        if (L.lua_type(idx) != Lua.LUA_TTABLE) L.luaL_errorPlain("Invalid value type; expected a table");
        List<Object> out = new ArrayList<>();
        flatten(L, (LuaTable) L.index2addr(idx), out, 0);
        return out.toArray();
    }

    static void flatten(LuaState L, LuaTable table, List<Object> out, int depth) {
        for (int i = 1, n = table.getn(); i <= n; i++) {
            Object o = table.getnum(i);
            if (o == null) continue;
            if (o instanceof LuaTable nested && depth < 32) flatten(L, nested, out, depth + 1);
            else if (RbxTypes.isInstance(o)) out.add(o);
            else L.luaL_errorPlain("Invalid value type; table must only contain Instances and other tables");
        }
    }

    static boolean boolValue(LuaState L, String prop) {
        if (L.lua_type(3) != Lua.LUA_TBOOLEAN) L.luaL_error("Unable to assign property %s. bool expected, got %s", prop, L.luaL_typename(3));
        return L.lua_toboolean(3);
    }

    static String stringValue(LuaState L, String prop) {
        if (L.lua_type(3) != Lua.LUA_TSTRING && L.lua_type(3) != Lua.LUA_TNUMBER) {
            L.luaL_error("Unable to assign property %s. string expected, got %s", prop, L.luaL_typename(3));
        }
        return L.lua_tostring(3);
    }

    static float numberValue(LuaState L, String prop) {
        if (L.lua_type(3) != Lua.LUA_TNUMBER) L.luaL_error("Unable to assign property %s. number expected, got %s", prop, L.luaL_typename(3));
        return (float) L.lua_tonumber(3);
    }

    synchronized boolean get(LuaState L, String key) {
        switch (key) {
            case "FilterDescendantsInstances" -> pushArray(L, filter);
            case "ExcludeInstances" -> {
                if (exclude == null) L.lua_pushnil();
                else pushArray(L, exclude);
            }
            case "IncludeInstances" -> {
                if (include == null) L.lua_pushnil();
                else pushArray(L, include);
            }
            case "FilterType" -> filterType.push(L);
            case "CollisionGroup" -> L.lua_pushstring(collisionGroup);
            case "RespectCanCollide" -> L.lua_pushboolean(respectCanCollide);
            case "BruteForceAllSlow" -> L.lua_pushboolean(bruteForceAllSlow);
            default -> {
                return false;
            }
        }
        return true;
    }

    synchronized boolean set(LuaState L, String key) {
        switch (key) {
            case "FilterDescendantsInstances" -> filter = readInstances(L, 3, key);
            case "ExcludeInstances" -> exclude = L.lua_isnil(3) ? null : readInstances(L, 3, key);
            case "IncludeInstances" -> include = L.lua_isnil(3) ? null : readInstances(L, 3, key);
            case "FilterType" -> filterType = RbxEnumItem.strict(L, 3, "RaycastFilterType");
            case "CollisionGroup" -> collisionGroup = stringValue(L, key);
            case "RespectCanCollide" -> respectCanCollide = L.lua_toboolean(3);
            case "BruteForceAllSlow" -> bruteForceAllSlow = L.lua_toboolean(3);
            default -> {
                return false;
            }
        }
        return true;
    }

    String filterText() {
        StringBuilder out = new StringBuilder("{");
        for (Object o : filter) {
            com.roblocraft.luau.env.Instance i = com.roblocraft.luau.env.Instance.from(o);
            if (out.length() > 1) out.append(", ");
            out.append(i == null ? "nil" : i.name());
        }
        return out.append('}').toString();
    }

    static float strictNumber(LuaState L) {
        if (L.lua_type(3) != Lua.LUA_TNUMBER) L.luaL_error("invalid argument #3 (number expected, got %s)", L.luaL_typename(3));
        return (float) L.lua_tonumber(3);
    }

    synchronized void addToFilter(LuaState L) {
        List<Object> add = new ArrayList<>(List.of(filter));
        if (L.lua_type(1) == Lua.LUA_TTABLE) {
            for (Object o : readInstances(L, 1, "FilterDescendantsInstances")) add.add(o);
        } else {
            Object o = L.lua_isnone(1) ? null : L.index2addr(1);
            if (!RbxTypes.isInstance(o)) L.luaL_errorPlain("Expected a table or Instance");
            add.add(o);
        }
        filter = add.toArray();
    }

    static String bool(boolean b) {
        return b ? "true" : "false";
    }

    static void applyInit(LuaState L, int tableIdx) {
        int obj = L.lua_gettop();
        L.lua_pushnil();
        while (L.lua_next(tableIdx) != 0) {
            L.lua_pushvalue(-2);
            L.lua_pushvalue(-2);
            L.lua_settable(obj);
            L.lua_pop(1);
        }
    }
}
