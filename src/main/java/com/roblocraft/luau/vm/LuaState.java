package com.roblocraft.luau.vm;

import static com.roblocraft.luau.vm.Lua.*;

public final class LuaState extends LuaStateBase {
    private static final long CLOCK_START = System.nanoTime();

    public LuaState() {}

    public static LuaState luaL_newstate() {
        GlobalState g = new GlobalState();
        LuaState L = new LuaState();
        L.global = g;
        g.mainthread = L;
        g.rngstate = 0x853c49e6748fea9bL ^ System.nanoTime();
        L.stack_init();
        L.gt = new LuaTable(L, 0, 2);
        g.registry = new LuaTable(L, 0, 2);
        for (int i = 0; i < LUA_T_COUNT; i++) g.ttname[i] = luaT_typenames[i];
        for (int i = 0; i < TM_N; i++) g.tmname[i] = luaT_eventname[i];
        LuaTable wt = new LuaTable(L, 0, 0);
        LuaTable wmt = new LuaTable(L, 0, 1);
        wmt.setstr(L, g.tmname[TM_MODE], "v");
        wt.metatable = wmt;
        g.weakregistry = wt;
        g.GCthreshold = 4 * g.totalbytes;
        return L;
    }

    private void stack_init() {
        base_ci = new CallInfo[BASIC_CI_SIZE];
        for (int i = 0; i < BASIC_CI_SIZE; i++) base_ci[i] = new CallInfo();
        ci = 0;
        size_ci = BASIC_CI_SIZE;
        stacksize = BASIC_STACK_SIZE + EXTRA_STACK;
        stack = new Object[stacksize];
        top = 0;
        stack_last = stacksize - EXTRA_STACK;
        CallInfo c = base_ci[0];
        c.func = top;
        c.p = null;
        stack[top++] = null;
        base = c.base = top;
        c.top = top + LUA_MINSTACK;
    }

    public LuaState lua_newthread() {
        LuaState L1 = new LuaState();
        L1.global = global;
        L1.stack_init();
        L1.gt = gt;
        L1.singlestep = singlestep;
        global.alloc(512);
        ensure_stack(1);
        stack[top] = L1;
        api_incr_top();
        if (global.cb.userthread != null) global.cb.userthread.call(this, L1);
        return L1;
    }

    public LuaState lua_mainthread() {
        return global.mainthread;
    }

    public void lua_resetthread() {
        LFunc.luaF_close(this, 0);
        CallInfo c = base_ci[0];
        c.p = null;
        c.func = 0;
        c.base = 1;
        c.top = c.base + LUA_MINSTACK;
        stack[0] = null;
        ci = 0;
        if (size_ci != BASIC_CI_SIZE) LDo.luaD_reallocCI(this, BASIC_CI_SIZE);
        status = LUA_OK;
        base = base_ci[ci].base;
        top = base_ci[ci].base;
        nCcalls = baseCcalls = 0;
        if (stacksize != BASIC_STACK_SIZE + EXTRA_STACK) LDo.luaD_reallocstack(this, BASIC_STACK_SIZE, false);
        for (int i = 0; i < stacksize; i++) stack[i] = null;
        finalizers = null;
    }

    public int lua_isthreadreset() {
        return ci == 0 && status == LUA_OK && top == base ? 1 : 0;
    }

    private void api_incr_top() {
        top++;
    }

    public void pushvalueRaw(Object o) {
        ensure_stack(1);
        stack[top] = o;
        top++;
    }

    public void pushstringRaw(String s) {
        LDo.luaD_checkstack(this, 1);
        stack[top] = s;
        top++;
    }

    public void rawcheckstack(int size) {
        LDo.luaD_checkstack(this, size);
        LDo.expandstacklimit(this, top + size);
    }

    public void lua_rawcheckstack(int size) {
        rawcheckstack(size);
    }

    private void ensure_stack(int size) {
        if (top + size > base_ci[ci].top && lua_checkstack(size) == 0) {
            pushstringRaw("stack overflow");
            lua_error();
        }
    }

    public Closure curr_func() {
        return (Closure) stack[base_ci[ci].func];
    }

    public LuaTable getcurrenv() {
        if (ci == 0) return gt;
        return curr_func().env;
    }

    private Object pseudo2addr(int idx) {
        switch (idx) {
            case LUA_REGISTRYINDEX:
                return global.registry;
            case LUA_ENVIRONINDEX:
                return getcurrenv();
            case LUA_GLOBALSINDEX:
                return gt;
            default: {
                Closure func = curr_func();
                idx = LUA_GLOBALSINDEX - idx;
                if (idx <= func.nupvalues) {
                    Object u = func.upvals[idx - 1];
                    return u;
                }
                return NONE;
            }
        }
    }

    public Object index2addr(int idx) {
        if (idx > 0) {
            int o = base + (idx - 1);
            return o >= top ? NONE : stack[o];
        } else if (idx > LUA_REGISTRYINDEX) {
            return stack[top + idx];
        } else {
            return pseudo2addr(idx);
        }
    }

    public Object luaA_toobject(int idx) {
        Object o = index2addr(idx);
        return o == NONE ? null : o;
    }

    public int lua_checkstack(int size) {
        int res = 1;
        if (size > LUAI_MAXCSTACK || (top - base + size) > LUAI_MAXCSTACK) {
            res = 0;
        } else if (size > 0) {
            if (LDo.stacklimitreached(this, size)) {
                final int sz = size;
                if (LDo.rawrunprotected(this, l -> LDo.luaD_growstack(l, sz)) != LUA_OK) return 0;
            }
            LDo.expandstacklimit(this, top + size);
        }
        return res;
    }

    public int lua_absindex(int idx) {
        return idx > 0 || lua_ispseudo(idx) ? idx : (top - base) + idx + 1;
    }

    public int lua_gettop() {
        return top - base;
    }

    public void lua_settop(int idx) {
        if (idx >= 0) {
            ensure_stack(idx - (top - base));
            while (top < base + idx) stack[top++] = null;
            top = base + idx;
        } else {
            top += idx + 1;
        }
    }

    public void lua_pop(int n) {
        lua_settop(-n - 1);
    }

    public void lua_remove(int idx) {
        int p = slotOf(idx);
        while (++p < top) stack[p - 1] = stack[p];
        top--;
    }

    public void lua_insert(int idx) {
        int p = slotOf(idx);
        for (int q = top; q > p; q--) stack[q] = stack[q - 1];
        stack[p] = stack[top];
    }

    public void lua_replace(int idx) {
        Object v = stack[top - 1];
        if (idx == LUA_ENVIRONINDEX) {
            curr_func().env = (LuaTable) v;
        } else if (idx == LUA_GLOBALSINDEX) {
            gt = (LuaTable) v;
        } else if (idx < LUA_GLOBALSINDEX) {
            Closure f = curr_func();
            int ui = LUA_GLOBALSINDEX - idx - 1;
            f.upvals[ui] = v;
        } else if (idx == LUA_REGISTRYINDEX) {
            global.registry = (LuaTable) v;
        } else {
            stack[slotOf(idx)] = v;
        }
        top--;
    }

