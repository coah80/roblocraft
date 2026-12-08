package com.roblocraft.luau.vm;

import java.util.Arrays;

public final class LDo {
    private LDo() {}

    static final boolean DEBUG_EXCEPTIONS = Boolean.getBoolean("luau.debugExceptions");

    public interface Pfunc {
        void run(LuaState L);
    }

    public static int rawrunprotected(LuaState L, Pfunc f) {
        try {
            f.run(L);
            return Lua.LUA_OK;
        } catch (LuaException e) {
            return e.status;
        } catch (StackOverflowError e) {
            try {
                LDebug.luaG_pusherror(L, "stack overflow (native)");
                return Lua.LUA_ERRRUN;
            } catch (RuntimeException e2) {
                return Lua.LUA_ERRMEM;
            }
        } catch (OutOfMemoryError e) {
            return Lua.LUA_ERRMEM;
        } catch (LuaHostException e) {
            try {
                LDebug.luaG_pusherror(L, e.getMessage());
                return Lua.LUA_ERRRUN;
            } catch (RuntimeException e2) {
                return Lua.LUA_ERRMEM;
            }
        } catch (RuntimeException e) {
            if (DEBUG_EXCEPTIONS) e.printStackTrace();
            try {
                String msg = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
                LDebug.luaG_pusherror(L, "internal error: " + msg);
                return Lua.LUA_ERRRUN;
            } catch (RuntimeException e2) {
                return Lua.LUA_ERRMEM;
            }
        }
    }

    public static void luaD_throw(LuaState L, int errcode) {
        throw new LuaException(errcode);
    }

    public static int getgrownstacksize(LuaState L, int n) {
        return n <= L.stacksize ? 2 * L.stacksize : L.stacksize + n;
    }

    public static boolean stacklimitreached(LuaState L, int n) {
        return L.stack_last - L.top <= n;
    }

    public static void luaD_checkstackfornewci(LuaState L, int n) {
        if (stacklimitreached(L, n)) luaD_reallocstack(L, getgrownstacksize(L, n), true);
    }

    public static void luaD_checkstack(LuaState L, int n) {
        if (stacklimitreached(L, n)) luaD_growstack(L, n);
    }

    public static void incr_top(LuaState L) {
        luaD_checkstack(L, 1);
        L.top++;
    }

    public static void expandstacklimit(LuaState L, int p) {
        CallInfo c = L.base_ci[L.ci];
        if (c.top < p) c.top = p;
    }

    public static CallInfo incr_ci(LuaState L) {
        if (L.ci == L.size_ci - 1) luaD_growCI(L);
        else L.ci++;
        return L.base_ci[L.ci];
    }

    public static void luaD_reallocstack(LuaState L, int newsize, boolean fornewci) {
        if (newsize > LuaState.MAX_STACK_SIZE) {
            if (fornewci) {
                int cip = L.ci - 1;
                L.ci = cip;
                L.base = L.base_ci[cip].base;
                L.top = L.base_ci[cip].top;
            }
            luaD_throw(L, Lua.LUA_ERRMEM);
        }
        int realsize = newsize + Lua.EXTRA_STACK;
        LMem.check(L, (long) LMem.SIZEOF_TVALUE * realsize);
        int oldsize = L.stacksize;
        L.stack = Arrays.copyOf(L.stack, realsize);
        L.stacksize = realsize;
        L.stack_last = newsize;
        if (realsize > oldsize) L.global.alloc(8L * (realsize - oldsize));
    }

    public static void luaD_reallocCI(LuaState L, int newsize) {
        LMem.check(L, LuaGC.SIZEOF_CALLINFO * newsize);
        CallInfo[] n = new CallInfo[newsize];
        int copy = Math.min(newsize, L.base_ci.length);
        System.arraycopy(L.base_ci, 0, n, 0, copy);
        for (int i = copy; i < newsize; i++) n[i] = new CallInfo();
        L.base_ci = n;
        L.size_ci = newsize;
    }

    public static void luaD_growstack(LuaState L, int n) {
        luaD_reallocstack(L, getgrownstacksize(L, n), false);
    }

