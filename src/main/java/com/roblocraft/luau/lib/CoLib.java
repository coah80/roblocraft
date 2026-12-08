package com.roblocraft.luau.lib;

import static com.roblocraft.luau.vm.Lua.*;

import com.roblocraft.luau.vm.FFlag;
import com.roblocraft.luau.vm.LDo;
import com.roblocraft.luau.vm.LVM;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;

public final class CoLib {
    private CoLib() {}

    private static final int CO_STATUS_ERROR = -1;
    private static final int CO_STATUS_BREAK = -2;

    private static final String[] statnames = {"running", "suspended", "normal", "dead", "dead"};

    private static int costatus(LuaState L) {
        LuaState co = L.lua_tothread(1);
        L.luaL_argexpected(co != null, 1, "thread");
        L.lua_pushstring(statnames[L.lua_costatus(co)]);
        return 1;
    }

    private static int interruptThread(LuaState L, LuaState co) {
        if (L.global.cb.debuginterrupt != null) LVM.luau_callhook(L, L.global.cb.debuginterrupt, co);

        return L.lua_break();
    }

    private static int auxresumefinisherror(LuaState L, LuaState co, boolean wrap) {
        if (wrap) {
            if (L.lua_isstring(-1)) {
                L.luaL_where(1);
                L.lua_insert(-2);
                L.lua_concat(2);
            }
            L.lua_error();
            return 0;
        } else {
            L.lua_pushboolean(false);
            L.lua_insert(-2);
            return 2;
        }
    }

    private static int auxresumefinishsuccess(LuaState L, LuaState co, boolean wrap) {
        int nres = co.top - co.base;

        if (nres + 1 > LUA_MINSTACK && L.lua_checkstack(nres + 1) == 0) L.luaL_error("too many results to resume");

        if (!wrap) L.lua_pushboolean(true);

        if (nres != 0) {
            int totop = L.top;
            int fromtop = co.top - nres;

            for (int i = 0; i < nres; i++) L.stack[totop + i] = co.stack[fromtop + i];

            co.top = fromtop;
            L.top = totop + nres;
        }

        return nres + (wrap ? 0 : 1);
    }

    private static int auxresumefinish(LuaState L, LuaState co, int status, boolean wrap) {
        if (status == LUA_YIELD) return auxresumefinishsuccess(L, co, wrap);

        if (status == LUA_BREAK) return interruptThread(L, co);

        if (status == co.status && co.finalizers != null) {
            if (wrap) L.luaL_error("cannot run finalizers from a wrapped coroutine");

            LDo.luaD_preparefinalize(L, co);
            return LDo.luaD_runfinalizers(L, false, true);
        }

        if (status == LUA_OK) return auxresumefinishsuccess(L, co, wrap);

        co.lua_xmove(L, 1);
        return auxresumefinisherror(L, co, wrap);
    }

    private static int auxresume(LuaState L, LuaState co, int narg, boolean wrap) {
        if (co.status != LUA_YIELD) {
            int status = L.lua_costatus(co);
            if (status != LUA_COSUS) {
                L.lua_pushfstring("cannot resume %s coroutine", statnames[status]);

                if (FFlag.DebugLuauCoroutineFinally) return auxresumefinisherror(L, co, wrap);
                else return CO_STATUS_ERROR;
            }
        }

        if (narg != 0) {
            if (co.lua_checkstack(narg) == 0) L.luaL_error("too many arguments to resume");
            L.lua_xmove(co, narg);
        } else {
            if ((co.top - co.base) > LUAI_MAXCSTACK) L.luaL_error("too many arguments to resume");
        }

        co.singlestep = L.singlestep;

        int status = co.lua_resume(L, narg);

        if (FFlag.DebugLuauCoroutineFinally) {
            return auxresumefinish(L, co, status, wrap);
        } else {
            if (status == 0 || status == LUA_YIELD) {
                int nres = co.top - co.base;
                if (nres != 0) {
                    if (nres + 1 > LUA_MINSTACK && L.lua_checkstack(nres + 1) == 0) L.luaL_error("too many results to resume");
                    co.lua_xmove(L, nres);
                }
                return nres;
            } else if (status == LUA_BREAK) {
                return CO_STATUS_BREAK;
            } else {
                co.lua_xmove(L, 1);
                return CO_STATUS_ERROR;
            }
        }
    }