    private int slotOf(int idx) {
        if (idx > 0) return base + idx - 1;
        return top + idx;
    }

    public void lua_pushvalue(int idx) {
        ensure_stack(1);
        Object o = index2addr(idx);
        stack[top] = o == NONE ? null : o;
        api_incr_top();
    }

    public void lua_xmove(LuaState to, int n) {
        if (this == to) return;
        to.ensure_stack(n);
        int ftop = top - n;
        for (int i = 0; i < n; i++) to.stack[to.top + i] = stack[ftop + i];
        top = ftop;
        to.top += n;
    }

    public void lua_xpush(LuaState to, int idx) {
        to.ensure_stack(1);
        Object o = index2addr(idx);
        to.stack[to.top] = o == NONE ? null : o;
        to.top++;
    }

    public int lua_type(int idx) {
        Object o = index2addr(idx);
        if (o == NONE) return LUA_TNONE;
        return LObject.ttype(o);
    }

    public boolean lua_isnone(int idx) {
        return lua_type(idx) == LUA_TNONE;
    }

    public boolean lua_isnoneornil(int idx) {
        return lua_type(idx) <= 0;
    }

    public boolean lua_isnil(int idx) {
        return lua_type(idx) == LUA_TNIL;
    }

    public boolean lua_isboolean(int idx) {
        return lua_type(idx) == LUA_TBOOLEAN;
    }

    public boolean lua_istable(int idx) {
        return lua_type(idx) == LUA_TTABLE;
    }

    public boolean lua_isfunction(int idx) {
        return lua_type(idx) == LUA_TFUNCTION;
    }

    public boolean lua_isvector(int idx) {
        return lua_type(idx) == LUA_TVECTOR;
    }

    public boolean lua_isthread(int idx) {
        return lua_type(idx) == LUA_TTHREAD;
    }

    public boolean lua_isbuffer(int idx) {
        return lua_type(idx) == LUA_TBUFFER;
    }

    public boolean lua_islightuserdata(int idx) {
        return lua_type(idx) == LUA_TLIGHTUSERDATA;
    }

    public String lua_typename(int t) {
        return t == LUA_TNONE ? "no value" : luaT_typenames[t];
    }

    public boolean lua_iscfunction(int idx) {
        return index2addr(idx) instanceof Closure c && c.isC;
    }

    public boolean lua_isLfunction(int idx) {
        return index2addr(idx) instanceof Closure c && !c.isC;
    }

    public boolean lua_isnumber(int idx) {
        Object o = index2addr(idx);
        return o instanceof Double || (o instanceof String s && LObject.str2num(s) != null);
    }

    public boolean lua_isstring(int idx) {
        int t = lua_type(idx);
        return t == LUA_TSTRING || t == LUA_TNUMBER;
    }

    public boolean lua_isuserdata(int idx) {
        Object o = index2addr(idx);
        return o instanceof Userdata || o instanceof LightUserdata;
    }

    public boolean lua_rawequal(int i1, int i2) {
        Object a = index2addr(i1);
        Object b = index2addr(i2);
        if (a == NONE || b == NONE) return false;
        return LObject.rawequal(a, b);
    }

    public boolean lua_equal(int i1, int i2) {
        Object a = index2addr(i1);
        Object b = index2addr(i2);
        if (a == NONE || b == NONE) return false;
        return LVM.equalobj(this, a, b);
    }

    public boolean lua_lessthan(int i1, int i2) {
        Object a = index2addr(i1);
        Object b = index2addr(i2);
        if (a == NONE || b == NONE) return false;
        return LVM.luaV_lessthan(this, a, b);
    }

    public double lua_tonumberx(int idx, boolean[] isnum) {
        Object o = index2addr(idx);
        Double d = o instanceof Double x ? x : o instanceof String s ? LObject.str2num(s) : null;
        if (isnum != null) isnum[0] = d != null;
        return d != null ? d : 0;
    }

    public double lua_tonumber(int idx) {
        return lua_tonumberx(idx, null);
    }

    public int lua_tointegerx(int idx, boolean[] isnum) {
        double d = lua_tonumberx(idx, isnum);
        return LVM.num2int(d);
    }

    public int lua_tointeger(int idx) {
        return lua_tointegerx(idx, null);
    }

    public int lua_tounsignedx(int idx, boolean[] isnum) {
        double d = lua_tonumberx(idx, isnum);
        return (int) LVM.num2long(d);
    }

    public int lua_tounsigned(int idx) {
        return lua_tounsignedx(idx, null);
    }

    public LuaVector lua_tovector(int idx) {
        return index2addr(idx) instanceof LuaVector v ? v : null;
    }

    public boolean lua_toboolean(int idx) {
        Object o = index2addr(idx);
        return o != NONE && !LObject.isfalse(o);
    }

    public String lua_tolstring(int idx) {
        Object o = index2addr(idx);
        if (o instanceof String s) return s;
        if (o instanceof Double d) {
            String s = LObject.num2str(d);
            if (idx > LUA_REGISTRYINDEX) stack[slotOf(idx)] = s;
            return s;
        }
        return null;
    }

    public String lua_tostring(int idx) {
        return lua_tolstring(idx);
    }

    public String lua_tostringatom(int idx) {
        return lua_tostringatom(idx, null);
    }

    public String lua_namecallatom() {
        return lua_namecallatom(null);
    }

    public int lua_objlen(int idx) {
        Object o = index2addr(idx);
        if (o instanceof String s) return s.length();
        if (o instanceof Userdata u) return u.len;
        if (o instanceof LuaBuffer b) return b.data.length;
        if (o instanceof LuaTable t) return t.getn();
        return 0;
    }

    public LuaCFunction lua_tocfunction(int idx) {
        return index2addr(idx) instanceof Closure c && c.isC ? c.f : null;
    }

    public Object lua_tolightuserdata(int idx) {
        return index2addr(idx) instanceof LightUserdata l ? l.p : null;
    }

    public Object lua_touserdata(int idx) {
        Object o = index2addr(idx);
        if (o instanceof Userdata u) return u.data;
        if (o instanceof LightUserdata l) return l.p;
        return null;
    }

    public Object lua_touserdatatagged(int idx, int tag) {
        return index2addr(idx) instanceof Userdata u && u.tag == tag ? u.data : null;
    }

    public Userdata lua_touserdataobj(int idx) {
        return index2addr(idx) instanceof Userdata u ? u : null;
    }

    public int lua_userdatatag(int idx) {
        return index2addr(idx) instanceof Userdata u ? u.tag : -1;
    }

    public int lua_lightuserdatatag(int idx) {
        return index2addr(idx) instanceof LightUserdata l ? l.tag : -1;
    }

    public LuaState lua_tothread(int idx) {
        return index2addr(idx) instanceof LuaState t ? t : null;
    }

    public byte[] lua_tobuffer(int idx) {
        return index2addr(idx) instanceof LuaBuffer b ? b.data : null;
    }

