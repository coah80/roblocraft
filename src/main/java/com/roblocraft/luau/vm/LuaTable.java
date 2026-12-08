package com.roblocraft.luau.vm;

public final class LuaTable {
    static final int MAXBITS = 26;
    static final int MAXSIZE = 1 << MAXBITS;

    static final Object[] DUMMY_KEYS = new Object[1];
    static final Object[] DUMMY_VALS = new Object[1];
    static final int[] DUMMY_NEXT = new int[1];
    static final Object[] EMPTY_ARRAY = new Object[0];

    public int tmcache = 0xff;
    public boolean readonly;
    public boolean safeenv;
    public int lsizenode;
    public int lastfree;
    public LuaTable metatable;
    public Object[] array = EMPTY_ARRAY;
    public Object[] nkey = DUMMY_KEYS;
    public Object[] nval = DUMMY_VALS;
    public int[] nnext = DUMMY_NEXT;
    public int weakmode;

    public LuaTable() {}

    public LuaTable(LuaState L, int narray, int nhash) {
        if (L != null) L.global.alloc(LuaGC.SIZEOF_TABLE);
        if (narray > 0) setarrayvector(L, narray);
        if (nhash > 0) setnodevector(L, nhash);
    }

    public static int ceillog2(int x) {
        return 32 - Integer.numberOfLeadingZeros(x - 1);
    }

    public int sizearray() {
        return array.length;
    }

    public boolean isDummy() {
        return nkey == DUMMY_KEYS;
    }

    public int sizenode() {
        return 1 << lsizenode;
    }

    public void invalidateTMcache() {
        tmcache = 0;
    }

    private int hashpow2(int h) {
        return h & ((1 << lsizenode) - 1);
    }

    static int murmurPointer(int h) {
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return h;
    }

    private int hashpointer(Object p) {
        return hashpow2(murmurPointer(System.identityHashCode(p)));
    }

    private int hashlight(LightUserdata lu) {
        return hashpow2(murmurPointer(lu.p instanceof Long l ? (int) l.longValue() : System.identityHashCode(lu.p)));
    }

    private int hashnum(double n) {
        long bits = Double.doubleToRawLongBits(n);
        int h1 = (int) bits;
        int h2 = ((int) (bits >>> 32)) & 0x7fffffff;
        final int m = 0x5bd1e995;
        h1 ^= h2 >>> 18;
        h1 *= m;
        h2 ^= h1 >>> 22;
        h2 *= m;
        h1 ^= h2 >>> 17;
        h1 *= m;
        h2 ^= h1 >>> 19;
        h2 *= m;
        return hashpow2(h2);
    }

    private int hashstr(String s) {
        int h = s.hashCode();
        return hashpow2(h ^ (h >>> 16));
    }

    private int mainposition(Object key) {
        if (key instanceof Double d) return hashnum(d);
        if (key instanceof String s) return hashstr(s);
        if (key instanceof Boolean b) return hashpow2(b ? 1 : 0);
        if (key instanceof LuaVector v) return hashpow2(v.hashCode());
        if (key instanceof LightUserdata lu) return hashlight(lu);
        return hashpointer(key);
    }

    static boolean keyEq(Object a, Object b) {
        if (a == b) return !(a instanceof DeadKey);
        if (a == null || b == null) return false;
        if (a instanceof Double x) return b instanceof Double y && x.doubleValue() == y.doubleValue();
        if (a instanceof String s) return b instanceof String t && s.equals(t);
        if (a instanceof Boolean x) return b instanceof Boolean y && x.booleanValue() == y.booleanValue();
        if (a instanceof LuaVector v) return b instanceof LuaVector w && v.veceq(w);
        if (a instanceof LightUserdata l) return l.equals(b);
        return false;
    }

    private static int arrayindex(double key) {
        int i = (int) key;
        return (double) i == key ? i : -1;
    }

    private static boolean inArray(int k, int size) {
        return Integer.compareUnsigned(k - 1, size) < 0;
    }

    private int chainsearch(int n, Object key) {
        Object[] nk = nkey;
        int[] nx = nnext;
        for (;;) {
            if (keyEq(nk[n], key)) return n;
            int d = nx[n];
            if (d == 0) return -1;
            n += d;
        }
    }

    public int findslot(Object key) {
        if (key == null) return -1;
        return chainsearch(mainposition(key), key);
    }