    private static int auxresumecont(LuaState L, LuaState co) {
        if (co.status == 0 || co.status == LUA_YIELD) {
            int nres = co.top - co.base;
            if (L.lua_checkstack(nres + 1) == 0) L.luaL_error("too many results to resume");
            co.lua_xmove(L, nres);
            return nres;
        } else {
            L.lua_rawcheckstack(2);
            co.lua_xmove(L, 1);
            return CO_STATUS_ERROR;
        }
    }

    private static int coresumefinish(LuaState L, int r) {
        if (r < 0) {
            L.lua_pushboolean(false);
            L.lua_insert(-2);
            return 2;
        } else {
            L.lua_pushboolean(true);
            L.lua_insert(-(r + 1));
            return r + 1;
        }
    }

    private static int coresumey(LuaState L) {
        LuaState co = L.lua_tothread(1);
        L.luaL_argexpected(co != null, 1, "thread");
        int narg = (L.top - L.base) - 1;

        if (FFlag.DebugLuauCoroutineFinally) {
            return auxresume(L, co, narg, false);
        } else {
            int r = auxresume(L, co, narg, false);

            if (r == CO_STATUS_BREAK) return interruptThread(L, co);

            return coresumefinish(L, r);
        }
    }

    private static int coresumecont(LuaState L, int status) {
        if (FFlag.DebugLuauCoroutineFinally) {
            if (status != LUA_OK) {
                L.lua_pushboolean(false);
                L.lua_insert(-2);
                return 2;
            }

            LuaState co = L.lua_tothread(1);
            L.luaL_argexpected(co != null, 1, "thread");

            if (L.lua_gettop() == 1) return auxresumefinish(L, co, co.status, false);

            return LDo.luaD_runfinalizers(L, false, true);
        } else {
            LuaState co = L.lua_tothread(1);
            L.luaL_argexpected(co != null, 1, "thread");

            if (co.status == LUA_BREAK) return interruptThread(L, co);

            int r = auxresumecont(L, co);

            return coresumefinish(L, r);
        }
    }

    private static int auxwrapfinish(LuaState L, int r) {
        if (r < 0) {
            if (L.lua_isstring(-1)) {
                L.luaL_where(1);
                L.lua_insert(-2);
                L.lua_concat(2);
            }
            L.lua_error();
        }
        return r;
    }

    private static int auxwrapy(LuaState L) {
        LuaState co = L.lua_tothread(lua_upvalueindex(1));
        int narg = L.top - L.base;

        if (FFlag.DebugLuauCoroutineFinally) {
            return auxresume(L, co, narg, true);
        } else {
            int r = auxresume(L, co, narg, true);

            if (r == CO_STATUS_BREAK) return interruptThread(L, co);

            return auxwrapfinish(L, r);
        }
    }

    private static int auxwrapcont(LuaState L, int status) {
        LuaState co = L.lua_tothread(lua_upvalueindex(1));

        if (FFlag.DebugLuauCoroutineFinally) {
            return auxresumefinish(L, co, co.status, true);
        } else {
            if (co.status == LUA_BREAK) return interruptThread(L, co);

            int r = auxresumecont(L, co);

            return auxwrapfinish(L, r);
        }
    }

    private static int cocreate(LuaState L) {
        L.luaL_checktype(1, LUA_TFUNCTION);
        LuaState NL = L.lua_newthread();
        L.lua_xpush(NL, 1);
        return 1;
    }

    private static int cowrap(LuaState L) {
        cocreate(L);

        L.lua_pushcclosurek(CoLib::auxwrapy, null, 1, CoLib::auxwrapcont);
        return 1;
    }

    private static int coyield(LuaState L) {
        int nres = L.top - L.base;
        return L.lua_yield(nres);
    }

    private static int corunning(LuaState L) {
        if (L.lua_pushthread() != 0) L.lua_pushnil();
        return 1;
    }

    private static int coyieldable(LuaState L) {
        L.lua_pushboolean(L.lua_isyieldable() != 0);
        return 1;
    }

