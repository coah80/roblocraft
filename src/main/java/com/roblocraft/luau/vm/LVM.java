package com.roblocraft.luau.vm;

import static com.roblocraft.luau.bytecode.Bytecode.*;

public final class LVM {
    private LVM() {}

    private static final int MAXTAGLOOP = 100;
    private static final int MAXSSIZE = 1 << 30;
    public static final Object NOTM = new Object();

    public static int num2int(double d) {
        return CMath.num2int(d);
    }

    public static long num2long(double d) {
        if (d >= -9.223372036854775808E18 && d < 9.223372036854775808E18) return (long) d;
        return Long.MIN_VALUE;
    }

    public static double nummod(double a, double b) {
        return a - Math.floor(a / b) * b;
    }

    public static double numidiv(double a, double b) {
        return Math.floor(a / b);
    }

    public static Double luaV_tonumber(Object o) {
        if (o instanceof Double d) return d;
        if (o instanceof String s) return LObject.str2num(s);
        return null;
    }

    public static boolean tostringInPlace(LuaState L, int slot) {
        Object o = L.stack[slot];
        if (o instanceof String) return true;
        if (o instanceof Double d) {
            L.stack[slot] = LObject.num2str(d);
            return true;
        }
        return false;
    }

    public static Object fasttm(LuaState L, LuaTable mt, int e) {
        if (mt == null) return null;
        if ((mt.tmcache & (1 << e)) != 0) return null;
        Object tm = mt.getstr(L.global.tmname[e]);
        if (tm == null) {
            mt.tmcache |= 1 << e;
            return null;
        }
        return tm;
    }

    public static boolean fastnotm(LuaTable mt, int e) {
        return mt == null || (mt.tmcache & (1 << e)) != 0;
    }

    public static Object gettmbyobj(LuaState L, Object o, int event) {
        LuaTable mt;
        if (o instanceof LuaTable t) mt = t.metatable;
        else if (o instanceof Userdata u) mt = u.metatable;
        else {
            int tt = LObject.ttype(o);
            mt = tt >= 0 ? L.global.mt[tt] : null;
        }
        return mt != null ? mt.getstr(L.global.tmname[event]) : null;
    }

    private static Object callTMres(LuaState L, Object f, Object p1, Object p2) {
        int top = L.top;
        Object[] st = L.stack;
        st[top] = f;
        st[top + 1] = p1;
        st[top + 2] = p2;
        LDo.luaD_checkstack(L, 3);
        int func = L.top;
        L.top += 3;
        LDo.luaD_call(L, func, 1);
        L.top--;
        return L.stack[L.top];
    }

    private static void callTM(LuaState L, Object f, Object p1, Object p2, Object p3) {
        int top = L.top;
        Object[] st = L.stack;
        st[top] = f;
        st[top + 1] = p1;
        st[top + 2] = p2;
        st[top + 3] = p3;
        LDo.luaD_checkstack(L, 4);
        int func = L.top;
        L.top += 4;
        LDo.luaD_call(L, func, 0);
    }

    public static Object luaV_gettable(LuaState L, Object t, Object key) {
        for (int loop = 0; loop < MAXTAGLOOP; loop++) {
            Object tm;
            if (t instanceof LuaTable h) {
                Object res = h.get(key);
                if (res != null) return res;
                if ((tm = fasttm(L, h.metatable, Lua.TM_INDEX)) == null) return null;
            } else if ((tm = gettmbyobj(L, t, Lua.TM_INDEX)) == null) {
                LDebug.luaG_indexerror(L, t, key);
                return null;
            }
            if (tm instanceof Closure) {
                return callTMres(L, tm, t, key);
            }
            t = tm;
        }
        LDebug.luaG_runerror(L, "'__index' chain too long; possible loop");
        return null;
    }

    public static void luaV_settable(LuaState L, Object t, Object key, Object val) {
        for (int loop = 0; loop < MAXTAGLOOP; loop++) {
            Object tm;
            if (t instanceof LuaTable h) {
                Object oldval = h.get(key);
                if (oldval != null || (tm = fasttm(L, h.metatable, Lua.TM_NEWINDEX)) == null) {
                    if (h.readonly) LDebug.luaG_readonlyerror(L);
                    h.set(L, key, val);
                    return;
                }
            } else if ((tm = gettmbyobj(L, t, Lua.TM_NEWINDEX)) == null) {
                LDebug.luaG_indexerror(L, t, key);
                return;
            }
            if (tm instanceof Closure) {
                callTM(L, tm, t, key, val);
                return;
            }
            t = tm;
        }
        LDebug.luaG_runerror(L, "'__newindex' chain too long; possible loop");
    }

    private static Object call_binTM(LuaState L, Object p1, Object p2, int event) {
        Object tm = gettmbyobj(L, p1, event);
        if (tm == null) tm = gettmbyobj(L, p2, event);
        if (tm == null) return NOTM;
        return callTMres(L, tm, p1, p2);
    }

    private static Object get_compTM(LuaState L, LuaTable mt1, LuaTable mt2, int event) {
        Object tm1 = fasttm(L, mt1, event);
        if (tm1 == null) return null;
        if (mt1 == mt2) return tm1;
        Object tm2 = fasttm(L, mt2, event);
        if (tm2 == null) return null;
        if (LObject.rawequal(tm1, tm2)) return tm1;
        return null;
    }

    private static int call_orderTM(LuaState L, Object p1, Object p2, int event, boolean error) {
        Object tm1 = gettmbyobj(L, p1, event);
        if (tm1 == null) {
            if (error) LDebug.luaG_ordererror(L, p1, p2, event);
            return -1;
        }
        Object tm2 = gettmbyobj(L, p2, event);
        if (!LObject.rawequal(tm1, tm2)) {
            if (error) LDebug.luaG_ordererror(L, p1, p2, event);
            return -1;
        }
        Object r = callTMres(L, tm1, p1, p2);
        return LObject.isfalse(r) ? 0 : 1;
    }

    public static boolean luaV_lessthan(LuaState L, Object l, Object r) {
        if (LObject.ttype(l) != LObject.ttype(r)) LDebug.luaG_ordererror(L, l, r, Lua.TM_LT);
        else if (l instanceof Double a) return a < (Double) r;
        else if (l instanceof String a) return a.compareTo((String) r) < 0;
        else return call_orderTM(L, l, r, Lua.TM_LT, true) == 1;
        return false;
    }

    public static boolean luaV_lessequal(LuaState L, Object l, Object r) {
        int res;
        if (LObject.ttype(l) != LObject.ttype(r)) LDebug.luaG_ordererror(L, l, r, Lua.TM_LE);
        else if (l instanceof Double a) return a <= (Double) r;
        else if (l instanceof String a) return a.compareTo((String) r) <= 0;
        else if ((res = call_orderTM(L, l, r, Lua.TM_LE, false)) != -1) return res == 1;
        else if ((res = call_orderTM(L, r, l, Lua.TM_LT, false)) == -1) LDebug.luaG_ordererror(L, l, r, Lua.TM_LE);
        else return res == 0;
        return false;
    }

    public static boolean luaV_equalval(LuaState L, Object t1, Object t2) {
        Object tm;
        if (t1 == null) return true;
        if (t1 instanceof Double a) return a.doubleValue() == ((Double) t2).doubleValue();
        if (t1 instanceof Boolean a) return a.booleanValue() == ((Boolean) t2).booleanValue();
        if (t1 instanceof LuaVector a) return a.veceq((LuaVector) t2);
        if (t1 instanceof LightUserdata a) return a.equals(t2);
        if (t1 instanceof String a) return a.equals(t2);
        if (t1 instanceof Userdata a) {
            tm = get_compTM(L, a.metatable, ((Userdata) t2).metatable, Lua.TM_EQ);
            if (tm == null) return t1 == t2;
        } else if (t1 instanceof LuaTable a) {
            tm = get_compTM(L, a.metatable, ((LuaTable) t2).metatable, Lua.TM_EQ);
            if (tm == null) return t1 == t2;
        } else {
            return t1 == t2;
        }
        Object r = callTMres(L, tm, t1, t2);
        return !LObject.isfalse(r);
    }

