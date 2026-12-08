package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaGC;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.Userdata;
import java.util.function.Consumer;

public final class RbxContent implements LuaGC.Traceable {
    public final RbxEnumItem sourceType;
    public final String uri;
    public final Object object;

    static final Meta.Type<RbxContent> TYPE = new Meta.Type<>("Content", RbxTypes.TAG_CONTENT, RbxContent.class);

    public static final RbxContent NONE = new RbxContent(RbxEnumItem.get("ContentSourceType", "None"), null, null);

    public static RbxContent none() {
        return NONE;
    }

    public RbxContent(RbxEnumItem sourceType, String uri, Object object) {
        this.sourceType = sourceType;
        this.uri = uri;
        this.object = object;
    }

    public static RbxContent from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxContent check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxContent to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    public void luaTrace(Consumer<Object> marker) {
        if (object != null) marker.accept(object);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxContent c && c.sourceType == sourceType
            && (uri == null ? c.uri == null : uri.equals(c.uri)) && c.object == object;
    }

    @Override
    public int hashCode() {
        return (uri == null ? 0 : uri.hashCode()) * 31 + sourceType.value;
    }

    @Override
    public String toString() {
        if (uri != null) return "Content{SourceType=Uri, Uri=" + uri + "}";
        if (object != null) return "Content{SourceType=Object}";
        return "Content{SourceType=None}";
    }

    static {
        TYPE.props("SourceType", "Uri", "Object");
        TYPE.tostring(RbxContent::toString);
        TYPE.getter((L, c, key) -> {
            switch (key) {
                case "SourceType" -> c.sourceType.push(L);
                case "Uri" -> {
                    if (c.uri == null) L.lua_pushnil();
                    else L.lua_pushstring(c.uri);
                }
                case "Object" -> {
                    if (c.object == null) L.lua_pushnil();
                    else L.pushvalueRaw(c.object);
                }
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.meta("__newindex", L -> {
            String key = L.lua_type(2) == Lua.LUA_TSTRING ? L.lua_tostring(2) : null;
            if (key != null && (key.equals("SourceType") || key.equals("Uri") || key.equals("Object"))) {
                L.luaL_errorPlain("%s member of Content is read-only and cannot be assigned to", key);
            }
            L.luaL_errorPlain("%s is not a valid member of Content", key != null ? key : Meta.keyName(L, 2));
            return 0;
        });
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 4);
        Meta.reg(L, "fromUri", l -> {
            if (l.lua_isnone(1)) l.luaL_error("Invalid number of arguments.");
            String uri = l.lua_tolstring(1);
            if (uri == null) {
                l.luaL_typeerror(1, "string");
                return 0;
            }
            if (uri.isEmpty()) NONE.push(l);
            else new RbxContent(RbxEnumItem.get("ContentSourceType", "Uri"), uri, null).push(l);
            return 1;
        });
        Meta.reg(L, "fromAssetId", l -> {
            if (l.lua_isnone(1)) l.luaL_error("Invalid number of arguments.");
            if (l.lua_type(1) != com.roblocraft.luau.vm.Lua.LUA_TNUMBER) l.luaL_typeerror(1, "number");
            String id = Long.toString((long) l.lua_tonumber(1));
            new RbxContent(RbxEnumItem.get("ContentSourceType", "Uri"), "rbxassetid://" + id, null).push(l);
            return 1;
        });
        Meta.reg(L, "fromObject", l -> {
            Object a = l.luaA_toobject(1);
            if (a == null) l.luaL_error("Expected Object, got nil.");
            if (RbxTypes.isInstance(a)) l.luaL_typeerror(1, "Object");
            if (!(a instanceof Userdata)) l.luaL_typeerror(1, "Object");
            new RbxContent(RbxEnumItem.get("ContentSourceType", "Object"), null, a).push(l);
            return 1;
        });
        NONE.push(L);
        L.lua_setfield(-2, "none");
        Meta.global(L, "Content");
    }
}