    public Object lua_topointer(int idx) {
        Object o = index2addr(idx);
        if (o == NONE || o == null || o instanceof Double || o instanceof Boolean || o instanceof LuaVector) return null;
        if (o instanceof Userdata u) return u.data != null ? u.data : u;
        if (o instanceof LightUserdata l) return l.p;
        return o;
    }

    public void lua_pushnil() {
        ensure_stack(1);
        stack[top] = null;
        api_incr_top();
    }

    public void lua_pushnumber(double n) {
        ensure_stack(1);
        stack[top] = n;
        api_incr_top();
    }

    public void lua_pushinteger(int n) {
        ensure_stack(1);
        stack[top] = (double) n;
        api_incr_top();
    }

    public void lua_pushunsigned(int u) {
        ensure_stack(1);
        stack[top] = (double) Integer.toUnsignedLong(u);
        api_incr_top();
    }

    public void lua_pushvector(float x, float y, float z) {
        ensure_stack(1);
        stack[top] = new LuaVector(x, y, z);
        api_incr_top();
    }

    public void lua_pushlstring(String s) {
        LuaGC.checkGC(this);
        LMem.checkstring(this, s.length());
        ensure_stack(1);
        global.alloc(LuaGC.sizestring(s));
        stack[top] = s;
        api_incr_top();
    }

    public void lua_pushstring(String s) {
        if (s == null) lua_pushnil();
        else lua_pushlstring(s);
    }

    public String lua_pushfstring(String fmt, Object... args) {
        String s = LObject.vfstring(fmt, args);
        lua_pushlstring(s);
        return s;
    }

    public void lua_pushcfunction(LuaCFunction f, String debugname) {
        lua_pushcclosurek(f, debugname, 0, null);
    }

    public void lua_pushcclosurek(LuaCFunction fn, String debugname, int nup, LuaContinuation cont) {
        LuaGC.checkGC(this);
        ensure_stack(1);
        Closure cl = LFunc.luaF_newCclosure(this, nup, getcurrenv());
        cl.f = fn;
        cl.cont = cont;
        cl.debugname = debugname;
        top -= nup;
        while (nup-- > 0) cl.upvals[nup] = stack[top + nup];
        stack[top] = cl;
        api_incr_top();
    }

    public void lua_pushboolean(boolean b) {
        ensure_stack(1);
        stack[top] = b ? Boolean.TRUE : Boolean.FALSE;
        api_incr_top();
    }

    public void lua_pushlightuserdatatagged(Object p, int tag) {
        ensure_stack(1);
        stack[top] = new LightUserdata(p, tag);
        api_incr_top();
    }

    public void lua_pushlightuserdata(Object p) {
        lua_pushlightuserdatatagged(p, 0);
    }

    public int lua_pushthread() {
        ensure_stack(1);
        stack[top] = this;
        api_incr_top();
        return global.mainthread == this ? 1 : 0;
    }

    public Userdata lua_newuserdatatagged(Object data, int tag) {
        LuaGC.checkGC(this);
        ensure_stack(1);
        Userdata u = new Userdata();
        u.data = data;
        u.tag = tag;
        u.len = 0;
        global.alloc(LuaGC.SIZEOF_UDATA);
        global.udatalist.add(u);
        stack[top] = u;
        api_incr_top();
        return u;
    }

    public Userdata lua_newuserdatadtor(Object data, LuaDestructor dtor) {
        Userdata u = lua_newuserdatatagged(data, UTAG_IDTOR);
        u.dtor = dtor;
        return u;
    }

    public void lua_setuserdatadtor(int tag, LuaDestructor dtor) {
        global.udatagc[tag] = dtor;
    }

    public LuaDestructor lua_getuserdatadtor(int tag) {
        return global.udatagc[tag];
    }

    public void lua_close() {
        LuaState L = global.mainthread;
        LFunc.luaF_close(L, 0);
        LuaGC.freeall(L);
        global.closed = true;
    }

    public String lua_getupvalue(int funcindex, int n) {
        ensure_stack(1);
        Object fi = index2addr(funcindex);
        if (!(fi instanceof Closure f)) return null;
        Object val;
        String name;
        if (f.isC) {
            if (!(1 <= n && n <= f.nupvalues)) return null;
            val = f.upvals[n - 1];
            name = "";
        } else {
            Proto p = f.p;
            if (!(1 <= n && n <= p.nups)) return null;
            Object r = f.upvals[n - 1];
            val = r instanceof UpVal uv ? uv.get() : r;
            name = (1 <= n && n <= p.upvalues.length) ? p.upvalues[n - 1] : "";
        }
        stack[top] = val;
        api_incr_top();
        return name;
    }

    public String lua_setupvalue(int funcindex, int n) {
        Object fi = index2addr(funcindex);
        if (!(fi instanceof Closure f)) return null;
        String name;
        if (f.isC) {
            if (!(1 <= n && n <= f.nupvalues)) return null;
            top--;
            f.upvals[n - 1] = stack[top];
            return "";
        } else {
            Proto p = f.p;
            if (!(1 <= n && n <= p.nups)) return null;
            name = (1 <= n && n <= p.upvalues.length) ? p.upvalues[n - 1] : "";
            top--;
            Object r = f.upvals[n - 1];
            if (r instanceof UpVal uv) uv.set(stack[top]);
            else f.upvals[n - 1] = stack[top];
            return name;
        }
    }

    public int lua_rawgetptagged(int idx, Object p, int tag) {
        ensure_stack(1);
        LuaTable t = (LuaTable) index2addr(idx);
        Object v = t.getp(p, tag);
        stack[top] = v;
        api_incr_top();
        return LObject.ttype(v);
    }

    public int lua_rawgetp(int idx, Object p) {
        return lua_rawgetptagged(idx, p, 0);
    }

    public void lua_rawsetptagged(int idx, Object p, int tag) {
        LuaTable t = (LuaTable) index2addr(idx);
        if (t.readonly) LDebug.luaG_readonlyerror(this);
        t.setp(this, p, tag, stack[top - 1]);
        top--;
    }

    public void lua_rawsetp(int idx, Object p) {
        lua_rawsetptagged(idx, p, 0);
    }

    public Object lua_tolightuserdatatagged(int idx, int tag) {
        return index2addr(idx) instanceof LightUserdata l && l.tag == tag ? l.p : null;
    }

    public int atomof(String s) {
        Integer a = global.atoms.get(s);
        if (a != null) return a;
        if (global.cb.useratom == null) return -32768;
        int v = global.cb.useratom.call(this, s);
        global.atoms.put(s, v);
        return v;
    }

    public String lua_tostringatom(int idx, int[] atom) {
        if (!(index2addr(idx) instanceof String s)) return null;
        if (atom != null) atom[0] = atomof(s);
        return s;
    }

    public String lua_tolstringatom(int idx, int[] atom) {
        return lua_tostringatom(idx, atom);
    }

    public String lua_namecallatom(int[] atom) {
        String s = namecall;
        if (s == null) return null;
        if (atom != null) atom[0] = atomof(s);
        return s;
    }