    public static CallInfo luaD_growCI(LuaState L) {
        final int hardlimit = Lua.LUAI_MAXCALLS + (Lua.LUAI_MAXCALLS >> 3);
        if (L.size_ci >= hardlimit) luaD_throw(L, Lua.LUA_ERRERR);
        int request = L.size_ci * 2;
        luaD_reallocCI(L, L.size_ci >= Lua.LUAI_MAXCALLS ? hardlimit : Math.min(request, Lua.LUAI_MAXCALLS));
        if (L.size_ci > Lua.LUAI_MAXCALLS) LDebug.luaG_runerror(L, "stack overflow");
        return L.base_ci[++L.ci];
    }

    public static void luaD_checkCstack(LuaState L) {
        final int hardlimit = Lua.LUAI_MAXCCALLS + (Lua.LUAI_MAXCCALLS >> 3);
        if (L.nCcalls == Lua.LUAI_MAXCCALLS) LDebug.luaG_runerror(L, "C stack overflow");
        else if (L.nCcalls >= hardlimit) luaD_throw(L, Lua.LUA_ERRERR);
    }

    public static boolean isyielded(LuaState L) {
        return L.status == Lua.LUA_YIELD || L.status == Lua.LUA_BREAK || L.status == Lua.SCHEDULED_REENTRY;
    }

    private static void performcall(LuaState L, int func, int nresults, boolean preparereentry) {
        if (LVM.luau_precall(L, func, nresults) == Lua.PCRLUA) {
            L.base_ci[L.ci].flags |= Lua.LUA_CALLINFO_RETURN;
            boolean oldactive = L.isactive;
            L.isactive = true;
            if (preparereentry) {
                L.status = Lua.SCHEDULED_REENTRY;
            } else {
                int basecioffset = L.ci - 1;

                LVM.luau_execute(L);

                resume_continue(L, basecioffset);
            }
            if (!oldactive) L.isactive = false;
        }
    }

    public static boolean luaD_performcally(LuaState L, int func, int nresults) {
        if (++L.nCcalls >= Lua.LUAI_MAXCCALLS) luaD_checkCstack(L);
        L.baseCcalls++;
        L.base_ci[L.ci].flags |= Lua.LUA_CALLINFO_OPYIELD;

        performcall(L, func, nresults, false);

        if (L.status != Lua.LUA_OK) return true;

        L.base_ci[L.ci].flags &= ~Lua.LUA_CALLINFO_OPYIELD;

        L.baseCcalls--;
        L.nCcalls--;
        LuaGC.checkGC(L);
        return false;
    }

    public static void luaD_callint(LuaState L, int func, int nresults, boolean preparereentry) {
        if (++L.nCcalls >= Lua.LUAI_MAXCCALLS) luaD_checkCstack(L);

        boolean fromyieldableccall = false;

        if (L.ci != 0) {
            Closure ccl = (Closure) L.stack[L.base_ci[L.ci].func];
            if (ccl.isC && ccl.cont != null) {
                fromyieldableccall = true;
                L.baseCcalls++;
            }
        }

        int cioffset = L.ci;

        performcall(L, func, nresults, preparereentry);

        boolean yielded = isyielded(L);

        if (fromyieldableccall) {
            L.baseCcalls--;
            if (yielded) {
                CallInfo callerci = L.base_ci[cioffset];
                callerci.top = func + (nresults != Lua.LUA_MULTRET ? nresults : 0);
            }
        }

        if (nresults != Lua.LUA_MULTRET && !yielded) L.top = func + nresults;

        L.nCcalls--;
        LuaGC.checkGC(L);
    }

    public static void luaD_call(LuaState L, int func, int nresults) {
        luaD_callint(L, func, nresults, false);
    }

    public static void luaD_callny(LuaState L, int func, int nresults) {
        if (++L.nCcalls >= Lua.LUAI_MAXCCALLS) luaD_checkCstack(L);

        performcall(L, func, nresults, false);

        if (nresults != Lua.LUA_MULTRET) L.top = func + nresults;

        L.nCcalls--;
        LuaGC.checkGC(L);
    }

