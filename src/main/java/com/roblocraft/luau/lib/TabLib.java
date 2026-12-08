package com.roblocraft.luau.lib;

import com.roblocraft.luau.vm.LDebug;
import com.roblocraft.luau.vm.LDo;
import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.LVM;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaReg;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaStrbuf;
import com.roblocraft.luau.vm.LuaTable;

public final class TabLib {
    private TabLib() {}

    private static int foreachi(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.luaL_checktype(2, Lua.LUA_TFUNCTION);
        int n = L.lua_objlen(1);
        for (int i = 1; i <= n; i++) {
            L.lua_pushvalue(2);
            L.lua_pushinteger(i);
            L.lua_rawgeti(1, i);
            L.lua_call(2, 1);
            if (!L.lua_isnil(-1)) return 1;
            L.lua_pop(1);
        }
        return 0;
    }

    private static int foreach(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.luaL_checktype(2, Lua.LUA_TFUNCTION);
        L.lua_pushnil();
        while (L.lua_next(1) != 0) {
            L.lua_pushvalue(2);
            L.lua_pushvalue(-3);
            L.lua_pushvalue(-3);
            L.lua_call(2, 1);
            if (!L.lua_isnil(-1)) return 1;
            L.lua_pop(2);
        }
        return 0;
    }

    private static int maxn(LuaState L) {
        double max = 0;
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        for (int iter = 0; (iter = L.lua_rawiter(1, iter)) != -1; ) {
            if (L.stack[L.top - 2] instanceof Double d) {
                double v = d;
                if (v > max) max = v;
            }
            L.lua_pop(2);
        }
        L.lua_pushnumber(max);
        return 1;
    }

    private static int getn(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.lua_pushinteger(L.lua_objlen(1));
        return 1;
    }

    private static boolean shouldsparsemove(LuaTable src, LuaTable dst, int n) {
        int srcelems = src.sizearray() + src.sizenode();
        int dstelems = dst.sizearray() + dst.sizenode();
        int maxelems = srcelems > dstelems ? srcelems : dstelems;
        return n > 32 && n / 2 > maxelems;
    }

    private static boolean tovalidintkey(LuaState L, int idx, int f, int e, int[] result) {
        if (L.lua_type(idx) == Lua.LUA_TNUMBER) {
            double nkey = L.lua_tonumber(idx);
            if (nkey >= f && nkey <= e) {
                int ikey = (int) nkey;
                result[0] = ikey;
                return (double) ikey == nkey;
            }
        }
        return false;
    }

    private static void moveelements(LuaState L, int srct, int dstt, int f, int e, int t, boolean sparsemove) {
        LuaTable src = (LuaTable) L.index2addr(srct);
        LuaTable dst = (LuaTable) L.index2addr(dstt);
        if (dst.readonly) LDebug.luaG_readonlyerror(L);
        int n = e - f + 1;
        int srcSize = src.sizearray();
        int dstSize = dst.sizearray();
        int from = f - 1;
        int to = t - 1;
        if (Integer.compareUnsigned(from, srcSize) < 0 && Integer.compareUnsigned(to, dstSize) < 0
                && Integer.compareUnsigned(from + n, srcSize) <= 0 && Integer.compareUnsigned(to + n, dstSize) <= 0) {
            Object[] srcarray = src.array;
            Object[] dstarray = dst.array;
            if (t > e || t <= f || (dstt != srct && dst != src)) {
                for (int i = 0; i < n; i++) dstarray[t + i - 1] = srcarray[f + i - 1];
            } else {
                for (int i = n - 1; i >= 0; i--) dstarray[t + i - 1] = srcarray[f + i - 1];
            }
        } else if (sparsemove) {
            int srcta = L.lua_absindex(srct);
            int dstta = L.lua_absindex(dstt);
            int te = t + (n - 1);
            L.lua_newtable();
            int[] ikey = new int[1];
            for (int iter = 0; (iter = L.lua_rawiter(srcta, iter)) != -1; ) {
                if (tovalidintkey(L, -2, f, e, ikey)) L.lua_rawseti(-3, ikey[0]);
                else L.lua_pop(1);
                L.lua_pop(1);
            }
            for (int iter = 0; (iter = L.lua_rawiter(dstta, iter)) != -1; ) {
                if (tovalidintkey(L, -2, t, te, ikey)) {
                    L.lua_pushnil();
                    L.lua_rawseti(dstta, ikey[0]);
                }
                L.lua_pop(2);
            }
            for (int iter = 0; (iter = L.lua_rawiter(-1, iter)) != -1; ) {
                int key = L.lua_tointeger(-2);
                L.lua_rawseti(dstta, key - f + t);
                L.lua_pop(1);
            }
            L.lua_pop(1);
        } else if (t > e || t <= f || dst != src) {
            for (int i = 0; i < n; i++) {
                L.lua_rawgeti(srct, f + i);
                L.lua_rawseti(dstt, t + i);
            }
        } else {
            for (int i = n - 1; i >= 0; i--) {
                L.lua_rawgeti(srct, f + i);
                L.lua_rawseti(dstt, t + i);
            }
        }
    }

