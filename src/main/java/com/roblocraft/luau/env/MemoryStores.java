package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.util.*;

final class MemoryStores {
    static final int MAX_ITEMS = 4096, MAX_BYTES = 4 * 1024 * 1024;
    static final WeakHashMap<RbxEnv, State> STATES = new WeakHashMap<>();
    static final class State {
        final Map<String, Store> stores = new LinkedHashMap<>();
        final ArrayList<Read> reads = new ArrayList<>();
        final ArrayDeque<Double> requests = new ArrayDeque<>();
        long sequence;
    }
    static final class Store {
        Instance instance;
        final Map<String, Entry> entries = new LinkedHashMap<>();
        double invisibility = 30;
    }
    static final class Entry {
        String json, receipt;
        Object sort;
        double expiry, invisible, priority;
        long sequence;
    }
    record Read(Args args, Store store, int count, boolean all, double deadline) {}
    private MemoryStores() {}
    static State state(RbxEnv env) { return STATES.computeIfAbsent(env, e -> new State()); }
    static double now() { return System.nanoTime() / 1e9; }
    static void register(RbxEnv env) {
        for (String kind : new String[]{"HashMap", "SortedMap", "Queue"}) {
            env.cls("MemoryStoreService").method("Get" + kind, (e, s, a) -> get(e, a, kind));
            ClassDesc c = env.cls("MemoryStore" + kind);
            c.yielding("GetSizeAsync", (e, s, a) -> size(e, s, a));
            if (kind.equals("Queue")) {
                c.yielding("AddAsync", MemoryStores::add).yielding("ReadAsync", MemoryStores::read).yielding("RemoveAsync", MemoryStores::ack);
            } else {
                c.yielding("SetAsync", MemoryStores::set).yielding("GetAsync", MemoryStores::fetch)
                    .yielding("RemoveAsync", MemoryStores::remove).yielding("UpdateAsync", MemoryStores::update);
                if (kind.equals("SortedMap")) c.yielding("GetRangeAsync", MemoryStores::range);
            }
        }
        env.cls("MemoryStoreHashMap").yielding("ListItemsAsync", MemoryStores::list);
        env.cls("MemoryStoreHashMapPages").method("GetCurrentPage", MemoryStores::page)
            .yielding("AdvanceToNextPageAsync", (e, s, a) -> {
                if (finished(s)) throw a.fail("No more pages");
                s.gen.put("_Offset", (Double)s.gen.get("_Offset") + (Double)s.gen.get("_Count")); return 0;
            }).readonly("IsFinished", "bool", (e, s) -> finished(s));
        env.addFrameHook(() -> tick(env));
    }
    static int get(RbxEnv env, Args a, String kind) {
        String name = a.string(1);
        if (name.isEmpty() || name.length() > 128) throw a.fail("MemoryStore name must be between 1 and 128 bytes");
        State st = state(env);
        String key = kind + ":" + name;
        Store store = st.stores.get(key);
        if (store == null) {
            if (st.stores.size() >= 128) throw a.fail("MemoryStore data structure limit exceeded");
            store = new Store();
            store.instance = env.create("MemoryStore" + kind);
            store.instance.setName(name);
            st.stores.put(key, store);
        }
        if (kind.equals("Queue")) {
            double seconds = a.optNumber(2, 30);
            if (!Double.isFinite(seconds) || seconds < 0 || seconds > 43200) throw a.fail("Invalid invisibility timeout");
            store.invisibility = seconds;
        }
        return a.pushInstance(store.instance);
    }
    static Store store(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("You must publish this place to use MemoryStoreService.");
        State st = state(env);
        double time = now();
        while (!st.requests.isEmpty() && time - st.requests.peek() >= 60) st.requests.remove();
        if (st.requests.size() >= 1000 + 120 * env.players().players().size()) throw a.fail("MemoryStoreService request limit exceeded");
        st.requests.add(time);
        for (Store store : st.stores.values()) if (store.instance == self) { expire(store); return store; }
        throw a.fail("Invalid MemoryStore handle");
    }
    static void expire(Store store) { store.entries.values().removeIf(v -> v.expiry <= now()); }
    static String key(Args a) {
        String key = a.string(1);
        if (key.isEmpty() || key.length() > 128) throw a.fail("MemoryStore key must be between 1 and 128 bytes");
        return key;
    }
    static double expiry(Args a, int arg) {
        double seconds = a.number(arg);
        if (!Double.isFinite(seconds) || seconds < 0 || seconds > 3888000) throw a.fail("InvalidExpirationTime: The field 'expiration' time must be between 0 and 3,888,000.");
        return now() + seconds;
    }
    static String encode(Args a, Object value) {
        validate(a, value, new IdentityHashMap<>(), 0);
        StringBuilder json = new StringBuilder();
        HttpLib.encode(a, value, json, new IdentityHashMap<>());
        if (json.length() > 32768) throw a.fail("MemoryStore value exceeded the size limit (32 KB)");
        return json.toString();
    }
    static void validate(Args a, Object value, IdentityHashMap<Object, Boolean> path, int depth) {
        if (depth > 64) throw a.fail("MemoryStore value exceeds maximum nesting depth");
        if (value instanceof Double d && !Double.isFinite(d)) throw a.fail("MemoryStore cannot store non-finite numbers");
        if (value == null || value instanceof Double || value instanceof Boolean || value instanceof String) return;
        if (!(value instanceof LuaTable table)) throw a.fail("MemoryStore cannot store %s", RbxEnv.typeName(a.L, value));
        if (path.put(table, true) != null) throw a.fail("Tables cannot be cyclic!");
        Object[] kv = new Object[2];
        for (int i = 0; (i = table.rawiter(i, kv)) >= 0;) validate(a, kv[1], path, depth + 1);
        path.remove(table);
    }
    static Object decode(Args a, String json) {
        if (json == null) return null;
        int top = a.L.lua_gettop();
        HttpLib.decode(a, json, new int[]{0});
        Object result = a.L.luaA_toobject(-1);
        a.L.lua_settop(top);
        return result;
    }
    static Object sort(Args a, Object value) {
        if (value == null || value instanceof String || value instanceof Double d && Double.isFinite(d)) return value;
        throw a.fail("Invalid sort key: expected string or number");
    }
    static void capacity(RbxEnv env, Args a, Store target, String key, String json) {
        long bytes = json.length();
        int items = 1;
        for (Store store : state(env).stores.values()) {
            expire(store);
            for (var e : store.entries.entrySet()) if (store != target || !e.getKey().equals(key)) { items++; bytes += e.getValue().json.length() + e.getKey().length(); }
        }
        if (items > MAX_ITEMS || bytes > MAX_BYTES) throw a.fail("MemoryStore memory quota exceeded");
    }
    static int set(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        String key = key(a), json = encode(a, a.required(2));
        double expiry = expiry(a, 3);
        Object sort = self.isA("MemoryStoreSortedMap") ? sort(a, a.get(4)) : null;
        capacity(env, a, store, key, json);
        Entry entry = new Entry(); entry.json = json; entry.expiry = expiry; entry.sort = sort;
        store.entries.put(key, entry);
        return a.push(true);
    }
    static int fetch(RbxEnv env, Instance self, Args a) {
        Entry entry = store(env, self, a).entries.get(key(a));
        a.push(entry == null ? null : decode(a, entry.json));
        if (!self.isA("MemoryStoreSortedMap")) return 1;
        a.push(entry == null ? null : entry.sort);
        return 2;
    }
    static int remove(RbxEnv env, Instance self, Args a) { store(env, self, a).entries.remove(key(a)); return 0; }
    static int update(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        String key = key(a);
        double expires = expiry(a, 3);
        Object fn = a.required(2);
        if (!(fn instanceof Closure)) throw a.fail("Unable to cast to function");
        Entry old = store.entries.get(key);
        Object[] result = transform(env, a, fn, new Object[]{old == null ? null : decode(a, old.json), old == null ? null : old.sort});
        if (result.length == 0 || result[0] == null) return a.push(null);
        String json = encode(a, result[0]);
        Object sort = self.isA("MemoryStoreSortedMap") && result.length > 1 ? sort(a, result[1]) : null;
        capacity(env, a, store, key, json);
        Entry next = new Entry(); next.json = json; next.sort = sort; next.expiry = expires;
        store.entries.put(key, next);
        a.push(decode(a, json));
        if (!self.isA("MemoryStoreSortedMap")) return 1;
        a.push(sort); return 2;
    }
    static Object[] transform(RbxEnv env, Args a, Object fn, Object[] values) {
        LuaState thread = env.scheduler.newThread(env.currentScript());
        thread.pushvalueRaw(fn);
        for (Object value : values) thread.pushvalueRaw(value);
        int status;
        env.enterBudget(thread);
        try { status = thread.lua_pcall(values.length, Lua.LUA_MULTRET, 0); } finally { env.leaveBudget(); }
        if (status != Lua.LUA_OK) {
            String error = String.valueOf(thread.luaA_toobject(-1));
            env.scheduler.cancel(thread);
            throw a.fail("%s", error);
        }
        Object[] out = new Object[thread.lua_gettop()];
        for (int i = 0; i < out.length; i++) out[i] = thread.luaA_toobject(i + 1);
        env.scheduler.cancel(thread);
        return out;
    }
    static int compare(Object x, Object y) {
        if (Objects.equals(x, y)) return 0;
        if (x == null) return 1;
        if (y == null) return -1;
        if (x instanceof Double a) return y instanceof Double b ? Double.compare(a, b) : -1;
        if (y instanceof Double) return 1;
        return ((String)x).compareTo((String)y);
    }
    static int bound(String key, Entry entry, Object bound) {
        if (bound instanceof LuaTable table) {
            Object sort = table.getstr("sortKey"), id = table.getstr("key");
            int c = sort == null ? 0 : compare(entry.sort, sort);
            return c != 0 || !(id instanceof String) ? c : key.compareTo((String)id);
        }
        return compare(entry.sort, bound);
    }
    static int range(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        int count = (int)a.number(2);
        if (count < 1 || count > 200) throw a.fail("Count must be between 1 and 200");
        RbxEnumItem direction = RbxEnumItem.from(a.get(1));
        Object lower = a.get(3), upper = a.get(4);
        boolean descending = direction != null && direction.name.equals("Descending");
        var entries = new ArrayList<>(store.entries.entrySet());
        entries.sort((x, y) -> { int c = compare(x.getValue().sort, y.getValue().sort); return c == 0 ? x.getKey().compareTo(y.getKey()) : c; });
        if (descending) Collections.reverse(entries);
        LuaTable rows = new LuaTable(a.L, 0, 0);
        a.push(rows);
        int n = 0;
        for (var e : entries) {
            if (lower != null && bound(e.getKey(), e.getValue(), lower) <= 0 || upper != null && bound(e.getKey(), e.getValue(), upper) >= 0) continue;
            LuaTable row = new LuaTable(a.L, 0, 3);
            rows.setnum(a.L, ++n, row);
            row.setstr(a.L, "key", e.getKey()); row.setstr(a.L, "value", decode(a, e.getValue().json)); row.setstr(a.L, "sortKey", e.getValue().sort);
            if (n == count) break;
        }
        return 1;
    }
    static int add(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        Entry item = new Entry(); item.json = encode(a, a.required(1)); item.expiry = expiry(a, 2); item.priority = a.optNumber(3, 0);
        if (!Double.isFinite(item.priority)) throw a.fail("Invalid priority");
        item.sequence = ++state(env).sequence;
        String key = Long.toString(item.sequence);
        capacity(env, a, store, key, item.json);
        store.entries.put(key, item);
        return 0;
    }
    static Object[] take(RbxEnv env, Args a, Store store, int count, boolean all) {
        expire(store);
        double now = now();
        var ready = new ArrayList<Entry>();
        for (Entry entry : store.entries.values()) if (entry.invisible <= now) ready.add(entry);
        ready.sort(Comparator.comparingDouble((Entry v) -> -v.priority).thenComparingLong(v -> v.sequence));
        if (ready.isEmpty() || all && ready.size() < count) return null;
        String receipt = UUID.randomUUID().toString();
        LuaTable rows = new LuaTable(a.L, 0, 0);
        a.L.pushvalueRaw(rows);
        for (int i = 0; i < Math.min(count, ready.size()); i++) {
            Entry entry = ready.get(i); entry.invisible = now + store.invisibility; entry.receipt = receipt;
            rows.setnum(a.L, i + 1, decode(a, entry.json));
        }
        a.L.lua_pop(1);
        return new Object[]{rows, receipt};
    }
    static int read(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        int count = (int)a.number(1);
        if (count < 1 || count > 100) throw a.fail("Count must be between 1 and 100");
        boolean all = a.bool(2, false);
        double wait = a.optNumber(3, -1);
        if (!Double.isFinite(wait) || wait < 0 && wait != -1) throw a.fail("Invalid wait timeout");
        Object[] result = take(env, a, store, count, all);
        if (result != null) { a.push(result[0]); a.push(result[1]); return 2; }
        if (wait == 0) { a.push(new LuaTable(a.L, 0, 0)); a.push(null); return 2; }
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        State st = state(env);
        if (st.reads.size() >= 64) throw a.fail("Too many pending MemoryStore reads");
        st.reads.add(new Read(a, store, count, all, wait == -1 ? Double.POSITIVE_INFINITY : env.scheduler.gameTime() + wait));
        return a.L.lua_yield(0);
    }
    static int ack(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        String receipt = a.string(1);
        double now = now();
        store.entries.values().removeIf(v -> receipt.equals(v.receipt) && v.invisible > now);
        return 0;
    }
    static int size(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        if (!a.bool(1, false) || !self.isA("MemoryStoreQueue")) return a.push((double)store.entries.size());
        return a.push((double)store.entries.values().stream().filter(v -> v.invisible <= now()).count());
    }
    static int list(RbxEnv env, Instance self, Args a) {
        Store store = store(env, self, a);
        int count = (int)a.optNumber(1, 100);
        if (count < 1 || count > 200) throw a.fail("Count must be between 1 and 200");
        com.google.gson.JsonArray keys = new com.google.gson.JsonArray();
        for (String key : store.entries.keySet()) keys.add(key);
        Instance pages = env.create("MemoryStoreHashMapPages");
        pages.gen.put("_Store", self); pages.gen.put("_Keys", keys.toString()); pages.gen.put("_Offset", 0.0); pages.gen.put("_Count", (double)count);
        a.pushInstance(pages);
        int bytes = keys.toString().length() * 2; pages.userdata(env).len += bytes; env.L.global.charge(bytes);
        return 1;
    }
    static boolean finished(Instance pages) {
        int size = com.google.gson.JsonParser.parseString((String)pages.gen.getOrDefault("_Keys", "[]")).getAsJsonArray().size();
        return (Double)pages.gen.getOrDefault("_Offset", 0.0) + (Double)pages.gen.getOrDefault("_Count", 100.0) >= size;
    }
    static int page(RbxEnv env, Instance self, Args a) {
        Store store = store(env, (Instance)self.gen.get("_Store"), a);
        var keys = com.google.gson.JsonParser.parseString((String)self.gen.get("_Keys")).getAsJsonArray();
        int offset = ((Double)self.gen.get("_Offset")).intValue(), count = ((Double)self.gen.get("_Count")).intValue();
        LuaTable output = new LuaTable(a.L, 0, 0); a.push(output); int n = 0;
        for (int i = offset; i < Math.min(keys.size(), offset + count); i++) {
            String key = keys.get(i).getAsString(); Entry entry = store.entries.get(key); if (entry == null) continue;
            LuaTable row = new LuaTable(a.L, 0, 2); output.setnum(a.L, ++n, row);
            row.setstr(a.L, "key", key); row.setstr(a.L, "value", decode(a, entry.json));
        }
        return 1;
    }
    static void tick(RbxEnv env) {
        State st = STATES.get(env);
        if (st == null || env.closed) return;
        for (Read read : new ArrayList<>(st.reads)) {
            if (read.args.L.status != Lua.LUA_YIELD) { st.reads.remove(read); continue; }
            Object[] result = take(env, read.args, read.store, read.count, read.all);
            if (result == null && env.scheduler.gameTime() < read.deadline) continue;
            st.reads.remove(read);
            if (result == null) result = new Object[]{new LuaTable(read.args.L, 0, 0), null};
            env.scheduler.resumeWith(read.args.L, result);
        }
    }
    static void roots(RbxEnv env, Collection<Object> roots) {
        State st = STATES.get(env);
        if (st != null) for (Store store : st.stores.values()) roots.add(store.instance.userdata(env));
    }
    static void close(RbxEnv env) { STATES.remove(env); }
}