    public void lua_callhook(LuaCallbacks.DebugHook hook, Object userdata) {
        LVM.luau_callhook(this, hook, userdata);
    }

    public void lua_singlestep(boolean enabled) {
        singlestep = enabled;
    }

    public int lua_breakpoint(int funcindex, int line, boolean enabled) {
        return LDebug.lua_breakpoint(this, funcindex, line, enabled);
    }

    public boolean lua_atbreakpoint() {
        return LDebug.luaG_onbreak(this);
    }

    public void lua_getcoverage(int funcindex, Object context, LDebug.LuaCoverage callback) {
        LDebug.lua_getcoverage(this, funcindex, context, callback);
    }

    public int lua_registeruserdatadirectaccess(int tag, Object get, Object set, Object namecall) {
        LuaTable h = global.udatamt[tag];
        if (h == null) return 0;

        Object[] d = global.udatadirect[tag];
        if (d == null) d = global.udatadirect[tag] = new Object[6];

        Object indextm = LVM.fasttm(this, h, TM_INDEX);
        if (indextm != null) {
            d[0] = indextm;
            d[1] = get;
        }

        Object newindextm = LVM.fasttm(this, h, TM_NEWINDEX);
        if (newindextm != null) {
            d[2] = newindextm;
            d[3] = set;
        }

        Object namecalltm = LVM.fasttm(this, h, TM_NAMECALL);
        if (namecalltm != null) {
            d[4] = namecalltm;
            d[5] = namecall;
        }

        return 1;
    }

    public void lua_setuserdatamark(int tag, LuaDestructor markfn) {
        global.udatamark[tag] = markfn;
    }

    public void lua_setembeddergc(LuaEmbedderGc fn) {
        global.embeddergc = fn;
    }

    public int lua_weakref(int idx) {
        int ref = LUA_REFNIL;
        Object p = index2addr(idx);
        if (p != null && p != NONE) {
            LuaTable weakregistry = global.weakregistry;

            if (global.weakregistryfree != 0) {
                ref = global.weakregistryfree;
                global.weakregistryfree = (int) (double) (Double) weakregistry.getnum(ref);
                weakregistry.setnum(this, ref, p);
            } else {
                ref = ++global.weakregistrytop;
                weakregistry.setnum(this, ref, p);
            }
        }
        return ref;
    }

    public int lua_weakunref(int ref) {
        if (ref <= LUA_REFNIL) return LUA_NOREF;

        global.weakregistry.setnum(this, ref, (double) global.weakregistryfree);

        global.weakregistryfree = ref;
        return LUA_NOREF;
    }

    public int lua_getweakref(int ref) {
        ensure_stack(1);
        Object v = global.weakregistry.getnum(ref);
        stack[top] = v;
        api_incr_top();
        return LObject.ttype(v);
    }

    public static LuaState lua_newstate(Object f, Object ud) {
        LuaState L = luaL_newstate();
        L.global.frealloc = f;
        L.global.ud = ud;
        return L;
    }

    public Object lua_getallocf(Object[] ud) {
        if (ud != null) ud[0] = global.ud;
        return global.frealloc;
    }

    public long lua_allocationrate() {
        double duration = lua_clock() - global.gcendtimestamp;

        if (duration < 1e-3) return -1;

        long growth = global.totalbytes > global.gcendtotalsizebytes ? global.totalbytes - global.gcendtotalsizebytes : 0;
        return (long) (growth / duration);
    }

    public LuaCallbacks lua_callbacks() {
        return global.cb;
    }

    private static long siprotate(long v, int s) {
        return (v << s) | (v >>> (64 - s));
    }

    private static long[] siphashround(long v0, long v1, long v2, long v3) {
        v0 += v1;
        v1 = siprotate(v1, 13);
        v1 ^= v0;
        v0 = siprotate(v0, 32);
        v2 += v3;
        v3 = siprotate(v3, 16);
        v3 ^= v2;
        v2 += v1;
        v1 = siprotate(v1, 17);
        v1 ^= v2;
        v2 = siprotate(v2, 32);
        v0 += v3;
        v3 = siprotate(v3, 21);
        v3 ^= v0;
        return new long[] {v0, v1, v2, v3};
    }

    private static long siphash24(long k0, long k1, int input) {
        long[] v = {k0 ^ 0x736f6d6570736575L, k1 ^ 0x646f72616e646f6dL, k0 ^ 0x6c7967656e657261L, k1 ^ 0x7465646279746573L};

        long m0 = (4L << 56) | Integer.toUnsignedLong(input);

        v[3] ^= m0;
        v = siphashround(v[0], v[1], v[2], v[3]);
        v = siphashround(v[0], v[1], v[2], v[3]);
        v[0] ^= m0;

        v[2] ^= 0xff;
        v = siphashround(v[0], v[1], v[2], v[3]);
        v = siphashround(v[0], v[1], v[2], v[3]);
        v = siphashround(v[0], v[1], v[2], v[3]);
        v = siphashround(v[0], v[1], v[2], v[3]);

        return v[0] ^ v[1] ^ v[2] ^ v[3];
    }

    public void lua_setpointerencodekey(long a, long b, long c, long d) {
        boolean identity = (a == 1 && b == 0 && c == 0 && d == 0) || (a == 0 && b == 1 && c == 0 && d == 0);

        global.ptrencactive = !identity;

        for (int i = 0; i < 4; i++) {
            global.ptrenckeynew[2 * i] = siphash24(a, b, i);
            global.ptrenckeynew[2 * i + 1] = siphash24(c, d, i);
        }
    }

    public long lua_encodepointer(long p) {
        if (!global.ptrencactive) return p;

        long mask = 0xffffffffL;

        long l0 = p & mask;
        long r0 = p >>> 32;

        for (int i = 0; i < 4; i++) {
            long f = siphash24(global.ptrenckeynew[i * 2], global.ptrenckeynew[i * 2 + 1], (int) r0) & mask;

            long rnext = l0 ^ f;
            l0 = r0;
            r0 = rnext;
        }

        return (r0 << 32) | l0;
    }

    public int lua_cpcall(LuaCFunction f, Object ud) {
        return LDo.luaD_pcall(this, l -> {
            if (l.lua_checkstack(2) == 0) LDebug.luaG_runerror(l, "stack limit");
            l.lua_pushcclosurek(f, null, 0, null);
            l.lua_pushlightuserdata(ud);
            LDo.luaD_call(l, l.top - 2, 0);
        }, top, 0);
    }

    public Userdata lua_newuserdata(Object data) {
        return lua_newuserdatatagged(data, 0);
    }

    public Userdata lua_newuserdatataggedwithmetatable(Object data, int tag) {
        Userdata u = lua_newuserdatatagged(data, tag);
        u.metatable = global.udatamt[tag];
        return u;
    }

    public byte[] lua_newbuffer(int sz) {
        ensure_stack(1);
        if (sz < 0 || sz > (1 << 30)) LDebug.luaG_runerror(this, "memory allocation error: block too big");
        LuaGC.checkGC(this);
        LMem.check(this, (long) LMem.SIZEOF_BUFFER_HEADER + sz);
        global.alloc(LMem.SIZEOF_BUFFER_HEADER + sz);
        LuaBuffer b = new LuaBuffer(sz);
        stack[top] = b;
        api_incr_top();
        return b.data;
    }