    public static void luaD_seterrorobj(LuaState L, int errcode, int oldtop) {
        switch (errcode) {
            case Lua.LUA_ERRMEM -> L.stack[oldtop] = Lua.LUA_MEMERRMSG;
            case Lua.LUA_ERRERR -> L.stack[oldtop] = Lua.LUA_ERRERRMSG;
            case Lua.LUA_ERRSYNTAX, Lua.LUA_ERRRUN -> L.stack[oldtop] = L.stack[L.top - 1];
            default -> {
            }
        }
        L.top = oldtop + 1;
    }

    public static void luaD_preparefinalizestate(LuaState L, LuaState co, boolean resulttrue) {
        L.stack[L.top] = co.finalizers;
        L.top++;
        L.stack[L.top] = (double) co.finalizers.getn();
        L.top++;
        L.stack[L.top] = resulttrue ? Boolean.TRUE : Boolean.FALSE;
        L.top++;

        co.finalizers = null;
    }

    public static void luaD_preparefinalize(LuaState L, LuaState co) {
        boolean resulttrue = co.status == Lua.LUA_OK;
        int nres = resulttrue ? co.top - co.base : 1;

        if (L.lua_checkstack(nres + 3) == 0) LDebug.luaG_runerror(L, "too many results to invoke finalizer");

        luaD_preparefinalizestate(L, co, resulttrue);
        co.lua_xmove(L, nres);
    }

    public static int luaD_runfinalizers(LuaState L, boolean toclose, boolean returnstatus) {
        int results = L.lua_gettop() - 4;
        int position = L.lua_tointeger(3);
        boolean status = L.lua_toboolean(4);

        if (position != 0) {
            if (L.lua_checkstack(results + 2) == 0) {
                L.lua_pushstring("too many results to invoke finalizer");
                L.lua_error();
            }

            L.lua_pushinteger(position - 1);
            L.lua_replace(3);

            L.lua_rawgeti(2, position);

            L.lua_pushstring(toclose ? "cancelled" : (status ? "finished" : "error"));

            for (int i = 0; i < results; i++) L.lua_pushvalue(5 + i);

            return L.lua_pcallyieldable(results + 1, 0, 0);
        }

        if (returnstatus) return results + 1;

        if (!status) L.lua_error();

        return results;
    }

    private static void resume_continue(LuaState L, int basecioffset) {
        while ((L.status == Lua.LUA_OK || L.status == Lua.SCHEDULED_REENTRY) && L.ci > basecioffset) {
            L.status = Lua.LUA_OK;

            CallInfo ci = L.base_ci[L.ci];
            Closure cl = (Closure) L.stack[ci.func];

            if (cl.isC) {
                if ((ci.flags & Lua.LUA_CALLINFO_PCALL) != 0) {
                    LVM.luau_pospcallsuccess(L);
                    continue;
                }

                ci.flags &= ~Lua.LUA_CALLINFO_HANDLE;

                int n = cl.cont.call(L, 0);

                if (L.status == Lua.LUA_BREAK || L.status == Lua.LUA_YIELD) break;

                if (L.status == Lua.SCHEDULED_REENTRY) continue;

                LVM.luau_poscall(L, L.top - n);
            } else {
                if ((ci.flags & Lua.LUA_CALLINFO_OPYIELD) != 0) LVM.luau_finishop(L);

                LVM.luau_execute(L);
            }
        }
    }

    private static void resume(LuaState L, int firstArg) {
        if (L.status == Lua.LUA_OK) {
            if (firstArg == L.base) LDebug.luaG_runerror(L, "cannot resume dead coroutine");

            int precallresult = LVM.luau_precall(L, firstArg - 1, Lua.LUA_MULTRET);

            if (L.status == Lua.SCHEDULED_REENTRY) {
                firstArg = L.base;
            } else {
                if (precallresult != Lua.PCRLUA) return;
                L.base_ci[L.ci].flags |= Lua.LUA_CALLINFO_RETURN;
            }
        }

        if (L.status != Lua.LUA_OK) {
            L.status = Lua.LUA_OK;

            Closure cl = (Closure) L.stack[L.base_ci[L.ci].func];

            if (cl.isC) {
                if (cl.cont == null) {
                    LVM.luau_poscall(L, firstArg);
                } else {
                    L.base = L.base_ci[L.ci].base;
                }
            } else {
                L.base = L.base_ci[L.ci].base;
            }
        }

        resume_continue(L, 0);
    }