    private static int tinsert(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        int n = L.lua_objlen(1);
        int pos;
        switch (L.lua_gettop()) {
            case 2 -> pos = n + 1;
            case 3 -> {
                pos = L.luaL_checkinteger(2);
                if (1 <= pos && pos <= n) moveelements(L, 1, 1, pos, n, pos + 1, false);
            }
            default -> {
                L.luaL_error("wrong number of arguments to 'insert'");
                return 0;
            }
        }
        L.lua_rawseti(1, pos);
        return 0;
    }

    private static int tremove(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        int n = L.lua_objlen(1);
        int pos = L.luaL_optinteger(2, n);
        if (!(1 <= pos && pos <= n)) return 0;
        L.lua_rawgeti(1, pos);
        moveelements(L, 1, 1, pos + 1, n, pos, false);
        L.lua_pushnil();
        L.lua_rawseti(1, n);
        return 1;
    }

    private static int tmove(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        int f = L.luaL_checkinteger(2);
        int e = L.luaL_checkinteger(3);
        int t = L.luaL_checkinteger(4);
        int tt = !L.lua_isnoneornil(5) ? 5 : 1;
        L.luaL_checktype(tt, Lua.LUA_TTABLE);
        if (e >= f) {
            L.luaL_argcheck(f > 0 || e < (long) Integer.MAX_VALUE + f, 3, "too many elements to move");
            int n = e - f + 1;
            L.luaL_argcheck((long) t <= (long) Integer.MAX_VALUE - n + 1, 4, "destination wrap around");
            LuaTable dst = (LuaTable) L.index2addr(tt);
            if (dst.readonly) LDebug.luaG_readonlyerror(L);
            boolean sparsemove = shouldsparsemove((LuaTable) L.index2addr(1), dst, n);
            if (t > 0 && (t - 1) <= dst.sizearray() && (t - 1 + n) > dst.sizearray()) dst.resizearray(L, t - 1 + n);
            moveelements(L, 1, tt, f, e, t, sparsemove);
        }
        L.lua_pushvalue(tt);
        return 1;
    }

    private static void addfield(LuaState L, LuaStrbuf b, int i, LuaTable t) {
        int slot = i - 1;
        if (t != null && Integer.compareUnsigned(slot, t.array.length) < 0 && t.array[slot] instanceof String s) b.luaL_addlstring(s);
        else {
            int tt = L.lua_rawgeti(1, i);
            if (tt != Lua.LUA_TSTRING && tt != Lua.LUA_TNUMBER)
                L.luaL_error("invalid value (%s) at index %d in table for 'concat'", L.luaL_typename(-1), i);
            b.luaL_addvalue();
        }
    }

    private static int tconcat(LuaState L) {
        String sep = L.luaL_optlstring(2, "");
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        int i = L.luaL_optinteger(3, 1);
        int last = L.lua_isnoneornil(4) ? L.lua_objlen(1) : L.luaL_checkinteger(4);
        LuaTable t = (LuaTable) L.stack[L.base];
        LuaStrbuf b = L.luaL_buffinit();
        for (; i < last; i++) {
            addfield(L, b, i, t);
            if (!sep.isEmpty()) b.luaL_addlstring(sep);
        }
        if (i == last) addfield(L, b, i, t);
        b.luaL_pushresult();
        return 1;
    }