    public int lua_gettable(int idx) {
        Object t = index2addr(idx);
        Object v = LVM.luaV_gettable(this, t, stack[top - 1]);
        stack[top - 1] = v;
        return LObject.ttype(v);
    }

    public int lua_getfield(int idx, String k) {
        ensure_stack(1);
        Object t = index2addr(idx);
        Object v = LVM.luaV_gettable(this, t, k);
        stack[top] = v;
        api_incr_top();
        return LObject.ttype(v);
    }

    public int lua_rawgetfield(int idx, String k) {
        ensure_stack(1);
        LuaTable t = (LuaTable) index2addr(idx);
        Object v = t.getstr(k);
        stack[top] = v;
        api_incr_top();
        return LObject.ttype(v);
    }

    public int lua_rawget(int idx) {
        LuaTable t = (LuaTable) index2addr(idx);
        Object v = t.get(stack[top - 1]);
        stack[top - 1] = v;
        return LObject.ttype(v);
    }

    public int lua_rawgeti(int idx, int n) {
        ensure_stack(1);
        LuaTable t = (LuaTable) index2addr(idx);
        Object v = t.getnum(n);
        stack[top] = v;
        api_incr_top();
        return LObject.ttype(v);
    }

    public void lua_createtable(int narray, int nrec) {
        ensure_stack(1);
        LuaGC.checkGC(this);
        stack[top] = new LuaTable(this, narray, nrec);
        api_incr_top();
    }

    public void lua_newtable() {
        lua_createtable(0, 0);
    }

    public void lua_setreadonly(int idx, boolean enabled) {
        ((LuaTable) index2addr(idx)).setreadonly(enabled);
    }

    public boolean lua_getreadonly(int idx) {
        return ((LuaTable) index2addr(idx)).readonly;
    }

    public void lua_setsafeenv(int idx, boolean enabled) {
        ((LuaTable) index2addr(idx)).safeenv = enabled;
    }

    public int lua_getmetatable(int idx) {
        ensure_stack(1);
        Object obj = index2addr(idx);
        LuaTable mt;
        if (obj instanceof LuaTable t) mt = t.metatable;
        else if (obj instanceof Userdata u) mt = u.metatable;
        else {
            int tt = LObject.ttype(obj);
            mt = tt >= 0 ? global.mt[tt] : null;
        }
        if (mt != null) {
            stack[top] = mt;
            api_incr_top();
        }
        return mt != null ? 1 : 0;
    }

    public void lua_getfenv(int idx) {
        ensure_stack(1);
        Object o = index2addr(idx);
        if (o instanceof Closure c) stack[top] = c.env;
        else if (o instanceof LuaState t) stack[top] = t.gt;
        else stack[top] = null;
        api_incr_top();
    }

    public void lua_settable(int idx) {
        Object t = index2addr(idx);
        LVM.luaV_settable(this, t, stack[top - 2], stack[top - 1]);
        top -= 2;
    }

    public void lua_setfield(int idx, String k) {
        Object t = index2addr(idx);
        LVM.luaV_settable(this, t, k, stack[top - 1]);
        top--;
    }

    public void lua_rawsetfield(int idx, String k) {
        LuaTable t = (LuaTable) index2addr(idx);
        if (t.readonly) LDebug.luaG_readonlyerror(this);
        t.setstr(this, k, stack[top - 1]);
        top--;
    }

    public void lua_rawset(int idx) {
        LuaTable t = (LuaTable) index2addr(idx);
        if (t.readonly) LDebug.luaG_readonlyerror(this);
        t.set(this, stack[top - 2], stack[top - 1]);
        top -= 2;
    }

    public void lua_rawseti(int idx, int n) {
        LuaTable t = (LuaTable) index2addr(idx);
        if (t.readonly) LDebug.luaG_readonlyerror(this);
        t.setnum(this, n, stack[top - 1]);
        top--;
    }

    public int lua_setmetatable(int idx) {
        Object obj = index2addr(idx);
        LuaTable mt = null;
        Object m = stack[top - 1];
        if (m != null) mt = (LuaTable) m;
        if (obj instanceof LuaTable t) {
            if (t.readonly) LDebug.luaG_readonlyerror(this);
            t.metatable = mt;
        } else if (obj instanceof Userdata u) {
            u.metatable = mt;
        } else {
            global.mt[LObject.ttype(obj)] = mt;
        }
        top--;
        return 1;
    }

    public int lua_setfenv(int idx) {
        Object o = index2addr(idx);
        int res = 1;
        LuaTable e = (LuaTable) stack[top - 1];
        if (o instanceof Closure c) c.env = e;
        else if (o instanceof LuaState t) t.gt = e;
        else res = 0;
        top--;
        return res;
    }

    private void adjustresults(int nres) {
        if (nres == LUA_MULTRET && top >= base_ci[ci].top) base_ci[ci].top = top;
    }

    public void lua_call(int nargs, int nresults) {
        if (nresults > nargs + 1) ensure_stack(nresults - (nargs + 1));
        int func = top - (nargs + 1);
        LDo.luaD_call(this, func, nresults);
        adjustresults(nresults);
    }

    public int lua_pcall(int nargs, int nresults, int errfunc) {
        if (nresults > nargs + 1) ensure_stack(nresults - (nargs + 1));
        int ef = 0;
        if (errfunc != 0) ef = slotOf(errfunc);
        final int func = top - (nargs + 1);
        final int nres = nresults;
        int status = LDo.luaD_pcall(this, l -> LDo.luaD_call(l, func, nres), func, ef);
        adjustresults(nresults);
        return status;
    }

    public int lua_cpcall(LuaCFunction f) {
        return LDo.luaD_pcall(this, l -> {
            if (l.lua_checkstack(2) == 0) LDebug.luaG_runerror(l, "stack limit");
            l.lua_pushcclosurek(f, null, 0, null);
            l.lua_pushnil();
            LDo.luaD_call(l, l.top - 2, 0);
        }, top, 0);
    }

    public int lua_callyieldable(int nargs, int nresults) {
        Closure cl = curr_func();
        lua_call(nargs, nresults);
        if (LDo.isyielded(this)) return C_CALL_YIELD;
        return cl.cont.call(this, LUA_OK);
    }

    public int lua_pcallyieldable(int nargs, int nresults, int errfunc) {
        Closure cl = curr_func();
        CallInfo c = base_ci[ci];
        c.errfunc = errfunc;
        c.flags |= LUA_CALLINFO_HANDLE;

        final int func = top - (nargs + 1);
        final int nres = nresults;
        int savedfunc = func;
        int savederrfunc = errfunc != 0 ? base + (errfunc - 1) : 0;

        int status = LDo.luaD_pcall(this, l -> LDo.luaD_callint(l, func, nres, LDo.lua_isyieldable(l) != 0), savedfunc, savederrfunc);

        LDo.expandstacklimit(this, top);

        if (status == 0 && LDo.isyielded(this)) return C_CALL_YIELD;

        base_ci[ci].flags &= ~LUA_CALLINFO_HANDLE;

        return cl.cont.call(this, status);
    }

