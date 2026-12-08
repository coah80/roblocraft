package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class Conv {
    private Conv() {}

    static RuntimeException bad(RbxEnv env, String property, String expected, Object value) {
        LuaState L = env.currentThread();
        String got = L == null ? "?" : RbxEnv.typeName(L, value);
        return env.error("Unable to assign property %s. %s expected, got %s", property, expected, got);
    }

    public static final ClassDesc.Converter BOOL = (env, p, v) -> v != null && !Boolean.FALSE.equals(v);

    public static final ClassDesc.Converter STRING = (env, p, v) -> {
        if (v instanceof String) return v;
        if (v instanceof Double d) return LObject.num2str(d);
        throw bad(env, p, "string", v);
    };

    public static ClassDesc.Converter contentId(String name, ClassDesc.Converter inner) {
        return (env, p, v) -> {
            if (v instanceof String || v instanceof Double) return inner.convert(env, p, v);
            throw bad(env, name == null ? p : name, "ContentId", v);
        };
    }

    public static final ClassDesc.Converter CONTENT_ID = contentId(null, STRING);

    public static final ClassDesc.Converter NUMBER = (env, p, v) -> {
        if (v instanceof Double) return v;
        if (v instanceof String s) {
            Double d = LObject.str2num(s);
            if (d != null) return d;
        }
        return 0.0;
    };

    public static final ClassDesc.Converter FLOAT = (env, p, v) -> {
        double d = (Double) NUMBER.convert(env, p, v);
        return (double) (float) d;
    };

    public static final ClassDesc.Converter INT = (env, p, v) -> {
        double d = (Double) NUMBER.convert(env, p, v);
        return (double) com.roblocraft.luau.vm.CMath.num2int(d);
    };

    public static final ClassDesc.Converter INT64 = (env, p, v) -> {
        double d = (Double) NUMBER.convert(env, p, v);
        return (double) com.roblocraft.luau.vm.CMath.num2long(d);
    };

    public static final ClassDesc.Converter ROUNDED_INT64 = (env, p, v) -> {
        double d = (Double) NUMBER.convert(env, p, v);
        return (double) com.roblocraft.luau.vm.CMath.num2long(d < 0 ? -Math.floor(.5 - d) : Math.floor(d + .5));
    };

    public static final ClassDesc.Converter VECTOR3 = (env, p, v) -> {
        if (v instanceof LuaVector) return v;
        throw bad(env, p, "Vector3", v);
    };

    public static ClassDesc.Converter instance(String className) {
        return (env, p, v) -> {
            if (v == null) return null;
            Instance i = Instance.from(v);
            if (i == null) throw bad(env, p, className == null ? "Instance" : className, v);
            if (className != null && !i.isA(className)) throw bad(env, p, className, v);
            return i;
        };
    }

    public static ClassDesc.Converter instance(String className, String owner) {
        return (env, p, v) -> {
            if (v == null) return null;
            Instance i = Instance.from(v);
            if (i == null) throw bad(env, p, className, v);
            if (!i.isA(className)) throw env.error("Expected %s got %s for %s.%s.", className, i.cls.name, owner, p);
            return i;
        };
    }

    public static double d(Object o) {
        return (Double) o;
    }

    public static boolean b(Object o) {
        return (Boolean) o;
    }

    public static String s(Object o) {
        return (String) o;
    }
}