    public int findstr(String key) {
        int n = hashstr(key);
        Object[] nk = nkey;
        int[] nx = nnext;
        for (;;) {
            Object k = nk[n];
            if (k == key || (k instanceof String s && s.equals(key))) return n;
            int d = nx[n];
            if (d == 0) return -1;
            n += d;
        }
    }

    private int findnumslot(int key) {
        double nk = key;
        int n = hashnum(nk);
        for (;;) {
            if (nkey[n] instanceof Double d && d.doubleValue() == nk) return n;
            int d = nnext[n];
            if (d == 0) return -1;
            n += d;
        }
    }

    public Object getnum(int key) {
        if (inArray(key, array.length)) return array[key - 1];
        if (nkey != DUMMY_KEYS) {
            int n = findnumslot(key);
            return n >= 0 ? nval[n] : null;
        }
        return null;
    }

    public Object getstr(String key) {
        int n = findstr(key);
        return n >= 0 ? nval[n] : null;
    }

    public Object getp(Object p, int tag) {
        int n = chainsearch(hashlight(new LightUserdata(p, tag)), new LightUserdata(p, tag));
        return n >= 0 ? nval[n] : null;
    }

    public Object get(Object key) {
        if (key == null) return null;
        if (key instanceof String s) return getstr(s);
        if (key instanceof Double d) {
            double nd = d;
            int k = (int) nd;
            if ((double) k == nd) return getnum(k);
        }
        int n = chainsearch(mainposition(key), key);
        return n >= 0 ? nval[n] : null;
    }

    private int locate(Object key) {
        if (key == null) return -1;
        if (key instanceof Double d) {
            double nd = d;
            int k = (int) nd;
            if ((double) k == nd) {
                if (inArray(k, array.length)) return -k - 1;
                if (nkey != DUMMY_KEYS) return findnumslot(k);
                return -1;
            }
        }
        if (key instanceof String s) return findstr(s);
        return chainsearch(mainposition(key), key);
    }

    private void store(int slot, Object val) {
        if (slot >= 0) nval[slot] = val;
        else array[-slot - 2] = val;
    }

    public void set(LuaState L, Object key, Object val) {
        int idx = locate(key);
        invalidateTMcache();
        if (idx != -1) store(idx, val);
        else store(luaH_newkey(L, key), val);
    }

    public void setnum(LuaState L, int key, Object val) {
        if (inArray(key, array.length)) {
            array[key - 1] = val;
            return;
        }
        int n = nkey != DUMMY_KEYS ? findnumslot(key) : -1;
        if (n >= 0) {
            nval[n] = val;
            return;
        }
        store(newkeytagged(L, (double) key, true, key), val);
    }

    public void setstr(LuaState L, String key, Object val) {
        int n = findstr(key);
        invalidateTMcache();
        if (n >= 0) nval[n] = val;
        else store(newkeytagged(L, key, false, -1), val);
    }

    public void setp(LuaState L, Object p, int tag, Object val) {
        LightUserdata key = new LightUserdata(p, tag);
        int n = chainsearch(hashlight(key), key);
        if (n >= 0) nval[n] = val;
        else store(newkeytagged(L, key, false, -1), val);
    }

    public void newkey(LuaState L, Object key, Object val) {
        store(luaH_newkey(L, key), val);
    }

    private int luaH_newkey(LuaState L, Object key) {
        if (key == null) {
            LDebug.luaG_runerror(L, "table index is nil");
            return -1;
        }
        if (key instanceof Double d) {
            double n = d;
            if (n != n) LDebug.luaG_runerror(L, "table index is NaN");
            int k = (int) n;
            if ((double) k == n) return newkeytagged(L, key, true, k);
            return newkeytagged(L, key, false, -1);
        }
        if (key instanceof LuaVector v && v.hasNaN()) LDebug.luaG_runerror(L, "table index contains NaN");
        return newkeytagged(L, key, false, -1);
    }

    private int getaboundary() {
        return lastfree < 0 ? -lastfree : array.length;
    }

    private void maybesetaboundary(int boundary) {
        if (lastfree <= 0) lastfree = -boundary;
    }

    private static int computesizes(int[] nums, int[] narray) {
        int a = 0;
        int na = 0;
        int n = 0;
        int twotoi = 1;
        for (int i = 0; twotoi / 2 < narray[0]; i++, twotoi *= 2) {
            if (nums[i] > 0) {
                a += nums[i];
                if (a > twotoi / 2) {
                    n = twotoi;
                    na = a;
                }
            }
            if (a == narray[0]) break;
        }
        narray[0] = n;
        return na;
    }

