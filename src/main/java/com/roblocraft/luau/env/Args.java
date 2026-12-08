package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;

public final class Args {
    public final LuaState L;
    public final RbxEnv env;
    public final int first;

    public Args(RbxEnv env, LuaState L, int first) {
        this.env = env;
        this.L = L;
        this.first = first;
    }

    public int count() {
        return Math.max(0, L.lua_gettop() - first + 1);
    }

    public Object get(int n) {
        int idx = first + n - 1;
        if (idx > L.lua_gettop()) return null;
        return L.luaA_toobject(idx);
    }

    public boolean has(int n) {
        return get(n) != null;
    }

    public RuntimeException fail(String fmt, Object... args) {
        if (args.length > 0 && "number".equals(args[0]) && fmt.startsWith("Unable to cast %s")) {
            args = args.clone();
            args[0] = "double";
        }
        L.luaL_errorPlain(fmt, args);
        return new IllegalStateException();
    }

    public void need(int n) {
        for (int i = n; i >= 1; i--) if (get(i) == null) throw fail("Argument %d missing or nil", i);
    }

    public Object required(int n) {
        Object o = get(n);
        if (o == null) throw fail("Argument %d missing or nil", n);
        return o;
    }

    public String string(int n) {
        Object o = required(n);
        if (o instanceof String s) return s;
        if (o instanceof Double d) return LObject.num2str(d);
        throw fail("Unable to cast %s to string", RbxEnv.typeName(L, o));
    }

    public String optString(int n, String def) {
        Object o = get(n);
        if (o == null) return def;
        return string(n);
    }

    public double number(int n) {
        Object o = required(n);
        if (o instanceof Double d) return d;
        if (o instanceof String s) {
            Double d = LObject.str2num(s);
            if (d != null) return d;
        }
        throw fail("Unable to cast %s to float", RbxEnv.typeName(L, o));
    }

    public double optNumber(int n, double def) {
        Object o = get(n);
        if (o == null) return def;
        return number(n);
    }

    public boolean bool(int n, boolean def) {
        Object o = get(n);
        if (o == null) return def;
        return !LObject.isfalse(o);
    }

    public Instance instance(int n) {
        Object o = required(n);
        Instance i = Instance.from(o);
        if (i == null) throw fail("Unable to cast value to Object");
        return i;
    }

    public Instance optInstance(int n) {
        Object o = get(n);
        if (o == null) return null;
        return instance(n);
    }

    public int push(Object value) {
        L.pushvalueRaw(value);
        return 1;
    }

    public int pushInstance(Instance i) {
        if (i == null) L.lua_pushnil();
        else L.pushvalueRaw(i.userdata(env));
        return 1;
    }

    public int none() {
        return 0;
    }

    public static boolean isNone(LuaState L, int idx) {
        return L.lua_type(idx) == Lua.LUA_TNONE;
    }
}
