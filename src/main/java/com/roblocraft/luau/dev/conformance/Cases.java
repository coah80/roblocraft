package com.roblocraft.luau.dev.conformance;

import static com.roblocraft.luau.dev.conformance.Ctx.CHECK;
import static com.roblocraft.luau.dev.conformance.Ctx.REQUIRE;
import static com.roblocraft.luau.dev.conformance.Harness.defaultOptions;
import static com.roblocraft.luau.dev.conformance.Harness.newBlockableReallocState;
import static com.roblocraft.luau.dev.conformance.Harness.newLimitedReallocState;
import static com.roblocraft.luau.dev.conformance.Harness.nullOptions;
import static com.roblocraft.luau.dev.conformance.Harness.runConformance;
import static com.roblocraft.luau.vm.Lua.*;

import com.roblocraft.luau.bytecode.BytecodeBuilder;
import com.roblocraft.luau.compiler.CompileOptions;
import com.roblocraft.luau.compiler.Compiler;
import com.roblocraft.luau.lib.BaseLib;
import com.roblocraft.luau.vm.LString;
import com.roblocraft.luau.vm.LuaCallbacks;
import com.roblocraft.luau.vm.LuaDebug;
import com.roblocraft.luau.vm.LuaException;
import com.roblocraft.luau.vm.LuaState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class Cases {
    private Cases() {}

    public record Case(String name, int line, String[] files, String skip, String[] needs, Ctx.Body body) {}

    public static final List<Case> ALL = new ArrayList<>();

    private static final String[] NONE = new String[0];

    private static void run(String name, int line, String file, Ctx.Body body) {
        ALL.add(new Case(name, line, file == null ? NONE : new String[] {file}, null, NONE, body));
    }

    private static void runNeeds(String name, int line, String file, String[] needs, Ctx.Body body) {
        ALL.add(new Case(name, line, file == null ? NONE : new String[] {file}, null, needs, body));
    }

    private static void skip(String name, int line, String[] files, String reason) {
        ALL.add(new Case(name, line, files, reason, NONE, null));
    }

    private static Ctx.Body coroutineFinally(Ctx.Body body) {
        return () -> {
            boolean old = com.roblocraft.luau.vm.FFlag.DebugLuauCoroutineFinally;
            com.roblocraft.luau.vm.FFlag.DebugLuauCoroutineFinally = true;
            try {
                body.run();
            } finally {
                com.roblocraft.luau.vm.FFlag.DebugLuauCoroutineFinally = old;
            }
        };
    }

    private static String[] files(String... f) {
        return f;
    }

    private static final String SKIP_CODEGEN = "needs native codegen/IR/assembly, which is not ported";
    private static final String SKIP_CODEGEN_EARLY = "C++ test returns immediately when native codegen is unsupported (codegen is not ported)";
    private static final String SKIP_CLASSES = "needs user-defined classes, which are not ported";
    private static final String SKIP_INTEGER = "needs the integer type/library, which is not ported";

    static {
        skip("CodegenSupported", 1264, NONE, SKIP_CODEGEN);

        run("Assert", 1270, "assert.luau", () -> runConformance("assert.luau"));

        run("Basic", 1275, "basic.luau", () -> runConformance("basic.luau"));

        run("Buffers", 1280, "buffers.luau", () -> runConformance("buffers.luau", Helpers::setupNativeHelpers));

        skip("BuffersWithCage", 1300, files("buffers.luau"), "needs the buffer cage (lua_setmemorycage), which is not ported");

        run("Math", 1315, "math.luau", () -> runConformance("math.luau"));

        skip("Integers", 1320, files("integers.luau", "integers_regspill.luau"), SKIP_INTEGER);

        run("Tables", 1348, "tables.luau", () -> {
            runConformance("tables.luau", L -> {
                L.lua_pushcfunction(l -> {
                    if (l.lua_type(1) == LUA_TNUMBER) {
                        int v = l.luaL_checkunsigned(1);
                        l.lua_pushlightuserdata(Long.valueOf(v & 0xffffffffL));
                    } else {
                        Object p = l.lua_topointer(1);
                        CHECK(p != null, "p", 1370);
                        l.lua_pushlightuserdata(p);
                    }
                    return 1;
                }, "makelud");
                L.lua_setglobal("makelud");

                L.lua_pushcclosurek(l -> {
                    Harness.setReallocSizeLimit(l, l.luaL_checkunsigned(1) & 0xffffffffL);
                    return 0;
                }, "setallocationlimit", 0, null);
                L.lua_setglobal("setallocationlimit");
            }, null, newLimitedReallocState(), null);
        });

        run("PatternMatch", 1397, "pm.luau", () -> runConformance("pm.luau"));

        run("Sort", 1402, "sort.luau", () -> runConformance("sort.luau"));

        run("Move", 1407, "move.luau", () -> runConformance("move.luau"));

        run("Clear", 1415, "clear.luau", () -> runConformance("clear.luau"));

        run("Strings", 1420, "strings.luau", () -> runConformance("strings.luau"));

        run("StringInterp", 1425, "stringinterp.luau", () -> runConformance("stringinterp.luau"));

        run("VarArg", 1430, "vararg.luau", () -> runConformance("vararg.luau"));

        run("Locals", 1435, "locals.luau", () -> runConformance("locals.luau"));

        run("Literals", 1440, "literals.luau", () -> runConformance("literals.luau"));

        run("Errors", 1445, "errors.luau", () -> runConformance("errors.luau"));

        run("Events", 1450, "events.luau", () -> runConformance("events.luau"));

        run("Constructs", 1455, "constructs.luau", () -> runConformance("constructs.luau"));

        run("Closure", 1460, "closure.luau", () -> runConformance("closure.luau"));

        run("Calls", 1465, "calls.luau", () -> runConformance("calls.luau"));

        run("Attrib", 1470, "attrib.luau", () -> runConformance("attrib.luau"));

        run("JitInliner", 1476, "jit_inliner.luau", () -> {
            LuaState L = runConformance("jit_inliner.luau", null, null, null, null);

            int[] index = {0};

            L.global.cb.interrupt = (l, gc) -> {
                if (gc >= 0) return;

                index[0]++;

                if (index[0] >= 1000) l.luaL_error("timeout");
            };

            for (int test = 1; test <= 3; ++test) {
                LuaState T = L.lua_newthread();

                String name = "fuzzfail_infinite" + test;
                T.lua_getglobal(name);

                index[0] = 0;
                int status = T.lua_resume(null, 0);
                CHECK(status == LUA_ERRRUN, "status == LUA_ERRRUN", 1514, name + ": " + status);
                CHECK(T.luaL_checkstring(-1).contains("timeout"), "strstr(luaL_checkstring(T, -1), \"timeout\") != nullptr", 1515, name);

                L.lua_pop(1);
            }
        });

        run("GC", 1539, "gc.luau", () -> {
            runConformance("gc.luau", L -> {
                L.lua_pushcclosurek(l -> {
                    Harness.setBlockAllocations(l, l.luaL_checkboolean(1));
                    return 0;
                }, "setblockallocations", 0, null);
                L.lua_setglobal("setblockallocations");
            }, null, newBlockableReallocState(), null);
        });

        run("Bitwise", 1563, "bitwise.luau", () -> runConformance("bitwise.luau"));

        run("UTF8", 1568, "utf8.luau", () -> runConformance("utf8.luau"));

        run("Coroutine", 1573, "coroutine.luau", coroutineFinally(() -> runConformance("coroutine.luau")));

        runNeeds("CoroutineHost", 1580, "coroutinehost.luau", new String[] {"lua_hasfinalizers", "lua_pushfinalizerfunction"}, coroutineFinally(() -> {
            runConformance("coroutinehost.luau", L -> {
                L.lua_pushcclosurek(l -> {
                    l.luaL_checktype(1, LUA_TTHREAD);
                    LuaState co = l.lua_tothread(1);

                    int status = co.lua_resume(null, 0);

                    if (status == LUA_YIELD || status == LUA_BREAK) return 0;

                    if (MissingApi.lua_hasfinalizers(co)) {
                        LuaState NL = l.lua_newthread();
                        MissingApi.lua_pushfinalizerfunction(NL);
                        l.lua_xpush(NL, 1);
                        status = NL.lua_resume(null, 1);
                        int results = status == LUA_OK ? NL.lua_gettop() : 1;
                        l.lua_pushboolean(status == LUA_OK);
                        NL.lua_xmove(l, results);
                        return results + 1;
                    }

                    return 0;
                }, "hostresume", 0, null);
                L.lua_setglobal("hostresume");
            });
        }));

        run("PCall", 1633, "pcall.luau", () -> {
            runConformance("pcall.luau", L -> {
                L.lua_pushcfunction(Helpers::cxxthrow, "cxxthrow");
                L.lua_setglobal("cxxthrow");

                L.lua_pushcfunction(l -> {
                    LuaState co = l.lua_tothread(1);
                    l.lua_xmove(co, 1);
                    co.lua_resumeerror(l);
                    return 0;
                }, "resumeerror");
                L.lua_setglobal("resumeerror");
            }, null, newLimitedReallocState(), null);
        });

        run("Pack", 1660, "tpack.luau", () -> runConformance("tpack.luau"));

        run("ExplicitTypeInstantiations", 1665, "explicit_type_instantiations.luau", () -> runConformance("explicit_type_instantiations.luau"));

        run("CYield", 1908, "cyield.luau", () -> {
            runConformance("cyield.luau", L -> {
                L.lua_pushcclosurek(Helpers::singleYield, "singleYield", 0, Helpers::singleYieldContinuation);
                L.lua_setglobal("singleYield");

                L.lua_pushcclosurek(Helpers::multipleYields, "multipleYields", 0, Helpers::multipleYieldsContinuation);
                L.lua_setglobal("multipleYields");

                L.lua_pushcclosurek(Helpers::multipleYieldsWithNestedCall, "multipleYieldsWithNestedCall", 0, Helpers::multipleYieldsWithNestedCallContinuation);
                L.lua_setglobal("multipleYieldsWithNestedCall");

                L.lua_pushcclosurek(Helpers::passthroughCall, "passthroughCall", 0, Helpers::passthroughCallContinuation);
                L.lua_setglobal("passthroughCall");

                L.lua_pushcclosurek(Helpers::passthroughCallMoreResults, "passthroughCallMoreResults", 0, Helpers::passthroughCallMoreResultsContinuation);
                L.lua_setglobal("passthroughCallMoreResults");

                L.lua_pushcclosurek(Helpers::passthroughCallArgReuse, "passthroughCallArgReuse", 0, Helpers::passthroughCallArgReuseContinuation);
                L.lua_setglobal("passthroughCallArgReuse");

                L.lua_pushcclosurek(Helpers::passthroughCallVaradic, "passthroughCallVaradic", 0, Helpers::passthroughCallVaradicContinuation);
                L.lua_setglobal("passthroughCallVaradic");

                L.lua_pushcclosurek(Helpers::passthroughCallWithState, "passthroughCallWithState", 0, Helpers::passthroughCallWithStateContinuation);
                L.lua_setglobal("passthroughCallWithState");

                L.lua_pushinteger(0);
                L.lua_pushcclosurek(Helpers::pcallThenXCall, "pcallThenCall", 1, Helpers::pcallThenXCallContinuation);
                L.lua_setglobal("pcallThenCall");

                L.lua_pushinteger(1);
                L.lua_pushcclosurek(Helpers::pcallThenXCall, "pcallThenPcall", 1, Helpers::pcallThenXCallContinuation);
                L.lua_setglobal("pcallThenPcall");
            });
        });

        run("Vector", 1949, "vector.luau", () -> {
            Ctx c = Ctx.cur();
            for (String hooks : new String[] {"NoIrHooks", "IrHooks"}) {
                for (int o = 0; o <= 2; o++) {
                    final int level = o;
                    c.subcase(hooks + "/O" + o, () -> {
                        CompileOptions copts = defaultOptions();
                        copts.optimizationLevel = level;

                        runConformance("vector.luau", L -> {
                            Helpers.setupVectorHelpers(L);
                            Helpers.setupNativeHelpers(L);
                        }, null, null, copts);
                    });
                }
            }
        });

        run("VectorLibrary", 2008, "vector_library.luau", () -> {
            Ctx c = Ctx.cur();
            for (int o = 0; o <= 2; o++) {
                final int level = o;
                c.subcase("O" + o, () -> {
                    CompileOptions copts = defaultOptions();
                    copts.optimizationLevel = level;

                    runConformance("vector_library.luau", Helpers::setupNativeHelpers, null, null, copts);
                });
            }
        });

        skip("Types", 2117, files("types.luau"), "needs the type checker/Frontend, which is not ported");

        run("DateTime", 2146, "datetime.luau", () -> runConformance("datetime.luau"));

        run("Debug", 2151, "debug.luau", () -> runConformance("debug.luau"));

        runNeeds("Debugger", 2171, "debugger.luau", new String[] {"lua_breakpoint", "lua_getupvalue"}, coroutineFinally(Cases::debugger));

        runNeeds("InterruptInspection", 2369, "basic.luau", new String[] {"lua_callhook"}, () -> {
            boolean[] skipbreak = {false};

            runConformance("basic.luau", L -> {
                LuaCallbacks cb = MissingApi.lua_callbacks(L);

                cb.interrupt = (l, gc) -> {
                    if (gc >= 0) return;

                    if (l.lua_isyieldable() == 0) return;

                    if (!skipbreak[0]) l.lua_break();

                    skipbreak[0] = !skipbreak[0];
                };
            }, L -> {
                LuaDebug ar = new LuaDebug();
                CHECK(L.lua_getinfo(0, "nsl", ar) != 0, "lua_getinfo(L, 0, \"nsl\", &ar)", 2397);

                MissingApi.lua_callhook(L, (l, a) -> CHECK(l.lua_getinfo(0, "nsl", a) != 0, "lua_getinfo(L, 0, \"nsl\", ar)", 2404), null);

                return false;
            }, null, null);
        });

        runNeeds("InterruptErrorInspection", 2417, null, new String[] {"lua_callhook"}, () -> {
            int[] target = {0};
            int[] step = {0};

            String source = "\nfunction fib(n)\n    return n < 2 and 1 or fib(n - 1) + fib(n - 2)\nend\n\nfib(5)\n";

            for (target[0] = 0; target[0] < 20; target[0]++) {
                step[0] = 0;

                LuaState L = LuaState.luaL_newstate();

                L.luaL_openlibs();
                L.luaL_sandbox();
                L.luaL_sandboxthread();

                byte[] bytecode = Compiler.compile(source, nullOptions());
                int result = L.luau_load("=InterruptErrorInspection", bytecode, 0);

                REQUIRE(result == LUA_OK, "result == LUA_OK", 2447);

                LuaCallbacks cb = MissingApi.lua_callbacks(L);

                cb.interrupt = (l, gc) -> {
                    if (gc >= 0) return;

                    if (step[0] == target[0]) l.luaL_error("test");

                    step[0]++;
                };

                L.lua_resume(null, 0);

                LuaDebug ar = new LuaDebug();
                CHECK(L.lua_getinfo(0, "nsl", ar) != 0, "lua_getinfo(L, 0, \"nsl\", &ar)", 2466, "target " + target[0]);

                MissingApi.lua_callhook(L, (l, a) -> CHECK(l.lua_getinfo(0, "nsl", a) != 0, "lua_getinfo(L, 0, \"nsl\", ar)", 2473), null);
            }
        });

        runNeeds("NDebugGetUpValue", 2480, "ndebug_upvalues.luau", new String[] {"lua_getupvalue"}, () -> {
            CompileOptions copts = defaultOptions();
            copts.debugLevel = 0;
            copts.optimizationLevel = 0;

            runConformance("ndebug_upvalues.luau", null, L -> {
                LuaDebug ar = new LuaDebug();
                REQUIRE(L.lua_getinfo(1, "f", ar) != 0, "lua_getinfo(L, 1, \"f\", &ar)", 2494);

                String u = MissingApi.lua_getupvalue(L, -1, 1);
                REQUIRE(u != null, "u", 2498);
                CHECK(u.equals(""), "strcmp(u, \"\") == 0", 2500, u);
                CHECK(L.lua_tointeger(-1) == 5, "lua_tointeger(L, -1) == 5", 2501, L.lua_tointeger(-1));
                L.lua_pop(2);

                return false;
            }, null, copts);
        });

        run("SameHash", 2512, null, () -> {
            CHECK(LString.luaS_hash("") == BytecodeBuilder.getStringHash(""), "luaS_hash(\"\", 0) == Luau::BytecodeBuilder::getStringHash({\"\", 0})", 2519);
            CHECK(LString.luaS_hash("lua") == BytecodeBuilder.getStringHash("lua"), "luaS_hash(\"lua\", 3) == Luau::BytecodeBuilder::getStringHash({\"lua\", 3})", 2520);
            CHECK(LString.luaS_hash("luau") == BytecodeBuilder.getStringHash("luau"), "luaS_hash(\"luau\", 4) == Luau::BytecodeBuilder::getStringHash({\"luau\", 4})", 2521);
            CHECK(LString.luaS_hash("luaubytecode") == BytecodeBuilder.getStringHash("luaubytecode"),
                "luaS_hash(\"luaubytecode\", 12) == Luau::BytecodeBuilder::getStringHash({\"luaubytecode\", 12})", 2522);
            CHECK(LString.luaS_hash("luaubytecodehash") == BytecodeBuilder.getStringHash("luaubytecodehash"),
                "luaS_hash(\"luaubytecodehash\", 16) == Luau::BytecodeBuilder::getStringHash({\"luaubytecodehash\", 16})", 2523);

            char[] buf = new char[128];
            CHECK(LString.luaS_hash(new String(buf, 1, 120)) == LString.luaS_hash(new String(buf, 2, 120)), "luaS_hash(buf + 1, 120) == luaS_hash(buf + 2, 120)", 2527);
        });

        runNeeds("Reference", 2530, null, new String[] {"lua_newuserdatadtor"}, () -> {
            int[] dtorhits = {0};

            LuaState L = LuaState.luaL_newstate();

            MissingApi.lua_newuserdatadtor(L, 0, (l, d) -> dtorhits[0]++);
            MissingApi.lua_newuserdatadtor(L, 0, (l, d) -> dtorhits[0]++);

            L.lua_gc(LUA_GCCOLLECT, 0);
            CHECK(dtorhits[0] == 0, "dtorhits == 0", 2558, dtorhits[0]);

            int ref = L.lua_ref(-2);
            L.lua_pop(2);

            L.lua_gc(LUA_GCCOLLECT, 0);
            CHECK(dtorhits[0] == 1, "dtorhits == 1", 2564, dtorhits[0]);

            L.lua_getref(ref);
            CHECK(L.lua_isuserdata(-1), "lua_isuserdata(L, -1)", 2567);
            L.lua_pop(1);

            L.lua_gc(LUA_GCCOLLECT, 0);
            CHECK(dtorhits[0] == 1, "dtorhits == 1", 2571, dtorhits[0]);

            L.lua_unref(ref);

            L.lua_gc(LUA_GCCOLLECT, 0);
            CHECK(dtorhits[0] == 2, "dtorhits == 2", 2576, dtorhits[0]);
        });

        runNeeds("NewUserdataOverflow", 2579, null, new String[] {"lua_newuserdatadtor"}, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_pushcfunction(L1 -> {
                MissingApi.lua_newuserdatadtor(L1, -1L, (l, d) -> {});
                L1.lua_getmetatable(-1);
                return 0;
            }, null);

            int status = L.lua_pcall(0, 0, 0);
            CHECK(status == LUA_ERRRUN, "lua_pcall(L, 0, 0, 0) == LUA_ERRRUN", 2597, status);
            CHECK("memory allocation error: block too big".equals(L.lua_tostring(-1)), "strcmp(lua_tostring(L, -1), \"memory allocation error: block too big\") == 0", 2598,
                L.lua_tostring(-1));
        });

        run("SandboxWithoutLibs", 2601, null, () -> {
            LuaState L = LuaState.luaL_newstate();

            BaseLib.luaopen_base(L);
            L.luaL_sandbox();

            CHECK(L.lua_getreadonly(LUA_GLOBALSINDEX), "lua_getreadonly(L, LUA_GLOBALSINDEX)", 2609);
        });

        runNeeds("ApiTables", 2612, null, new String[] {"lua_rawsetptagged", "lua_rawgetptagged"}, Cases::apiTables);

        run("ApiIter", 2705, null, Cases::apiIter);

        run("ApiCalls", 2776, "apicalls.luau", Cases::apiCalls);

        runNeeds("ApiAtoms", 3046, null, new String[] {"lua_Callbacks.useratom", "lua_tostringatom(atom)"}, () -> {
            LuaState L = LuaState.luaL_newstate();

            MissingApi.setUseratom(L, (l, s) -> {
                if (s.equals("string")) return 0;
                if (s.equals("important")) return 1;

                return -1;
            });

            L.lua_pushstring("string");
            L.lua_pushstring("import");
            L.lua_pushstring("ant");
            L.lua_concat(2);
            L.lua_pushstring("unimportant");

            int[] a1 = {0}, a2 = {0}, a3 = {0};
            String s1 = MissingApi.lua_tostringatom(L, -3, a1);
            String s2 = MissingApi.lua_tostringatom(L, -2, a2);
            String s3 = MissingApi.lua_tostringatom(L, -1, a3);

            CHECK("string".equals(s1), "strcmp(s1, \"string\") == 0", 3072, s1);
            CHECK(a1[0] == 0, "a1 == 0", 3073, a1[0]);

            CHECK("important".equals(s2), "strcmp(s2, \"important\") == 0", 3075, s2);
            CHECK(a2[0] == 1, "a2 == 1", 3076, a2[0]);

            CHECK("unimportant".equals(s3), "strcmp(s3, \"unimportant\") == 0", 3078, s3);
            CHECK(a3[0] == -1, "a3 == -1", 3079, a3[0]);
        });

        run("ApiType", 3090, null, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_pushnumber(2);
            CHECK(L.luaL_typename(-1).equals("number"), "strcmp(luaL_typename(L, -1), \"number\") == 0", 3096, L.luaL_typename(-1));
            CHECK(L.luaL_typename(1).equals("number"), "strcmp(luaL_typename(L, 1), \"number\") == 0", 3097, L.luaL_typename(1));
            CHECK(L.lua_type(-1) == LUA_TNUMBER, "lua_type(L, -1) == LUA_TNUMBER", 3098);
            CHECK(L.lua_type(1) == LUA_TNUMBER, "lua_type(L, 1) == LUA_TNUMBER", 3099);

            CHECK(L.luaL_typename(2).equals("no value"), "strcmp(luaL_typename(L, 2), \"no value\") == 0", 3101, L.luaL_typename(2));
            CHECK(L.lua_type(2) == LUA_TNONE, "lua_type(L, 2) == LUA_TNONE", 3102, L.lua_type(2));
            CHECK(L.lua_typename(L.lua_type(2)).equals("no value"), "strcmp(lua_typename(L, lua_type(L, 2)), \"no value\") == 0", 3103);

            L.lua_newuserdata(new byte[0]);
            CHECK(L.luaL_typename(-1).equals("userdata"), "strcmp(luaL_typename(L, -1), \"userdata\") == 0", 3106, L.luaL_typename(-1));
            CHECK(L.lua_type(-1) == LUA_TUSERDATA, "lua_type(L, -1) == LUA_TUSERDATA", 3107);

            L.lua_newtable();
            L.lua_pushstring("hello");
            L.lua_setfield(-2, "__type");
            L.lua_setmetatable(-2);

            CHECK(L.luaL_typename(-1).equals("hello"), "strcmp(luaL_typename(L, -1), \"hello\") == 0", 3114, L.luaL_typename(-1));
            CHECK(L.lua_type(-1) == LUA_TUSERDATA, "lua_type(L, -1) == LUA_TUSERDATA", 3115);
        });

        run("ApiBuffer", 3118, null, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_newbuffer(1000);

            REQUIRE(L.lua_type(-1) == LUA_TBUFFER, "lua_type(L, -1) == LUA_TBUFFER", 3125);

            CHECK(L.lua_isbuffer(-1), "lua_isbuffer(L, -1)", 3127);
            CHECK(L.lua_objlen(-1) == 1000, "lua_objlen(L, -1) == 1000", 3128, L.lua_objlen(-1));

            CHECK(L.lua_typename(LUA_TBUFFER).equals("buffer"), "strcmp(lua_typename(L, LUA_TBUFFER), \"buffer\") == 0", 3130);

            CHECK(L.luaL_typename(-1).equals("buffer"), "strcmp(luaL_typename(L, -1), \"buffer\") == 0", 3132);

            byte[] p1 = L.lua_tobuffer(-1);

            byte[] p2 = L.lua_tobuffer(-1);
            int len = p2 == null ? 0 : p2.length;
            CHECK(len == 1000, "len == 1000", 3138, len);
            CHECK(p1 == p2, "p1 == p2", 3139);

            byte[] p3 = L.luaL_checkbuffer(-1);
            CHECK(p1 == p3, "p1 == p3", 3142);

            len = 0;
            byte[] p4 = L.luaL_checkbuffer(-1);
            len = p4.length;
            CHECK(len == 1000, "len == 1000", 3146, len);
            CHECK(p1 == p4, "p1 == p4", 3147);

            Arrays.fill(p1, (byte) 0xab);

            CHECK(L.lua_topointer(-1) != null, "lua_topointer(L, -1) != nullptr", 3151);

            L.lua_newbuffer(0);

            L.lua_pushvalue(-2);

            CHECK(L.lua_equal(-3, -1), "lua_equal(L, -3, -1)", 3157);
            CHECK(!L.lua_equal(-2, -1), "!lua_equal(L, -2, -1)", 3158);

            L.lua_pop(1);
        });

        run("ApiStack", 3174, null, () -> {
            LuaState GL = newBlockableReallocState();

            {
                LuaState L = GL.lua_newthread();

                L.lua_pushcfunction(Cases::slowlyOverflowStack, "foo");
                int result = L.lua_pcall(0, 0, 0);
                REQUIRE(result == LUA_ERRRUN, "result == LUA_ERRRUN", 3184, result);
                CHECK("stack overflow (test)".equals(L.luaL_checkstring(-1)), "strcmp(luaL_checkstring(L, -1), \"stack overflow (test)\") == 0", 3185, Ctx.peek(L));
            }

            {
                LuaState L = GL.lua_newthread();

                REQUIRE(L.lua_checkstack(100) == 1, "lua_checkstack(L, 100) == 1", 3191);

                Harness.setBlockAllocations(GL, true);
                int r = L.lua_checkstack(1000);
                Harness.setBlockAllocations(GL, false);
                REQUIRE(r == 0, "lua_checkstack(L, 1000) == 0", 3194, r);

                REQUIRE(L.lua_checkstack(1000) == 1, "lua_checkstack(L, 1000) == 1", 3197);

                REQUIRE(L.lua_checkstack(LUAI_MAXCSTACK * 2) == 0, "lua_checkstack(L, LUAI_MAXCSTACK * 2) == 0", 3199);
            }
        });

        runNeeds("ApiAlloc", 3203, null, new String[] {"lua_getallocf"}, () -> {
            int[] ud = {0};
            LuaState L = Harness.newLimitedReallocState(ud);

            Object[] udCheck = {null};
            boolean allocfIsSet = MissingApi.lua_getallocf(L, udCheck) == Harness.LIMITED_REALLOC;
            CHECK(allocfIsSet, "allocfIsSet", 3211);
            CHECK(udCheck[0] == ud, "udCheck == &ud", 3212);
        });

        runNeeds("ApiAllocationRateAfterFullGC", 3215, null, new String[] {"lua_allocationrate"}, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_createtable(0, 0);
            for (int i = 1; i <= 10000; i++) {
                L.lua_createtable(1, 0);
                L.lua_rawseti(-2, i);
            }

            L.lua_createtable(0, 0);
            for (int i = 1; i <= 100000; i++) {
                L.lua_createtable(1, 0);
                L.lua_rawseti(-2, i);
            }
            L.lua_pop(1);

            L.lua_gc(LUA_GCCOLLECT, 0);

            double start = LuaState.lua_clock();
            while (LuaState.lua_clock() - start < 0.002) {
            }

            CHECK(MissingApi.lua_allocationrate(L) >= 0, "lua_allocationrate(L) >= 0", 3248);

            L.lua_createtable(0, 0);
            for (int i = 1; i <= 1000; i++) {
                L.lua_createtable(1, 0);
                L.lua_rawseti(-2, i);
            }

            CHECK(MissingApi.lua_allocationrate(L) > 0, "lua_allocationrate(L) > 0", 3258);
        });

        runNeeds("ApiEncode", 3261, null, new String[] {"lua_setpointerencodekey", "lua_encodepointer"}, Cases::apiEncode);

        run("ExceptionObject", 3346, "exceptions.luau", Cases::exceptionObject);

        run("IfElseExpression", 3408, "ifelseexpr.luau", () -> runConformance("ifelseexpr.luau"));

        skip("IfLocal", 3413, files("iflocal.luau"), "needs if-local syntax (LuauExperimentalIfLocalSyntax), which is not ported");

        run("TagMethodError", 3432, "tmerror.luau", Cases::tagMethodError);

        runNeeds("Coverage", 3486, "coverage.luau", new String[] {"lua_getcoverage"}, () -> {
            CompileOptions copts = defaultOptions();
            copts.optimizationLevel = 1;
            copts.coverageLevel = 2;

            runConformance("coverage.luau", L -> {
                L.lua_pushcfunction(l -> {
                    l.luaL_argexpected(l.lua_isLfunction(1), 1, "function");

                    l.lua_newtable();
                    MissingApi.lua_getcoverage(l, 1, l, (context, function, linedefined, depth, hits, size) -> {
                        LuaState L2 = (LuaState) context;

                        L2.lua_newtable();

                        L2.lua_pushstring(function);
                        L2.lua_setfield(-2, "name");

                        L2.lua_pushinteger(linedefined);
                        L2.lua_setfield(-2, "linedefined");

                        L2.lua_pushinteger(depth);
                        L2.lua_setfield(-2, "depth");

                        for (int i = 0; i < size; ++i) {
                            if (hits[i] != -1) {
                                L2.lua_pushinteger(hits[i]);
                                L2.lua_rawseti(-2, i);
                            }
                        }

                        L2.lua_rawseti(-2, L2.lua_objlen(-2) + 1);
                    });

                    return 1;
                }, "getcoverage");
                L.lua_setglobal("getcoverage");
            }, null, null, copts);
        });

        run("StringConversion", 3545, "strconv.luau", () -> runConformance("strconv.luau"));

        skip("GCDump", 3639, NONE, "needs the GC heap dump (lua_memorydump/luaC_enumheap) and user-defined classes, which are not ported");

        run("Interrupt", 3804, "interrupt.luau", Cases::interrupt);

        runNeeds("UserdataApi", 3942, null, new String[] {"lua_getuserdatadtor", "lua_setuserdatadtor", "lua_newuserdatadtor", "lua_close"}, Cases::userdataApi);

        runNeeds("UserdataMarkCallback", 4050, null, new String[] {"lua_setuserdatamark"}, () -> {
            Object[] markedState = {null};
            Object[] markedData = {null};
            int[] markHits = {0};

            LuaState L = LuaState.luaL_newstate();
            L.lua_setthreaddata(new Object[] {markedState, markedData, markHits});

            MissingApi.lua_setuserdatamark(L, 42, (l, data) -> {
                markedState[0] = l;
                markedData[0] = data;
                markHits[0]++;
            });

            Object ud = new int[1];
            L.lua_newuserdatatagged(ud, 42);
            L.lua_ref(-1);
            L.lua_pop(1);

            L.lua_gc(LUA_GCCOLLECT, 0);

            CHECK(markHits[0] == 1, "state.markHits == 1", 4084, markHits[0]);
            CHECK(markedState[0] == L, "state.markedState == L", 4085);
            CHECK(markedData[0] == ud, "state.markedData == ud", 4086);
        });

        runNeeds("WeakRefSurvivesWhenMarked", 4089, null, new String[] {"lua_weakref", "lua_getweakref", "lua_weakunref", "lua_setembeddergc"}, () -> {
            int[] stateRef = {LUA_REFNIL};

            LuaState L = LuaState.luaL_newstate();
            L.lua_setthreaddata(stateRef);

            L.lua_newtable();
            stateRef[0] = MissingApi.lua_weakref(L, -1);
            Object tablePtr = L.lua_topointer(-1);
            L.lua_pop(1);

            MissingApi.lua_setembeddergc(L, (l, markref) -> {
                if (markref != null) markref.call(l, ((int[]) l.lua_getthreaddata())[0]);
            });

            L.lua_gc(LUA_GCCOLLECT, 0);
            REQUIRE(MissingApi.lua_getweakref(L, stateRef[0]) == LUA_TTABLE, "lua_getweakref(L, state.ref) == LUA_TTABLE", 4118);
            CHECK(L.lua_topointer(-1) == tablePtr, "lua_topointer(L, -1) == tablePtr", 4119);
            L.lua_pop(1);

            stateRef[0] = MissingApi.lua_weakunref(L, stateRef[0]);
            L.lua_gc(LUA_GCCOLLECT, 0);
            REQUIRE(MissingApi.lua_getweakref(L, stateRef[0]) == LUA_TNIL, "lua_getweakref(L, state.ref) == LUA_TNIL", 4124);
            L.lua_pop(1);
        });

        runNeeds("WeakRefCollectedWhenNotMarked", 4128, null, new String[] {"lua_weakref", "lua_getweakref", "lua_setembeddergc"}, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_newtable();
            int ref = MissingApi.lua_weakref(L, -1);
            L.lua_pop(1);

            MissingApi.lua_setembeddergc(L, (l, markref) -> {});

            L.lua_gc(LUA_GCCOLLECT, 0);
            REQUIRE(MissingApi.lua_getweakref(L, ref) == LUA_TNIL, "lua_getweakref(L, ref) == LUA_TNIL", 4143);
            L.lua_pop(1);
        });

        runNeeds("WeakRefFullChain", 4147, null, new String[] {"lua_setuserdatamark", "lua_setembeddergc", "lua_weakref", "lua_getweakref"}, Cases::weakRefFullChain);

        skip("UserdataAlignment", 4232, NONE, "needs a custom aligned allocator (lua_newstate with testAllocate), which the Java VM does not model");

        runNeeds("LightuserdataApi", 4271, null, new String[] {"lua_tolightuserdatatagged"}, Cases::lightuserdataApi);

        run("DebugApi", 4333, null, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_pushnumber(10);

            LuaDebug ar = new LuaDebug();
            CHECK(L.lua_getinfo(-1, "f", ar) == 0, "lua_getinfo(L, -1, \"f\", &ar) == 0", 4341);
            CHECK(L.lua_getinfo(-10, "f", ar) == 0, "lua_getinfo(L, -10, \"f\", &ar) == 0", 4342);
        });

        run("Iter", 4365, "iter.luau", () -> {
            runConformance("iter.luau", L -> {
                Helpers.setupNativeHelpers(L);

                L.lua_pushcclosurek(Helpers::cYieldingIterator, "cYieldingIterator", 0, Helpers::cYieldingIteratorContinuation);
                L.lua_setglobal("cYieldingIterator");
            });
        });

        run("IterFenv", 4379, "iter_fenv.luau", () -> runConformance("iter_fenv.luau"));

        run("Userdata", 4407, "userdata.luau", () -> runConformance("userdata.luau", Helpers::setupInt64));

        run("SafeEnv", 4627, "safeenv.luau", () -> runConformance("safeenv.luau"));

        skip("Native", 4632, files("native.luau"), SKIP_CODEGEN_EARLY);

        skip("NativeIntegerSpills", 4688, files("native_integer_spills.luau"), SKIP_INTEGER);

        skip("NativeTypeAnnotations", 4710, files("native_types.luau"), SKIP_CODEGEN_EARLY);

        run("NativeUserdata", 4726, "native_userdata.luau", () -> {
            Ctx c = Ctx.cur();
            String[] kUserdataCompileTypes = {"vec2", "color", "mat3", "vertex"};
            for (String hooks : new String[] {"NoIrHooks", "IrHooks"}) {
                for (int o = 0; o <= 2; o++) {
                    final int level = o;
                    c.subcase(hooks + "/O" + o, () -> {
                        CompileOptions copts = defaultOptions();
                        copts.userdataTypes = kUserdataCompileTypes;
                        copts.optimizationLevel = level;

                        runConformance("native_userdata.luau", L -> {
                            Helpers.setupVectorHelpers(L);
                            Helpers.setupUserdataHelpers(L);
                        }, null, null, copts);
                    });
                }
            }
        });

        runNeeds("UserdataDirectAccess", 4817, "udata_direct.luau", new String[] {"lua_Callbacks.useratom", "lua_registeruserdatadirectaccess"}, () -> {
            Ctx c = Ctx.cur();
            for (String sub : new String[] {"DirectAccess", "ValidateMetatable"}) {
                c.subcase(sub, () -> {
                    Helpers.nameToAtom.clear();
                    Helpers.nextAtomId = 1;
                    Helpers.atomToDirectSlot.clear();

                    runConformance("udata_direct.luau", L -> {
                        MissingApi.setUseratom(L, (l, s) -> Helpers.getOrCreateAtom(s));

                        Helpers.setupVectorHelpers(L);
                        Helpers.setupUserdataHelpers(L);

                        if (sub.equals("DirectAccess")) {
                            int vec2Ok = MissingApi.lua_registeruserdatadirectaccess(L, Helpers.kTagVec2, Helpers::vec2DirectIndex, Helpers::vec2DirectNewindex,
                                Helpers::vec2DirectNamecall);
                            REQUIRE(vec2Ok == 1, "vec2Ok == 1", 4839);

                            int vertexOk = MissingApi.lua_registeruserdatadirectaccess(L, Helpers.kTagVertex, Helpers::vertexDirectIndex,
                                Helpers::vertexDirectNewindex, Helpers::vertexDirectNamecall);
                            REQUIRE(vertexOk == 1, "vertexOk == 1", 4842);
                        }
                    });
                });
            }
        });

        skip("Classes", 4853, files("classes.luau"), SKIP_CLASSES);

        run("HugeFunction", 4891, null, () -> {
            String source = makeHugeFunctionSource();

            LuaState L = LuaState.luaL_newstate();

            L.luaL_openlibs();
            L.luaL_sandbox();
            L.luaL_sandboxthread();

            byte[] bytecode = Compiler.compile(source, nullOptions());
            int result = L.luau_load("=HugeFunction", bytecode, 0);

            REQUIRE(result == 0, "result == 0", 4912, Ctx.peek(L));

            int status = L.lua_resume(null, 0);
            REQUIRE(status == 0, "status == 0", 4921, status + " " + Ctx.peek(L));

            CHECK(L.lua_tonumber(-1) == 42, "lua_tonumber(L, -1) == 42", 4923, L.lua_tonumber(-1));
        });

        skip("HugeFunctionLoadFailure", 4926, NONE, "needs a custom allocator that fails only the Nth large allocation, which the Java VM does not model");

        run("HugeConstantTable", 4992, null, () -> {
            StringBuilder source = new StringBuilder("function foo(...)\n");

            source.append("    local args = ...\n");
            source.append("    local t = args and {\n");

            for (int i = 0; i < 400; i++) {
                for (int k = 0; k < 100; k++) {
                    source.append("call(");
                    source.append(i * 100 + k);
                    source.append(".125), ");
                }

                source.append("\n        ");
            }

            source.append("    }\n");
            source.append("    return { a = 1, b = 2, c = 3 }\n");
            source.append("end\n");
            source.append("return foo().a + foo().b\n");

            LuaState L = LuaState.luaL_newstate();

            L.luaL_openlibs();
            L.luaL_sandbox();
            L.luaL_sandboxthread();

            byte[] bytecode = Compiler.compile(source.toString(), nullOptions());
            int result = L.luau_load("=HugeConstantTable", bytecode, 0);

            REQUIRE(result == 0, "result == 0", 5031, Ctx.peek(L));

            int status = L.lua_resume(null, 0);
            REQUIRE(status == 0, "status == 0", 5040, status + " " + Ctx.peek(L));

            CHECK(L.lua_tonumber(-1) == 3, "lua_tonumber(L, -1) == 3", 5042, L.lua_tonumber(-1));
        });

        run("LargeNestedClosure", 5045, null, () -> {
            final int kCount = 2048;
            StringBuilder source = new StringBuilder();

            source.append("local function test()\n");
            source.append("local x = 0\n");

            for (int i = 0; i < kCount; ++i) {
                String n = Integer.toString(i + 1);
                source.append("    function f" + n + "() x = x + 1; return " + n + " end\n");
            }

            source.append("    return f" + kCount + "\n");
            source.append("end\n");
            source.append("return test()()\n");

            LuaState L = LuaState.luaL_newstate();

            L.luaL_openlibs();
            L.luaL_sandbox();
            L.luaL_sandboxthread();

            byte[] bytecode = Compiler.compile(source.toString(), nullOptions());
            int result = L.luau_load("=LargeNestedClosure", bytecode, 0);

            REQUIRE(result == 0, "result == 0", 5078, Ctx.peek(L));

            int status = L.lua_resume(null, 0);
            REQUIRE(status == 0, "status == 0", 5087, status + " " + Ctx.peek(L));

            CHECK(L.lua_tonumber(-1) == kCount, "lua_tonumber(L, -1) == kCount", 5089, L.lua_tonumber(-1));
        });

        skip("ExportEdgeCase", 5092, NONE, "needs export value syntax (LuauExportValueSyntax), which is not ported");

        run("LargeModuleA64", 5134, null, () -> {
            StringBuilder source = new StringBuilder();

            for (int i = 0; i < 60; i++) {
                source.append("function filler" + i + "(x: number)\n");

                for (int k = 1; k <= 2000; k++) source.append("    x = x + " + k + "\n");

                source.append("    return x\nend\n");
            }

            source.append("function trigger(x: number)\n");
            source.append("    x = x + 0.1\n");
            source.append("    x = x + 0.3\n");
            source.append("    return x\n");
            source.append("end\n");

            source.append("return math.floor(trigger(1) * 100000)\n");

            LuaState L = LuaState.luaL_newstate();

            L.luaL_openlibs();

            CompileOptions opts = defaultOptions();
            opts.optimizationLevel = 2;

            byte[] bytecode = Compiler.compile(source.toString(), opts);
            int result = L.luau_load("=LargeModuleA64", bytecode, 0);

            REQUIRE(result == 0, "result == 0", 5173, Ctx.peek(L));

            int status = L.lua_resume(null, 0);
            REQUIRE(status == 0, "status == 0", 5199, status + " " + Ctx.peek(L));

            CHECK(L.lua_tonumber(-1) == 140000, "lua_tonumber(L, -1) == 140000", 5201, L.lua_tonumber(-1));
        });

        skip("IrInstructionLimit", 5204, NONE, SKIP_CODEGEN);
        skip("BytecodeDistributionPerFunctionTest", 5271, NONE, "needs CodeGen bytecode summaries, which are not ported");
        skip("NativeAttribute", 5344, NONE, SKIP_CODEGEN);
        skip("CodegenNopPaddingDeterministicOff", 5398, NONE, SKIP_CODEGEN);
        skip("CodegenRandomizeCodeSizeNonDecreasing", 5430, NONE, SKIP_CODEGEN);
        skip("CodegenRandomizeFunctionalCorrectness", 5473, NONE, SKIP_CODEGEN);
        skip("BytecodeDumpLinked", 5507, NONE, "needs the bytecode graph dump (Luau::Bytecode toString), which is not ported");

        run("SandboxFreezesVectorMetatable", 5518, null, () -> {
            LuaState L = LuaState.luaL_newstate();

            L.lua_pushvector(0.0f, 0.0f, 0.0f);

            L.luaL_newmetatable("Vector7");
            L.lua_pushboolean(true);
            L.lua_setfield(-2, "Supported");

            L.lua_setmetatable(-2);

            L.luaL_sandbox();

            L.lua_pushvector(0.0f, 0.0f, 0.0f);

            CHECK(L.lua_getmetatable(-1) != 0, "lua_getmetatable(L, -1)", 5537);
            CHECK(L.lua_getreadonly(-1), "lua_getreadonly(L, -1)", 5538);
        });

        skip("ClassInheritanceRepeatedCallMemberOffsetCorruption", 5541, NONE, SKIP_CLASSES);
    }

    static String makeHugeFunctionSource() {
        StringBuilder source = new StringBuilder();

        source.append("if ... then\n");
        source.append("local _ = {\n");

        for (int i = 0; i < 40000; ++i) {
            source.append("0.");
            source.append(i);
            source.append(",");
        }

        source.append("}\n");
        source.append("end\n");

        source.append("return bit32.lshift('84', -1)");

        return source.toString();
    }

    static boolean findLocal(LuaState L, int level, String name) {
        int n = 1;

        String localName;
        while ((localName = L.lua_getlocal(level, n++)) != null) {
            if (name.equals(localName)) return true;

            L.lua_pop(1);
        }

        return false;
    }

    static void debugger() throws Throwable {
        Ctx c = Ctx.cur();
        for (boolean singlestep : new boolean[] {false, true}) {
            c.subcase(singlestep ? "SingleStep" : "\"\"", () -> {
                int[] breakhits = {0};
                LuaState[] interruptedthread = {null};
                int[] stephits = {0};

                CompileOptions copts = defaultOptions();
                copts.debugLevel = 2;

                runConformance("debugger.luau", L -> {
                    LuaCallbacks cb = MissingApi.lua_callbacks(L);

                    MissingApi.lua_singlestep(L, singlestep);

                    cb.debugstep = (l, ar) -> stephits[0]++;

                    cb.debugbreak = (l, ar) -> {
                        breakhits[0]++;

                        l.lua_debugtrace();

                        if (breakhits[0] % 2 == 1) l.lua_break();
                    };

                    cb.debuginterrupt = (l, ar) -> {
                        CHECK(interruptedthread[0] == null, "interruptedthread == nullptr", 2228);
                        CHECK(ar.userdata != null, "ar->userdata", 2229);

                        interruptedthread[0] = (LuaState) ar.userdata;
                    };

                    L.lua_pushcclosurek(l -> {
                        int line = l.luaL_checkinteger(1);
                        boolean enabled = l.luaL_optboolean(2, true);

                        LuaDebug ar = new LuaDebug();
                        l.lua_getinfo(l.lua_stackdepth() - 1, "f", ar);

                        MissingApi.lua_breakpoint(l, -1, line, enabled);
                        return 0;
                    }, "breakpoint", 0, null);
                    L.lua_setglobal("breakpoint");
                }, L -> {
                    CHECK(breakhits[0] % 2 == 1, "breakhits % 2 == 1", 2256, breakhits[0]);

                    if (breakhits[0] == 1) {
                        int a = L.lua_getargument(0, 1);
                        REQUIRE(a != 0, "a", 2262);
                        CHECK(L.lua_tointeger(-1) == 50, "lua_tointeger(L, -1) == 50", 2263, L.lua_tointeger(-1));
                        L.lua_pop(1);

                        int v = L.lua_getargument(0, 2);
                        REQUIRE(v != 0, "v", 2267);
                        CHECK(L.lua_tointeger(-1) == 42, "lua_tointeger(L, -1) == 42", 2268, L.lua_tointeger(-1));
                        L.lua_pop(1);

                        REQUIRE(findLocal(L, 0, "b"), "findLocal(L, 0, \"b\")", 2272);
                        CHECK(L.lua_tointeger(-1) == 50, "lua_tointeger(L, -1) == 50", 2273, L.lua_tointeger(-1));
                        L.lua_pop(1);

                        LuaDebug ar = new LuaDebug();
                        L.lua_getinfo(0, "f", ar);

                        String u = MissingApi.lua_getupvalue(L, -1, 1);
                        REQUIRE(u != null, "u", 2281);
                        CHECK(u.equals("a"), "strcmp(u, \"a\") == 0", 2282, u);
                        CHECK(L.lua_tointeger(-1) == 5, "lua_tointeger(L, -1) == 5", 2283, L.lua_tointeger(-1));
                        L.lua_pop(2);
                    } else if (breakhits[0] == 3) {
                        REQUIRE(findLocal(L, 0, "a"), "findLocal(L, 0, \"a\")", 2289);
                        CHECK(L.lua_tointeger(-1) == 6, "lua_tointeger(L, -1) == 6", 2290, L.lua_tointeger(-1));
                        L.lua_pop(1);
                    } else if (breakhits[0] == 5) {
                        REQUIRE(findLocal(L, 1, "a"), "findLocal(L, 1, \"a\")", 2296);
                        CHECK(L.lua_tointeger(-1) == 7, "lua_tointeger(L, -1) == 7", 2297, L.lua_tointeger(-1));
                        L.lua_pop(1);
                    } else if (breakhits[0] == 7) {
                        REQUIRE(findLocal(L, 1, "a"), "findLocal(L, 1, \"a\")", 2303);
                        CHECK(L.lua_tointeger(-1) == 8, "lua_tointeger(L, -1) == 8", 2304, L.lua_tointeger(-1));
                        L.lua_pop(1);
                    } else if (breakhits[0] == 9) {
                        REQUIRE(findLocal(L, 1, "a"), "findLocal(L, 1, \"a\")", 2310);
                        CHECK(L.lua_tointeger(-1) == 9, "lua_tointeger(L, -1) == 9", 2311, L.lua_tointeger(-1));
                        L.lua_pop(1);
                    } else if (breakhits[0] == 13) {
                        REQUIRE(findLocal(L, 0, "a"), "findLocal(L, 0, \"a\")", 2317);
                        CHECK(L.lua_isnil(-1), "lua_isnil(L, -1)", 2318);
                        L.lua_pop(1);
                    } else if (breakhits[0] == 15) {
                        String x = L.lua_getlocal(2, 1);
                        REQUIRE(x != null, "x", 2325);
                        CHECK(x.equals("x"), "strcmp(x, \"x\") == 0", 2326, x);
                        L.lua_pop(1);

                        String a1 = L.lua_getlocal(2, 2);
                        REQUIRE(a1 == null, "!a1", 2330, a1);
                    } else if (breakhits[0] == 17 || breakhits[0] == 19 || breakhits[0] == 23 || breakhits[0] == 25) {
                        REQUIRE(interruptedthread[0] != null, "interruptedthread", 2334);
                        String x = interruptedthread[0].lua_getlocal(0, 1);
                        REQUIRE(x != null, "x", 2336);
                        CHECK(x.equals("arg"), "strcmp(x, \"arg\") == 0", 2337, x);
                        CHECK(interruptedthread[0].lua_tointeger(-1) == 21, "lua_tointeger(interruptedthread, -1) == 21", 2338, interruptedthread[0].lua_tointeger(-1));
                        interruptedthread[0].lua_pop(1);
                    } else if (breakhits[0] == 21) {
                        String x = L.lua_getlocal(0, 2);
                        REQUIRE(x != null, "x", 2344);
                        CHECK(x.equals("value"), "strcmp(x, \"value\") == 0", 2345, x);
                        CHECK(L.lua_tointeger(-1) == 42, "lua_tointeger(L, -1) == 42", 2346, L.lua_tointeger(-1));
                        L.lua_pop(1);
                    }

                    if (interruptedthread[0] != null) {
                        interruptedthread[0].lua_resume(null, 0);
                        interruptedthread[0] = null;
                    }

                    return false;
                }, null, copts);

                CHECK(breakhits[0] == 26, "breakhits == 26", 2363, breakhits[0]);

                if (singlestep) CHECK(stephits[0] > 100, "stephits > 100", 2366, stephits[0]);
            });
        }
    }

    static void apiTables() {
        LuaState L = LuaState.luaL_newstate();

        Object lu1 = new int[] {1};
        Object lu2 = new int[] {2};

        L.lua_newtable();
        L.lua_pushnumber(123.0);
        L.lua_setfield(-2, "key");
        L.lua_pushnumber(456.0);
        L.lua_rawsetfield(-2, "key2");
        L.lua_pushstring("key3");
        L.lua_rawseti(-2, 5);
        L.lua_pushstring("key4");
        MissingApi.lua_rawsetp(L, -2, lu1);
        L.lua_pushstring("key5");
        MissingApi.lua_rawsetptagged(L, -2, lu2, 1);
        L.lua_pushstring("key6");
        MissingApi.lua_rawsetptagged(L, -2, lu2, 2);

        L.lua_pushstring("key");
        CHECK(L.lua_gettable(-2) == LUA_TNUMBER, "lua_gettable(L, -2) == LUA_TNUMBER", 2636);
        CHECK(L.lua_tonumber(-1) == 123.0, "lua_tonumber(L, -1) == 123.0", 2637);
        L.lua_pop(1);

        CHECK(L.lua_getfield(-1, "key") == LUA_TNUMBER, "lua_getfield(L, -1, \"key\") == LUA_TNUMBER", 2641);
        CHECK(L.lua_tonumber(-1) == 123.0, "lua_tonumber(L, -1) == 123.0", 2642);
        L.lua_pop(1);

        CHECK(L.lua_rawgetfield(-1, "key2") == LUA_TNUMBER, "lua_rawgetfield(L, -1, \"key2\") == LUA_TNUMBER", 2646);
        CHECK(L.lua_tonumber(-1) == 456.0, "lua_tonumber(L, -1) == 456.0", 2647);
        L.lua_pop(1);

        L.lua_pushstring("key");
        CHECK(L.lua_rawget(-2) == LUA_TNUMBER, "lua_rawget(L, -2) == LUA_TNUMBER", 2652);
        CHECK(L.lua_tonumber(-1) == 123.0, "lua_tonumber(L, -1) == 123.0", 2653);
        L.lua_pop(1);

        CHECK(L.lua_rawgeti(-1, 5) == LUA_TSTRING, "lua_rawgeti(L, -1, 5) == LUA_TSTRING", 2657);
        CHECK("key3".equals(L.lua_tostring(-1)), "strcmp(lua_tostring(L, -1), \"key3\") == 0", 2658);
        L.lua_pop(1);

        CHECK(MissingApi.lua_rawgetp(L, -1, lu1) == LUA_TSTRING, "lua_rawgetp(L, -1, &lu1) == LUA_TSTRING", 2662);
        CHECK("key4".equals(L.lua_tostring(-1)), "strcmp(lua_tostring(L, -1), \"key4\") == 0", 2663);
        L.lua_pop(1);

        CHECK(MissingApi.lua_rawgetptagged(L, -1, lu2, 1) == LUA_TSTRING, "lua_rawgetptagged(L, -1, &lu2, 1) == LUA_TSTRING", 2667);
        CHECK("key5".equals(L.lua_tostring(-1)), "strcmp(lua_tostring(L, -1), \"key5\") == 0", 2668);
        L.lua_pop(1);

        CHECK(MissingApi.lua_rawgetptagged(L, -1, lu2, 2) == LUA_TSTRING, "lua_rawgetptagged(L, -1, &lu2, 2) == LUA_TSTRING", 2671);
        CHECK("key6".equals(L.lua_tostring(-1)), "strcmp(lua_tostring(L, -1), \"key6\") == 0", 2672);
        L.lua_pop(1);

        CHECK(MissingApi.lua_rawgetptagged(L, -1, lu2, 0) == LUA_TNIL, "lua_rawgetptagged(L, -1, &lu2, 0) == LUA_TNIL", 2675);
        L.lua_pop(1);

        L.lua_clonetable(-1);

        CHECK(L.lua_getfield(-1, "key") == LUA_TNUMBER, "lua_getfield(L, -1, \"key\") == LUA_TNUMBER", 2681);
        CHECK(L.lua_tonumber(-1) == 123.0, "lua_tonumber(L, -1) == 123.0", 2682);
        L.lua_pop(1);

        L.lua_pushnumber(456.0);
        L.lua_rawsetfield(-2, "key");

        L.lua_pop(1);

        CHECK(L.lua_getfield(-1, "key") == LUA_TNUMBER, "lua_getfield(L, -1, \"key\") == LUA_TNUMBER", 2693);
        CHECK(L.lua_tonumber(-1) == 123.0, "lua_tonumber(L, -1) == 123.0", 2694);
        L.lua_pop(1);

        L.lua_cleartable(-1);
        L.lua_pushnil();
        CHECK(L.lua_next(-2) == 0, "lua_next(L, -2) == 0", 2700);

        L.lua_pop(1);
    }

    static void apiIter() {
        LuaState L = LuaState.luaL_newstate();

        L.lua_newtable();
        L.lua_pushnumber(123.0);
        L.lua_setfield(-2, "key");
        L.lua_pushnumber(456.0);
        L.lua_rawsetfield(-2, "key2");
        L.lua_pushstring("test");
        L.lua_rawseti(-2, 1);

        double sum1 = 0;
        L.lua_pushnil();
        while (L.lua_next(-2) != 0) {
            sum1 += L.lua_tonumber(-2);
            sum1 += L.lua_tonumber(-1);
            L.lua_pop(1);
        }
        CHECK(sum1 == 580, "sum1 == 580", 2727, sum1);

        double sum2 = 0;
        for (int index = 0; (index = L.lua_rawiter(-1, index)) >= 0;) {
            sum2 += L.lua_tonumber(-2);
            sum2 += L.lua_tonumber(-1);
            L.lua_pop(2);
        }
        CHECK(sum2 == 580, "sum2 == 580", 2737, sum2);

        L.lua_settop(18);
        L.lua_pushvalue(1);

        CHECK(L.lua_gettop() == 19, "lua_gettop(L) == 19", 2743, L.lua_gettop());

        double sum3 = 0;
        for (int index = 0; (index = L.lua_rawiter(-1, index)) >= 0;) {
            sum3 += L.lua_tonumber(-2);
            sum3 += L.lua_tonumber(-1);
            L.lua_pop(2);
        }
        CHECK(sum3 == 580, "sum3 == 580", 2753, sum3);

        L.lua_pop(19);
    }

    static int cpcallTest(LuaState L, boolean shouldFail) {
        if (shouldFail) {
            L.luaL_error("Failed");
        } else {
            L.lua_pushinteger(123);
            L.lua_setglobal("cpcallvalue");
        }

        return 0;
    }

    static int slowlyOverflowStack(LuaState L) {
        for (int i = 0; i < LUAI_MAXCSTACK * 2; i++) {
            L.luaL_checkstack(1, "test");
            L.lua_pushnumber(1.0);
        }

        return 0;
    }

    static void apiCalls() throws Throwable {
        LuaState L = runConformance("apicalls.luau", null, null, newLimitedReallocState(), null);

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "add");
            L.lua_pushnumber(40);
            L.lua_pushnumber(2);
            L.lua_call(2, 1);
            CHECK(L.lua_isnumber(-1), "lua_isnumber(L, -1)", 2787);
            CHECK(L.lua_tonumber(-1) == 42, "lua_tonumber(L, -1) == 42", 2788, L.lua_tonumber(-1));
            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "getnresults");
            L.lua_pushinteger(200);
            L.lua_call(1, LUA_MULTRET);
            CHECK(L.lua_gettop() == 200, "lua_gettop(L) == 200", 2797, L.lua_gettop());
            L.lua_pop(200);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "add");
            L.lua_pushnumber(40);
            L.lua_pushnumber(2);
            int status = L.lua_pcall(2, 1, 0);
            CHECK(status == LUA_OK, "status == LUA_OK", 2807, status);
            CHECK(L.lua_isnumber(-1), "lua_isnumber(L, -1)", 2808);
            CHECK(L.lua_tonumber(-1) == 42, "lua_tonumber(L, -1) == 42", 2809, L.lua_tonumber(-1));
            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "getnresults");
            L.lua_pushinteger(200);
            int status = L.lua_pcall(1, LUA_MULTRET, 0);
            CHECK(status == LUA_OK, "status == LUA_OK", 2818, status);
            CHECK(L.lua_gettop() == 200, "lua_gettop(L) == 200", 2819, L.lua_gettop());
            L.lua_pop(200);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "pcall");
            L.lua_getfield(LUA_GLOBALSINDEX, "getnresults");
            L.lua_pushinteger(200);
            L.lua_call(2, LUA_MULTRET);
            CHECK(L.lua_gettop() == 201, "lua_gettop(L) == 201", 2829, L.lua_gettop());
            L.lua_pop(200);
            CHECK(L.lua_toboolean(-1), "lua_toboolean(L, -1) == 1", 2831);
            L.lua_pop(1);
        }

        {
            boolean shouldFail = false;
            int r = L.lua_cpcall(l -> cpcallTest(l, shouldFail));
            CHECK(r == LUA_OK, "lua_cpcall(L, cpcallTest, &shouldFail) == LUA_OK", 2838, r + " " + Ctx.peek(L));
            CHECK(L.lua_status() == LUA_OK, "lua_status(L) == LUA_OK", 2839, L.lua_status());

            L.lua_getglobal("cpcallvalue");
            CHECK(L.luaL_checkinteger(-1) == 123, "luaL_checkinteger(L, -1) == 123", 2842);
            L.lua_pop(1);
        }

        {
            boolean shouldFail = true;
            int r = L.lua_cpcall(l -> cpcallTest(l, shouldFail));
            CHECK(r == LUA_ERRRUN, "lua_cpcall(L, cpcallTest, &shouldFail) == LUA_ERRRUN", 2849, r);
            REQUIRE(L.lua_isstring(-1), "lua_isstring(L, -1)", 2850);
            CHECK("Failed".equals(L.lua_tostring(-1)), "std::string(lua_tostring(L, -1)) == \"Failed\"", 2851, Ctx.peek(L));
            L.lua_pop(1);

            CHECK(L.lua_status() == LUA_OK, "lua_status(L) == LUA_OK", 2854, L.lua_status());
        }

        {
            boolean shouldFail = false;

            CHECK(L.lua_gettop() == 0, "lua_gettop(L) == 0", 2861, L.lua_gettop());

            L.luaL_checkstack(LUAI_MAXCSTACK - 1, "must succeed");

            for (int i = 0; i < LUAI_MAXCSTACK - 1; i++) L.lua_pushnumber(1.0);

            int r = L.lua_cpcall(l -> cpcallTest(l, shouldFail));
            CHECK(r == LUA_ERRRUN, "lua_cpcall(L, cpcallTest, &shouldFail) == LUA_ERRRUN", 2868, r);
            REQUIRE(L.lua_isstring(-1), "lua_isstring(L, -1)", 2869);
            CHECK("stack limit".equals(L.lua_tostring(-1)), "std::string(lua_tostring(L, -1)) == \"stack limit\"", 2870, Ctx.peek(L));
            L.lua_pop(1);

            CHECK(L.lua_status() == LUA_OK, "lua_status(L) == LUA_OK", 2873, L.lua_status());

            L.lua_pop(LUAI_MAXCSTACK - 1);
        }

        {
            LuaState L2 = L.lua_newthread();

            L2.lua_pushcclosurek(l -> {
                CHECK(l.lua_isyieldable() == 0, "lua_isyieldable(L) == 0", 2886);
                return 0;
            }, null, 0, null);
            L2.lua_call(0, 0);

            L2.lua_getfield(LUA_GLOBALSINDEX, "getnresults");
            L2.lua_pushinteger(1);
            int status = L2.lua_resume(null, 1);
            REQUIRE(status == LUA_OK, "status == LUA_OK", 2898, status);
            CHECK(L2.lua_gettop() == 1, "lua_gettop(L2) == 1", 2899, L2.lua_gettop());
            L2.lua_pop(1);

            L2.lua_pushcclosurek(l -> {
                CHECK(l.lua_isyieldable() == 0, "lua_isyieldable(L) == 0", 2906);
                return 0;
            }, null, 0, null);
            L2.lua_call(0, 0);

            L.lua_pop(1);
        }

        {
            LuaState L2 = L.lua_newthread();

            L2.lua_getfield(LUA_GLOBALSINDEX, "create_with_tm");
            L2.lua_pushnumber(42);
            L2.lua_pcall(1, 1, 0);

            L2.lua_getfield(LUA_GLOBALSINDEX, "create_with_tm");
            L2.lua_pushnumber(42);
            L2.lua_pcall(1, 1, 0);

            L2.lua_gc(LUA_GCCOLLECT, 0);

            L2.lua_gc(LUA_GCSTEP, 8);

            CHECK(L2.lua_equal(-1, -2), "lua_equal(L2, -1, -2) == 1", 2937);
            L2.lua_pop(2);

            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "getpi");
            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 3.1415926, "lua_tonumber(L, -1) == 3.1415926", 2947, L.lua_tonumber(-1));
            L.lua_pop(1);

            L.lua_getfield(LUA_GLOBALSINDEX, "getpi");

            L.lua_clonefunction(-1);
            L.lua_newtable();
            L.lua_pushnumber(42);
            L.lua_setfield(-2, "pi");
            L.lua_setfenv(-2);

            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 42, "lua_tonumber(L, -1) == 42", 2960, L.lua_tonumber(-1));
            L.lua_pop(1);

            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 3.1415926, "lua_tonumber(L, -1) == 3.1415926", 2965, L.lua_tonumber(-1));
            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "incuv");
            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 1, "lua_tonumber(L, -1) == 1", 2973, L.lua_tonumber(-1));
            L.lua_pop(1);

            L.lua_getfield(LUA_GLOBALSINDEX, "incuv");
            L.lua_clonefunction(-1);
            L.lua_clonefunction(-2);

            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 2, "lua_tonumber(L, -1) == 2", 2982, L.lua_tonumber(-1));
            L.lua_pop(1);

            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 3, "lua_tonumber(L, -1) == 3", 2986, L.lua_tonumber(-1));
            L.lua_pop(1);

            L.lua_call(0, 1);
            CHECK(L.lua_tonumber(-1) == 4, "lua_tonumber(L, -1) == 4", 2991, L.lua_tonumber(-1));
            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            int res = L.lua_pcall(0, 0, 0);
            CHECK(res == LUA_ERRMEM, "res == LUA_ERRMEM", 2999, res + " " + Ctx.peek(L));
            L.lua_pop(1);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "oops");
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            int res = L.lua_pcall(0, 1, -2);
            CHECK(res == LUA_ERRMEM, "res == LUA_ERRMEM", 3008, res);
            CHECK(L.lua_isstring(-1) && "oops".equals(L.lua_tostring(-1)), "(lua_isstring(L, -1) && strcmp(lua_tostring(L, -1), \"oops\") == 0)", 3009, Ctx.peek(L));
            L.lua_pop(2);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "error");
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            int res = L.lua_pcall(0, 1, -2);
            CHECK(res == LUA_ERRERR, "res == LUA_ERRERR", 3018, res);
            CHECK(L.lua_isstring(-1) && "error in error handling".equals(L.lua_tostring(-1)),
                "(lua_isstring(L, -1) && strcmp(lua_tostring(L, -1), \"error in error handling\") == 0)", 3019, Ctx.peek(L));
            L.lua_pop(2);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            int res = L.lua_pcall(0, 1, -2);
            CHECK(res == LUA_ERRMEM, "res == LUA_ERRMEM", 3028, res);
            CHECK(L.lua_isstring(-1) && "not enough memory".equals(L.lua_tostring(-1)),
                "(lua_isstring(L, -1) && strcmp(lua_tostring(L, -1), \"not enough memory\") == 0)", 3029, Ctx.peek(L));
            L.lua_pop(2);
        }

        {
            L.lua_getfield(LUA_GLOBALSINDEX, "largealloc");
            L.lua_getfield(LUA_GLOBALSINDEX, "error");
            int res = L.lua_pcall(0, 1, -2);
            CHECK(res == LUA_ERRERR, "res == LUA_ERRERR", 3038, res);
            CHECK(L.lua_isstring(-1) && "error in error handling".equals(L.lua_tostring(-1)),
                "(lua_isstring(L, -1) && strcmp(lua_tostring(L, -1), \"error in error handling\") == 0)", 3039, Ctx.peek(L));
            L.lua_pop(2);
        }

        CHECK(L.lua_gettop() == 0, "lua_gettop(L) == 0", 3043, L.lua_gettop());
    }

    static void apiEncode() {
        LuaState L = LuaState.luaL_newstate();

        {
            MissingApi.lua_setpointerencodekey(L, 111111, 222222, 333333, 444444);
            long a = MissingApi.lua_encodepointer(L, 0xc0ffee12L);

            MissingApi.lua_setpointerencodekey(L, 999999, 888888, 777777, 666666);
            long b = MissingApi.lua_encodepointer(L, 0xc0ffee12L);

            CHECK(a != 0xc0ffee12L, "a != 0xc0ffee12", 3274);
            CHECK(a != b, "a != b", 3275);
        }

        {
            MissingApi.lua_setpointerencodekey(L, 1, 0, 0, 0);
            CHECK(MissingApi.lua_encodepointer(L, 0xc0ffee12L) == 0xc0ffee12L, "lua_encodepointer(L, uintptr_t(0xc0ffee12)) == uintptr_t(0xc0ffee12)", 3281);

            MissingApi.lua_setpointerencodekey(L, 0, 1, 0, 0);
            CHECK(MissingApi.lua_encodepointer(L, 0xc0ffee12L) == 0xc0ffee12L, "lua_encodepointer(L, uintptr_t(0xc0ffee12)) == uintptr_t(0xc0ffee12)", 3284);
        }

        {
            MissingApi.lua_setpointerencodekey(L, 111111, 222222, 333333, 444444);
            long a = MissingApi.lua_encodepointer(L, 0xc0ffee12L);
            long b = MissingApi.lua_encodepointer(L, 0xc0ffee12L);
            CHECK(a == b, "a == b", 3292);
        }

        long[][] vector64 = {
            {111111L, 222222L, 333333L, 444444L, 0x00000000c0ffee12L, 0xc497c9f06c9901c3L},
            {999999L, 888888L, 777777L, 666666L, 0x0123456789abcdefL, 0xc7bb09966ae1c6d4L},
            {0x0706050403020100L, 0x0f0e0d0c0b0a0908L, 0x1716151413121110L, 0x1f1e1d1c1b1a1918L, 0xfedcba9876543210L, 0xd6729ee7b7c47d59L},
            {0L, 0L, 0L, 0L, 0xffffffffffffffffL, 0xcd819a7f2506d0f7L},
        };

        for (long[] vector : vector64) {
            MissingApi.lua_setpointerencodekey(L, vector[0], vector[1], vector[2], vector[3]);
            long got = MissingApi.lua_encodepointer(L, vector[4]);
            CHECK(got == vector[5], "lua_encodepointer(L, uintptr_t(vector.input)) == uintptr_t(vector.expected)", 3320, Long.toHexString(got));
        }
    }

    record ExceptionResult(boolean exceptionGenerated, String description) {}

    static String exceptionWhat(LuaState L, int status) {
        if (status == LUA_ERRRUN) {
            String str = L.lua_tostring(-1);
            if (str != null) return str;
        }

        return switch (status) {
            case LUA_ERRRUN -> "lua_exception: runtime error";
            case LUA_ERRSYNTAX -> "lua_exception: syntax error";
            case LUA_ERRMEM -> "lua_exception: " + LUA_MEMERRMSG;
            case LUA_ERRERR -> "lua_exception: " + LUA_ERRERRMSG;
            default -> "lua_exception: unexpected exception status";
        };
    }

    static ExceptionResult captureException(LuaState L, String functionToRun) {
        LuaState threadState = null;
        try {
            threadState = L.lua_newthread();
            threadState.lua_getfield(LUA_GLOBALSINDEX, functionToRun);
            CHECK(threadState.lua_isLfunction(-1), "lua_isLfunction(threadState, -1)", 3360, functionToRun);
            threadState.lua_call(0, 0);
        } catch (LuaException e) {
            String what = exceptionWhat(threadState, e.status);
            CHECK(what != null, "e.what() != nullptr", 3365);
            return new ExceptionResult(true, what);
        } catch (com.roblocraft.luau.vm.LuaHostException e) {
            CHECK(e.getMessage() != null, "e.what() != nullptr", 3365);
            return new ExceptionResult(true, e.getMessage());
        }
        return new ExceptionResult(false, "");
    }

    static void exceptionObject() throws Throwable {
        LuaState L = runConformance("exceptions.luau", null, null, newLimitedReallocState(), null);

        {
            ExceptionResult result = captureException(L, "infinite_recursion_error");
            CHECK(result.exceptionGenerated(), "result.exceptionGenerated", 3376);
        }

        {
            ExceptionResult result = captureException(L, "empty_function");
            CHECK(!result.exceptionGenerated(), "CHECK_FALSE(result.exceptionGenerated)", 3381, result.description());
        }

        {
            ExceptionResult result = captureException(L, "pass_number_to_error");
            CHECK(result.exceptionGenerated(), "result.exceptionGenerated", 3386);
            CHECK(result.description().endsWith("42"), "endsWith(result.description, \"42\")", 3387, result.description());
        }

        {
            ExceptionResult result = captureException(L, "pass_string_to_error");
            CHECK(result.exceptionGenerated(), "result.exceptionGenerated", 3392);
            CHECK(result.description().endsWith("string argument"), "endsWith(result.description, \"string argument\")", 3393, result.description());
        }

        {
            ExceptionResult result = captureException(L, "pass_table_to_error");
            CHECK(result.exceptionGenerated(), "result.exceptionGenerated", 3398);
        }

        {
            ExceptionResult result = captureException(L, "large_allocation_error");
            CHECK(result.exceptionGenerated(), "result.exceptionGenerated", 3403);
        }
    }

    static LuaDebug getFirstLuauFrameDebugInfo(LuaState L) {
        LuaDebug ar = new LuaDebug();
        for (int i = 0; L.lua_getinfo(i, "sl", ar) != 0; i++) {
            if ("Lua".equals(ar.what)) return ar;
            ar = new LuaDebug();
        }
        return null;
    }

    static void tagMethodError() throws Throwable {
        Ctx c = Ctx.cur();
        for (boolean doLuaBreak : new boolean[] {false, true}) {
            c.subcase("doLuaBreak=" + doLuaBreak, () -> {
                int[] expectedHits = {37, 54, 73};

                int[] index = {0};
                boolean luaBreak = doLuaBreak;

                runConformance("tmerror.luau", L -> {
                    LuaCallbacks cb = MissingApi.lua_callbacks(L);

                    cb.debugprotectederror = l -> {
                        LuaDebug ar = getFirstLuauFrameDebugInfo(l);

                        CHECK(l.lua_isyieldable() != 0, "lua_isyieldable(L)", 3464);
                        REQUIRE(ar != null, "ar.has_value()", 3465);
                        REQUIRE(index[0] < expectedHits.length, "index < int(std::size(expectedHits))", 3466, index[0]);
                        CHECK(ar.currentline == expectedHits[index[0]++], "ar->currentline == expectedHits[index++]", 3467, ar.currentline);

                        if (luaBreak) l.lua_break();
                    };
                }, L -> true, null, null);

                CHECK(index[0] == expectedHits.length, "index == std::size(expectedHits)", 3482, index[0]);
            });
        }
    }

    static void interrupt() throws Throwable {
        CompileOptions copts = defaultOptions();
        copts.optimizationLevel = 1;

        int[] index = {0};

        LuaState L = runConformance("interrupt.luau", null, null, null, copts);

        final int[] expectedhits = {11, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 8, 20, 15, 15, 15, 15, 18, 25, 23, 26};

        MissingApi.lua_callbacks(L).interrupt = (l, gc) -> {
            if (gc >= 0) return;

            CHECK(index[0] < expectedhits.length, "index < int(std::size(expectedhits))", 3830, index[0]);

            LuaDebug ar = new LuaDebug();
            l.lua_getinfo(0, "l", ar);

            CHECK(index[0] < expectedhits.length && ar.currentline == expectedhits[index[0]], "ar.currentline == expectedhits[index]", 3835,
                "index " + index[0] + " line " + ar.currentline);

            index[0]++;

            if (index[0] == 4) l.lua_yield(0);
        };

        {
            LuaState T = L.lua_newthread();

            T.lua_getglobal("test");

            index[0] = 0;
            int status = T.lua_resume(null, 0);
            CHECK(status == LUA_YIELD, "status == LUA_YIELD", 3851, status + " " + Ctx.peek(T));
            CHECK(index[0] == 4, "index == 4", 3852, index[0]);

            status = T.lua_resume(null, 0);
            CHECK(status == LUA_OK, "status == LUA_OK", 3855, status + " " + Ctx.peek(T));
            CHECK(index[0] == expectedhits.length, "index == int(std::size(expectedhits))", 3856, index[0]);

            L.lua_pop(1);
        }

        MissingApi.lua_callbacks(L).interrupt = (l, gc) -> {
            if (gc >= 0) return;

            CHECK(index[0] < 11, "index < 11", 3868, index[0]);
            if (++index[0] == 11) l.lua_yield(0);
        };

        for (int test = 1; test <= 10; ++test) {
            LuaState T = L.lua_newthread();

            String name = "infloop" + test;
            T.lua_getglobal(name);

            index[0] = 0;
            int status = T.lua_resume(null, 0);
            CHECK(status == LUA_YIELD, "status == LUA_YIELD", 3882, name + ": " + status + " " + Ctx.peek(T));
            CHECK(index[0] == 11, "index == 11", 3883, name + ": " + index[0]);

            L.lua_pop(1);
        }

        MissingApi.lua_callbacks(L).interrupt = (l, gc) -> {
            if (gc >= 0) return;

            index[0]++;

            if (index[0] >= 1000) l.luaL_error("timeout");
        };

        for (int test = 1; test <= 7; ++test) {
            LuaState T = L.lua_newthread();

            String name = "hang" + test;
            T.lua_getglobal(name);

            index[0] = 0;
            int status = T.lua_resume(null, 0);
            CHECK(status == LUA_ERRRUN, "status == LUA_ERRRUN", 3909, name + ": " + status);
            String msg = T.lua_tostring(-1);
            CHECK(msg != null && msg.contains("timeout"), "strstr(luaL_checkstring(T, -1), \"timeout\") != nullptr", 3910, name + ": " + msg);

            L.lua_pop(1);
        }

        MissingApi.lua_callbacks(L).interrupt = (l, gc) -> {
            if (gc >= 0) return;

            index[0]++;

            if (index[0] == 1000) {
                index[0] = 0;
                l.luaL_error("timeout");
            }
        };

        {
            LuaState T = L.lua_newthread();

            T.lua_getglobal("hangpcall");

            index[0] = 0;
            int status = T.lua_resume(null, 0);
            CHECK(status == LUA_OK, "status == LUA_OK", 3936, status + " " + Ctx.peek(T));

            L.lua_pop(1);
        }
    }

    static void putIntLE(byte[] b, int v) {
        b[0] = (byte) v;
        b[1] = (byte) (v >>> 8);
        b[2] = (byte) (v >>> 16);
        b[3] = (byte) (v >>> 24);
    }

    static int getIntLE(byte[] b) {
        return (b[0] & 0xff) | (b[1] & 0xff) << 8 | (b[2] & 0xff) << 16 | (b[3] & 0xff) << 24;
    }

    static void userdataApi() {
        int[] dtorhits = {0};

        LuaState L = LuaState.luaL_newstate();

        MissingApi.UserdataDtor dtor = (l, data) -> dtorhits[0] += data instanceof int[] ia ? ia[0] : getIntLE((byte[]) data);
        boolean dtorIsNull = MissingApi.lua_getuserdatadtor(L, 42) == null;
        CHECK(dtorIsNull, "dtorIsNull", 3957);
        MissingApi.lua_setuserdatadtor(L, 42, dtor);
        boolean dtorIsSet = MissingApi.lua_getuserdatadtor(L, 42) == dtor;
        CHECK(dtorIsSet, "dtorIsSet", 3960);

        Object lud = new int[1];
        L.lua_pushlightuserdata(lud);

        CHECK(L.lua_tolightuserdata(-1) == lud, "lua_tolightuserdata(L, -1) == &lud", 3966);
        CHECK(L.lua_touserdata(-1) == lud, "lua_touserdata(L, -1) == &lud", 3967);
        CHECK(L.lua_topointer(-1) == lud, "lua_topointer(L, -1) == &lud", 3968);

        int[] ud1 = new int[1];
        L.lua_newuserdata(ud1);
        ud1[0] = 42;

        CHECK(L.lua_tolightuserdata(-1) == null, "lua_tolightuserdata(L, -1) == nullptr", 3974);
        CHECK(L.lua_touserdata(-1) == ud1, "lua_touserdata(L, -1) == ud1", 3975);
        CHECK(L.lua_topointer(-1) == ud1, "lua_topointer(L, -1) == ud1", 3976);

        int[] ud2 = new int[1];
        L.lua_newuserdatatagged(ud2, 42);
        ud2[0] = -4;

        CHECK(L.lua_touserdatatagged(-1, 42) == ud2, "lua_touserdatatagged(L, -1, 42) == ud2", 3982);
        CHECK(L.lua_touserdatatagged(-1, 41) == null, "lua_touserdatatagged(L, -1, 41) == nullptr", 3983);
        CHECK(L.lua_userdatatag(-1) == 42, "lua_userdatatag(L, -1) == 42", 3984);

        L.lua_setuserdatatag(-1, 43);
        CHECK(L.lua_userdatatag(-1) == 43, "lua_userdatatag(L, -1) == 43", 3987);
        L.lua_setuserdatatag(-1, 42);

        Object ud3 = MissingApi.lua_newuserdatadtor(L, 4, (l, data) -> dtorhits[0] += getIntLE((byte[]) data));

        Object ud4 = MissingApi.lua_newuserdatadtor(L, 1, (l, data) -> dtorhits[0] += ((byte[]) data)[0]);

        putIntLE((byte[]) ud3, 43);
        ((byte[]) ud4)[0] = 3;

        L.luaL_newmetatable("udata1");
        L.luaL_newmetatable("udata2");

        Object ud5 = new byte[0];
        L.lua_newuserdata(ud5);
        L.lua_getfield(LUA_REGISTRYINDEX, "udata1");
        L.lua_setmetatable(-2);

        Object ud6 = new byte[0];
        L.lua_newuserdata(ud6);
        L.lua_getfield(LUA_REGISTRYINDEX, "udata2");
        L.lua_setmetatable(-2);

        CHECK(L.luaL_checkudata(-2, "udata1") == ud5, "luaL_checkudata(L, -2, \"udata1\") == ud5", 4024);
        CHECK(L.luaL_checkudata(-1, "udata2") == ud6, "luaL_checkudata(L, -1, \"udata2\") == ud6", 4025);

        L.luaL_newmetatable("udata3");
        L.lua_pushvalue(-1);
        L.lua_setuserdatametatable(50);

        L.luaL_newmetatable("udata4");
        L.lua_pushvalue(-1);
        L.lua_setuserdatametatable(51);

        Object ud7 = new byte[16];
        L.lua_newuserdatatagged(ud7, 50);
        L.lua_getuserdatametatable(50);
        L.lua_setmetatable(-2);

        Object ud8 = new byte[16];
        L.lua_newuserdatataggedwithmetatable(ud8, 51);

        CHECK(L.luaL_checkudata(-2, "udata3") == ud7, "luaL_checkudata(L, -2, \"udata3\") == ud7", 4042);
        CHECK(L.luaL_checkudata(-1, "udata4") == ud8, "luaL_checkudata(L, -1, \"udata4\") == ud8", 4043);

        MissingApi.lua_close(L);

        CHECK(dtorhits[0] == 42, "dtorhits == 42", 4047, dtorhits[0]);
    }

    static void weakRefFullChain() {
        boolean[] nativeObjectMarked = {false};
        int[] callbackRef = {LUA_REFNIL};
        int[] marksRequested = {0};
        int[] marksPerformed = {0};

        LuaState L = LuaState.luaL_newstate();
        L.lua_setthreaddata(callbackRef);

        MissingApi.lua_setuserdatamark(L, 42, (l, data) -> nativeObjectMarked[0] = true);

        MissingApi.lua_setembeddergc(L, (l, markref) -> {
            if (markref == null) {
                nativeObjectMarked[0] = false;
                marksRequested[0] = 0;
                marksPerformed[0] = 0;
            } else {
                marksRequested[0]++;
                if (nativeObjectMarked[0]) {
                    marksPerformed[0]++;
                    markref.call(l, callbackRef[0]);
                }
            }
        });

        L.lua_newuserdatatagged(new int[1], 42);
        int udRef = L.lua_ref(-1);
        L.lua_pop(1);

        L.lua_newtable();
        callbackRef[0] = MissingApi.lua_weakref(L, -1);
        Object tablePtr = L.lua_topointer(-1);
        L.lua_pop(1);

        L.lua_gc(LUA_GCCOLLECT, 0);
        REQUIRE(MissingApi.lua_getweakref(L, callbackRef[0]) == LUA_TTABLE, "lua_getweakref(L, state.callbackRef) == LUA_TTABLE", 4216);
        CHECK(L.lua_topointer(-1) == tablePtr, "lua_topointer(L, -1) == tablePtr", 4217);
        L.lua_pop(1);
        CHECK(marksRequested[0] == 2, "state.marksRequested == 2", 4219, marksRequested[0]);
        CHECK(marksPerformed[0] == 2, "state.marksPerformed == 2", 4220, marksPerformed[0]);

        L.lua_unref(udRef);
        L.lua_gc(LUA_GCCOLLECT, 0);
        REQUIRE(MissingApi.lua_getweakref(L, callbackRef[0]) == LUA_TNIL, "lua_getweakref(L, state.callbackRef) == LUA_TNIL", 4225);
        L.lua_pop(1);
        CHECK(marksRequested[0] == 1, "state.marksRequested == 1", 4227, marksRequested[0]);
        CHECK(marksPerformed[0] == 0, "state.marksPerformed == 0", 4228, marksPerformed[0]);
    }

    static void lightuserdataApi() {
        LuaState L = LuaState.luaL_newstate();

        Object value = Long.valueOf(0x12345678L);

        L.lua_pushlightuserdatatagged(value, 1);
        CHECK(L.lua_lightuserdatatag(-1) == 1, "lua_lightuserdatatag(L, -1) == 1", 4279);
        CHECK(MissingApi.lua_tolightuserdatatagged(L, -1, 0) == null, "lua_tolightuserdatatagged(L, -1, 0) == nullptr", 4280);
        CHECK(Objects.equals(MissingApi.lua_tolightuserdatatagged(L, -1, 1), value), "lua_tolightuserdatatagged(L, -1, 1) == value", 4281);

        L.lua_setlightuserdataname(1, "id");
        CHECK(L.lua_getlightuserdataname(0) == null, "!lua_getlightuserdataname(L, 0)", 4284);
        CHECK("id".equals(L.lua_getlightuserdataname(1)), "strcmp(lua_getlightuserdataname(L, 1), \"id\") == 0", 4285);
        CHECK("id".equals(L.luaL_typename(-1)), "strcmp(luaL_typename(L, -1), \"id\") == 0", 4286, L.luaL_typename(-1));
        L.lua_pop(1);

        L.lua_pushlightuserdatatagged(value, 0);
        L.lua_pushlightuserdatatagged(value, 1);
        CHECK(!L.lua_rawequal(-1, -2), "lua_rawequal(L, -1, -2) == 0", 4291);
        L.lua_pop(2);

        L.lua_newtable();

        L.lua_pushlightuserdatatagged(value, 2);
        L.lua_pushinteger(20);
        L.lua_settable(-3);
        L.lua_pushlightuserdatatagged(value, 3);
        L.lua_pushinteger(30);
        L.lua_settable(-3);

        L.lua_pushlightuserdatatagged(value, 2);
        L.lua_gettable(-2);
        L.lua_pushinteger(20);
        CHECK(L.lua_rawequal(-1, -2), "lua_rawequal(L, -1, -2) == 1", 4307);
        L.lua_pop(2);

        L.lua_pushlightuserdatatagged(value, 3);
        L.lua_gettable(-2);
        L.lua_pushinteger(30);
        CHECK(L.lua_rawequal(-1, -2), "lua_rawequal(L, -1, -2) == 1", 4313);
        L.lua_pop(2);

        L.lua_pop(1);

        L.lua_pushlightuserdata(value);
        CHECK("userdata".equals(L.luaL_typename(-1)), "strcmp(luaL_typename(L, -1), \"userdata\") == 0", 4320, L.luaL_typename(-1));

        L.lua_createtable(0, 1);
        L.lua_pushstring("luserdata");
        L.lua_setfield(-2, "__type");
        L.lua_setmetatable(-2);

        CHECK("luserdata".equals(L.luaL_typename(-1)), "strcmp(luaL_typename(L, -1), \"luserdata\") == 0", 4327, L.luaL_typename(-1));
        L.lua_pop(1);
    }
}