    private static int countint(double key, int[] nums) {
        int k = arrayindex(key);
        if (0 < k && k <= MAXSIZE) {
            nums[ceillog2(k)]++;
            return 1;
        }
        return 0;
    }

    private int numusearray(int[] nums) {
        int ause = 0;
        int i = 1;
        int ttlg = 1;
        for (int lg = 0; lg <= MAXBITS; lg++, ttlg *= 2) {
            int lc = 0;
            int lim = ttlg;
            if (lim > array.length) {
                lim = array.length;
                if (i > lim) break;
            }
            for (; i <= lim; i++) {
                if (array[i - 1] != null) lc++;
            }
            nums[lg] += lc;
            ause += lc;
        }
        return ause;
    }

    private int numusehash(int[] nums, int[] pnasize) {
        int totaluse = 0;
        int ause = 0;
        int i = sizenode();
        while (i-- > 0) {
            if (nval[i] != null) {
                if (nkey[i] instanceof Double d) ause += countint(d, nums);
                totaluse++;
            }
        }
        pnasize[0] += ause;
        return totaluse;
    }

    private int hashslotsused() {
        int totaluse = 0;
        int i = sizenode();
        while (i-- > 0) if (nval[i] != null) totaluse++;
        return totaluse;
    }

    private void setarrayvector(LuaState L, int size) {
        if (size > MAXSIZE) LDebug.luaG_runerror(L, "table overflow");
        LMem.check(L, (long) LMem.SIZEOF_TVALUE * size);
        Object[] na = new Object[size];
        System.arraycopy(array, 0, na, 0, Math.min(array.length, size));
        if (L != null) L.global.alloc((long) LMem.SIZEOF_TVALUE * (size - array.length));
        array = na;
    }

    private void setnodevector(LuaState L, int size) {
        int lsize;
        if (size == 0) {
            nkey = DUMMY_KEYS;
            nval = DUMMY_VALS;
            nnext = DUMMY_NEXT;
            lsize = 0;
        } else {
            lsize = ceillog2(size);
            if (lsize > MAXBITS) LDebug.luaG_runerror(L, "table overflow");
            size = 1 << lsize;
            LMem.check(L, (long) LMem.SIZEOF_LUANODE * size);
            nkey = new Object[size];
            nval = new Object[size];
            nnext = new int[size];
            if (L != null) L.global.alloc((long) LMem.SIZEOF_LUANODE * size);
        }
        lsizenode = lsize;
        lastfree = size;
    }

    private void resize(LuaState L, int nasize, int nhsize) {
        if (nasize > MAXSIZE || nhsize > MAXSIZE) LDebug.luaG_runerror(L, "table overflow");

        int lsize = 0;
        if (nhsize != 0) {
            lsize = ceillog2(nhsize);
            if (lsize > MAXBITS) LDebug.luaG_runerror(L, "table overflow");
            nhsize = 1 << lsize;
        }

        int oldsizearray = array.length;
        int oldsizenode = 1 << lsizenode;
        Object[] oldarray = array;
        Object[] oldkey = nkey;
        Object[] oldval = nval;

        if (nasize != oldsizearray) LMem.check(L, (long) LMem.SIZEOF_TVALUE * nasize);
        if (nhsize != 0) LMem.check(L, (long) LMem.SIZEOF_LUANODE * nhsize);

        Object[] newarray = array;
        if (nasize != oldsizearray) {
            newarray = new Object[nasize];
            System.arraycopy(oldarray, 0, newarray, 0, Math.min(nasize, oldsizearray));
            if (L != null && nasize > oldsizearray) L.global.alloc((long) LMem.SIZEOF_TVALUE * (nasize - oldsizearray));
        }

        if (nhsize != 0) {
            nkey = new Object[nhsize];
            nval = new Object[nhsize];
            nnext = new int[nhsize];
            if (L != null) L.global.alloc((long) LMem.SIZEOF_LUANODE * nhsize);
        } else {
            nkey = DUMMY_KEYS;
            nval = DUMMY_VALS;
            nnext = DUMMY_NEXT;
        }

        array = newarray;
        lsizenode = lsize;
        lastfree = nhsize;

        for (int i = nasize; i < oldsizearray; i++) {
            if (oldarray[i] != null) store(reinsertkey(L, (double) (i + 1), false), oldarray[i]);
        }

        if (oldkey != DUMMY_KEYS) {
            for (int i = oldsizenode - 1; i >= 0; i--) {
                if (oldval[i] != null) store(reinsertkey(L, oldkey[i], true), oldval[i]);
            }
        }
    }

