package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.NumPrint;
import com.roblocraft.luau.vm.Userdata;

public final class RbxEnumItem {
    public final String enumName;
    public final String name;
    public final int value;
    public final RbxEnum enumType;
    private volatile Userdata lua;

    static final Meta.Type<RbxEnumItem> TYPE = new Meta.Type<>("EnumItem", RbxTypes.TAG_ENUMITEM, RbxEnumItem.class);

    RbxEnumItem(RbxEnum enumType, String name, int value) {
        this.enumType = enumType;
        this.enumName = enumType.name;
        this.name = name;
        this.value = value;
    }

    public static RbxEnumItem get(String enumName, String itemName) {
        RbxEnum e = RbxEnum.get(enumName);
        return e == null ? null : e.item(itemName);
    }

    public static RbxEnumItem byValue(String enumName, int value) {
        RbxEnum e = RbxEnum.get(enumName);
        return e == null ? null : e.item(value);
    }

    public static RbxEnumItem from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxEnumItem check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxEnumItem to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    void clearLua() {
        lua = null;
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

    public boolean isA(String enumName) {
        return this.enumName.equals(enumName);
    }

    public static RbxEnumItem resolve(RbxEnum e, Object luaValue) {
        if (e == null) return null;
        RbxEnumItem it = from(luaValue);
        if (it != null) return it.enumType == e ? it : null;
        if (luaValue instanceof Double d) {
            double v = d;
            if (Math.abs(v) >= 2147483648.0 || v != v) return null;
            return e.item((int) v);
        }
        if (luaValue instanceof String s) return e.item(s);
        return null;
    }

    public static RbxEnumItem coerce(LuaState L, String enumName, Object luaValue, String propertyName) {
        RbxEnum e = RbxEnum.get(enumName);
        if (e == null) {
            L.luaL_error("Unable to assign property %s. Unknown enum %s", propertyName, enumName);
            return null;
        }
        RbxEnumItem r = resolve(e, luaValue);
        if (r != null) return r;
        RbxEnumItem other = from(luaValue);
        if (other != null) {
            L.luaL_errorPlain("Unable to assign property %s. EnumItem of type %s expected, got an EnumItem of type %s", propertyName, enumName, other.enumName);
        } else if (luaValue instanceof Double d) {
            L.luaL_errorPlain("Unable to assign property %s. Invalid value %s for enum %s", propertyName, NumPrint.num2str(d), enumName);
        } else if (luaValue instanceof String s) {
            L.luaL_errorPlain("Unable to assign property %s. Invalid value \"%s\" for enum %s", propertyName, s, enumName);
        } else {
            L.luaL_errorPlain("Unable to assign property %s. EnumItem, number, or string expected, got %s", propertyName,
                RbxTypes.typeName(luaValue));
        }
        return null;
    }

    static RbxEnumItem strict(LuaState L, int idx, String enumName) {
        RbxEnumItem it = L.lua_isnone(idx) ? null : from(L.index2addr(idx));
        if (it == null) L.luaL_errorPlain("Invalid value for enum '%s'", enumName);
        if (!it.isA(enumName)) L.luaL_errorPlain("Invalid type '%s' for enum '%s'", it.enumName, enumName);
        return it;
    }

    static RbxEnumItem checkArg(LuaState L, int idx, String enumName) {
        RbxEnum e = RbxEnum.get(enumName);
        RbxEnumItem r = resolve(e, L.lua_isnone(idx) ? null : L.index2addr(idx));
        if (r == null) L.luaL_typeerror(idx, enumName);
        return r;
    }

    static RbxEnumItem optArg(LuaState L, int idx, String enumName, String defItem) {
        if (L.lua_isnoneornil(idx)) return get(enumName, defItem);
        return checkArg(L, idx, enumName);
    }

    @Override
    public String toString() {
        return "Enum." + enumName + "." + name;
    }

    static {
        TYPE.props("Name", "Value", "EnumType");
        TYPE.tostring(RbxEnumItem::toString);
        TYPE.owner(i -> "\"" + i + "\"");
        TYPE.getter((L, it, key) -> {
            switch (key) {
                case "Name" -> L.lua_pushstring(it.name);
                case "Value" -> L.lua_pushnumber(it.value);
                case "EnumType" -> it.enumType.push(L);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, it) -> {
            L.lua_pushboolean(it.isA(L.luaL_checkstring(1)));
            return 1;
        }, "IsA");
    }
}
