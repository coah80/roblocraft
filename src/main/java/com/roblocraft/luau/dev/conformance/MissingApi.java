package com.roblocraft.luau.dev.conformance;

import com.roblocraft.luau.vm.LuaCallbacks;
import com.roblocraft.luau.vm.LuaState;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class MissingApi {
    private MissingApi() {}

    public static final Set<String> MISSING = new TreeSet<>();

    public static List<String> missingOf(String[] needs) {
        return Arrays.stream(needs).filter(MISSING::contains).toList();
    }

    public static final class Missing extends Error {
        public Missing(String name) {
            super("missing VM API " + name, null, false, false);
        }
    }

    private static final java.util.IdentityHashMap<com.roblocraft.luau.vm.LuaDestructor, UserdataDtor> DTORS = new java.util.IdentityHashMap<>();

    private static Missing missing(String name) {
        return new Missing(name);
    }

    public interface Hook {
        void call(LuaState L, com.roblocraft.luau.vm.LuaDebug ar);
    }

    public interface UserdataDtor {
        void call(LuaState L, Object data);
    }

    public interface UserdataMark {
        void call(LuaState L, Object data);
    }

    public interface EmbedderMark {
        void call(LuaState L, int ref);
    }

    public interface EmbedderGc {
        void call(LuaState L, EmbedderMark markref);
    }

    public interface UserAtom {
        int call(LuaState L, String s);
    }

    public interface DirectIndex {
        void call(LuaState L, Object data, int atom, int[] cachedslot, int utag);
    }

    public interface DirectNewindex {
        void call(LuaState L, Object data, int atom, int[] cachedslot, int utag);
    }

    public interface DirectNamecall {
        int call(LuaState L, Object data, int atom, int[] cachedslot, int utag);
    }

    public interface CoverageCallback {
        void call(Object context, String function, int linedefined, int depth, int[] hits, int size);
    }

    public static void lua_singlestep(LuaState L, boolean enabled) {
        L.singlestep = enabled;
    }

    public static LuaCallbacks lua_callbacks(LuaState L) {
        return L.global.cb;
    }

    public static int lua_breakpoint(LuaState L, int funcindex, int line, boolean enabled) {
        return L.lua_breakpoint(funcindex, line, enabled);
    }

    public static String lua_getupvalue(LuaState L, int funcindex, int n) {
        return L.lua_getupvalue(funcindex, n);
    }

    public static void lua_callhook(LuaState L, Hook hook, Object userdata) {
        L.lua_callhook(hook::call, userdata);
    }

    public static Object lua_newuserdatadtor(LuaState L, long sz, UserdataDtor dtor) {
        if (sz < 0 || sz > Integer.MAX_VALUE - 64) com.roblocraft.luau.vm.LDebug.luaG_runerror(L, "memory allocation error: block too big");
        byte[] data = new byte[(int) sz];
        com.roblocraft.luau.vm.Userdata u = L.lua_newuserdatadtor(data, dtor::call);
        u.len = (int) sz;
        return data;
    }

    public static UserdataDtor lua_getuserdatadtor(LuaState L, int tag) {
        com.roblocraft.luau.vm.LuaDestructor d = L.lua_getuserdatadtor(tag);
        if (d == null) return null;
        UserdataDtor w = DTORS.get(d);
        return w;
    }

    public static void lua_setuserdatadtor(LuaState L, int tag, UserdataDtor dtor) {
        if (dtor == null) {
            L.lua_setuserdatadtor(tag, null);
            return;
        }
        com.roblocraft.luau.vm.LuaDestructor d = dtor::call;
        DTORS.put(d, dtor);
        L.lua_setuserdatadtor(tag, d);
    }

    public static void lua_close(LuaState L) {
        L.lua_close();
    }

    public static void lua_rawsetptagged(LuaState L, int idx, Object p, int tag) {
        L.lua_rawsetptagged(idx, p, tag);
    }

    public static int lua_rawgetptagged(LuaState L, int idx, Object p, int tag) {
        return L.lua_rawgetptagged(idx, p, tag);
    }

    public static void lua_rawsetp(LuaState L, int idx, Object p) {
        lua_rawsetptagged(L, idx, p, 0);
    }

    public static int lua_rawgetp(LuaState L, int idx, Object p) {
        return lua_rawgetptagged(L, idx, p, 0);
    }

    public static void setUseratom(LuaState L, UserAtom cb) {
        L.global.cb.useratom = cb == null ? null : cb::call;
    }

    public static String lua_tostringatom(LuaState L, int idx, int[] atom) {
        return L.lua_tostringatom(idx, atom);
    }

    public static int lua_registeruserdatadirectaccess(LuaState L, int tag, DirectIndex index, DirectNewindex newindex, DirectNamecall namecall) {
        return L.lua_registeruserdatadirectaccess(tag, index, newindex, namecall);
    }

    public static Object lua_getallocf(LuaState L, Object[] ud) {
        return L.lua_getallocf(ud);
    }

    public static double lua_allocationrate(LuaState L) {
        return L.lua_allocationrate();
    }

    public static void lua_setpointerencodekey(LuaState L, long a, long b, long c, long d) {
        L.lua_setpointerencodekey(a, b, c, d);
    }

    public static long lua_encodepointer(LuaState L, long p) {
        return L.lua_encodepointer(p);
    }

    public static void lua_setuserdatamark(LuaState L, int tag, UserdataMark mark) {
        L.lua_setuserdatamark(tag, mark == null ? null : mark::call);
    }

    public static void lua_setembeddergc(LuaState L, EmbedderGc cb) {
        L.lua_setembeddergc(cb == null ? null : (l, markref) -> cb.call(l, markref == null ? null : markref::call));
    }

    public static int lua_weakref(LuaState L, int idx) {
        return L.lua_weakref(idx);
    }

    public static int lua_getweakref(LuaState L, int ref) {
        return L.lua_getweakref(ref);
    }

    public static int lua_weakunref(LuaState L, int ref) {
        return L.lua_weakunref(ref);
    }

    public static boolean lua_hasfinalizers(LuaState L) {
        return L.lua_hasfinalizers() != 0;
    }

    public static void lua_pushfinalizerfunction(LuaState L) {
        L.lua_pushfinalizerfunction();
    }

    public static void lua_getcoverage(LuaState L, int funcindex, Object context, CoverageCallback callback) {
        L.lua_getcoverage(funcindex, context, callback::call);
    }

    public static Object lua_tolightuserdatatagged(LuaState L, int idx, int tag) {
        return L.lua_tolightuserdatatagged(idx, tag);
    }
}