    private int adjustasize(int size, int extraintkey) {
        boolean tbound = nkey != DUMMY_KEYS || size < array.length;
        while (size + 1 == extraintkey || (tbound && getnum(size + 1) != null)) size++;
        return size;
    }

    public void resizearray(LuaState L, int nasize) {
        if (nasize > MAXSIZE) LDebug.luaG_runerror(L, "table overflow");
        int nsize = nkey == DUMMY_KEYS ? 0 : sizenode();
        int asize = adjustasize(nasize, -1);
        resize(L, asize, nsize);
    }

    public void resizehash(LuaState L, int nhsize) {
        resize(L, array.length, nhsize);
    }

    private void rehash(LuaState L, boolean isIntKey, int newintkey) {
        if (!isIntKey) {
            int nh = hashslotsused() + 1;
            resize(L, array.length, nh);
            return;
        }

        int[] nums = new int[MAXBITS + 1];
        int[] nasize = new int[1];
        int totaluse = 0;

        if (array.length != 0) {
            nasize[0] = numusearray(nums);
            totaluse = nasize[0];
        }

        if (nkey != DUMMY_KEYS) totaluse += numusehash(nums, nasize);

        if (0 < newintkey && newintkey <= MAXSIZE) {
            nums[ceillog2(newintkey)]++;
            nasize[0]++;
        }

        totaluse++;

        int na = computesizes(nums, nasize);
        int nh = totaluse - na;

        int nadjusted = adjustasize(nasize[0], newintkey);
        int aextra = nadjusted - nasize[0];

        int nas = nasize[0];
        if (aextra != 0) {
            nh -= aextra;
            nas = nadjusted + aextra;
            nas = adjustasize(nas, newintkey);
        }

        resize(L, nas, nh);
    }

    private int getfreepos() {
        while (lastfree > 0) {
            lastfree--;
            if (nkey[lastfree] == null) return lastfree;
        }
        return -1;
    }

    private int newcollidingkey(int mp, int n) {
        int othern = mainposition(nkey[mp]);
        if (othern != mp) {
            while (othern + nnext[othern] != mp) othern += nnext[othern];
            nnext[othern] = n - othern;
            nkey[n] = nkey[mp];
            nval[n] = nval[mp];
            nnext[n] = nnext[mp];
            if (nnext[mp] != 0) {
                nnext[n] += mp - n;
                nnext[mp] = 0;
            }
            nval[mp] = null;
            return mp;
        } else {
            if (nnext[mp] != 0) nnext[n] = (mp + nnext[mp]) - n;
            nnext[mp] = n - mp;
            return n;
        }
    }

    private int newkeytagged(LuaState L, Object key, boolean isIntKey, int newintkey) {
        if (isIntKey && newintkey == array.length + 1) {
            rehash(L, isIntKey, newintkey);
            if (inArray(newintkey, array.length)) return -newintkey - 1;
            return newkeytagged(L, key, isIntKey, newintkey);
        }

        int mp = mainposition(key);

        if (nval[mp] != null || nkey == DUMMY_KEYS) {
            int n = getfreepos();
            if (n < 0) {
                rehash(L, isIntKey, newintkey);
                if (isIntKey && inArray(newintkey, array.length)) return -newintkey - 1;
                return newkeytagged(L, key, isIntKey, newintkey);
            }
            mp = newcollidingkey(mp, n);
        }

        nkey[mp] = key;
        nval[mp] = null;
        return mp;
    }

    private int reinsertkey(LuaState L, Object key, boolean checkarraypart) {
        if (checkarraypart && key instanceof Double d) {
            double nd = d;
            int k = (int) nd;
            if ((double) k == nd && inArray(k, array.length)) return -k - 1;
        }

        int mp = mainposition(key);

        if (nval[mp] != null || nkey == DUMMY_KEYS) mp = newcollidingkey(mp, getfreepos());

        nkey[mp] = key;
        nval[mp] = null;
        return mp;
    }

    private int updateaboundary(int boundary) {
        if (boundary < array.length && array[boundary - 1] == null) {
            if (boundary >= 2 && array[boundary - 2] != null) {
                maybesetaboundary(boundary - 1);
                return boundary - 1;
            }
        } else if (boundary + 1 < array.length && array[boundary] != null && array[boundary + 1] == null) {
            maybesetaboundary(boundary + 1);
            return boundary + 1;
        }
        return 0;
    }