    public int lua_yield(int nresults) {
        return LDo.lua_yield(this, nresults);
    }

    public int lua_break() {
        return LDo.lua_break(this);
    }

    public int lua_resume(LuaState from, int narg) {
        return LDo.lua_resume(this, from, narg);
    }

    public int lua_resumeerror(LuaState from) {
        return LDo.lua_resumeerror(this, from);
    }

    public int lua_status() {
        return status;
    }

    public int lua_isyieldable() {
        return LDo.lua_isyieldable(this);
    }

    public Object lua_getthreaddata() {
        return userdata;
    }

    public void lua_setthreaddata(Object data) {
        userdata = data;
    }

    public int lua_costatus(LuaState co) {
        if (co == this) return LUA_CORUN;
        if (co.status == LUA_YIELD) return LUA_COSUS;
        if (co.status == LUA_BREAK) return LUA_CONOR;
        if (co.status != 0) return LUA_COERR;
        if (co.ci != 0) return LUA_CONOR;
        if (co.top == co.base) return LUA_COFIN;
        return LUA_COSUS;
    }

    public int lua_hasfinalizers() {
        return finalizers != null ? 1 : 0;
    }

    private static int runfinalizery(LuaState L) {
        LuaState co = L.lua_tothread(1);

        LDo.luaD_preparefinalize(L, co);
        return LDo.luaD_runfinalizers(L, false, false);
    }

    private static int runfinalizercont(LuaState L, int status) {
        if (status != LUA_OK) LDo.luaD_throw(L, status);

        return LDo.luaD_runfinalizers(L, false, false);
    }

    public void lua_pushfinalizerfunction() {
        lua_pushcclosurek(LuaState::runfinalizery, "finalize", 0, LuaState::runfinalizercont);
    }

    public void lua_addfinalizer(LuaState co, int idx) {
        if (co == lua_mainthread()) LDebug.luaG_runerror(this, "cannot register a finalizer on the main thread");

        int status = lua_costatus(co);
        if (status == LUA_COFIN || status == LUA_COERR) LDebug.luaG_runerror(this, "cannot register a finalizer on dead coroutine");

        if (global.cb.userfinalizer != null) global.cb.userfinalizer.call(this, co);

        Object cb = index2addr(idx);

        if (co.finalizers == null) co.finalizers = new LuaTable(this, 1, 0);

        co.finalizers.setnum(this, co.finalizers.getn() + 1, cb);
    }

    public int lua_gc(int what, int data) {
        int res = 0;
        switch (what) {
            case LUA_GCSTOP -> global.GCthreshold = Long.MAX_VALUE;
            case LUA_GCRESTART -> global.GCthreshold = global.totalbytes;
            case LUA_GCCOLLECT -> LuaGC.fullgc(this);
            case LUA_GCCOUNT -> res = (int) (global.totalbytes >> 10);
            case LUA_GCCOUNTB -> res = (int) (global.totalbytes & 1023);
            case LUA_GCISRUNNING -> res = global.GCthreshold != Long.MAX_VALUE ? 1 : 0;
            case LUA_GCSTEP -> {
                long amount = (long) data << 10;
                long actualwork = 0;
                do {
                    actualwork += LuaGC.luaC_step(this, false);
                    if (global.gcstate == LuaGC.GCSpause) {
                        res = 1;
                        break;
                    }
                } while (actualwork < amount);
            }
            case LUA_GCSETGOAL -> {
                res = global.gcgoal;
                global.gcgoal = data;
            }
            case LUA_GCSETSTEPMUL -> {
                res = global.gcstepmul;
                global.gcstepmul = data;
            }
            case LUA_GCSETSTEPSIZE -> {
                res = global.gcstepsize;
                global.gcstepsize = data;
            }
            case LUA_GCISPAUSED -> res = global.gcstate == LuaGC.GCSpause ? 1 : 0;
            default -> res = -1;
        }
        return res;
    }

    public void lua_error() {
        throw new LuaException(LUA_ERRRUN);
    }

    public int lua_next(int idx) {
        ensure_stack(1);
        LuaTable t = (LuaTable) index2addr(idx);
        int more = t.next(this, stack, top - 1);
        if (more != 0) api_incr_top();
        else top -= 1;
        return more;
    }

    private final Object[] iterOut = new Object[2];

    public int lua_rawiter(int idx, int iter) {
        ensure_stack(2);
        LuaTable t = (LuaTable) index2addr(idx);
        int r = t.rawiter(iter, iterOut);
        if (r >= 0) {
            stack[top] = iterOut[0];
            stack[top + 1] = iterOut[1];
            top += 2;
        }
        return r;
    }

    public void lua_concat(int n) {
        if (n >= 2) {
            LVM.luaV_concat(this, n, (top - base) - 1);
            top -= n - 1;
        } else if (n == 0) {
            ensure_stack(1);
            stack[top] = "";
            api_incr_top();
        }
    }

    public static double lua_clock() {
        return (System.nanoTime() - CLOCK_START) / 1e9;
    }

    public void lua_setuserdatatag(int idx, int tag) {
        ((Userdata) index2addr(idx)).tag = tag;
    }

    public void lua_setuserdatametatable(int tag) {
        global.udatamt[tag] = (LuaTable) stack[top - 1];
        top--;
    }

    public void lua_getuserdatametatable(int tag) {
        ensure_stack(1);
        stack[top] = global.udatamt[tag];
        api_incr_top();
    }

    public String lua_getuserdataname(int tag) {
        LuaTable mt = global.udatamt[tag];
        if (mt != null && mt.getstr(global.tmname[TM_TYPE]) instanceof String s) return s;
        return "userdata";
    }

    public void lua_setlightuserdataname(int tag, String name) {
        global.lightuserdataname[tag] = name;
    }

    public String lua_getlightuserdataname(int tag) {
        return global.lightuserdataname[tag];
    }

    public void lua_clonefunction(int idx) {
        LuaGC.checkGC(this);
        ensure_stack(1);
        Closure cl = (Closure) index2addr(idx);
        Closure newcl = LFunc.luaF_newLclosure(this, cl.nupvalues, gt, cl.p);
        System.arraycopy(cl.upvals, 0, newcl.upvals, 0, cl.nupvalues);
        stack[top] = newcl;
        api_incr_top();
    }

    public void lua_cleartable(int idx) {
        LuaTable t = (LuaTable) index2addr(idx);
        if (t.readonly) LDebug.luaG_readonlyerror(this);
        t.clear();
    }

    public void lua_clonetable(int idx) {
        LuaTable t = (LuaTable) index2addr(idx);
        ensure_stack(1);
        stack[top] = t.cloneTable(this);
        api_incr_top();
    }