    private static int coclose(LuaState L) {
        LuaState co = L.lua_tothread(1);
        L.luaL_argexpected(co != null, 1, "thread");

        int status = L.lua_costatus(co);
        if (status != LUA_COFIN && status != LUA_COERR && status != LUA_COSUS) L.luaL_error("cannot close %s coroutine", statnames[status]);

        if (co.status == LUA_OK || co.status == LUA_YIELD) {
            L.lua_pushboolean(true);
            co.lua_resetthread();
            return 1;
        } else {
            L.lua_pushboolean(false);

            if (co.status == LUA_ERRMEM) L.lua_pushstring(LUA_MEMERRMSG);
            else if (co.status == LUA_ERRERR) L.lua_pushstring(LUA_ERRERRMSG);
            else if (co.lua_gettop() != 0) co.lua_xmove(L, 1);

            co.lua_resetthread();
            return 2;
        }
    }

    private static int coclosey(LuaState L) {
        LuaState co = L.lua_tothread(1);
        L.luaL_argexpected(co != null, 1, "thread");

        int status = L.lua_costatus(co);
        if (status != LUA_COFIN && status != LUA_COERR && status != LUA_COSUS) L.luaL_error("cannot close %s coroutine", statnames[status]);

        if (co.status == LUA_OK || co.status == LUA_YIELD) {
            if (co.finalizers != null) {
                LDo.luaD_preparefinalizestate(L, co, true);
                co.lua_resetthread();
                return LDo.luaD_runfinalizers(L, true, true);
            }

            L.lua_pushboolean(true);
            co.lua_resetthread();
            return 1;
        } else {
            L.lua_pushboolean(false);

            if (co.status == LUA_ERRMEM) L.lua_pushstring(LUA_MEMERRMSG);
            else if (co.status == LUA_ERRERR) L.lua_pushstring(LUA_ERRERRMSG);
            else if (co.lua_gettop() != 0) co.lua_xmove(L, 1);

            co.lua_resetthread();
            return 2;
        }
    }

    private static int coclosecont(LuaState L, int status) {
        if (status != LUA_OK) {
            L.lua_pushboolean(false);
            L.lua_insert(-2);
            return 2;
        }

        return LDo.luaD_runfinalizers(L, true, true);
    }

    private static int cofinally(LuaState L) {
        LuaState co = L.lua_tothread(1);
        L.luaL_argexpected(co != null, 1, "thread");

        if (L.lua_isnoneornil(2)) L.luaL_error("missing argument #%d", 2);

        L.lua_addfinalizer(co, 2);
        return 0;
    }

    private static final LuaReg[] co_funcs_DEPRECATED = {
        new LuaReg("create", CoLib::cocreate),
        new LuaReg("running", CoLib::corunning),
        new LuaReg("status", CoLib::costatus),
        new LuaReg("wrap", CoLib::cowrap),
        new LuaReg("yield", CoLib::coyield),
        new LuaReg("isyieldable", CoLib::coyieldable),
        new LuaReg("close", CoLib::coclose),
    };

    private static final LuaReg[] co_funcs = {
        new LuaReg("create", CoLib::cocreate),
        new LuaReg("running", CoLib::corunning),
        new LuaReg("status", CoLib::costatus),
        new LuaReg("wrap", CoLib::cowrap),
        new LuaReg("yield", CoLib::coyield),
        new LuaReg("isyieldable", CoLib::coyieldable),
        new LuaReg("finally", CoLib::cofinally),
    };

    public static int luaopen_coroutine(LuaState L) {
        if (FFlag.DebugLuauCoroutineFinally) L.luaL_register("coroutine", co_funcs);
        else L.luaL_register("coroutine", co_funcs_DEPRECATED);

        L.lua_pushcclosurek(CoLib::coresumey, "resume", 0, CoLib::coresumecont);
        L.lua_setfield(-2, "resume");

        if (FFlag.DebugLuauCoroutineFinally) {
            L.lua_pushcclosurek(CoLib::coclosey, "close", 0, CoLib::coclosecont);
            L.lua_setfield(-2, "close");
        }

        return 1;
    }
}
