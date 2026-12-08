package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxInstanceHandle;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.util.Set;

final class AttributeRules {
    private static final int MAX_NAME = 100;
    private static final Set<String> REJECTED = Set.of("Vector3int16", "Vector2int16", "Region3", "Region3int16", "Ray", "PhysicalProperties", "Faces", "Axes", "Random", "DateTime");
    private static final Set<String> IGNORED = Set.of("userdata", "Enum", "Enums");

    private AttributeRules() {}

    static int set(RbxEnv env, Instance self, Args a) {
        String key = a.string(1);
        checkName(a, key);
        Object v = a.get(2);
        if (v instanceof LuaState) return 0;
        if (v instanceof Closure) throw a.fail("Function is not a supported attribute type");
        if (v instanceof LuaTable t) throw a.fail(t.getnum(1) != null || t.rawiter(0, new Object[2]) < 0 ? "Array is not a supported attribute type" : "Dictionary is not a supported attribute type");
        Instance target = Instance.from(v);
        if (target != null) v = RbxInstanceHandle.of(target).toLua();
        else if (v != null) {
            String type = RbxEnv.typeName(a.L, v);
            if (IGNORED.contains(type)) return 0;
            if ("RBXScriptSignal".equals(type)) throw a.fail("EventInstance is not a supported attribute type");
            if (REJECTED.contains(type)) throw a.fail("%s is not a supported attribute type", type);
        }
        self.setAttribute(key, v);
        return 0;
    }

    private static void checkName(Args a, String key) {
        if (key.isEmpty()) throw a.fail("Attribute name cannot be empty (\"\")");
        if (key.startsWith("RBX")) throw a.fail("Attempt to assign attribute %s. CoreScript permission required", key);
        if (key.length() > MAX_NAME) throw a.fail("Attribute name exceeds %d character limit (\"%s\")", MAX_NAME, key);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            boolean legal = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '.' || c == '/' || c == '-';
            if (!legal) throw a.fail("Attribute name contains illegal character '%s' (\"%s\")", String.valueOf(c), key);
        }
    }
}