    public static boolean equalobj(LuaState L, Object o1, Object o2) {
        if (o1 == null) return o2 == null;
        if (o2 == null || o1.getClass() != o2.getClass()) return false;
        return luaV_equalval(L, o1, o2);
    }

    public static void luaV_concat(LuaState L, int total, int last) {
        do {
            int top = L.base + last + 1;
            int n = 2;
            Object a = L.stack[top - 2];
            if (!(a instanceof String || a instanceof Double) || !tostringInPlace(L, top - 1)) {
                Object r = call_binTM(L, L.stack[top - 2], L.stack[top - 1], Lua.TM_CONCAT);
                if (r == NOTM) LDebug.luaG_concaterror(L, L.stack[top - 2], L.stack[top - 1]);
                L.stack[top - 2] = r;
            } else if (((String) L.stack[top - 1]).isEmpty()) {
                tostringInPlace(L, top - 2);
            } else {
                long tl = ((String) L.stack[top - 1]).length();
                for (n = 1; n < total && tostringInPlace(L, top - n - 1); n++) {
                    long l = ((String) L.stack[top - n - 1]).length();
                    if (l > MAXSSIZE - tl) LDebug.luaG_runerror(L, "string length overflow");
                    tl += l;
                }
                LMem.checkstring(L, tl);
                StringBuilder sb = new StringBuilder((int) tl);
                for (int i = n; i > 0; i--) sb.append((String) L.stack[top - i]);
                L.stack[top - n] = sb.toString();
                L.global.alloc(LMem.SIZEOF_TSTRING_HEADER + tl + 1);
            }
            total -= n - 1;
            last -= n - 1;
        } while (total > 1);
    }

    public static Object luaV_arith(LuaState L, int op, Object rb, Object rc) {
        LuaVector vb = rb instanceof LuaVector v ? v : null;
        LuaVector vc = rc instanceof LuaVector v ? v : null;
        if (vb != null && vc != null) {
            switch (op) {
                case Lua.TM_ADD: return new LuaVector(vb.x + vc.x, vb.y + vc.y, vb.z + vc.z);
                case Lua.TM_SUB: return new LuaVector(vb.x - vc.x, vb.y - vc.y, vb.z - vc.z);
                case Lua.TM_MUL: return new LuaVector(vb.x * vc.x, vb.y * vc.y, vb.z * vc.z);
                case Lua.TM_DIV: return new LuaVector(vb.x / vc.x, vb.y / vc.y, vb.z / vc.z);
                case Lua.TM_IDIV:
                    return new LuaVector((float) numidiv(vb.x, vc.x), (float) numidiv(vb.y, vc.y), (float) numidiv(vb.z, vc.z));
                case Lua.TM_UNM: return new LuaVector(-vb.x, -vb.y, -vb.z);
                default: break;
            }
        } else if (vb != null) {
            Double c = luaV_tonumber(rc);
            if (c != null) {
                float nc = (float) c.doubleValue();
                switch (op) {
                    case Lua.TM_MUL: return new LuaVector(vb.x * nc, vb.y * nc, vb.z * nc);
                    case Lua.TM_DIV: return new LuaVector(vb.x / nc, vb.y / nc, vb.z / nc);
                    case Lua.TM_IDIV:
                        return new LuaVector((float) numidiv(vb.x, nc), (float) numidiv(vb.y, nc), (float) numidiv(vb.z, nc));
                    default: break;
                }
            }
        } else if (vc != null) {
            Double b = luaV_tonumber(rb);
            if (b != null) {
                float nb = (float) b.doubleValue();
                switch (op) {
                    case Lua.TM_MUL: return new LuaVector(nb * vc.x, nb * vc.y, nb * vc.z);
                    case Lua.TM_DIV: return new LuaVector(nb / vc.x, nb / vc.y, nb / vc.z);
                    case Lua.TM_IDIV:
                        return new LuaVector((float) numidiv(nb, vc.x), (float) numidiv(nb, vc.y), (float) numidiv(nb, vc.z));
                    default: break;
                }
            }
        }

        Double b = luaV_tonumber(rb);
        Double c;
        if (b != null && (c = luaV_tonumber(rc)) != null) {
            double nb = b, nc = c;
            switch (op) {
                case Lua.TM_ADD: return nb + nc;
                case Lua.TM_SUB: return nb - nc;
                case Lua.TM_MUL: return nb * nc;
                case Lua.TM_DIV: return nb / nc;
                case Lua.TM_IDIV: return numidiv(nb, nc);
                case Lua.TM_MOD: return nummod(nb, nc);
                case Lua.TM_POW: return CMath.pow(nb, nc);
                case Lua.TM_UNM: return -nb;
                default: throw new IllegalStateException();
            }
        }
        Object r = call_binTM(L, rb, rc, op);
        if (r == NOTM) {
            LDebug.luaG_aritherror(L, rb, rc, op);
        }
        return r;
    }

    public static Object luaV_dolen(LuaState L, Object rb) {
        Object tm;
        if (rb instanceof LuaTable h) {
            if ((tm = fasttm(L, h.metatable, Lua.TM_LEN)) == null) return (double) h.getn();
        } else if (rb instanceof String s) {
            return (double) s.length();
        } else {
            tm = gettmbyobj(L, rb, Lua.TM_LEN);
        }
        if (tm == null) LDebug.luaG_typeerror(L, rb, "get length of");
        Object res = callTMres(L, tm, rb, null);
        if (!(res instanceof Double)) LDebug.luaG_runerror(L, "'__len' must return a number");
        return res;
    }

    public static void luaV_prepareFORN(LuaState L, int plimit, int pstep, int pinit) {
        Object[] st = L.stack;
        Double v;
        if (!(st[pinit] instanceof Double)) {
            if ((v = luaV_tonumber(st[pinit])) == null) LDebug.luaG_forerror(L, st[pinit], "initial value");
            st[pinit] = v;
        }
        if (!(st[plimit] instanceof Double)) {
            if ((v = luaV_tonumber(st[plimit])) == null) LDebug.luaG_forerror(L, st[plimit], "limit");
            st[plimit] = v;
        }
        if (!(st[pstep] instanceof Double)) {
            if ((v = luaV_tonumber(st[pstep])) == null) LDebug.luaG_forerror(L, st[pstep], "step");
            st[pstep] = v;
        }
    }

    public static void luaV_tryfuncTM(LuaState L, int func) {
        Object tm = gettmbyobj(L, L.stack[func], Lua.TM_CALL);
        if (!(tm instanceof Closure)) LDebug.luaG_typeerror(L, L.stack[func], "call");
        Object[] st = L.stack;
        for (int p = L.top; p > func; p--) st[p] = st[p - 1];
        L.top++;
        st[func] = tm;
    }

    public static Object luaV_getimport(LuaState L, LuaTable env, Object[] k, int id, boolean propagatenil) {
        int count = id >>> 30;
        int id0 = (id >>> 20) & 1023;
        int id1 = (id >>> 10) & 1023;
        int id2 = id & 1023;

        Object v = luaV_gettable(L, env, k[id0]);
        if (count < 2) return v;
        if (!propagatenil || v != null) v = luaV_gettable(L, v, k[id1]);
        if (count < 3) return v;
        if (!propagatenil || v != null) v = luaV_gettable(L, v, k[id2]);
        return v;
    }

    public static int luau_precall(LuaState L, int func, int nresults) {
        if (!(L.stack[func] instanceof Closure)) luaV_tryfuncTM(L, func);

        Closure ccl = (Closure) L.stack[func];

        CallInfo ci = LDo.incr_ci(L);
        ci.func = func;
        ci.p = ccl.isC ? null : ccl.p;
        ci.base = func + 1;
        ci.top = L.top + ccl.stacksize;
        ci.savedpc = 0;
        ci.flags = 0;
        ci.nresults = nresults;

        L.base = ci.base;

        LDo.luaD_checkstackfornewci(L, ccl.stacksize);

        if (!ccl.isC) {
            Proto p = ccl.p;
            Object[] st = L.stack;
            int argi = L.top;
            int argend = L.base + p.numparams;
            while (argi < argend) st[argi++] = null;
            L.top = p.is_vararg != 0 ? argi : ci.top;
            ci.savedpc = 0;
            return Lua.PCRLUA;
        } else {
            int n = ccl.f.call(L);

            if (n < 0) return Lua.PCRYIELD;

            ci = L.base_ci[L.ci];
            CallInfo cip = L.base_ci[L.ci - 1];

            Object[] st = L.stack;
            int res = ci.func;
            int vali = L.top - n;
            int valend = L.top;

            int i;
            for (i = nresults; i != 0 && vali < valend; i--) st[res++] = st[vali++];
            while (i-- > 0) st[res++] = null;

            L.ci--;
            L.base = cip.base;
            L.top = res;

            return Lua.PCRC;
        }
    }

