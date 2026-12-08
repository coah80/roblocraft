package com.roblocraft.luau.dev;

import com.roblocraft.luau.compiler.CompileOptions;
import com.roblocraft.luau.compiler.Compiler;
import com.roblocraft.luau.lib.LuaLibs;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LuauCli {
    private LuauCli() {}

    static int optimizationLevel = 1;
    static int debugLevel = 1;

    static CompileOptions copts() {
        CompileOptions o = new CompileOptions();
        o.optimizationLevel = optimizationLevel;
        o.debugLevel = debugLevel;
        o.typeInfoLevel = 1;
        return o;
    }

    static int lua_loadstring(LuaState L) {
        String s = L.luaL_checklstring(1);
        String chunkname = L.luaL_optstring(2, s);

        L.lua_setsafeenv(Lua.LUA_ENVIRONINDEX, false);

        byte[] bytecode = Compiler.compile(s, copts());
        if (L.luau_load(chunkname, bytecode, 0) == 0) return 1;

        L.lua_pushnil();
        L.lua_insert(-2);
        return 2;
    }

    static int lua_collectgarbage(LuaState L) {
        String option = L.luaL_optstring(1, "collect");

        if (option.equals("collect")) {
            L.lua_gc(Lua.LUA_GCCOLLECT, 0);
            return 0;
        }

        if (option.equals("count")) {
            int c = L.lua_gc(Lua.LUA_GCCOUNT, 0);
            L.lua_pushnumber(c);
            return 1;
        }

        L.luaL_error("collectgarbage must be called with 'count' or 'collect'");
        return 0;
    }

    public static void setupState(LuaState L) {
        LuaLibs.openAll(L);

        LuaReg[] funcs = {new LuaReg("loadstring", LuauCli::lua_loadstring), new LuaReg("collectgarbage", LuauCli::lua_collectgarbage)};

        L.lua_pushvalue(Lua.LUA_GLOBALSINDEX);
        L.luaL_register(null, funcs);
        L.lua_pop(1);

        L.luaL_sandbox();
    }

    static String normalizePath(String path) {
        String[] components = path.replace((char) 92, '/').split("/", -1);
        boolean isAbsolute = path.startsWith("/") || (path.length() >= 2 && path.charAt(1) == ':');
        java.util.ArrayList<String> normalized = new java.util.ArrayList<>();
        for (int i = isAbsolute ? 1 : 0; i < components.length; i++) {
            String component = components[i];
            if (component.equals("..")) {
                if (normalized.isEmpty()) {
                    if (!isAbsolute) normalized.add("..");
                } else if (normalized.get(normalized.size() - 1).equals("..")) {
                    normalized.add("..");
                } else {
                    normalized.remove(normalized.size() - 1);
                }
            } else if (!component.isEmpty() && !component.equals(".")) {
                normalized.add(component);
            }
        }
        StringBuilder sb = new StringBuilder();
        if (isAbsolute) sb.append(components[0]).append('/');
        else if (normalized.isEmpty() || !normalized.get(0).equals("..")) sb.append("./");
        sb.append(String.join("/", normalized));
        if (sb.length() >= 2 && sb.charAt(sb.length() - 1) == '.' && sb.charAt(sb.length() - 2) == '.') sb.append('/');
        return sb.toString();
    }

    static boolean runFile(String name, LuaState GL, PrintStream err) throws Exception {
        String source = new String(Files.readAllBytes(Path.of(name)), StandardCharsets.ISO_8859_1);

        LuaState L = GL.lua_newthread();

        L.luaL_sandboxthread();

        String chunkname = "@" + normalizePath(name);

        byte[] bytecode = Compiler.compile(source, copts());
        int status;

        if (L.luau_load(chunkname, bytecode, 0) == 0) status = L.lua_resume(null, 0);
        else status = Lua.LUA_ERRSYNTAX;

        if (status != 0) {
            String error;
            if (status == Lua.LUA_YIELD) error = "thread yielded unexpectedly";
            else {
                String str = L.lua_tostring(-1);
                error = str != null ? str : "";
            }
            error += "\nstacktrace:\n";
            error += L.lua_debugtrace();
            byte[] b = error.getBytes(StandardCharsets.ISO_8859_1);
            err.write(b, 0, b.length);
            err.flush();
        }

        GL.lua_pop(1);
        return status == 0;
    }

    public static void main(String[] args) throws Exception {
        java.util.List<String> files = new java.util.ArrayList<>();
        for (String a : args) {
            if (a.startsWith("-O")) optimizationLevel = Integer.parseInt(a.substring(2));
            else if (a.startsWith("-g")) debugLevel = Integer.parseInt(a.substring(2));
            else files.add(a);
        }
        LuaState L = LuaState.luaL_newstate();
        setupState(L);
        int failed = 0;
        for (String f : files) if (!runFile(f, L, System.err)) failed++;
        System.out.flush();
        System.exit(failed != 0 ? 1 : 0);
    }
}