    private static int resume_findhandler(LuaState L) {
        int ci = L.ci;
        while (ci > 0) {
            if ((L.base_ci[ci].flags & Lua.LUA_CALLINFO_HANDLE) != 0) return ci;
            ci--;
        }
        return -1;
    }

    private static void restore_stack_limit(LuaState L) {
        if (L.size_ci > Lua.LUAI_MAXCALLS) {
            int inuse = L.ci;
            if (inuse + 1 < Lua.LUAI_MAXCALLS) luaD_reallocCI(L, Lua.LUAI_MAXCALLS);
        }
    }

    private static void callerrfunc(LuaState L, int errfunc) {
        L.stack[L.top] = L.stack[L.top - 1];
        L.stack[L.top - 1] = L.stack[errfunc];
        incr_top(L);
        luaD_callny(L, L.top - 2, 1);
    }

    private static void resume_handle(LuaState L, int ciIdx) {
        CallInfo ci = L.base_ci[ciIdx];
        Closure cl = (Closure) L.stack[ci.func];

        ci.flags &= ~Lua.LUA_CALLINFO_HANDLE;

        int status = L.status;

        L.status = Lua.LUA_OK;

        if (status != Lua.LUA_ERRRUN) luaD_seterrorobj(L, status, L.top);

        if (ci.errfunc != 0) {
            int old_ci = ciIdx;

            final int ef = ci.base + (ci.errfunc - 1);
            int err = rawrunprotected(L, l -> callerrfunc(l, ef));

            if (err == 0) status = Lua.LUA_ERRRUN;
            else if (status == Lua.LUA_ERRMEM && err == Lua.LUA_ERRMEM) status = Lua.LUA_ERRMEM;
            else status = Lua.LUA_ERRERR;

            luaD_seterrorobj(L, status, L.top - 1);

            ci = L.base_ci[old_ci];
            ci.errfunc = 0;
        }

        L.nCcalls = L.baseCcalls;

        L.ci = ciIdx;

        LFunc.luaF_close(L, ci.base);

        L.base = ci.base;
        ci.top = L.top;

        restore_stack_limit(L);

        int n = cl.cont.call(L, status);

        if (L.status != Lua.LUA_OK) return;

        LVM.luau_poscall(L, L.top - n);

        resume_continue(L, 0);
    }

    private static int resume_error(LuaState L, String msg, int narg) {
        L.top -= narg;
        L.stack[L.top] = msg;
        incr_top(L);
        return Lua.LUA_ERRRUN;
    }

    private static int resume_start(LuaState L, LuaState from, int nargs) {
        if (L.status != Lua.LUA_YIELD && L.status != Lua.LUA_BREAK && (L.status != 0 || L.ci != 0))
            return resume_error(L, "cannot resume non-suspended coroutine", nargs);

        L.nCcalls = from != null ? from.nCcalls : 0;
        if (L.nCcalls >= Lua.LUAI_MAXCCALLS) return resume_error(L, "C stack overflow", nargs);

        L.baseCcalls = ++L.nCcalls;
        L.isactive = true;

        return Lua.LUA_OK;
    }

