package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.Userdata;

final class InstanceLib {
    private InstanceLib() {}

    static void open(RbxEnv env) {
        LuaState L = env.L;

        env.instanceMeta = newMeta(env, "Instance", l -> index(env, l), l -> newindex(env, l), l -> namecall(env, l), l -> {
            Instance self = self(l, 1);
            l.lua_pushstring(self == null ? "Instance" : self.name);
            return 1;
        });

        env.signalMeta = newMeta(env, "RBXScriptSignal", l -> signalIndex(env, l), l -> {
            l.luaL_errorPlain("%s is not a valid member of RBXScriptSignal", l.luaL_checkstring(2));
            return 0;
        }, l -> signalNamecall(env, l), l -> {
            RbxSignal s = signal(l, 1);
            l.lua_pushstring("Signal " + (s == null ? "" : s.name));
            return 1;
        });

        env.connectionMeta = newMeta(env, "RBXScriptConnection", l -> connectionIndex(env, l), l -> {
            l.luaL_errorPlain("%s is not a valid member of RBXScriptConnection", l.luaL_checkstring(2));
            return 0;
        }, l -> connectionNamecall(env, l), l -> {
            l.lua_pushstring("Connection");
            return 1;
        });

        L.lua_newtable();
        L.lua_pushcfunction(l -> instanceNew(env, l), "new");
        L.lua_setfield(-2, "new");
        L.lua_pushcfunction(l -> fromExisting(env, l), "fromExisting");
        L.lua_setfield(-2, "fromExisting");
        L.lua_setglobal("Instance");
    }

    private static LuaTable newMeta(RbxEnv env, String typeName, LuaCFunction index, LuaCFunction newindex, LuaCFunction namecall, LuaCFunction tostring) {
        LuaState L = env.L;
        L.lua_newtable();
        L.lua_pushcfunction(index, "__index");
        L.lua_setfield(-2, "__index");
        L.lua_pushcfunction(newindex, "__newindex");
        L.lua_setfield(-2, "__newindex");
        L.lua_pushcfunction(namecall, "__namecall");
        L.lua_setfield(-2, "__namecall");
        L.lua_pushcfunction(tostring, "__tostring");
        L.lua_setfield(-2, "__tostring");
        L.lua_pushstring(typeName);
        L.lua_setfield(-2, "__type");
        L.lua_pushstring("The metatable is locked");
        L.lua_setfield(-2, "__metatable");
        LuaTable t = (LuaTable) L.luaA_toobject(-1);
        L.lua_setreadonly(-1, true);
        L.lua_pop(1);
        return t;
    }

    static Instance self(LuaState L, int idx) {
        return Instance.from(L.luaA_toobject(idx));
    }

    static RbxSignal signal(LuaState L, int idx) {
        Object o = L.luaA_toobject(idx);
        return o instanceof Userdata u && u.tag == RbxEnv.TAG_SIGNAL && u.data instanceof RbxSignal s ? s : null;
    }

    static RbxSignal.Connection connection(LuaState L, int idx) {
        Object o = L.luaA_toobject(idx);
        return o instanceof Userdata u && u.tag == RbxEnv.TAG_CONNECTION && u.data instanceof RbxSignal.Connection c ? c : null;
    }

    private static String keyOf(LuaState L, int idx) {
        Object k = L.luaA_toobject(idx);
        if (k instanceof String s) return s;
        if (k instanceof Double d) return LObject.num2str(d);
        return null;
    }

    static Object methodFunction(RbxEnv env, ClassDesc.Method m, String key) {
        return env.methodCache.computeIfAbsent(key + "\0" + System.identityHashCode(m), k -> {
            LuaCFunction f = l -> {
                Instance self = self(l, 1);
                if (self == null || self.cls.member(m.name) != m) {
                    l.luaL_errorPlain("Expected ':' not '.' calling member function %s", key);
                }
                return invoke(env, l, self, m, key);
            };
            env.L.lua_pushcfunction(f, key);
            Object closure = env.L.luaA_toobject(-1);
            env.L.lua_pop(1);
            return closure;
        });
    }

