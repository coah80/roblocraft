package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RbxEnum {
    public final String name;
    private final List<RbxEnumItem> items = new ArrayList<>();
    private final Map<String, RbxEnumItem> byName = new HashMap<>();
    private final Map<Integer, RbxEnumItem> byValue = new HashMap<>();
    private volatile Userdata lua;

    private static final Map<String, RbxEnum> REGISTRY = new LinkedHashMap<>();
    private static final Object ENUMS_MARKER = new Object() {
        @Override
        public String toString() {
            return "Enums";
        }
    };
    private static volatile Userdata enumsLua;

    static final Meta.Type<RbxEnum> TYPE = new Meta.Type<>("Enum", RbxTypes.TAG_ENUM, RbxEnum.class);
    static final Meta.Type<Object> ENUMS_TYPE = new Meta.Type<>("Enums", RbxTypes.TAG_ENUMS, Object.class);

    private RbxEnum(String name) {
        this.name = name;
    }

    static {
        for (String line : RbxEnumData.DATA) {
            String[] parts = line.split("\\|");
            RbxEnum e = new RbxEnum(parts[0]);
            for (int i = 1; i < parts.length; i++) {
                String[] alias = parts[i].split("~");
                int eq = alias[0].lastIndexOf('=');
                RbxEnumItem it = e.addItem(alias[0].substring(0, eq), Integer.parseInt(alias[0].substring(eq + 1)));
                for (int k = 1; k < alias.length; k++) e.byName.putIfAbsent(alias[k], it);
            }
            REGISTRY.put(e.name, e);
        }
    }

    private RbxEnumItem addItem(String itemName, int value) {
        RbxEnumItem it = new RbxEnumItem(this, itemName, value);
        items.add(it);
        byName.put(itemName, it);
        byValue.putIfAbsent(value, it);
        return it;
    }

    public static synchronized void resetLuaCache() {
        for (RbxEnum e : REGISTRY.values()) {
            e.lua = null;
            for (RbxEnumItem it : e.items) it.clearLua();
        }
        enumsLua = null;
    }

    public static synchronized RbxEnum get(String name) {
        return REGISTRY.get(name);
    }

    public static synchronized List<RbxEnum> all() {
        return new ArrayList<>(REGISTRY.values());
    }

    public static synchronized RbxEnum register(String name, String[] itemNames, int[] values) {
        RbxEnum e = REGISTRY.get(name);
        if (e == null) {
            e = new RbxEnum(name);
            REGISTRY.put(name, e);
        }
        synchronized (e) {
            for (int i = 0; i < itemNames.length; i++) {
                if (!e.byName.containsKey(itemNames[i])) e.addItem(itemNames[i], values[i]);
            }
        }
        return e;
    }

    public synchronized List<RbxEnumItem> items() {
        return Collections.unmodifiableList(new ArrayList<>(items));
    }

    public synchronized RbxEnumItem item(String itemName) {
        return byName.get(itemName);
    }

    public synchronized RbxEnumItem item(int value) {
        return byValue.get(value);
    }

    public static RbxEnum from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxEnum check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public Object toLua() {
        Userdata u = lua;
        if (u == null) {
            synchronized (this) {
                if (lua == null) lua = TYPE.wrap(this);
                u = lua;
            }
        }
        return u;
    }

    public void push(LuaState L) {
        L.pushvalueRaw(toLua());
    }

    public static Object enumsToLua() {
        Userdata u = enumsLua;
        if (u == null) {
            synchronized (RbxEnum.class) {
                if (enumsLua == null) enumsLua = ENUMS_TYPE.wrap(ENUMS_MARKER);
                u = enumsLua;
            }
        }
        return u;
    }

    @Override
    public String toString() {
        return name;
    }

    static {
        TYPE.tostring(RbxEnum::toString);
        TYPE.owner(e -> "\"Enum." + e.name + "\"");
        TYPE.getter((L, e, key) -> {
            RbxEnumItem it = e.item(key);
            if (it == null) return false;
            it.push(L);
            return true;
        });
        TYPE.method((L, e) -> {
            List<RbxEnumItem> list = e.items();
            L.lua_createtable(list.size(), 0);
            for (int i = 0; i < list.size(); i++) {
                list.get(i).push(L);
                L.lua_rawseti(-2, i + 1);
            }
            return 1;
        }, "GetEnumItems");
        TYPE.method((L, e) -> {
            if (L.lua_isnone(1)) L.luaL_error("missing argument #2 to 'FromName' (string expected)");
            String key = L.lua_tolstring(1);
            if (key == null) L.luaL_error("invalid argument #2 to 'FromName' (string expected, got %s)", L.luaL_typename(1));
            RbxEnumItem it = e.item(key);
            if (it == null) L.lua_pushnil();
            else it.push(L);
            return 1;
        }, "FromName");
        TYPE.method((L, e) -> {
            if (L.lua_isnone(1)) L.luaL_error("missing argument #2 to 'FromValue' (number expected)");
            if (L.lua_type(1) != com.roblocraft.luau.vm.Lua.LUA_TNUMBER) L.luaL_error("invalid argument #2 to 'FromValue' (number expected, got %s)", L.luaL_typename(1));
            double d = L.lua_tonumber(1);
            RbxEnumItem it = d == Math.floor(d) && Math.abs(d) < 2147483648.0 ? e.item((int) d) : null;
            if (it == null) L.lua_pushnil();
            else it.push(L);
            return 1;
        }, "FromValue");

        ENUMS_TYPE.tostring(o -> "Enums");
        ENUMS_TYPE.owner(o -> "\"Enum\"");
        ENUMS_TYPE.getter((L, o, key) -> {
            RbxEnum e = get(key);
            if (e == null) return false;
            e.push(L);
            return true;
        });
        ENUMS_TYPE.method((L, o) -> {
            List<RbxEnum> list = all();
            L.lua_createtable(list.size(), 0);
            for (int i = 0; i < list.size(); i++) {
                list.get(i).push(L);
                L.lua_rawseti(-2, i + 1);
            }
            return 1;
        }, "GetEnums");
    }

    static void open(LuaState L) {
        TYPE.install(L);
        ENUMS_TYPE.install(L);
        RbxEnumItem.TYPE.install(L);
        L.pushvalueRaw(enumsToLua());
        L.lua_setglobal("Enum");
    }
}