    private static int resume_finish(LuaState L, int status, int oldnCcalls) {
        int ch;
        while (status != Lua.LUA_OK && (ch = resume_findhandler(L)) >= 0) {
            if (lua_isyieldable(L) != 0 && L.global.cb.debugprotectederror != null) {
                L.global.cb.debugprotectederror.call(L);

                if (L.status == Lua.LUA_BREAK) {
                    status = Lua.LUA_OK;
                    break;
                }
            }

            L.baseCcalls = oldnCcalls;

            L.status = status;
            final int chf = ch;
            status = rawrunprotected(L, l -> resume_handle(l, chf));
        }

        L.nCcalls = oldnCcalls - 1;

        L.baseCcalls = L.nCcalls;

        L.isactive = false;

        if (status != Lua.LUA_OK) {
            L.status = status;
            luaD_seterrorobj(L, status, L.top);
            L.base_ci[L.ci].top = L.top;
        } else if (L.status == Lua.LUA_OK) {
            expandstacklimit(L, L.top);
        }

        return L.status;
    }

    public static int lua_resume(LuaState L, LuaState from, int nargs) {
        int starterror = resume_start(L, from, nargs);
        if (starterror != 0) return starterror;

        if (L.global.cb.preresume != null) L.global.cb.preresume.call(L);

        int oldnCcalls = L.nCcalls;

        final int firstArg = L.top - nargs;
        int status = rawrunprotected(L, l -> resume(l, firstArg));

        int result = resume_finish(L, status, oldnCcalls);

        if (L.global.cb.postresume != null) L.global.cb.postresume.call(L);

        return result;
    }

    public static int lua_resumeerror(LuaState L, LuaState from) {
        int starterror = resume_start(L, from, 1);
        if (starterror != 0) return starterror;

        if (L.global.cb.preresume != null) L.global.cb.preresume.call(L);

        int oldnCcalls = L.nCcalls;

        int status = Lua.LUA_ERRRUN;

        int ci = resume_findhandler(L);
        if (ci >= 0) {
            L.status = status;
            final int cif = ci;
            status = rawrunprotected(L, l -> resume_handle(l, cif));
        }

        int result = resume_finish(L, status, oldnCcalls);

        if (L.global.cb.postresume != null) L.global.cb.postresume.call(L);

        return result;
    }

    public static int lua_yield(LuaState L, int nresults) {
        if (L.nCcalls > L.baseCcalls) LDebug.luaG_runerror(L, "attempt to yield across metamethod/C-call boundary");
        L.base = L.top - nresults;
        L.status = Lua.LUA_YIELD;
        return -1;
    }

    public static int lua_break(LuaState L) {
        if (L.nCcalls > L.baseCcalls) LDebug.luaG_runerror(L, "attempt to break across metamethod/C-call boundary");
        L.status = Lua.LUA_BREAK;
        return -1;
    }

    public static int lua_isyieldable(LuaState L) {
        return L.nCcalls <= L.baseCcalls ? 1 : 0;
    }

    public static int luaD_pcall(LuaState L, Pfunc func, int old_top, int ef) {
        int oldnCcalls = L.nCcalls;
        int oldbaseCcalls = L.baseCcalls;
        int old_ci = L.ci;
        boolean oldactive = L.isactive;
        int status = rawrunprotected(L, func);
        if (status != 0) {
            int errstatus = status;

            if (ef != 0) {
                if (status != Lua.LUA_ERRRUN) luaD_seterrorobj(L, status, L.top);

                final int eff = ef;
                int err = rawrunprotected(L, l -> callerrfunc(l, eff));

                if (err == 0) errstatus = Lua.LUA_ERRRUN;
                else if (status == Lua.LUA_ERRMEM && err == Lua.LUA_ERRMEM) errstatus = Lua.LUA_ERRMEM;
                else errstatus = status = Lua.LUA_ERRERR;
            }

            if (!oldactive) L.isactive = false;

            boolean yieldable = L.nCcalls <= L.baseCcalls;

            L.nCcalls = oldnCcalls;
            L.baseCcalls = oldbaseCcalls;

            if (yieldable && L.global.cb.debugprotectederror != null) {
                L.global.cb.debugprotectederror.call(L);

                if (L.status == Lua.LUA_BREAK) return 0;
            }

            int oldtop = old_top;
            LFunc.luaF_close(L, oldtop);
            luaD_seterrorobj(L, errstatus, oldtop);
            L.ci = old_ci;
            L.base = L.base_ci[L.ci].base;
            restore_stack_limit(L);
        }
        return status;
    }
}
