package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.NumPrint;
import com.roblocraft.luau.vm.Userdata;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class Meta {
    private Meta() {}

    static final String LOCKED = "The metatable is locked";
    private static LuaState builder;

    private static synchronized LuaTable shared(Type<?> type) {
        if (builder == null) builder = LuaState.luaL_newstate();
        return type.build(builder);
    }

    interface Getter<T> {
        boolean get(LuaState L, T self, String key);
    }

    interface Setter<T> {
        boolean set(LuaState L, T self, String key);
    }

    interface Method<T> {
        int call(LuaState L, T self);
    }

    private static final Set<String> QUOTED_MISS = Set.of("Rect", "Vector3int16", "BrickColor", "Faces", "Font", "NumberRange", "NumberSequence", "PhysicalProperties", "TweenInfo", "RaycastResult", "PathWaypoint", "DockWidgetPluginGuiInfo");
    private static final Set<String> NUMBER_MISS = Set.of("UDim");
    private static final Set<String> ENUM_FAMILY = Set.of("Enum", "Enums", "EnumItem");
    private static final Set<String> NATIVE_SELF = Set.of("Vector3", "Color3", "Ray", "Random", "Enum", "Enums");
    private static final java.util.Map<String, String> CAST_SELF = java.util.Map.of("CFrame", "CoordinateFrame", "Vector2", "Vector2", "UDim2", "UDim2", "Region3", "Region3", "DateTime", "DateTime");

    static final class Type<T> {
        final String name;
        final int tag;
        final Class<T> cls;
        Getter<T> getter;
        Setter<T> setter;
        Function<T, String> tostring;
        Function<T, String> owner;
        final Set<String> props = new HashSet<>();
        final LinkedHashMap<String, Method<T>> methods = new LinkedHashMap<>();
        final LinkedHashMap<String, LuaCFunction> metas = new LinkedHashMap<>();
        volatile LuaTable mt;

        Type(String name, int tag, Class<T> cls) {
            this.name = name;
            this.tag = tag;
            this.cls = cls;
        }

        Type<T> props(String... names) {
            for (String n : names) props.add(n);
            return this;
        }

        Type<T> getter(Getter<T> g) {
            this.getter = g;
            return this;
        }

        Type<T> setter(Setter<T> s) {
            this.setter = s;
            return this;
        }

        Type<T> tostring(Function<T, String> f) {
            this.tostring = f;
            return this;
        }

        Type<T> owner(Function<T, String> f) {
            this.owner = f;
            return this;
        }

        String ownerOf(T self) {
            return owner != null && self != null ? owner.apply(self) : name;
        }

        Type<T> method(Method<T> m, String... names) {
            for (String n : names) methods.put(n, m);
            return this;
        }

        Type<T> meta(String event, LuaCFunction f) {
            metas.put(event, f);
            return this;
        }

        T from(Object o) {
            if (tag < 0) return o instanceof LuaVector && cls.isInstance(o) ? cls.cast(o) : null;
            if (o instanceof Userdata u && u.tag == tag && cls.isInstance(u.data)) return cls.cast(u.data);
            return null;
        }

        T to(LuaState L, int idx) {
            if (tag < 0) {
                LuaVector v = L.lua_tovector(idx);
                return v == null ? null : cls.cast(v);
            }
            Object o = L.lua_touserdatatagged(idx, tag);
            return cls.isInstance(o) ? cls.cast(o) : null;
        }

        T check(LuaState L, int idx) {
            T v = to(L, idx);
            if (v == null) L.luaL_typeerror(idx, name);
            return v;
        }

        T opt(LuaState L, int idx, T def) {
            return L.lua_isnoneornil(idx) ? def : check(L, idx);
        }

        Userdata wrap(Object data) {
            LuaTable m = mt;
            if (m == null) throw new IllegalStateException("RbxTypes.open has not been called");
            Userdata u = new Userdata();
            u.data = data;
            u.tag = tag;
            u.metatable = m;
            return u;
        }

        void push(LuaState L, T v) {
            if (tag < 0) {
                LuaVector lv = (LuaVector) v;
                L.lua_pushvector(lv.x, lv.y, lv.z);
            } else {
                L.pushvalueRaw(wrap(v));
            }
        }

        synchronized void install(LuaState L) {
            mt = shared(this);
            if (tag < 0) L.global.mt[Lua.LUA_TVECTOR] = mt;
            else L.global.udatamt[tag] = mt;
        }

        LuaTable build(LuaState L) {
            L.lua_createtable(0, 12);
            int mtIdx = L.lua_gettop();
            L.lua_pushstring(name);
            L.lua_setfield(mtIdx, "__type");
            L.lua_pushstring(LOCKED);
            L.lua_setfield(mtIdx, "__metatable");

            L.lua_createtable(0, methods.size());
            for (Map.Entry<String, Method<T>> e : methods.entrySet()) {
                L.lua_pushcfunction(methodFn(e.getKey(), e.getValue()), e.getKey());
                L.lua_setfield(-2, e.getKey());
            }
            L.lua_setreadonly(-1, true);
            L.lua_pushcclosurek(indexFn(), "__index", 1, null);
            L.lua_setfield(mtIdx, "__index");

            L.lua_pushcfunction(namecallFn(), "__namecall");
            L.lua_setfield(mtIdx, "__namecall");
            L.lua_pushcfunction(newindexFn(), "__newindex");
            L.lua_setfield(mtIdx, "__newindex");
            if (tostring != null) {
                L.lua_pushcfunction(l -> {
                    T self = to(l, 1);
                    if (self == null) l.luaL_typeerror(1, name);
                    l.lua_pushstring(tostring.apply(self));
                    return 1;
                }, "__tostring");
                L.lua_setfield(mtIdx, "__tostring");
            }
            for (Map.Entry<String, LuaCFunction> e : metas.entrySet()) {
                L.lua_pushcfunction(e.getValue(), e.getKey());
                L.lua_setfield(mtIdx, e.getKey());
            }
            L.lua_setreadonly(mtIdx, true);
            LuaTable t = (LuaTable) L.index2addr(mtIdx);
            L.lua_pop(1);
            return t;
        }

        private LuaCFunction indexFn() {
            return l -> {
                T self = to(l, 1);
                if (self != null && l.lua_type(2) == Lua.LUA_TSTRING) {
                    String key = l.lua_tostring(2);
                    if (getter != null && getter.get(l, self, key)) return 1;
                    if (l.lua_rawgetfield(Lua.lua_upvalueindex(1), key) != Lua.LUA_TNIL) return 1;
                    l.lua_pop(1);
                }
                int keyType = l.lua_type(2);
                boolean number = keyType == Lua.LUA_TNUMBER;
                boolean listed = QUOTED_MISS.contains(name) || NUMBER_MISS.contains(name) || ENUM_FAMILY.contains(name);
                if (keyType != Lua.LUA_TSTRING && !(number && listed)) l.luaL_error("invalid argument #2 (string expected, got %s)", l.luaL_typename(2));
                l.luaL_errorPlain(number && NUMBER_MISS.contains(name) ? "'%s' is not a valid member of %s" : missText(), keyName(l, 2), ownerOf(self));
                return 0;
            };
        }

        private String missText() {
            return QUOTED_MISS.contains(name) ? "'%s' is not a valid member of %s" : "%s is not a valid member of %s";
        }

        private LuaCFunction methodFn(String mname, Method<T> m) {
            return l -> {
                T self = to(l, 1);
                if (self == null) selfError(l, mname);
                l.lua_remove(1);
                return m.call(l, self);
            };
        }

        private void selfError(LuaState l, String mname) {
            if (NATIVE_SELF.contains(name)) {
                if (l.lua_gettop() < 1) l.luaL_error("missing argument #1 to '%s' (%s expected)", mname, name);
                l.luaL_error("invalid argument #1 to '%s' (%s expected, got %s)", mname, name, l.luaL_typename(1));
            }
            String cast = CAST_SELF.get(name);
            if (cast != null) {
                if (l.lua_isnoneornil(1)) l.luaL_errorPlain("Argument %d missing or nil", name.equals("Region3") ? 2 : 1);
                l.luaL_errorPlain("Unable to cast %s to %s", castType(l, 1), cast);
            }
            l.luaL_errorPlain("Expected ':' not '.' calling member function %s", mname);
        }

        private LuaCFunction namecallFn() {
            return l -> {
                String n = l.lua_namecallatom();
                Method<T> m = n == null ? null : methods.get(n);
                T self = to(l, 1);
                if (m == null || self == null) {
                    l.luaL_errorPlain(missText(), n == null ? "?" : n, ownerOf(self));
                    return 0;
                }
                l.lua_remove(1);
                return m.call(l, self);
            };
        }

        private LuaCFunction newindexFn() {
            return l -> {
                T self = to(l, 1);
                String key = l.lua_type(2) == Lua.LUA_TSTRING ? l.lua_tostring(2) : null;
                if (self != null && key != null && setter != null && setter.set(l, self, key)) return 0;
                if (name.equals("Vector3")) l.luaL_errorPlain("%s cannot be assigned to", keyName(l, 2));
                if (ENUM_FAMILY.contains(name)) l.luaL_errorPlain("%s is not a valid member of %s", keyName(l, 2), name);
                if (key != null && (props.contains(key) || methods.containsKey(key))) l.luaL_errorPlain("%s member of %s is read-only and cannot be assigned to", key, ownerOf(self));
                l.luaL_errorPlain("%s is not a valid member of %s", keyName(l, 2), ownerOf(self));
                return 0;
            };
        }
    }

    static String keyName(LuaState L, int idx) {
        int t = L.lua_type(idx);
        if (t == Lua.LUA_TSTRING) return L.lua_tostring(idx);
        if (t == Lua.LUA_TNUMBER) return NumPrint.num2str(L.lua_tonumber(idx));
        return L.luaL_typename(idx);
    }

    static String f(float v) {
        return NumPrint.num2str(v);
    }

    static String g(float v) {
        return gsig(v, 9);
    }

    static String g6(float v) {
        return gsig(v, 6);
    }

    static String gsig(float v, int sig) {
        if (Float.isNaN(v)) return sig == 9 ? "NAN" : "-nan(ind)";
        if (Float.isInfinite(v)) return sig == 9 ? (v < 0 ? "-INF" : "INF") : (v < 0 ? "-inf" : "inf");
        if (v == 0f) return (Float.floatToRawIntBits(v) & 0x80000000) != 0 ? "-0" : "0";
        String e = String.format(Locale.ROOT, "%." + (sig - 1) + "e", Math.abs((double) v));
        int ei = e.indexOf('e');
        int exp = Integer.parseInt(e.substring(ei + 1));
        String digits = e.substring(0, ei).replace(".", "");
        int end = digits.length();
        while (end > 1 && digits.charAt(end - 1) == '0') end--;
        String s = digits.substring(0, end);
        if (exp < -4 || exp >= sig) {
            String head = s.length() > 1 ? s.charAt(0) + "." + s.substring(1) : s;
            String xs = exp < 0 ? "-" + String.format(Locale.ROOT, "%02d", -exp) : "+" + String.format(Locale.ROOT, "%02d", exp);
            return (v < 0 ? "-" : "") + head + "e" + xs;
        }
        StringBuilder sb = new StringBuilder();
        if (v < 0) sb.append('-');
        if (exp >= 0) {
            sb.append(s);
            for (int i = s.length(); i <= exp; i++) sb.append('0');
            if (s.length() > exp + 1) sb.insert((v < 0 ? 1 : 0) + exp + 1, '.');
        } else {
            sb.append("0.");
            for (int i = 0; i < -exp - 1; i++) sb.append('0');
            sb.append(s);
        }
        return sb.toString();
    }

    static float num(LuaState L, int idx) {
        return (float) L.luaL_checknumber(idx);
    }

    static float optNum(LuaState L, int idx, float def) {
        return L.lua_isnoneornil(idx) ? def : (float) L.luaL_checknumber(idx);
    }

    static float loose(LuaState L, int idx) {
        return (float) L.lua_tonumber(idx);
    }

    static String castType(LuaState L, int idx) {
        return L.lua_type(idx) == Lua.LUA_TNUMBER ? "double" : L.luaL_typename(idx);
    }

    static <T> T castArg(LuaState L, int idx, Type<T> type, String castName) {
        T value = type.to(L, idx);
        if (value != null) return value;
        if (L.lua_isnoneornil(idx)) L.luaL_errorPlain("Argument %d missing or nil", idx + 1);
        L.luaL_errorPlain("Unable to cast %s to %s", castType(L, idx), castName);
        return null;
    }

    static float castFloat(LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) L.luaL_errorPlain("Argument %d missing or nil", idx + 1);
        if (L.lua_type(idx) != Lua.LUA_TNUMBER) L.luaL_errorPlain("Unable to cast %s to float", castType(L, idx));
        return (float) L.lua_tonumber(idx);
    }

    static int arithArg(LuaState L, int bad, String want) {
        L.luaL_error("invalid argument #%d (%s expected, got %s)", bad, want, L.luaL_typename(bad));
        return 0;
    }

    static float fuzzyEps(LuaState L, int idx) {
        float eps = optNum(L, idx, 1e-5f);
        if (eps < 0f || eps > 0.1f) L.luaL_errorPlain("The eps value provided to FuzzyEq should be a small positive value <= 0.1");
        return eps;
    }

    static int arithError(LuaState L, String op) {
        String a = L.luaL_typename(1);
        String b = L.luaL_typename(2);
        if (a.equals(b)) L.luaL_error("attempt to perform arithmetic (%s) on %s", op, a);
        else L.luaL_error("attempt to perform arithmetic (%s) on %s and %s", op, a, b);
        return 0;
    }

    static void reg(LuaState L, String name, LuaCFunction f) {
        L.lua_pushcfunction(f, name);
        L.lua_setfield(-2, name);
    }

    static void global(LuaState L, String name) {
        L.lua_setreadonly(-1, true);
        L.lua_setglobal(name);
    }

    static <T> LuaCFunction eqFn(Type<T> type) {
        return l -> {
            T a = type.to(l, 1);
            T b = type.to(l, 2);
            l.lua_pushboolean(a != null && b != null && a.equals(b));
            return 1;
        };
    }

    static int hash(float... vals) {
        int h = 17;
        for (float v : vals) h = h * 31 + Float.hashCode(v == 0f ? 0f : v);
        return h;
    }
}