    public static void luau_poscall(LuaState L, int first) {
        CallInfo ci = L.base_ci[L.ci];
        CallInfo cip = L.base_ci[L.ci - 1];

        Object[] st = L.stack;
        int res = ci.func;
        int vali = first;
        int valend = L.top;

        int i;
        for (i = ci.nresults; i != 0 && vali < valend; i--) st[res++] = st[vali++];
        while (i-- > 0) st[res++] = null;

        L.ci--;
        L.base = cip.base;
        L.top = ci.nresults == Lua.LUA_MULTRET ? res : cip.top;
    }

    static int luauPF_pcall(LuaState L, int ra, int nparams) {
        if (nparams < 1 || !(L.stack[ra + 1] instanceof Closure) || L.global.builtinPcall == null) return -1;

        L.stack[ra] = L.global.builtinPcall;

        return 0;
    }

    static int luauPF_xpcall(LuaState L, int ra, int nparams) {
        if (nparams < 2 || !(L.stack[ra + 1] instanceof Closure) || !(L.stack[ra + 2] instanceof Closure) || L.global.builtinXpcall == null)
            return -1;

        L.stack[ra] = L.global.builtinXpcall;

        Object tmp = L.stack[ra + 1];
        L.stack[ra + 1] = L.stack[ra + 2];
        L.stack[ra + 2] = tmp;

        return 1;
    }

    public static void luau_pushhandlerci(LuaState L, int funcslot, int errfunc, int nresults) {
        Closure ccl = (Closure) L.stack[funcslot];

        CallInfo ci = LDo.incr_ci(L);
        ci.func = funcslot;
        ci.p = null;
        ci.base = funcslot + 1;
        ci.top = L.top + ccl.stacksize;
        ci.flags = Lua.LUA_CALLINFO_HANDLE | Lua.LUA_CALLINFO_PCALL;
        ci.nresults = nresults;
        ci.errfunc = errfunc;

        LDo.luaD_checkstackfornewci(L, ccl.stacksize);
    }

    public static void luau_pospcallsuccess(LuaState L) {
        CallInfo ci = L.base_ci[L.ci];
        CallInfo cip = L.base_ci[L.ci - 1];
        int calleeresults = ci.nresults > 0 ? ci.nresults - 1 : ci.nresults;

        Object[] st = L.stack;
        int res = ci.func;
        st[res++] = Boolean.TRUE;

        if (ci.errfunc != 0) {
            int vali = L.base + ci.errfunc;
            int valend = calleeresults == Lua.LUA_MULTRET ? L.top : vali + calleeresults;
            while (vali < valend) st[res++] = st[vali++];
        } else {
            res += calleeresults == Lua.LUA_MULTRET ? L.top - L.base : calleeresults;
        }

        L.ci--;
        L.base = cip.base;
        L.top = calleeresults == Lua.LUA_MULTRET ? res : cip.top;
    }

    public static void luau_callhook(LuaState L, LuaCallbacks.DebugHook hook, Object userdata) {
        CallInfo ci = L.base_ci[L.ci];
        int base = L.base;
        int top = L.top;
        int ci_top = ci.top;
        int status = L.status;

        if (status == Lua.LUA_YIELD || status == Lua.LUA_BREAK) {
            L.status = 0;
            L.base = ci.base;
        }

        Closure cl = (Closure) L.stack[ci.func];

        int oldsavedpc = ci.savedpc;

        if (!cl.isC && ci.p != null && ci.savedpc != ci.p.code.length) ci.savedpc++;

        LDo.luaD_checkstack(L, Lua.LUA_MINSTACK);
        ci = L.base_ci[L.ci];
        ci.top = L.top + Lua.LUA_MINSTACK;

        LuaDebug ar = new LuaDebug();
        ar.currentline = cl.isC ? -1 : LDebug.luaG_getline(ci.p, LDebug.currentpc(ci));
        ar.userdata = userdata;

        hook.call(L, ar);

        ci = L.base_ci[L.ci];
        ci.savedpc = oldsavedpc;

        ci.top = ci_top;
        L.top = top;

        if (status == Lua.LUA_YIELD && L.status != Lua.LUA_YIELD) {
            L.status = Lua.LUA_YIELD;
            L.base = base;
        } else if (status == Lua.LUA_BREAK) {
            L.status = Lua.LUA_BREAK;
            L.base = base;
        }
    }

    public static void luau_finishop(LuaState L) {
        CallInfo ci = L.base_ci[L.ci];
        ci.flags &= ~Lua.LUA_CALLINFO_OPYIELD;

        int base = L.base;
        int pc = ci.savedpc;
        int insn = ci.p.code[pc - 1];

        if (LUAU_INSN_OP(insn) == LOP_FORGLOOP) {
            int ra = base + LUAU_INSN_A(insn);
            Object[] st = L.stack;
            st[ra + 2] = st[ra + 3];
            pc += st[ra + 3] == null ? 1 : LUAU_INSN_D(insn);
        } else {
            throw new IllegalStateException("unknown opcode in finishop");
        }
        ci.savedpc = pc;
    }

    static final int EXIT = Integer.MIN_VALUE;
    static final int RELOAD = Integer.MIN_VALUE + 1;

    static int cold(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc, int op) {
        switch (op) {
            case LOP_NEWCLOSURE:
                return op_NEWCLOSURE(L, ci, cl, code, k, insn, pc);
            case LOP_CONCAT:
                return op_CONCAT(L, ci, cl, code, k, insn, pc);
            case LOP_NEWTABLE:
                return op_NEWTABLE(L, ci, cl, code, k, insn, pc);
            case LOP_DUPTABLE:
                return op_DUPTABLE(L, ci, cl, code, k, insn, pc);
            case LOP_SETLIST:
                return op_SETLIST(L, ci, cl, code, k, insn, pc);
            case LOP_FORGPREP:
                return op_FORGPREP(L, ci, cl, code, k, insn, pc);
            case LOP_FORGPREP_INEXT:
                return op_FORGPREP_INEXT(L, ci, cl, code, k, insn, pc);
            case LOP_FORGPREP_NEXT:
                return op_FORGPREP_NEXT(L, ci, cl, code, k, insn, pc);
            case LOP_GETVARARGS:
                return op_GETVARARGS(L, ci, cl, code, k, insn, pc);
            case LOP_DUPCLOSURE:
                return op_DUPCLOSURE(L, ci, cl, code, k, insn, pc);
            case LOP_PREPVARARGS:
                return op_PREPVARARGS(L, ci, cl, code, k, insn, pc);
            case LOP_LOADKX:
                return op_LOADKX(L, ci, cl, code, k, insn, pc);
            case LOP_JUMPX:
                return op_JUMPX(L, ci, cl, code, k, insn, pc);
            case LOP_FASTCALL:
                return op_FASTCALL(L, ci, cl, code, k, insn, pc);
            case LOP_FASTCALL1:
                return op_FASTCALL1(L, ci, cl, code, k, insn, pc);
            case LOP_FASTCALL2:
                return op_FASTCALL2(L, ci, cl, code, k, insn, pc);
            case LOP_FASTCALL2K:
                return op_FASTCALL2K(L, ci, cl, code, k, insn, pc);
            case LOP_FASTCALL3:
                return op_FASTCALL3(L, ci, cl, code, k, insn, pc);
            case LOP_FASTPCALL:
                return op_FASTPCALL(L, ci, cl, code, k, insn, pc);
            case LOP_COVERAGE:
                return op_COVERAGE(L, ci, cl, code, k, insn, pc);
            case LOP_CLOSEUPVALS:
                return op_CLOSEUPVALS(L, ci, cl, code, k, insn, pc);
            case LOP_SUBRK:
                return op_SUBRK(L, ci, cl, code, k, insn, pc);
            case LOP_DIVRK:
                return op_DIVRK(L, ci, cl, code, k, insn, pc);
            case LOP_POWK:
                return op_POWK(L, ci, cl, code, k, insn, pc);
            case LOP_POW:
                return op_POW(L, ci, cl, code, k, insn, pc);
            case LOP_IDIVK:
                return op_IDIVK(L, ci, cl, code, k, insn, pc);
            case LOP_MODK:
                return op_MODK(L, ci, cl, code, k, insn, pc);
            case LOP_IDIV:
                return op_IDIV(L, ci, cl, code, k, insn, pc);
            case LOP_MOD:
                return op_MOD(L, ci, cl, code, k, insn, pc);
            case LOP_LENGTH:
                return op_LENGTH(L, ci, cl, code, k, insn, pc);
            case LOP_MINUS:
                return op_MINUS(L, ci, cl, code, k, insn, pc);
            case LOP_SETTABLEN:
                return op_SETTABLEN(L, ci, cl, code, k, insn, pc);
            case LOP_GETTABLEN:
                return op_GETTABLEN(L, ci, cl, code, k, insn, pc);
            case LOP_SETGLOBAL:
                return op_SETGLOBAL(L, ci, cl, code, k, insn, pc);
            case LOP_GETIMPORT:
                return op_GETIMPORT(L, ci, cl, code, k, insn, pc);
            case LOP_SETUPVAL:
                return op_SETUPVAL(L, ci, cl, code, k, insn, pc);
            default:
                throw new IllegalStateException("unsupported opcode " + (insn & 0xff));
        }
    }

