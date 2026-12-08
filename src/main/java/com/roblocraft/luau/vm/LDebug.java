package com.roblocraft.luau.vm;

public final class LDebug {
    private LDebug() {}

    public static int currentpc(CallInfo ci) {
        return ci.savedpc != 0 ? ci.savedpc - 1 : 0;
    }

    public static int currentline(CallInfo ci) {
        return luaG_getline(ci.p, currentpc(ci));
    }

    public static int luaG_getline(Proto p, int pc) {
        if (p.lineinfo == null) return 0;
        return p.abslineinfo[pc >> p.linegaplog2] + (p.lineinfo[pc] & 0xff);
    }

    public static boolean isLua(LuaState L, CallInfo ci) {
        return L.stack[ci.func] instanceof Closure c && !c.isC;
    }

    public static int lua_getargument(LuaState L, int level, int n) {
        if (Integer.compareUnsigned(level, L.ci) >= 0) return 0;
        CallInfo ci = L.base_ci[L.ci - level];
        Proto fp = ci.p;
        int res = 0;
        if (fp != null && n > 0) {
            if (n <= fp.numparams) {
                L.pushvalueRaw(L.stack[ci.base + (n - 1)]);
                res = 1;
            } else if (fp.is_vararg != 0 && n < ci.base - ci.func) {
                L.pushvalueRaw(L.stack[ci.func + n]);
                res = 1;
            }
        }
        return res;
    }

    public static String lua_getlocal(LuaState L, int level, int n) {
        if (Integer.compareUnsigned(level, L.ci) >= 0) return null;
        CallInfo ci = L.base_ci[L.ci - level];
        Proto fp = ci.p;
        LocVar var = fp != null ? luaF_getlocal(fp, n, currentpc(ci)) : null;
        if (var != null) L.pushvalueRaw(L.stack[ci.base + var.reg]);
        return var != null ? var.varname : null;
    }

    public static String lua_setlocal(LuaState L, int level, int n) {
        if (Integer.compareUnsigned(level, L.ci) >= 0) return null;
        CallInfo ci = L.base_ci[L.ci - level];
        Proto fp = ci.p;
        LocVar var = fp != null ? luaF_getlocal(fp, n, currentpc(ci)) : null;
        if (var != null) L.stack[ci.base + var.reg] = L.stack[L.top - 1];
        L.top--;
        return var != null ? var.varname : null;
    }

    public static LocVar luaF_getlocal(Proto f, int local_number, int pc) {
        for (int i = 0; i < f.locvars.length; i++) {
            if (pc >= f.locvars[i].startpc && pc < f.locvars[i].endpc) {
                local_number--;
                if (local_number == 0) return f.locvars[i];
            }
        }
        return null;
    }

    private static Closure auxgetinfo(LuaState L, String what, LuaDebug ar, Closure f, CallInfo ci) {
        Closure cl = null;
        for (int w = 0; w < what.length(); w++) {
            switch (what.charAt(w)) {
                case 's' -> {
                    if (f.isC) {
                        ar.source = "=[C]";
                        ar.what = "C";
                        ar.linedefined = -1;
                        ar.short_src = "[C]";
                    } else {
                        Proto p = ci != null ? ci.p : f.p;
                        String source = p.source;
                        ar.source = source;
                        ar.what = "Lua";
                        ar.linedefined = p.linedefined;
                        ar.short_src = LObject.chunkid(source);
                    }
                }
                case 'l' -> {
                    if (ci != null) ar.currentline = isLua(L, ci) ? currentline(ci) : -1;
                    else ar.currentline = f.isC ? -1 : f.p.linedefined;
                }
                case 'u' -> ar.nupvals = f.nupvalues;
                case 'a' -> {
                    if (f.isC) {
                        ar.isvararg = true;
                        ar.nparams = 0;
                    } else {
                        Proto p = ci != null ? ci.p : f.p;
                        ar.isvararg = p.is_vararg != 0;
                        ar.nparams = p.numparams;
                    }
                }
                case 'p' -> {
                    if (f.isC) {
                        ar.protoid = 0;
                        ar.bytecodeid = -1;
                    } else {
                        Proto p = ci != null ? ci.p : f.p;
                        ar.protoid = p.funid;
                        ar.bytecodeid = p.bytecodeid;
                    }
                }
                case 'n' -> ar.name = getfuncname(f);
                case 'f' -> cl = f;
                default -> {
                }
            }
        }
        return cl;
    }

