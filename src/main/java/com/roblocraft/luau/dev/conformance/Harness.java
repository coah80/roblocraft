package com.roblocraft.luau.dev.conformance;

import static com.roblocraft.luau.dev.conformance.Ctx.CHECK;
import static com.roblocraft.luau.dev.conformance.Ctx.FAIL;
import static com.roblocraft.luau.dev.conformance.Ctx.REQUIRE;

import com.roblocraft.luau.compiler.CompileOptions;
import com.roblocraft.luau.compiler.Compiler;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Harness {
    private Harness() {}

    public static Path conformanceDir;
    public static int optimizationLevel = 1;
    public static boolean verbose;
    public static boolean limitedstack;

    public static final long LIMITED_REALLOC_DEFAULT = 8L * 1024 * 1024;
    public static final Object LIMITED_REALLOC = new Object();

    public interface Setup {
        void run(LuaState L) throws Throwable;
    }

    public interface Yield {
        boolean run(LuaState L) throws Throwable;
    }

    public static CompileOptions defaultOptions() {
        CompileOptions copts = new CompileOptions();
        copts.optimizationLevel = optimizationLevel;
        copts.debugLevel = 1;
        copts.typeInfoLevel = 1;
        copts.vectorPrecision = 0;
        return copts;
    }

    public static CompileOptions nullOptions() {
        return new CompileOptions();
    }

    public static CompileOptions copy(CompileOptions o) {
        CompileOptions c = new CompileOptions();
        c.optimizationLevel = o.optimizationLevel;
        c.debugLevel = o.debugLevel;
        c.typeInfoLevel = o.typeInfoLevel;
        c.coverageLevel = o.coverageLevel;
        c.vectorLib = o.vectorLib;
        c.vectorCtor = o.vectorCtor;
        c.vectorType = o.vectorType;
        c.vectorPrecision = o.vectorPrecision;
        c.mutableGlobals = o.mutableGlobals;
        c.userdataTypes = o.userdataTypes;
        c.librariesWithKnownMembers = o.librariesWithKnownMembers;
        c.libraryMemberTypeCb = o.libraryMemberTypeCb;
        c.libraryMemberConstantCb = o.libraryMemberConstantCb;
        c.disabledBuiltins = o.disabledBuiltins;
        return c;
    }

    public static LuaState newLimitedReallocState() {
        return newLimitedReallocState(null);
    }

    public static LuaState newLimitedReallocState(Object ud) {
        LuaState L = LuaState.lua_newstate(LIMITED_REALLOC, ud);
        L.global.reallocLimit = LIMITED_REALLOC_DEFAULT;
        return L;
    }

    public static void setReallocSizeLimit(LuaState L, long limit) {
        L.global.reallocLimit = limit == 0 ? LIMITED_REALLOC_DEFAULT : limit;
    }

    public static LuaState newBlockableReallocState() {
        LuaState L = LuaState.luaL_newstate();
        L.global.reallocLimit = 0;
        return L;
    }

    public static void setBlockAllocations(LuaState L, boolean blocked) {
        L.global.reallocLimit = blocked ? 1 : 0;
    }

    public static int lua_collectgarbage(LuaState L) {
        String[] opts = {"stop", "restart", "collect", "count", "isrunning", "step", "setgoal", "setstepmul", "setstepsize"};
        int[] optsnum = {
            Lua.LUA_GCSTOP, Lua.LUA_GCRESTART, Lua.LUA_GCCOLLECT, Lua.LUA_GCCOUNT, Lua.LUA_GCISRUNNING, Lua.LUA_GCSTEP, Lua.LUA_GCSETGOAL,
            Lua.LUA_GCSETSTEPMUL, Lua.LUA_GCSETSTEPSIZE
        };
        int o = L.luaL_checkoption(1, "collect", opts);
        int ex = L.luaL_optinteger(2, 0);
        int res = L.lua_gc(optsnum[o], ex);
        switch (optsnum[o]) {
            case Lua.LUA_GCSTEP, Lua.LUA_GCISRUNNING -> {
                L.lua_pushboolean(res != 0);
                return 1;
            }
            default -> {
                L.lua_pushnumber(res);
                return 1;
            }
        }
    }

    public static int lua_loadstring(LuaState L) {
        String s = L.luaL_checklstring(1);
        String chunkname = L.luaL_optstring(2, s);
        L.lua_setsafeenv(Lua.LUA_ENVIRONINDEX, false);
        byte[] bytecode = Compiler.compile(s, nullOptions());
        int result = L.luau_load(chunkname, bytecode, 0);
        if (result == 0) return 1;
        L.lua_pushnil();
        L.lua_insert(-2);
        return 2;
    }

    public static int lua_silence(LuaState L) {
        return 0;
    }

    public static String readSource(String name) throws Exception {
        Path path = conformanceDir.resolve(name);
        if (!Files.exists(path)) {
            throw new RuntimeException("File " + path + " is not found. Make sure you run tests from the root or specify custom directory using LUAU_CONFORMANCE_SOURCE_DIR env variable");
        }
        return new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1);
    }

    public static LuaState runConformance(String name) throws Throwable {
        return runConformance(name, null, null, null, null);
    }

    public static LuaState runConformance(String name, Setup setup) throws Throwable {
        return runConformance(name, setup, null, null, null);
    }

    public static LuaState runConformance(String name, Setup setup, Yield yield, LuaState initialLuaState, CompileOptions options) throws Throwable {
        String source = readSource(name);

        if (initialLuaState == null) initialLuaState = LuaState.luaL_newstate();
        LuaState L = initialLuaState;

        L.luaL_openlibs();

        List<LuaReg> funcs = new ArrayList<>();
        funcs.add(new LuaReg("collectgarbage", Harness::lua_collectgarbage));
        funcs.add(new LuaReg("loadstring", Harness::lua_loadstring));
        if (!verbose) funcs.add(new LuaReg("print", Harness::lua_silence));

        L.lua_pushvalue(Lua.LUA_GLOBALSINDEX);
        L.luaL_register(null, funcs.toArray(new LuaReg[0]));
        L.lua_pop(1);

        if (limitedstack) {
            L.lua_pushboolean(true);
            L.lua_setglobal("limitedstack");
        }

        if (setup != null) setup.run(L);

        L.luaL_sandbox();
        L.luaL_sandboxthread();

        L.lua_pushvalue(Lua.LUA_GLOBALSINDEX);
        L.lua_setfield(-1, "_G");

        String chunkname = "=" + name;

        CompileOptions opts = options != null ? options : defaultOptions();

        byte[] bytecode = Compiler.compile(source, opts);
        int result = L.luau_load(chunkname, bytecode, 0);

        int status = (result == 0) ? L.lua_resume(null, 0) : Lua.LUA_ERRSYNTAX;

        while (yield != null && (status == Lua.LUA_YIELD || status == Lua.LUA_BREAK)) {
            boolean resumeError = yield.run(L);

            if (resumeError) status = L.lua_resumeerror(null);
            else status = L.lua_resume(null, 0);
        }

        if (status == 0) {
            REQUIRE(L.lua_isstring(-1), "lua_isstring(L, -1)", 506, "type " + L.luaL_typename(-1));
            String top = L.lua_tostring(-1);
            CHECK("OK".equals(top), "std::string(lua_tostring(L, -1)) == \"OK\"", 507, "\"" + top + "\"");
            L.lua_pop(1);
        } else {
            String error = (status == Lua.LUA_YIELD) ? "thread yielded unexpectedly" : L.lua_tostring(-1);
            error += "\nstacktrace:\n";
            error += L.lua_debugtrace();

            FAIL(error, 516);
        }

        return L;
    }
}