    static int op_NEWCLOSURE(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Proto pv = proto.p[insn >> 16];
        ci.savedpc = pc;
        Closure ncl = LFunc.luaF_newLclosure(L, pv.nups, cl.env, pv);
        stack[ra] = ncl;
        for (int ui = 0; ui < pv.nups; ++ui) {
            int uinsn = code[pc++];
            int ub = (uinsn >>> 16) & 0xff;
            switch ((uinsn >>> 8) & 0xff) {
                case LCT_VAL -> ncl.upvals[ui] = stack[base + ub];
                case LCT_REF -> ncl.upvals[ui] = LFunc.luaF_findupval(L, base + ub);
                case LCT_UPVAL -> ncl.upvals[ui] = cl.upvals[ub];
                default -> throw new IllegalStateException("unknown capture type");
            }
        }
        LuaGC.checkGC(L);
        return pc;
    }

    static int op_CONCAT(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int b = (insn >>> 16) & 0xff;
        int c = insn >>> 24;
        ci.savedpc = pc;
        luaV_concat(L, c - b + 1, c);
        stack = L.stack;
        base = L.base;
        stack[base + ((insn >>> 8) & 0xff)] = stack[base + b];
        LuaGC.checkGC(L);
        return pc;
    }

    static int op_NEWTABLE(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        int b = (insn >>> 16) & 0xff;
        int aux = code[pc++];
        ci.savedpc = pc;
        stack[ra] = new LuaTable(L, aux, b == 0 ? 0 : (1 << (b - 1)));
        LuaGC.checkGC(L);
        return pc;
    }

    static int op_DUPTABLE(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        ci.savedpc = pc;
        stack[ra] = ((LuaTable) k[insn >> 16]).cloneTable(L);
        LuaGC.checkGC(L);
        return pc;
    }

    static int op_SETLIST(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        int rb = base + ((insn >>> 16) & 0xff);
        int c = (insn >>> 24) - 1;
        int index = code[pc++];

        if (c == Lua.LUA_MULTRET) {
            c = L.top - rb;
            L.top = ci.top;
        }

        LuaTable h = (LuaTable) stack[ra];

        int last = index + c - 1;
        if (last > h.array.length) {
            ci.savedpc = pc;
            h.resizearray(L, last);
        }

        Object[] array = h.array;
        for (int i = 0; i < c; ++i) array[index + i - 1] = stack[rb + i];
        return pc;
    }

    static int op_FORGPREP(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object r0 = stack[ra];
        if (!(r0 instanceof Closure)) {
            LuaTable mt = r0 instanceof LuaTable t ? t.metatable : r0 instanceof Userdata u ? u.metatable : null;
            Object fn = fasttm(L, mt, Lua.TM_ITER);
            if (fn != null) {
                stack[ra + 1] = r0;
                stack[ra] = fn;
                L.top = ra + 2;
                ci.savedpc = pc;
                LDo.luaD_call(L, ra, 3);
                stack = L.stack;
                base = L.base;
                L.top = ci.top;
                if (stack[ra] == null) {
                    ci.savedpc = pc;
                    LDebug.luaG_typeerror(L, stack[ra], "call");
                }
            } else if (fasttm(L, mt, Lua.TM_CALL) != null) {
            } else if (r0 instanceof LuaTable) {
                stack[ra + 1] = r0;
                stack[ra + 2] = 0;
                stack[ra] = null;
            } else {
                ci.savedpc = pc;
                LDebug.luaG_typeerror(L, r0, "iterate over");
            }
        }
        pc += insn >> 16;
        return pc;
    }

    static int op_FORGPREP_INEXT(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        if (cl.env.safeenv && stack[ra + 1] instanceof LuaTable && stack[ra + 2] instanceof Double d && d == 0.0) {
            stack[ra] = null;
            stack[ra + 2] = 0;
        } else if (!(stack[ra] instanceof Closure)) {
            ci.savedpc = pc;
            LDebug.luaG_typeerror(L, stack[ra], "iterate over");
        }
        pc += insn >> 16;
        return pc;
    }

    static int op_FORGPREP_NEXT(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        if (cl.env.safeenv && stack[ra + 1] instanceof LuaTable && stack[ra + 2] == null) {
            stack[ra] = null;
            stack[ra + 2] = 0;
        } else if (!(stack[ra] instanceof Closure)) {
            ci.savedpc = pc;
            LDebug.luaG_typeerror(L, stack[ra], "iterate over");
        }
        pc += insn >> 16;
        return pc;
    }

    static int op_GETVARARGS(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int b = ((insn >>> 16) & 0xff) - 1;
        int n = base - ci.func - ci.p.numparams - 1;

        if (b == Lua.LUA_MULTRET) {
            ci.savedpc = pc;
            LDo.luaD_checkstack(L, n);
            stack = L.stack;
            base = L.base;
            int ra = base + ((insn >>> 8) & 0xff);
            for (int j = 0; j < n; j++) stack[ra + j] = stack[base - n + j];
            L.top = ra + n;
        } else {
            int ra = base + ((insn >>> 8) & 0xff);
            for (int j = 0; j < b && j < n; j++) stack[ra + j] = stack[base - n + j];
            for (int j = n; j < b; j++) stack[ra + j] = null;
        }
        return pc;
    }

    static int op_DUPCLOSURE(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Closure kcl = (Closure) k[insn >> 16];

        ci.savedpc = pc;

        Closure ncl = kcl.env == cl.env ? kcl : LFunc.luaF_newLclosure(L, kcl.nupvalues, cl.env, kcl.p);
        stack[ra] = ncl;

        for (int ui = 0; ui < kcl.nupvalues; ++ui) {
            int uinsn = code[pc + ui];
            int ub = (uinsn >>> 16) & 0xff;
            Object uv = ((uinsn >>> 8) & 0xff) == LCT_VAL ? stack[base + ub] : cl.upvals[ub];

            if (ncl == kcl && LObject.rawequal(ncl.upvals[ui], uv)) continue;

            if (ncl == kcl && !kcl.preload) {
                ncl = LFunc.luaF_newLclosure(L, kcl.nupvalues, cl.env, kcl.p);
                stack[ra] = ncl;
                ui = -1;
                continue;
            }

            ncl.upvals[ui] = uv;
        }

        ncl.preload = false;

        if (kcl != ncl) LuaGC.checkGC(L);

        pc += kcl.nupvalues;
        return pc;
    }