    public static int lua_stackdepth(LuaState L) {
        return L.ci;
    }

    public static int lua_getinfo(LuaState L, int level, String what, LuaDebug ar) {
        Closure f = null;
        CallInfo ci = null;
        if (level < 0) {
            if (-level > L.top - L.base) return 0;
            Object func = L.stack[L.top + level];
            if (!(func instanceof Closure c)) return 0;
            f = c;
        } else if (Integer.compareUnsigned(level, L.ci) < 0) {
            ci = L.base_ci[L.ci - level];
            f = (Closure) L.stack[ci.func];
        }
        if (f != null) {
            Closure fcl = auxgetinfo(L, what, ar, f, ci);
            if (fcl != null) L.pushvalueRaw(fcl);
        }
        return f != null ? 1 : 0;
    }

    public static String getfuncname(Closure cl) {
        if (cl.isC) return cl.debugname;
        return cl.p.debugname;
    }

    public static void luaG_typeerror(LuaState L, Object o, String op) {
        String t = LObject.objtypename(L, o);
        luaG_runerror(L, "attempt to %s a %s value", op, t);
    }

    public static void luaG_forerror(LuaState L, Object o, String what) {
        String t = LObject.objtypename(L, o);
        luaG_runerror(L, "invalid 'for' %s (number expected, got %s)", what, t);
    }

    public static void luaG_concaterror(LuaState L, Object p1, Object p2) {
        String t1 = LObject.objtypename(L, p1);
        String t2 = LObject.objtypename(L, p2);
        luaG_runerror(L, "attempt to concatenate %s with %s", t1, t2);
    }

    public static void luaG_aritherror(LuaState L, Object p1, Object p2, int op) {
        String t1 = LObject.objtypename(L, p1);
        String t2 = LObject.objtypename(L, p2);
        String opname = Lua.luaT_eventname[op].substring(2);
        if (t1.equals(t2)) luaG_runerror(L, "attempt to perform arithmetic (%s) on %s", opname, t1);
        else luaG_runerror(L, "attempt to perform arithmetic (%s) on %s and %s", opname, t1, t2);
    }

    public static void luaG_ordererror(LuaState L, Object p1, Object p2, int op) {
        String t1 = LObject.objtypename(L, p1);
        String t2 = LObject.objtypename(L, p2);
        String opname = op == Lua.TM_LT ? "<" : op == Lua.TM_LE ? "<=" : "==";
        luaG_runerror(L, "attempt to compare %s %s %s", t1, opname, t2);
    }

    public static void luaG_indexerror(LuaState L, Object p1, Object p2) {
        String t1 = LObject.objtypename(L, p1);
        String t2 = LObject.objtypename(L, p2);
        String key = p2 instanceof String s ? s : null;
        if (key != null && key.length() <= 64) luaG_runerror(L, "attempt to index %s with '%s'", t1, key);
        else luaG_runerror(L, "attempt to index %s with %s", t1, t2);
    }

    public static void luaG_methoderror(LuaState L, Object p1, String p2) {
        String t1 = LObject.objtypename(L, p1);
        luaG_runerror(L, "attempt to call missing method '%s' of %s", p2, t1);
    }

    public static void luaG_readonlyerror(LuaState L) {
        luaG_runerror(L, "attempt to modify a readonly table");
    }

    public static void pusherror(LuaState L, String msg) {
        CallInfo ci = L.base_ci[L.ci];
        if (L.ci > 0 && isLua(L, ci)) {
            String source = ci.p.source;
            String chunkid = LObject.chunkid(source);
            int line = currentline(ci);
            L.pushstringRaw(LObject.vfstring("%s:%d: %s", chunkid, line, msg));
        } else {
            L.pushstringRaw(msg);
        }
    }

    public static void luaG_runerror(LuaState L, String fmt, Object... args) {
        String result = LObject.vfstring(fmt, args);
        L.rawcheckstack(1);
        pusherror(L, result);
        throw new LuaException(Lua.LUA_ERRRUN);
    }

    public static void luaG_pusherror(LuaState L, String error) {
        L.rawcheckstack(1);
        pusherror(L, error);
    }

    private static void append(StringBuilder buf, String data) {
        int copy = buf.length() + data.length() >= 4096 ? 4096 - buf.length() - 1 : data.length();
        buf.append(data, 0, copy);
    }