    private static int tpack(LuaState L) {
        int n = L.lua_gettop();
        L.lua_createtable(n, 1);
        LuaTable t = (LuaTable) L.stack[L.top - 1];
        for (int i = 0; i < n; i++) t.array[i] = L.stack[L.base + i];
        t.setstr(L, "n", (double) n);
        return 1;
    }

    private static int tunpack(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        LuaTable t = (LuaTable) L.stack[L.base];
        int i = L.luaL_optinteger(2, 1);
        int e = L.lua_isnoneornil(3) ? L.lua_objlen(1) : L.luaL_checkinteger(3);
        if (i > e) return 0;
        int n = e - i;
        if (Integer.compareUnsigned(n, Integer.MAX_VALUE) >= 0 || L.lua_checkstack(++n) == 0) L.luaL_error("too many results to unpack");
        if (i == 1 && n <= t.array.length) {
            Object[] stack = L.stack;
            Object[] arr = t.array;
            int top = L.top;
            for (int k = 0; k < n; k++) stack[top + k] = arr[k];
            L.top = top + n;
        } else {
            for (; i < e; i++) L.lua_rawgeti(1, i);
            L.lua_rawgeti(1, e);
        }
        return n;
    }

    private static int sort_func(LuaState L, Object l, Object r) {
        Object[] stack = L.stack;
        stack[L.top] = stack[L.base + 1];
        stack[L.top + 1] = l;
        stack[L.top + 2] = r;
        L.top += 3;
        LDo.luaD_call(L, L.top - 3, 1);
        L.top -= 1;
        return LObject.isfalse(L.stack[L.top]) ? 0 : 1;
    }

    private static void sort_swap(LuaTable t, int i, int j) {
        Object[] arr = t.array;
        Object temp = arr[i];
        arr[i] = arr[j];
        arr[j] = temp;
    }

    private static int sort_less(LuaState L, LuaTable t, int i, int j, boolean useFunc) {
        Object[] arr = t.array;
        int n = arr.length;
        int res = useFunc ? sort_func(L, arr[i], arr[j]) : (LVM.luaV_lessthan(L, arr[i], arr[j]) ? 1 : 0);
        if (t.array.length != n) L.luaL_error("table modified during sorting");
        return res;
    }

    private static void sort_siftheap(LuaState L, LuaTable t, int l, int u, boolean useFunc, int root) {
        int count = u - l + 1;
        while (root * 2 + 2 < count) {
            int left = root * 2 + 1;
            int right = root * 2 + 2;
            int next = root;
            next = sort_less(L, t, l + next, l + left, useFunc) != 0 ? left : next;
            next = sort_less(L, t, l + next, l + right, useFunc) != 0 ? right : next;
            if (next == root) break;
            sort_swap(t, l + root, l + next);
            root = next;
        }
        int lastleft = root * 2 + 1;
        if (lastleft == count - 1 && sort_less(L, t, l + root, l + lastleft, useFunc) != 0) sort_swap(t, l + root, l + lastleft);
    }

    private static void sort_heap(LuaState L, LuaTable t, int l, int u, boolean useFunc) {
        int count = u - l + 1;
        for (int i = count / 2 - 1; i >= 0; i--) sort_siftheap(L, t, l, u, useFunc, i);
        for (int i = count - 1; i > 0; i--) {
            sort_swap(t, l, l + i);
            sort_siftheap(L, t, l, l + i - 1, useFunc, 0);
        }
    }

    private static void sort_rec(LuaState L, LuaTable t, int l, int u, int limit, boolean useFunc) {
        while (l < u) {
            if (limit == 0) {
                sort_heap(L, t, l, u, useFunc);
                return;
            }
            if (sort_less(L, t, u, l, useFunc) != 0) sort_swap(t, u, l);
            if (u - l == 1) break;
            int m = l + ((u - l) >> 1);
            if (sort_less(L, t, m, l, useFunc) != 0) sort_swap(t, m, l);
            else if (sort_less(L, t, u, m, useFunc) != 0) sort_swap(t, m, u);
            if (u - l == 2) break;
            int p = u - 1;
            sort_swap(t, m, u - 1);
            int i = l;
            int j = u - 1;
            for (;;) {
                while (sort_less(L, t, ++i, p, useFunc) != 0) {
                    if (i >= u) L.luaL_error("invalid order function for sorting");
                }
                while (sort_less(L, t, p, --j, useFunc) != 0) {
                    if (j <= l) L.luaL_error("invalid order function for sorting");
                }
                if (j < i) break;
                sort_swap(t, i, j);
            }
            sort_swap(t, p, i);
            limit = (limit >> 1) + (limit >> 2);
            if (i - l < u - i) {
                sort_rec(L, t, l, i - 1, limit, useFunc);
                l = i + 1;
            } else {
                sort_rec(L, t, i + 1, u, limit, useFunc);
                u = i - 1;
            }
        }
    }