    static int op_PREPVARARGS(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int numparams = (insn >>> 8) & 0xff;

        ci.savedpc = pc;
        LDo.luaD_checkstack(L, cl.stacksize + numparams);
        stack = L.stack;
        base = L.base;

        int fixed = base;
        base = L.top;

        for (int i = 0; i < numparams; ++i) {
            stack[base + i] = stack[fixed + i];
            stack[fixed + i] = null;
        }

        ci.base = base;
        ci.top = base + cl.stacksize;

        L.base = base;
        L.top = ci.top;
        return pc;
    }

    static int op_LOADKX(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        stack[base + ((insn >>> 8) & 0xff)] = k[code[pc++]];
        return pc;
    }

    static int op_JUMPX(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        if (cb.interrupt != null) {
            ci.savedpc = pc;
            cb.interrupt.call(L, -1);
            stack = L.stack;
            base = L.base;
            if (L.status != 0) {
                ci.savedpc = pc - 1;
                return EXIT;
            }
        }
        pc += insn >> 8;
        return pc;
    }

    static int op_FASTCALL(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int bfid = (insn >>> 8) & 0xff;
        int skip = insn >>> 24;
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nparams = ((call >>> 16) & 0xff) - 1;
        int nresults = (call >>> 24) - 1;
        nparams = nparams == Lua.LUA_MULTRET ? L.top - ra - 1 : nparams;

        if (cl.env.safeenv) {
            ci.savedpc = pc;
            int n = LBuiltins.call(L, bfid, ra, ra + 1, nresults, ra + 2, nparams);
            stack = L.stack;
            if (n >= 0) {
                L.top = nresults == Lua.LUA_MULTRET ? ra + n : ci.top;
                pc += skip + 1;
            }
        }
        return pc;
    }

    static int op_FASTCALL1(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int bfid = (insn >>> 8) & 0xff;
        int arg = base + ((insn >>> 16) & 0xff);
        int skip = insn >>> 24;
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nresults = (call >>> 24) - 1;

        if (cl.env.safeenv) {
            ci.savedpc = pc;
            int n = LBuiltins.call(L, bfid, ra, arg, nresults, -1, 1);
            stack = L.stack;
            if (n >= 0) {
                if (nresults == Lua.LUA_MULTRET) L.top = ra + n;
                pc += skip + 1;
            }
        }
        return pc;
    }

    static int op_FASTCALL2(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int bfid = (insn >>> 8) & 0xff;
        int skip = (insn >>> 24) - 1;
        int aux = code[pc++];
        int arg1 = base + ((insn >>> 16) & 0xff);
        int arg2 = base + aux;
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nresults = (call >>> 24) - 1;

        if (cl.env.safeenv) {
            ci.savedpc = pc;
            int n = LBuiltins.call(L, bfid, ra, arg1, nresults, arg2, 2);
            stack = L.stack;
            if (n >= 0) {
                if (nresults == Lua.LUA_MULTRET) L.top = ra + n;
                pc += skip + 1;
            }
        }
        return pc;
    }

    static int op_FASTCALL2K(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int bfid = (insn >>> 8) & 0xff;
        int skip = (insn >>> 24) - 1;
        int aux = code[pc++];
        int arg1 = base + ((insn >>> 16) & 0xff);
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nresults = (call >>> 24) - 1;

        if (cl.env.safeenv) {
            ci.savedpc = pc;
            int top = L.top;
            stack[top] = k[aux];
            int n = LBuiltins.call(L, bfid, ra, arg1, nresults, top, 2);
            stack = L.stack;
            if (n >= 0) {
                if (nresults == Lua.LUA_MULTRET) L.top = ra + n;
                pc += skip + 1;
            }
        }
        return pc;
    }

    static int op_FASTCALL3(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int bfid = (insn >>> 8) & 0xff;
        int skip = (insn >>> 24) - 1;
        int aux = code[pc++];
        int arg1 = base + ((insn >>> 16) & 0xff);
        int arg2 = base + (aux & 0xff);
        int arg3 = base + ((aux >>> 8) & 0xff);
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nresults = (call >>> 24) - 1;

        if (cl.env.safeenv) {
            ci.savedpc = pc;
            int top = L.top;
            stack[top] = stack[arg2];
            stack[top + 1] = stack[arg3];
            int n = LBuiltins.call(L, bfid, ra, arg1, nresults, top, 3);
            stack = L.stack;
            if (n >= 0) {
                if (nresults == Lua.LUA_MULTRET) L.top = ra + n;
                pc += skip + 1;
            }
        }
        return pc;
    }

    static int op_FASTPCALL(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        if (cb.interrupt != null) {
            ci.savedpc = pc;
            cb.interrupt.call(L, -1);
            stack = L.stack;
            base = L.base;
            if (L.status != 0) {
                ci.savedpc = pc - 1;
                return EXIT;
            }
        }

        int pfid = (insn >>> 8) & 0xff;
        int skip = insn >>> 24;
        int call = code[pc + skip];
        int ra = base + ((call >>> 8) & 0xff);
        int nparams = ((call >>> 16) & 0xff) - 1;
        int nresults = (call >>> 24) - 1;

        nparams = nparams == Lua.LUA_MULTRET ? L.top - ra - 1 : nparams;

        if (!cl.env.safeenv || L.nCcalls > L.baseCcalls) return pc;

        int errfunc = pfid == 0 ? luauPF_pcall(L, ra, nparams) : luauPF_xpcall(L, ra, nparams);

        if (errfunc < 0) return pc;

        ci.savedpc = pc + skip + 1;

        L.top = ra + 1 + nparams;

        luau_pushhandlerci(L, ra, errfunc, nresults);
        stack = L.stack;

        int callerfunc = L.base_ci[L.ci].base + errfunc;
        int calleeresults = nresults > 0 ? nresults - 1 : nresults;
        int pr = luau_precall(L, callerfunc, calleeresults);
        stack = L.stack;

        if (pr == Lua.PCRLUA) {
            L.base_ci[L.ci].flags |= Lua.LUA_CALLINFO_RETURN;
            return RELOAD;
        } else if (pr == Lua.PCRC) {
            luau_pospcallsuccess(L);
            base = L.base;
            ci = L.base_ci[L.ci];
            pc += skip + 1;
        } else {
            return EXIT;
        }
        return pc;
    }

    static int op_COVERAGE(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int hits = insn >> 8;
        hits = hits < (1 << 23) - 1 ? hits + 1 : hits;
        code[pc - 1] = (hits << 8) | (insn & 0xff);
        return pc;
    }

    static int op_CLOSEUPVALS(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        if (L.openupval != null && L.openupval.idx >= ra) LFunc.luaF_close(L, ra);
        return pc;
    }