    public int lua_ref(int idx) {
        int ref = LUA_REFNIL;
        Object p = index2addr(idx);
        if (p != null && p != NONE) {
            LuaTable reg = global.registry;
            if (global.registryfree != 0) {
                ref = global.registryfree;
            } else {
                ref = reg.getn();
                ref++;
            }
            Object slot = reg.getnum(ref);
            if (global.registryfree != 0) global.registryfree = (int) (double) (Double) slot;
            reg.setnum(this, ref, p);
        }
        return ref;
    }

    public int lua_unref(int ref) {
        if (ref <= LUA_REFNIL) return LUA_NOREF;
        LuaTable reg = global.registry;
        reg.setnum(this, ref, (double) global.registryfree);
        global.registryfree = ref;
        return LUA_NOREF;
    }

    public int lua_getref(int ref) {
        return lua_rawgeti(LUA_REGISTRYINDEX, ref);
    }

    public int lua_getinfo(int level, String what, LuaDebug ar) {
        return LDebug.lua_getinfo(this, level, what, ar);
    }

    public int lua_stackdepth() {
        return ci;
    }

    public String lua_debugtrace() {
        return LDebug.lua_debugtrace(this);
    }

    public int luau_load(String chunkname, byte[] data, int env) {
        return LuaLoad.luau_load(this, chunkname, data, env);
    }

    public String luaL_where_string(int level) {
        LuaDebug ar = new LuaDebug();
        if (lua_getinfo(level, "sl", ar) != 0 && ar.currentline > 0) return LObject.vfstring("%s:%d: ", ar.short_src, ar.currentline);
        return "";
    }

    public void luaL_where(int level) {
        lua_pushlstring(luaL_where_string(level));
    }

    public void luaL_error(String fmt, Object... args) {
        String msg = luaL_where_string(1) + LObject.vfstring(fmt, args);
        pushstringRaw(msg);
        lua_error();
    }

    public void luaL_errorPlain(String fmt, Object... args) {
        pushstringRaw(LObject.vfstring(fmt, args));
        lua_error();
    }

    private String currfuncname() {
        Closure cl = ci > 0 ? curr_func() : null;
        String debugname = cl != null && cl.isC ? cl.debugname : null;
        if (debugname != null && debugname.equals("__namecall")) return namecall;
        return debugname;
    }

    public void luaL_argerror(int narg, String extramsg) {
        String fname = currfuncname();
        if (fname != null) luaL_error("invalid argument #%d to '%s' (%s)", narg, fname, extramsg);
        else luaL_error("invalid argument #%d (%s)", narg, extramsg);
    }

    public void luaL_typeerror(int narg, String tname) {
        String fname = currfuncname();
        Object obj = luaA_toobject_none(narg);
        if (obj != NONE) {
            String tn = LObject.objtypename(this, obj);
            if (fname != null) luaL_error("invalid argument #%d to '%s' (%s expected, got %s)", narg, fname, tname, tn);
            else luaL_error("invalid argument #%d (%s expected, got %s)", narg, tname, tn);
        } else {
            if (fname != null) luaL_error("missing argument #%d to '%s' (%s expected)", narg, fname, tname);
            else luaL_error("missing argument #%d (%s expected)", narg, tname);
        }
    }

    private Object luaA_toobject_none(int idx) {
        return index2addr(idx);
    }

    private void tag_error(int narg, int tag) {
        luaL_typeerror(narg, lua_typename(tag));
    }

    public void luaL_argcheck(boolean cond, int arg, String extramsg) {
        if (!cond) luaL_argerror(arg, extramsg);
    }

    public void luaL_argexpected(boolean cond, int arg, String tname) {
        if (!cond) luaL_typeerror(arg, tname);
    }

    public int luaL_checkoption(int narg, String def, String[] lst) {
        String name = def != null ? luaL_optstring(narg, def) : luaL_checkstring(narg);
        for (int i = 0; i < lst.length; i++) if (lst[i].equals(name)) return i;
        String msg = lua_pushfstring("invalid option '%s'", name);
        luaL_argerror(narg, msg);
        return 0;
    }

    public boolean luaL_newmetatable(String tname) {
        lua_getfield(LUA_REGISTRYINDEX, tname);
        if (!lua_isnil(-1)) return false;
        lua_pop(1);
        lua_newtable();
        lua_pushvalue(-1);
        lua_setfield(LUA_REGISTRYINDEX, tname);
        return true;
    }

    public Object luaL_checkudata(int ud, String tname) {
        Object p = lua_touserdata(ud);
        if (p != null) {
            if (lua_getmetatable(ud) != 0) {
                lua_getfield(LUA_REGISTRYINDEX, tname);
                if (lua_rawequal(-1, -2)) {
                    lua_pop(2);
                    return p;
                }
            }
        }
        luaL_typeerror(ud, tname);
        return null;
    }

    public Object luaL_checkudatatagged(int ud, int tag) {
        Object p = lua_touserdatatagged(ud, tag);
        if (p != null) return p;
        luaL_typeerror(ud, lua_getuserdataname(tag));
        return null;
    }

    public byte[] luaL_checkbuffer(int narg) {
        byte[] b = lua_tobuffer(narg);
        if (b == null) tag_error(narg, LUA_TBUFFER);
        return b;
    }

    public void luaL_checkstack(int space, String mes) {
        if (lua_checkstack(space) == 0) luaL_error("stack overflow (%s)", mes);
    }

    public void luaL_checktype(int narg, int t) {
        if (lua_type(narg) != t) tag_error(narg, t);
    }

    public void luaL_checkany(int narg) {
        if (lua_type(narg) == LUA_TNONE) luaL_error("missing argument #%d", narg);
    }

    public String luaL_checklstring(int narg) {
        String s = lua_tolstring(narg);
        if (s == null) tag_error(narg, LUA_TSTRING);
        return s;
    }

    public String luaL_checkstring(int narg) {
        return luaL_checklstring(narg);
    }

    public String luaL_optlstring(int narg, String def) {
        if (lua_isnoneornil(narg)) return def;
        return luaL_checklstring(narg);
    }

    public String luaL_optstring(int narg, String def) {
        return luaL_optlstring(narg, def);
    }

    public double luaL_checknumber(int narg) {
        boolean[] isnum = new boolean[1];
        double d = lua_tonumberx(narg, isnum);
        if (!isnum[0]) tag_error(narg, LUA_TNUMBER);
        return d;
    }

    public double luaL_optnumber(int narg, double def) {
        return lua_isnoneornil(narg) ? def : luaL_checknumber(narg);
    }

    public boolean luaL_checkboolean(int narg) {
        if (!lua_isboolean(narg)) tag_error(narg, LUA_TBOOLEAN);
        return lua_toboolean(narg);
    }

    public boolean luaL_optboolean(int narg, boolean def) {
        return lua_isnoneornil(narg) ? def : luaL_checkboolean(narg);
    }

    public int luaL_checkinteger(int narg) {
        boolean[] isnum = new boolean[1];
        int d = lua_tointegerx(narg, isnum);
        if (!isnum[0]) tag_error(narg, LUA_TNUMBER);
        return d;
    }