    private static int tsort(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        LuaTable t = (LuaTable) L.stack[L.base];
        int n = t.getn();
        if (t.readonly) LDebug.luaG_readonlyerror(L);
        boolean useFunc = false;
        if (!L.lua_isnoneornil(2)) {
            L.luaL_checktype(2, Lua.LUA_TFUNCTION);
            useFunc = true;
        }
        L.lua_settop(2);
        if (n > 0) sort_rec(L, t, 0, n - 1, n, useFunc);
        return 0;
    }

    private static int tcreate(LuaState L) {
        int size = L.luaL_checkinteger(1);
        if (size < 0) L.luaL_argerror(1, "size out of range");
        if (!L.lua_isnoneornil(2)) {
            L.lua_createtable(size, 0);
            LuaTable t = (LuaTable) L.stack[L.top - 1];
            Object v = L.stack[L.base + 1];
            for (int i = 0; i < size; i++) t.array[i] = v;
        } else L.lua_createtable(size, 0);
        return 1;
    }

    private static int tfind(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.luaL_checkany(2);
        int init = L.luaL_optinteger(3, 1);
        if (init < 1) L.luaL_argerror(3, "index out of range");
        LuaTable t = (LuaTable) L.stack[L.base];
        for (int i = init; ; i++) {
            Object e = t.getnum(i);
            if (e == null) break;
            if (LVM.equalobj(L, L.stack[L.base + 1], e)) {
                L.lua_pushinteger(i);
                return 1;
            }
        }
        L.lua_pushnil();
        return 1;
    }

    private static int tclear(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        LuaTable tt = (LuaTable) L.stack[L.base];
        if (tt.readonly) LDebug.luaG_readonlyerror(L);
        tt.clear();
        return 0;
    }

    private static int tfreeze(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.luaL_argcheck(!L.lua_getreadonly(1), 1, "table is already frozen");
        L.luaL_argcheck(L.luaL_getmetafield(1, "__metatable") == 0, 1, "table has a protected metatable");
        L.lua_setreadonly(1, true);
        L.lua_pushvalue(1);
        return 1;
    }

    private static int tisfrozen(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.lua_pushboolean(L.lua_getreadonly(1));
        return 1;
    }

    private static int tclone(LuaState L) {
        L.luaL_checktype(1, Lua.LUA_TTABLE);
        L.luaL_argcheck(L.luaL_getmetafield(1, "__metatable") == 0, 1, "table has a protected metatable");
        LuaTable tt = ((LuaTable) L.stack[L.base]).cloneTable(L);
        L.pushvalueRaw(tt);
        return 1;
    }

    private static final LuaReg[] tab_funcs = {
        new LuaReg("concat", TabLib::tconcat),
        new LuaReg("foreach", TabLib::foreach),
        new LuaReg("foreachi", TabLib::foreachi),
        new LuaReg("getn", TabLib::getn),
        new LuaReg("maxn", TabLib::maxn),
        new LuaReg("insert", TabLib::tinsert),
        new LuaReg("remove", TabLib::tremove),
        new LuaReg("sort", TabLib::tsort),
        new LuaReg("pack", TabLib::tpack),
        new LuaReg("unpack", TabLib::tunpack),
        new LuaReg("move", TabLib::tmove),
        new LuaReg("create", TabLib::tcreate),
        new LuaReg("find", TabLib::tfind),
        new LuaReg("clear", TabLib::tclear),
        new LuaReg("freeze", TabLib::tfreeze),
        new LuaReg("isfrozen", TabLib::tisfrozen),
        new LuaReg("clone", TabLib::tclone),
    };

    public static int luaopen_table(LuaState L) {
        L.luaL_register("table", tab_funcs);
        L.lua_pushcfunction(TabLib::tunpack, "unpack");
        L.lua_setglobal("unpack");
        return 1;
    }
}
