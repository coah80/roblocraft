package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;

final class EnumBridge {
    private EnumBridge() {}

    static Object item(RbxEnv env, String enumName, String itemName) {
        RbxEnumItem i = RbxEnumItem.get(enumName, itemName);
        return i == null ? null : i.toLua();
    }

    static Object name(RbxEnv env, String enumName, String property, Object value) {
        return RbxEnumItem.coerce(env.currentThread(), enumName, value, property).name;
    }
}