    public static String lua_debugtrace(LuaState L) {
        final int limit1 = 10;
        final int limit2 = 10;
        int depth = L.ci;
        StringBuilder buf = new StringBuilder();
        LuaDebug ar = new LuaDebug();
        for (int level = 0; lua_getinfo(L, level, "sln", ar) != 0; ++level) {
            if (ar.source != null) append(buf, ar.short_src);
            if (ar.currentline > 0) append(buf, ":" + ar.currentline);
            if (ar.name != null) {
                append(buf, " function ");
                append(buf, ar.name);
            }
            append(buf, "\n");
            if (depth > limit1 + limit2 && level == limit1 - 1) {
                append(buf, "... (+" + (depth - limit1 - limit2) + " frames)\n");
                level = depth - limit2 - 1;
            }
        }
        return buf.toString();
    }

    public static void luaG_breakpoint(LuaState L, Proto p, int line, boolean enable) {
        if (p.lineinfo != null) {
            for (int i = 0; i < p.code.length; ++i) {
                if ((p.code[i] & 0xff) == com.roblocraft.luau.bytecode.Bytecode.LOP_PREPVARARGS) continue;

                if (luaG_getline(p, i) != line) continue;

                if (p.debuginsn == null) {
                    p.debuginsn = new byte[p.code.length];
                    for (int j = 0; j < p.code.length; ++j) p.debuginsn[j] = (byte) (p.code[j] & 0xff);
                }

                int op = enable ? com.roblocraft.luau.bytecode.Bytecode.LOP_BREAK : (p.debuginsn[i] & 0xff);

                p.code[i] &= ~0xff;
                p.code[i] |= op;

                break;
            }
        }

        for (Proto c : p.p) luaG_breakpoint(L, c, line, enable);
    }

    public static boolean luaG_onbreak(LuaState L) {
        if (L.ci == 0) return false;

        CallInfo ci = L.base_ci[L.ci];
        if (!isLua(L, ci)) return false;

        return (ci.p.code[ci.savedpc] & 0xff) == com.roblocraft.luau.bytecode.Bytecode.LOP_BREAK;
    }

    private static int getnextline(Proto p, int line) {
        int closest = -1;

        if (p.lineinfo != null) {
            for (int i = 0; i < p.code.length; ++i) {
                if ((p.code[i] & 0xff) == com.roblocraft.luau.bytecode.Bytecode.LOP_PREPVARARGS) continue;

                int candidate = luaG_getline(p, i);

                if (candidate == line) return line;

                if (candidate > line && (closest == -1 || candidate < closest)) closest = candidate;
            }
        }

        for (Proto c : p.p) {
            int candidate = getnextline(c, line);

            if (candidate == line) return line;

            if (candidate > line && (closest == -1 || candidate < closest)) closest = candidate;
        }

        return closest;
    }

    public static int lua_breakpoint(LuaState L, int funcindex, int line, boolean enabled) {
        Closure func = (Closure) L.luaA_toobject(funcindex);

        Proto p = func.p;

        int target = getnextline(p, line);

        if (target != -1) luaG_breakpoint(L, p, target, enabled);

        return target;
    }

    public interface LuaCoverage {
        void call(Object context, String function, int linedefined, int depth, int[] hits, int size);
    }

    private static void getcoverage(Proto p, int depth, int[] buffer, int size, Object context, LuaCoverage callback) {
        java.util.Arrays.fill(buffer, 0, size, -1);

        for (int i = 0; i < p.code.length; ++i) {
            int insn = p.code[i];
            if ((insn & 0xff) != com.roblocraft.luau.bytecode.Bytecode.LOP_COVERAGE) continue;

            int line = luaG_getline(p, i);
            int hits = insn >> 8;

            buffer[line] = buffer[line] < hits ? hits : buffer[line];
        }

        callback.call(context, p.debugname, p.linedefined, depth, buffer, size);

        for (Proto c : p.p) getcoverage(c, depth + 1, buffer, size, context, callback);
    }

    public static void lua_getcoverage(LuaState L, int funcindex, Object context, LuaCoverage callback) {
        Closure func = (Closure) L.luaA_toobject(funcindex);

        Proto p = func.p;

        int size = getmaxline(p) + 1;
        if (size == 0) return;

        int[] buffer = new int[size];

        getcoverage(p, 0, buffer, size, context, callback);
    }

    public static int getmaxline(Proto p) {
        int result = -1;
        for (int i = 0; i < p.code.length; ++i) {
            int line = luaG_getline(p, i);
            result = Math.max(result, line);
        }
        for (Proto c : p.p) result = Math.max(result, getmaxline(c));
        return result;
    }
}