    static int invoke(RbxEnv env, LuaState l, Instance self, ClassDesc.Method m, String called) {
        if (m.callCap != null) {
            l.luaL_errorPlain("The current thread cannot call '%s' (lacking capability %s)", called, m.callCap);
            return 0;
        }
        if (!ParallelLuau.checkCall(l, self, called)) return 0;
        env.enterCall(l);
        try {
            return m.body.call(env, self, new Args(env, l, 2));
        } finally {
            env.leaveCall();
        }
    }

    static int index(RbxEnv env, LuaState l) {
        Instance self = self(l, 1);
        String key = keyOf(l, 2);
        if (self == null || key == null) {
            l.luaL_error("invalid argument #2 (string expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(2)));
            return 0;
        }
        Object m = self.cls.scriptMember(key);
        if (m != null) return pushMember(env, l, self, m, key);
        Instance child = self.findFirstChild(key, false);
        if (child != null) {
            l.pushvalueRaw(child.userdata(env));
            return 1;
        }
        String upper = upperFirst(key);
        Object folded = upper == null ? null : self.cls.scriptMember(upper);
        if (folded != null) return pushMember(env, l, self, folded, upper);
        l.luaL_errorPlain("%s is not a valid member of %s \"%s\"", key, self.cls.name, self.fullName());
        return 0;
    }

    static String upperFirst(String key) {
        if (key.isEmpty() || key.charAt(0) < 'a' || key.charAt(0) > 'z') return null;
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    static int pushMember(RbxEnv env, LuaState l, Instance self, Object m, String key) {
        if (m instanceof ClassDesc.Property p) {
            if (p.readCap != null) {
                l.luaL_errorPlain("The current thread cannot read '%s' (lacking capability %s)", key, p.readCap);
                return 0;
            }
            if (!ParallelLuau.checkRead(l, self, key)) return 0;
            env.enterCall(l);
            try {
                l.pushvalueRaw(p.getter.get(env, self));
            } finally {
                env.leaveCall();
            }
            return 1;
        }
        if (m instanceof ClassDesc.Method mm) {
            l.pushvalueRaw(methodFunction(env, mm, key));
            return 1;
        }
        if (m instanceof ClassDesc.Event e) {
            if (!ParallelLuau.checkEvent(l, self, key)) return 0;
            RbxSignal gated = e.getter.get(self);
            if (e.cap != null) gated.cap = e.cap;
            l.pushvalueRaw(gated.userdata());
            return 1;
        }
        l.luaL_errorPlain("%s is not a valid member of %s \"%s\"", key, self.cls.name, self.fullName());
        return 0;
    }

    private static boolean listening(Instance self, String key) {
        RbxSignal property = self.propertySignalIfExists(key), changed = self.eventIfExists("Changed");
        return property != null && property.hasListeners() || changed != null && changed.hasListeners();
    }

    private static boolean unchanged(RbxEnv env, Instance self, ClassDesc.Property p, Object written, Object converted) {
        Object current = p.getter.get(env, self);
        return sameValue(written, current) || sameValue(converted, current);
    }

    static boolean sameValue(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Double x && b instanceof Double y) return x.doubleValue() == y.doubleValue() || (double) x.floatValue() == y.doubleValue() || (double) y.floatValue() == x.doubleValue();
        Instance ia = Instance.from(a), ib = Instance.from(b);
        if (ia != null || ib != null) return ia == ib;
        return com.roblocraft.luau.env.types.RbxTypes.fromLua(a).equals(com.roblocraft.luau.env.types.RbxTypes.fromLua(b));
    }

    static int newindex(RbxEnv env, LuaState l) {
        Instance self = self(l, 1);
        String key = l.luaA_toobject(2) instanceof String named ? named : null;
        if (self == null || key == null) {
            l.luaL_error("invalid argument #2 (string expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(2)));
            return 0;
        }
        Object m = self.cls.scriptMember(key);
        if (m instanceof ClassDesc.Property p) {
            if (p.writeCap != null) {
                l.luaL_errorPlain(p.callbackGate ? "The current thread cannot assign '%s' (lacking capability %s)" : "The current thread cannot write '%s' (lacking capability %s)", key, p.writeCap);
                return 0;
            }
            if (!ParallelLuau.checkWrite(l, self, key)) return 0;
            if (p.setter == null) {
                l.luaL_errorPlain("Unable to assign property %s. Property is read only", key);
                return 0;
            }
            Object value = l.luaA_toobject(3);
            env.enterCall(l);
            try {
                Object v = p.converter == null ? value : p.converter.convert(env, p.name, value);
                if (self instanceof Constraints.Cn constraint) constraint.write(env, p, v);
                else if (p.getter != null && listening(self, key) && unchanged(env, self, p, value, v)) {
                    boolean mute = env.muteSignals;
                    env.muteSignals = true;
                    try {
                        p.setter.set(env, self, v);
                    } finally {
                        env.muteSignals = mute;
                    }
                } else p.setter.set(env, self, v);
            } finally {
                env.leaveCall();
            }
            return 0;
        }
        l.luaL_errorPlain("%s is not a valid member of %s \"%s\"", key, self.cls.name, self.fullName());
        return 0;
    }

    static int namecall(RbxEnv env, LuaState l) {
        Instance self = self(l, 1);
        String name = l.lua_namecallatom();
        if (self == null || name == null) {
            l.luaL_error("invalid method call");
            return 0;
        }
        Object m = self.cls.scriptMember(name);
        if (m == null && self.findFirstChild(name, false) == null) {
            String upper = upperFirst(name);
            if (upper != null) m = self.cls.scriptMember(upper);
        }
        if (m instanceof ClassDesc.Method mm) return invoke(env, l, self, mm, name);
        l.luaL_errorPlain("%s is not a valid member of %s \"%s\"", name, self.cls.name, self.fullName());
        return 0;
    }

    static int fromExisting(RbxEnv env, LuaState l) {
        if (l.lua_gettop() < 1) l.luaL_error("missing argument #1 to 'fromExisting' (Instance expected)");
        Instance source = Instance.from(l.luaA_toobject(1));
        if (source == null) l.luaL_error("invalid argument #1 to 'fromExisting' (Instance expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(1)));
        if (!source.cls.creatable) l.luaL_errorPlain("Unable to create an Instance of type \"%s\"", source.className());
        Instance copy = source.shallowCopy();
        if (copy == null) l.luaL_errorPlain("Unable to create an Instance of type \"%s\"", source.className());
        l.pushvalueRaw(copy.userdata(env));
        return 1;
    }

    static int instanceNew(RbxEnv env, LuaState l) {
        if (ParallelLuau.isParallel(l)) {
            l.luaL_error("Function Instance.new is not safe to call in parallel");
            return 0;
        }
        String className = l.luaL_checkstring(1);
        String denied = Capabilities.createError(className);
        if (denied != null) {
            l.luaL_errorPlain("%s", denied);
            return 0;
        }
        ClassDesc c = env.cls(className);
        if (c == null || !c.creatable || c.factory == null) {
            l.luaL_errorPlain("Unable to create an Instance of type \"%s\"", className);
            return 0;
        }
        Instance parent = null;
        if (!l.lua_isnoneornil(2)) {
            parent = self(l, 2);
            if (parent == null) l.luaL_error("invalid argument #2 to 'new' (Instance expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(2)));
        }
        env.enterCall(l);
        try {
            env.checkInstanceRoom(l);
            Instance inst = c.factory.apply(env);
            if (parent != null) inst.setParent(parent);
            l.pushvalueRaw(inst.userdata(env));
        } finally {
            env.leaveCall();
        }
        return 1;
    }

    static int signalIndex(RbxEnv env, LuaState l) {
        String key = keyOf(l, 2);
        LuaCFunction f = signalMethod(env, key);
        if (f == null) {
            l.luaL_errorPlain("%s is not a valid member of RBXScriptSignal", key == null ? "?" : key);
            return 0;
        }
        l.lua_pushcfunction(f, key);
        return 1;
    }

    static LuaCFunction signalMethod(RbxEnv env, String key) {
        if (key == null) return null;
        return switch (key) {
            case "Connect", "connect" -> l -> signalConnect(env, l, false, false);
            case "ConnectParallel", "connectParallel" -> l -> signalConnect(env, l, false, true);
            case "Once" -> l -> signalConnect(env, l, true, false);
            case "Wait", "wait" -> l -> signalWait(env, l);
            default -> null;
        };
    }

    static int signalNamecall(RbxEnv env, LuaState l) {
        String name = l.lua_namecallatom();
        LuaCFunction f = signalMethod(env, name);
        if (f == null) {
            l.luaL_errorPlain("%s is not a valid member of RBXScriptSignal", name == null ? "?" : name);
            return 0;
        }
        return f.call(l);
    }

    static int signalConnect(RbxEnv env, LuaState l, boolean once, boolean parallel) {
        RbxSignal s = signal(l, 1);
        if (s == null) {
            l.luaL_error("invalid argument #1 to 'Connect' (RBXScriptSignal expected, got %s)", RbxEnv.typeName(l, l.luaA_toobject(1)));
            return 0;
        }
        if (s.cap != null) {
            l.luaL_errorPlain("The current thread cannot connect '%s' (lacking capability %s)", s.name, s.cap);
            return 0;
        }
        Object fn = l.luaA_toobject(2);
        if (l.lua_type(2) != Lua.LUA_TFUNCTION) {
            l.pushvalueRaw(new RbxSignal.Connection(s, null, once, null).userdata());
            return 1;
        }
        if (ParallelLuau.isParallel(l)) {
            l.luaL_error("Function Event.%s is not safe to call in parallel", parallel ? "ConnectParallel" : once ? "Once" : "Connect");
            return 0;
        }
        Script running = env.currentScript();
        Instance bound = null;
        boolean moduleBound = false;
        if (running != null && running.module) {
            bound = env.modules.moduleActor(running);
            moduleBound = bound != null;
        }
        if (parallel) {
            String err = ParallelLuau.connectParallelError(env, l, running, moduleBound);
            if (err != null) {
                l.luaL_errorPlain("%s", err);
                return 0;
            }
            if (bound == null) bound = ParallelLuau.threadActor(env, l);
        }
        RbxSignal.Connection c = s.connect(fn, once, running);
        c.parallel = parallel;
        c.boundActor = bound;
        l.pushvalueRaw(c.userdata());
        return 1;
    }

    static int signalWait(RbxEnv env, LuaState l) {
        RbxSignal s = signal(l, 1);
        if (s == null) {
            l.luaL_errorPlain("Expected ':' not '.' calling member function Wait");
            return 0;
        }
        if (ParallelLuau.isParallel(l)) {
            l.luaL_error("Function Event.Wait is not safe to call in parallel");
            return 0;
        }
        if (l.lua_isyieldable() == 0) {
            l.luaL_error("attempt to yield across metamethod/C-call boundary");
            return 0;
        }
        s.addWaiter(l);
        return l.lua_yield(0);
    }

    static int connectionIndex(RbxEnv env, LuaState l) {
        RbxSignal.Connection c = connection(l, 1);
        String key = keyOf(l, 2);
        if ("Connected".equals(key) || "connected".equals(key)) {
            l.lua_pushboolean(c != null && c.connected);
            return 1;
        }
        if ("Disconnect".equals(key) || "disconnect".equals(key)) {
            l.lua_pushcfunction(InstanceLib::connectionDisconnect, "Disconnect");
            return 1;
        }
        l.luaL_errorPlain("%s is not a valid member of RBXScriptConnection", key == null ? "?" : key);
        return 0;
    }

    static int connectionNamecall(RbxEnv env, LuaState l) {
        String name = l.lua_namecallatom();
        if ("Disconnect".equals(name) || "disconnect".equals(name)) return connectionDisconnect(l);
        l.luaL_errorPlain("%s is not a valid member of RBXScriptConnection", name == null ? "?" : name);
        return 0;
    }

    static int connectionDisconnect(LuaState l) {
        RbxSignal.Connection c = connection(l, 1);
        if (c == null) {
            l.luaL_errorPlain("Expected ':' not '.' calling member function Disconnect");
            return 0;
        }
        if (ParallelLuau.isParallel(l)) {
            l.luaL_error("Function Connection.Disconnect is not safe to call in parallel");
            return 0;
        }
        c.disconnect();
        return 0;
    }
}