    public int luaL_optinteger(int narg, int def) {
        return lua_isnoneornil(narg) ? def : luaL_checkinteger(narg);
    }

    public int luaL_checkunsigned(int narg) {
        boolean[] isnum = new boolean[1];
        int d = lua_tounsignedx(narg, isnum);
        if (!isnum[0]) tag_error(narg, LUA_TNUMBER);
        return d;
    }

    public int luaL_optunsigned(int narg, int def) {
        return lua_isnoneornil(narg) ? def : luaL_checkunsigned(narg);
    }

    public LuaVector luaL_checkvector(int narg) {
        LuaVector v = lua_tovector(narg);
        if (v == null) tag_error(narg, LUA_TVECTOR);
        return v;
    }

    public LuaVector luaL_optvector(int narg, LuaVector def) {
        return lua_isnoneornil(narg) ? def : luaL_checkvector(narg);
    }

    public int luaL_getmetafield(int obj, String event) {
        if (lua_getmetatable(obj) == 0) return 0;
        lua_pushstring(event);
        lua_rawget(-2);
        if (lua_isnil(-1)) {
            lua_pop(2);
            return 0;
        } else {
            lua_remove(-2);
            return 1;
        }
    }

    public int luaL_callmeta(int obj, String event) {
        obj = lua_absindex(obj);
        if (luaL_getmetafield(obj, event) == 0) return 0;
        lua_pushvalue(obj);
        lua_call(1, 1);
        return 1;
    }

    public void luaL_register(String libname, LuaReg[] l) {
        if (libname != null) {
            int size = l.length;
            luaL_findtable(LUA_REGISTRYINDEX, "_LOADED", 1);
            lua_getfield(-1, libname);
            if (!lua_istable(-1)) {
                lua_pop(1);
                if (luaL_findtable(LUA_GLOBALSINDEX, libname, size) != null) luaL_error("name conflict for module '%s'", libname);
                lua_pushvalue(-1);
                lua_setfield(-3, libname);
            }
            lua_remove(-2);
        }
        for (LuaReg r : l) {
            lua_pushcfunction(r.func, r.name);
            lua_setfield(-2, r.name);
        }
    }

    public String luaL_findtable(int idx, String fname, int szhint) {
        lua_pushvalue(idx);
        int pos = 0;
        int e;
        do {
            e = fname.indexOf('.', pos);
            int end = e < 0 ? fname.length() : e;
            String part = fname.substring(pos, end);
            lua_pushlstring(part);
            lua_rawget(-2);
            if (lua_isnil(-1)) {
                lua_pop(1);
                lua_createtable(0, e >= 0 ? 1 : szhint);
                lua_pushlstring(part);
                lua_pushvalue(-2);
                lua_settable(-4);
            } else if (!lua_istable(-1)) {
                lua_pop(2);
                return fname.substring(pos);
            }
            lua_remove(-2);
            pos = end + 1;
        } while (e >= 0);
        return null;
    }

    public String luaL_typename(int idx) {
        Object o = index2addr(idx);
        return o == NONE ? "no value" : LObject.objtypename(this, o);
    }

    public void luaL_traceback(LuaState L1, String msg, int level) {
        StringBuilder buf = new StringBuilder();
        if (msg != null) buf.append(msg).append('\n');
        for (int i = level; ; ++i) {
            LuaDebug ar = new LuaDebug();
            if (L1.lua_getinfo(i, "sln", ar) == 0) break;
            if (ar.what.equals("C")) continue;
            if (ar.source != null) buf.append(ar.short_src);
            if (ar.currentline > 0) buf.append(':').append(ar.currentline);
            if (ar.name != null) buf.append(" function ").append(ar.name);
            buf.append('\n');
        }
        lua_pushlstring(buf.toString());
    }

    public String luaL_tolstring(int idx) {
        if (luaL_callmeta(idx, "__tostring") != 0) {
            String s = lua_tolstring(-1);
            if (s == null) luaL_error("'__tostring' must return a string");
            return s;
        }
        switch (lua_type(idx)) {
            case LUA_TNIL -> lua_pushstring("nil");
            case LUA_TBOOLEAN -> lua_pushstring(lua_toboolean(idx) ? "true" : "false");
            case LUA_TNUMBER -> lua_pushlstring(LObject.num2str(lua_tonumber(idx)));
            case LUA_TVECTOR -> {
                LuaVector v = lua_tovector(idx);
                lua_pushlstring(LObject.num2str(v.x) + ", " + LObject.num2str(v.y) + ", " + LObject.num2str(v.z));
            }
            case LUA_TSTRING -> lua_pushvalue(idx);
            default -> {
                Object ptr = lua_topointer(idx);
                long enc = ptr == null ? 0 : (System.identityHashCode(ptr) & 0xffffffffL) << 4;
                lua_pushfstring("%s: 0x%016llx", luaL_typename(idx), enc);
            }
        }
        return lua_tolstring(-1);
    }

    public LuaStrbuf luaL_buffinit() {
        return new LuaStrbuf(this);
    }

    public int lua_objlen_total() {
        return 0;
    }

    public int lua_getargument(int level, int n) {
        return LDebug.lua_getargument(this, level, n);
    }

    public String lua_getlocal(int level, int n) {
        return LDebug.lua_getlocal(this, level, n);
    }

    public String lua_setlocal(int level, int n) {
        return LDebug.lua_setlocal(this, level, n);
    }

    public void luaL_openlibs() {
        com.roblocraft.luau.lib.LuaLibs.openAll(this);
    }

    public void luaL_sandbox() {
        lua_pushnil();
        while (lua_next(LUA_GLOBALSINDEX) != 0) {
            if (lua_istable(-1)) lua_setreadonly(-1, true);
            lua_pop(1);
        }

        lua_pushlstring("");
        if (lua_getmetatable(-1) != 0) {
            lua_setreadonly(-1, true);
            lua_pop(2);
        } else {
            lua_pop(1);
        }

        lua_pushvector(0f, 0f, 0f);
        if (lua_getmetatable(-1) != 0) {
            lua_setreadonly(-1, true);
            lua_pop(2);
        } else {
            lua_pop(1);
        }

        lua_setreadonly(LUA_GLOBALSINDEX, true);
        lua_setsafeenv(LUA_GLOBALSINDEX, true);
    }

    public void luaL_sandboxthread() {
        lua_newtable();

        lua_newtable();
        lua_pushvalue(LUA_GLOBALSINDEX);
        lua_setfield(-2, "__index");
        lua_setreadonly(-1, true);

        lua_setmetatable(-2);

        lua_replace(LUA_GLOBALSINDEX);
        lua_setsafeenv(LUA_GLOBALSINDEX, true);
    }

    public void lua_setglobal(String name) {
        lua_setfield(LUA_GLOBALSINDEX, name);
    }

    public int lua_getglobal(String name) {
        return lua_getfield(LUA_GLOBALSINDEX, name);
    }

    public void lua_pushliteral(String s) {
        lua_pushlstring(s);
    }

    public int luaL_len_unused() {
        return 0;
    }
}