    static int op_SUBRK(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object kv = k[(insn >>> 16) & 0xff];
        Object rc = stack[base + (insn >>> 24)];
        if (rc instanceof Double y) {
            stack[ra] = (Double) kv - y;
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_SUB, kv, rc);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_DIVRK(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object kv = k[(insn >>> 16) & 0xff];
        Object rc = stack[base + (insn >>> 24)];
        if (rc instanceof Double y) {
            stack[ra] = (Double) kv / y;
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_DIV, kv, rc);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_POWK(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object kv = k[insn >>> 24];
        if (rb instanceof Double x) {
            double nb = x;
            double nk = (Double) kv;
            stack[ra] = nk == 2.0 ? nb * nb : nk == 0.5 ? Math.sqrt(nb) : nk == 3.0 ? nb * nb * nb : CMath.pow(nb, nk);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_POW, rb, kv);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_POW(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object rc = stack[base + (insn >>> 24)];
        if (rb instanceof Double x && rc instanceof Double y) {
            stack[ra] = CMath.pow(x, y);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_POW, rb, rc);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_IDIVK(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object kv = k[insn >>> 24];
        if (rb instanceof Double x) {
            stack[ra] = Math.floor(x / (Double) kv);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_IDIV, rb, kv);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_MODK(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object kv = k[insn >>> 24];
        if (rb instanceof Double x) {
            stack[ra] = nummod(x, (Double) kv);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_MOD, rb, kv);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_IDIV(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object rc = stack[base + (insn >>> 24)];
        if (rb instanceof Double x && rc instanceof Double y) {
            stack[ra] = Math.floor(x / y);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_IDIV, rb, rc);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_MOD(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        Object rc = stack[base + (insn >>> 24)];
        if (rb instanceof Double x && rc instanceof Double y) {
            stack[ra] = nummod(x, y);
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_MOD, rb, rc);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_LENGTH(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        if (rb instanceof LuaTable h && fastnotm(h.metatable, Lua.TM_LEN)) {
            stack[ra] = (double) h.getn();
        } else if (rb instanceof String s) {
            stack[ra] = (double) s.length();
        } else {
            ci.savedpc = pc;
            Object v = luaV_dolen(L, rb);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_MINUS(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        if (rb instanceof Double x) {
            stack[ra] = -x;
        } else {
            ci.savedpc = pc;
            Object v = luaV_arith(L, Lua.TM_UNM, rb, rb);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_SETTABLEN(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        int c = insn >>> 24;
        if (rb instanceof LuaTable h) {
            if (c < h.array.length && h.metatable == null && !h.readonly) {
                h.array[c] = stack[ra];
                return pc;
            }
        }
        ci.savedpc = pc;
        luaV_settable(L, rb, (double) (c + 1), stack[ra]);
        stack = L.stack;
        base = L.base;
        return pc;
    }

    static int op_GETTABLEN(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object rb = stack[base + ((insn >>> 16) & 0xff)];
        int c = insn >>> 24;
        if (rb instanceof LuaTable h) {
            if (c < h.array.length && h.metatable == null) {
                stack[ra] = h.array[c];
                return pc;
            }
        }
        ci.savedpc = pc;
        Object v = luaV_gettable(L, rb, (double) (c + 1));
        stack = L.stack;
        base = L.base;
        stack[ra] = v;
        return pc;
    }

    static int op_SETGLOBAL(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        String key = (String) k[code[pc++]];
        LuaTable h = cl.env;
        int idx = h.findstr(key);
        if (idx >= 0 && h.nval[idx] != null && !h.readonly) {
            h.nval[idx] = stack[ra];
        } else {
            ci.savedpc = pc;
            luaV_settable(L, h, key, stack[ra]);
            stack = L.stack;
            base = L.base;
        }
        return pc;
    }

    static int op_GETIMPORT(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        int ra = base + ((insn >>> 8) & 0xff);
        Object kv = k[insn >> 16];
        if (kv != null && cl.env.safeenv) {
            stack[ra] = kv;
            pc++;
        } else {
            int aux = code[pc++];
            ci.savedpc = pc;
            Object v = luaV_getimport(L, cl.env, k, aux, false);
            stack = L.stack;
            base = L.base;
            stack[ra] = v;
        }
        return pc;
    }

    static int op_SETUPVAL(LuaState L, CallInfo ci, Closure cl, int[] code, Object[] k, int insn, int pc) {
        Object[] stack = L.stack;
        int base = L.base;
        final LuaCallbacks cb = L.global.cb;
        Proto proto = ci.p;
        UpVal uv = (UpVal) cl.upvals[(insn >>> 16) & 0xff];
        uv.set(stack[base + ((insn >>> 8) & 0xff)]);
        return pc;
    }

    public static void luau_execute(LuaState L) {
        CallInfo ci = L.base_ci[L.ci];
        Closure cl = (Closure) L.stack[ci.func];
        Proto proto = ci.p;
        int[] code = proto.code;
        Object[] k = proto.k;
        Object[] stack = L.stack;
        int base = L.base;
        int pc = ci.savedpc;
        final LuaCallbacks cb = L.global.cb;

        final boolean singlestep = L.singlestep;

        for (;;) {
            int op = code[pc] & 0xff;

            if (singlestep && cb.debugstep != null && op != LOP_PREPVARARGS && op != LOP_BREAK) {
                ci.savedpc = pc;
                luau_callhook(L, cb.debugstep, null);
                stack = L.stack;
                base = L.base;

                if (L.status != 0) return;
            }

            if (op == LOP_BREAK) {
                op = proto.debuginsn[pc] & 0xff;

                if (cb.debugbreak != null) {
                    ci.savedpc = pc;
                    luau_callhook(L, cb.debugbreak, null);
                    stack = L.stack;
                    base = L.base;

                    if (L.status != 0) return;
                }
            }

            final int insn = code[pc++];
            switch (op) {
                case LOP_NOP:
                    break;

                case LOP_LOADNIL:
                    stack[base + ((insn >>> 8) & 0xff)] = null;
                    break;

                case LOP_LOADB:
                    stack[base + ((insn >>> 8) & 0xff)] = ((insn >>> 16) & 0xff) != 0 ? Boolean.TRUE : Boolean.FALSE;
                    pc += insn >>> 24;
                    break;

                case LOP_LOADN:
                    stack[base + ((insn >>> 8) & 0xff)] = (double) (insn >> 16);
                    break;

                case LOP_LOADK:
                    stack[base + ((insn >>> 8) & 0xff)] = k[insn >> 16];
                    break;

                case LOP_MOVE:
                    stack[base + ((insn >>> 8) & 0xff)] = stack[base + ((insn >>> 16) & 0xff)];
                    break;

                case LOP_GETGLOBAL: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    String key = (String) k[code[pc++]];
                    LuaTable h = cl.env;
                    Object v = h.getstr(key);
                    if (v != null) {
                        stack[ra] = v;
                    } else {
                        ci.savedpc = pc;
                        v = luaV_gettable(L, h, key);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_GETUPVAL: {
                    Object ur = cl.upvals[(insn >>> 16) & 0xff];
                    stack[base + ((insn >>> 8) & 0xff)] = ur instanceof UpVal uv ? uv.get() : ur;
                    break;
                }

                case LOP_GETTABLEKS: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    String key = (String) k[code[pc++]];
                    if (rb instanceof LuaTable h) {
                        Object v = h.getstr(key);
                        if (v != null) {
                            stack[ra] = v;
                            break;
                        }
                        if (h.metatable == null) {
                            stack[ra] = null;
                            break;
                        }
                    } else if (rb instanceof LuaVector vec) {
                        if (key.length() == 1) {
                            int ic = (key.charAt(0) | ' ') - 'x';
                            if (ic >= 0 && ic < 3) {
                                stack[ra] = (double) (ic == 0 ? vec.x : ic == 1 ? vec.y : vec.z);
                                break;
                            }
                        }
                    }
                    ci.savedpc = pc;
                    Object v = luaV_gettable(L, rb, key);
                    stack = L.stack;
                    base = L.base;
                    stack[ra] = v;
                    break;
                }

                case LOP_SETTABLEKS: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    String key = (String) k[code[pc++]];
                    if (rb instanceof LuaTable h) {
                        int idx = h.findstr(key);
                        if (idx >= 0 && h.nval[idx] != null && !h.readonly) {
                            h.nval[idx] = stack[ra];
                            break;
                        } else if (fastnotm(h.metatable, Lua.TM_NEWINDEX) && !h.readonly) {
                            ci.savedpc = pc;
                            h.setstr(L, key, stack[ra]);
                            break;
                        }
                    }
                    ci.savedpc = pc;
                    luaV_settable(L, rb, key, stack[ra]);
                    stack = L.stack;
                    base = L.base;
                    break;
                }

                case LOP_GETTABLE: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof LuaTable h && rc instanceof Double dd) {
                        double indexd = dd;
                        int index = (int) indexd;
                        Object[] arr = h.array;
                        if (index - 1 >= 0 && index - 1 < arr.length && h.metatable == null && (double) index == indexd) {
                            stack[ra] = arr[index - 1];
                            break;
                        }
                    }
                    ci.savedpc = pc;
                    Object v = luaV_gettable(L, rb, rc);
                    stack = L.stack;
                    base = L.base;
                    stack[ra] = v;
                    break;
                }

                case LOP_SETTABLE: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof LuaTable h && rc instanceof Double dd) {
                        double indexd = dd;
                        int index = (int) indexd;
                        Object[] arr = h.array;
                        if (index - 1 >= 0 && index - 1 < arr.length && h.metatable == null && !h.readonly && (double) index == indexd) {
                            arr[index - 1] = stack[ra];
                            break;
                        }
                    }
                    ci.savedpc = pc;
                    luaV_settable(L, rb, rc, stack[ra]);
                    stack = L.stack;
                    base = L.base;
                    break;
                }

                case LOP_NAMECALL: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    String key = (String) k[code[pc++]];
                    if (rb instanceof LuaTable h) {
                        Object v = h.getstr(key);
                        if (v != null) {
                            stack[ra + 1] = rb;
                            stack[ra] = v;
                            break;
                        }
                        stack[ra + 1] = rb;
                        ci.savedpc = pc;
                        v = luaV_gettable(L, rb, key);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                        if (v == null) LDebug.luaG_methoderror(L, stack[ra + 1], key);
                    } else {
                        LuaTable mt = rb instanceof Userdata u ? u.metatable : (LObject.ttype(rb) >= 0 ? L.global.mt[LObject.ttype(rb)] : null);
                        Object fn = fasttm(L, mt, Lua.TM_NAMECALL);
                        if (fn != null) {
                            stack[ra + 1] = rb;
                            stack[ra] = fn;
                            L.namecall = key;
                        } else {
                            stack[ra + 1] = rb;
                            ci.savedpc = pc;
                            Object v = luaV_gettable(L, rb, key);
                            stack = L.stack;
                            base = L.base;
                            stack[ra] = v;
                            if (v == null) LDebug.luaG_methoderror(L, stack[ra + 1], key);
                        }
                    }
                    break;
                }

                case LOP_CALL: {
                    if (cb.interrupt != null) {
                        ci.savedpc = pc;
                        cb.interrupt.call(L, -1);
                        stack = L.stack;
                        base = L.base;
                        if (L.status != 0) {
                            ci.savedpc = pc - 1;
                            return;
                        }
                    }
                    int ra = base + ((insn >>> 8) & 0xff);
                    int nparams = ((insn >>> 16) & 0xff) - 1;
                    int nresults = (insn >>> 24) - 1;

                    int argtop = nparams == Lua.LUA_MULTRET ? L.top : ra + 1 + nparams;

                    if (!(stack[ra] instanceof Closure)) {
                        ci.savedpc = pc;
                        luaV_tryfuncTM(L, ra);
                        stack = L.stack;
                        argtop++;
                    }

                    Closure ccl = (Closure) stack[ra];
                    ci.savedpc = pc;

                    CallInfo nci = LDo.incr_ci(L);
                    nci.func = ra;
                    nci.p = ccl.isC ? null : ccl.p;
                    nci.base = ra + 1;
                    nci.top = argtop + ccl.stacksize;
                    nci.savedpc = 0;
                    nci.flags = 0;
                    nci.nresults = nresults;

                    L.base = nci.base;
                    L.top = argtop;

                    LDo.luaD_checkstackfornewci(L, ccl.stacksize);
                    stack = L.stack;

                    if (!ccl.isC) {
                        Proto p = ccl.p;
                        int argi = L.top;
                        int argend = L.base + p.numparams;
                        while (argi < argend) stack[argi++] = null;
                        L.top = p.is_vararg != 0 ? argi : nci.top;

                        ci = nci;
                        proto = p;
                        code = p.code;
                        pc = 0;
                        cl = ccl;
                        base = L.base;
                        k = p.k;
                    } else {
                        int n = ccl.f.call(L);

                        if (n < 0) return;

                        CallInfo cci = L.base_ci[L.ci];
                        CallInfo cip = L.base_ci[L.ci - 1];

                        stack = L.stack;
                        int res = cci.func;
                        int vali = L.top - n;
                        int valend = L.top;

                        int i;
                        for (i = nresults; i != 0 && vali < valend; i--) stack[res++] = stack[vali++];
                        while (i-- > 0) stack[res++] = null;

                        L.ci--;
                        L.base = cip.base;
                        L.top = nresults == Lua.LUA_MULTRET ? res : cip.top;

                        base = L.base;
                    }
                    break;
                }

                case LOP_RETURN: {
                    if (cb.interrupt != null) {
                        ci.savedpc = pc;
                        cb.interrupt.call(L, -1);
                        stack = L.stack;
                        base = L.base;
                        if (L.status != 0) {
                            ci.savedpc = pc - 1;
                            return;
                        }
                    }
                    int ra = base + ((insn >>> 8) & 0xff);
                    int b = ((insn >>> 16) & 0xff) - 1;

                    CallInfo cip = L.base_ci[L.ci - 1];

                    int res = ci.func;

                    int vali = ra;
                    int valend = b == Lua.LUA_MULTRET ? L.top : ra + b;

                    int nresults = ci.nresults;

                    int i;
                    for (i = nresults; i != 0 && vali < valend; i--) stack[res++] = stack[vali++];
                    while (i-- > 0) stack[res++] = null;

                    L.ci--;
                    L.base = cip.base;
                    L.top = nresults == Lua.LUA_MULTRET ? res : cip.top;

                    if ((ci.flags & Lua.LUA_CALLINFO_RETURN) != 0) return;

                    ci = cip;
                    cl = (Closure) stack[cip.func];
                    proto = cip.p;
                    code = proto.code;
                    k = proto.k;
                    pc = cip.savedpc;
                    base = L.base;
                    break;
                }

                case LOP_JUMP:
                    pc += insn >> 16;
                    break;

                case LOP_JUMPBACK:
                    if (cb.interrupt != null) {
                        ci.savedpc = pc;
                        cb.interrupt.call(L, -1);
                        stack = L.stack;
                        base = L.base;
                        if (L.status != 0) {
                            ci.savedpc = pc - 1;
                            return;
                        }
                    }
                    pc += insn >> 16;
                    break;

                case LOP_JUMPIF: {
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    pc += LObject.isfalse(ra) ? 0 : insn >> 16;
                    break;
                }

                case LOP_JUMPIFNOT: {
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    pc += LObject.isfalse(ra) ? insn >> 16 : 0;
                    break;
                }

                case LOP_JUMPIFEQ: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean eq;
                    if (ra instanceof Double x) {
                        eq = rb instanceof Double y && x.doubleValue() == y.doubleValue();
                    } else if (ra == null) {
                        eq = rb == null;
                    } else if (rb == null || ra.getClass() != rb.getClass()) {
                        eq = false;
                    } else {
                        ci.savedpc = pc + 1;
                        eq = luaV_equalval(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += eq ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPIFNOTEQ: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean eq;
                    if (ra instanceof Double x) {
                        eq = rb instanceof Double y && x.doubleValue() == y.doubleValue();
                    } else if (ra == null) {
                        eq = rb == null;
                    } else if (rb == null || ra.getClass() != rb.getClass()) {
                        eq = false;
                    } else {
                        ci.savedpc = pc + 1;
                        eq = luaV_equalval(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += !eq ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPIFLE: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean r;
                    if (ra instanceof Double x && rb instanceof Double y) r = x <= y;
                    else if (ra instanceof String x && rb instanceof String y) r = x.compareTo(y) <= 0;
                    else {
                        ci.savedpc = pc + 1;
                        r = luaV_lessequal(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += r ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPIFNOTLE: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean r;
                    if (ra instanceof Double x && rb instanceof Double y) r = x <= y;
                    else if (ra instanceof String x && rb instanceof String y) r = x.compareTo(y) <= 0;
                    else {
                        ci.savedpc = pc + 1;
                        r = luaV_lessequal(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += !r ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPIFLT: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean r;
                    if (ra instanceof Double x && rb instanceof Double y) r = x < y;
                    else if (ra instanceof String x && rb instanceof String y) r = x.compareTo(y) < 0;
                    else {
                        ci.savedpc = pc + 1;
                        r = luaV_lessthan(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += r ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPIFNOTLT: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    Object rb = stack[base + aux];
                    boolean r;
                    if (ra instanceof Double x && rb instanceof Double y) r = x < y;
                    else if (ra instanceof String x && rb instanceof String y) r = x.compareTo(y) < 0;
                    else {
                        ci.savedpc = pc + 1;
                        r = luaV_lessthan(L, ra, rb);
                        stack = L.stack;
                        base = L.base;
                    }
                    pc += !r ? insn >> 16 : 1;
                    break;
                }

                case LOP_ADD: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof Double x && rc instanceof Double y) {
                        stack[ra] = x + y;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_ADD, rb, rc);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_SUB: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof Double x && rc instanceof Double y) {
                        stack[ra] = x - y;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_SUB, rb, rc);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_MUL: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof Double x && rc instanceof Double y) {
                        stack[ra] = x * y;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_MUL, rb, rc);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_DIV: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    if (rb instanceof Double x && rc instanceof Double y) {
                        stack[ra] = x / y;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_DIV, rb, rc);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_ADDK: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object kv = k[insn >>> 24];
                    if (rb instanceof Double x) {
                        stack[ra] = x + (Double) kv;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_ADD, rb, kv);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_SUBK: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object kv = k[insn >>> 24];
                    if (rb instanceof Double x) {
                        stack[ra] = x - (Double) kv;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_SUB, rb, kv);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_MULK: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object kv = k[insn >>> 24];
                    if (rb instanceof Double x) {
                        stack[ra] = x * (Double) kv;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_MUL, rb, kv);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_DIVK: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object kv = k[insn >>> 24];
                    if (rb instanceof Double x) {
                        stack[ra] = x / (Double) kv;
                    } else {
                        ci.savedpc = pc;
                        Object v = luaV_arith(L, Lua.TM_DIV, rb, kv);
                        stack = L.stack;
                        base = L.base;
                        stack[ra] = v;
                    }
                    break;
                }

                case LOP_AND: {
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    stack[base + ((insn >>> 8) & 0xff)] = LObject.isfalse(rb) ? rb : rc;
                    break;
                }

                case LOP_OR: {
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    Object rc = stack[base + (insn >>> 24)];
                    stack[base + ((insn >>> 8) & 0xff)] = LObject.isfalse(rb) ? rc : rb;
                    break;
                }

                case LOP_ANDK: {
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    stack[base + ((insn >>> 8) & 0xff)] = LObject.isfalse(rb) ? rb : k[insn >>> 24];
                    break;
                }

                case LOP_ORK: {
                    Object rb = stack[base + ((insn >>> 16) & 0xff)];
                    stack[base + ((insn >>> 8) & 0xff)] = LObject.isfalse(rb) ? k[insn >>> 24] : rb;
                    break;
                }

                case LOP_NOT:
                    stack[base + ((insn >>> 8) & 0xff)] = LObject.isfalse(stack[base + ((insn >>> 16) & 0xff)]) ? Boolean.TRUE : Boolean.FALSE;
                    break;

                case LOP_FORNPREP: {
                    int ra = base + ((insn >>> 8) & 0xff);
                    if (!(stack[ra] instanceof Double) || !(stack[ra + 1] instanceof Double) || !(stack[ra + 2] instanceof Double)) {
                        ci.savedpc = pc;
                        luaV_prepareFORN(L, ra, ra + 1, ra + 2);
                    }
                    double limit = (Double) stack[ra];
                    double step = (Double) stack[ra + 1];
                    double idx = (Double) stack[ra + 2];
                    pc += (step > 0 ? idx <= limit : limit <= idx) ? 0 : insn >> 16;
                    break;
                }

                case LOP_FORNLOOP: {
                    if (cb.interrupt != null) {
                        ci.savedpc = pc;
                        cb.interrupt.call(L, -1);
                        stack = L.stack;
                        base = L.base;
                        if (L.status != 0) {
                            ci.savedpc = pc - 1;
                            return;
                        }
                    }
                    int ra = base + ((insn >>> 8) & 0xff);
                    double limit = (Double) stack[ra];
                    double step = (Double) stack[ra + 1];
                    double idx = (Double) stack[ra + 2] + step;
                    stack[ra + 2] = idx;
                    if (step > 0 ? idx <= limit : limit <= idx) pc += insn >> 16;
                    break;
                }

                case LOP_FORGLOOP: {
                    if (cb.interrupt != null) {
                        ci.savedpc = pc;
                        cb.interrupt.call(L, -1);
                        stack = L.stack;
                        base = L.base;
                        if (L.status != 0) {
                            ci.savedpc = pc - 1;
                            return;
                        }
                    }
                    int ra = base + ((insn >>> 8) & 0xff);
                    int aux = code[pc];

                    if (stack[ra] == null && stack[ra + 1] instanceof LuaTable h) {
                        int index = (Integer) stack[ra + 2];
                        int sizearray = h.array.length;

                        if (aux > 2) for (int i = 2; i < aux; ++i) stack[ra + 3 + i] = null;

                        if (aux < 0 && (index >= sizearray || h.array[index] == null)) {
                            pc++;
                            break;
                        }

                        boolean found = false;
                        while (index < sizearray) {
                            Object e = h.array[index];
                            if (e != null) {
                                stack[ra + 2] = index + 1;
                                stack[ra + 3] = (double) (index + 1);
                                stack[ra + 4] = e;
                                pc += insn >> 16;
                                found = true;
                                break;
                            }
                            index++;
                        }
                        if (found) break;

                        int sizenode = 1 << h.lsizenode;
                        while (index - sizearray >= 0 && index - sizearray < sizenode) {
                            int n = index - sizearray;
                            if (h.nval[n] != null) {
                                stack[ra + 2] = index + 1;
                                stack[ra + 3] = h.nkey[n];
                                stack[ra + 4] = h.nval[n];
                                pc += insn >> 16;
                                found = true;
                                break;
                            }
                            index++;
                        }
                        if (found) break;
                        pc++;
                        break;
                    } else {
                        stack[ra + 3 + 2] = stack[ra + 2];
                        stack[ra + 3 + 1] = stack[ra + 1];
                        stack[ra + 3] = stack[ra];

                        L.top = ra + 3 + 3;

                        ci.savedpc = pc;
                        boolean yielded = LDo.luaD_performcally(L, ra + 3, aux & 0xff);

                        if (yielded) return;

                        stack = L.stack;
                        base = L.base;
                        L.top = ci.top;

                        stack[ra + 2] = stack[ra + 3];

                        pc += stack[ra + 3] == null ? 1 : insn >> 16;
                    }
                    break;
                }

                case LOP_JUMPXEQKNIL: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    boolean isnil = ra == null;
                    boolean not = (aux >>> 31) != 0;
                    pc += isnil != not ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPXEQKB: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    boolean kb = (aux & 1) != 0;
                    boolean not = (aux >>> 31) != 0;
                    boolean eq = ra instanceof Boolean b && b == kb;
                    pc += eq != not ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPXEQKN: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    double kv = (Double) k[aux & 0xffffff];
                    boolean not = (aux >>> 31) != 0;
                    boolean eq = ra instanceof Double d && d == kv;
                    pc += eq != not ? insn >> 16 : 1;
                    break;
                }

                case LOP_JUMPXEQKS: {
                    int aux = code[pc];
                    Object ra = stack[base + ((insn >>> 8) & 0xff)];
                    String kv = (String) k[aux & 0xffffff];
                    boolean not = (aux >>> 31) != 0;
                    boolean eq = ra instanceof String s && s.equals(kv);
                    pc += eq != not ? insn >> 16 : 1;
                    break;
                }

                default: {
                    int npc = cold(L, ci, cl, code, k, insn, pc, op);
                    if (npc < 0) {
                        if (npc == EXIT) return;
                        ci = L.base_ci[L.ci];
                        cl = (Closure) L.stack[ci.func];
                        proto = ci.p;
                        code = proto.code;
                        k = proto.k;
                        pc = ci.savedpc;
                    } else {
                        pc = npc;
                    }
                    stack = L.stack;
                    base = L.base;
                    break;
                }
            }
        }
    }
}