    public int getn() {
        int boundary = getaboundary();
        int sizearray = array.length;

        if (boundary > 0) {
            if (array[sizearray - 1] != null && nkey == DUMMY_KEYS) return sizearray;
            if (boundary < sizearray && array[boundary - 1] != null && array[boundary] == null) return boundary;

            int found = updateaboundary(boundary);
            if (found > 0) return found;
        }

        int j = sizearray;

        if (j > 0 && array[j - 1] == null) {
            int base = 0;
            int rest = j;
            int half;
            while ((half = rest >> 1) != 0) {
                base = array[base + half] == null ? base : base + half;
                rest -= half;
            }
            int b = (array[base] != null ? 1 : 0) + base;
            maybesetaboundary(b);
            return b;
        }
        return j;
    }

    public LuaTable cloneTable(LuaState L) {
        LuaTable t = new LuaTable();
        t.metatable = metatable;
        t.tmcache = tmcache;
        if (array.length != 0) {
            t.array = array.clone();
            t.maybesetaboundary(getaboundary());
        }
        if (nkey != DUMMY_KEYS) {
            t.nkey = nkey.clone();
            t.nval = nval.clone();
            t.nnext = nnext.clone();
            t.lsizenode = lsizenode;
            t.lastfree = lastfree;
        }
        t.weakmode = weakmode;
        if (L != null) L.global.alloc(LuaGC.SIZEOF_TABLE + (long) LMem.SIZEOF_TVALUE * array.length + (nkey == DUMMY_KEYS ? 0 : (long) LMem.SIZEOF_LUANODE * nkey.length));
        return t;
    }

    void removeDeadEntries() {
        if (nkey == DUMMY_KEYS) return;
        for (int i = 0; i < nkey.length; i++) {
            if (nval[i] == null && nkey[i] != null && !(nkey[i] instanceof DeadKey) && DeadKey.collectable(nkey[i])) nkey[i] = new DeadKey(nkey[i]);
        }
    }

    public void clear() {
        for (int i = 0; i < array.length; i++) array[i] = null;
        maybesetaboundary(0);
        if (nkey != DUMMY_KEYS) {
            int size = sizenode();
            lastfree = size;
            for (int i = 0; i < size; i++) {
                nkey[i] = null;
                nval[i] = null;
                nnext[i] = 0;
            }
        }
        tmcache = 0xff;
    }

    public void setreadonly(boolean ro) {
        if (ro == readonly) return;
        readonly = ro;
        if (ro) {
            if (nkey == DUMMY_KEYS) return;
            int cache = 0;
            for (int i = 0; i <= Lua.TM_EQ; i++) {
                if (getstr(Lua.luaT_eventname[i]) == null) cache |= 1 << i;
            }
            tmcache = cache;
        }
    }

    public int next(LuaState L, Object[] stack, int keyslot) {
        int i = findindex(L, stack[keyslot]);
        int sizearray = array.length;
        for (i++; i < sizearray; i++) {
            if (array[i] != null) {
                stack[keyslot] = (double) (i + 1);
                stack[keyslot + 1] = array[i];
                return 1;
            }
        }
        int sn = sizenode();
        for (i -= sizearray; i < sn; i++) {
            if (nval[i] != null) {
                stack[keyslot] = nkey[i];
                stack[keyslot + 1] = nval[i];
                return 1;
            }
        }
        return 0;
    }

    private int findindex(LuaState L, Object key) {
        if (key == null) return -1;
        int i = key instanceof Double d ? arrayindex(d) : -1;
        if (0 < i && i <= array.length) return i - 1;
        int n = mainposition(key);
        for (;;) {
            Object nk = nkey[n];
            if (keyEq(nk, key) || (nk instanceof DeadKey dk && dk.matches(key))) return n + array.length;
            int nx = nnext[n];
            if (nx == 0) break;
            n += nx;
        }
        LDebug.luaG_runerror(L, "invalid key to 'next'");
        return -1;
    }

    public int rawiter(int iter, Object[] out) {
        int sizearray = array.length;
        int index = iter;
        while (index >= 0 && index < sizearray) {
            if (array[index] != null) {
                out[0] = (double) (index + 1);
                out[1] = array[index];
                return index + 1;
            }
            index++;
        }
        int sizenode = sizenode();
        while (index - sizearray >= 0 && index - sizearray < sizenode) {
            int n = index - sizearray;
            if (nval[n] != null) {
                out[0] = nkey[n];
                out[1] = nval[n];
                return index + 1;
            }
            index++;
        }
        return -1;
    }
}
