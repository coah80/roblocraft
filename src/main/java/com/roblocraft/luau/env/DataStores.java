package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.Userdata;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

final class DataStores {
    static final int MAX_BYTES = 4_194_304;
    static final int MAX_KEYS = 10_000;
    static final int MAX_STORE_BYTES = 48 * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    static final int QUEUE_LIMIT = 30;
    static final double WRITE_GAP = 6;
    static final long VERSION_KEEP_MS = 30L * 24 * 60 * 60 * 1000;
    static final int PAGE_DEFAULT = 50;
    static final int PAGE_MAX = 100;

    final RbxEnv env;
    final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "roblocraft-datastore");
        t.setDaemon(true);
        return t;
    });
    Path directory;
    final LinkedHashMap<String, Store> stores = new LinkedHashMap<>();
    volatile boolean loading;
    volatile boolean dirty;
    ArrayList<Store> pendingLoad;
    final ArrayDeque<String> ioErrors = new ArrayDeque<>();
    final LinkedHashMap<String, Instance> handles = new LinkedHashMap<>();
    final HashMap<Kind, Budget> budgets = new HashMap<>();
    final HashMap<Kind, ArrayDeque<Job>> queues = new HashMap<>();
    Future<?> write;
    boolean closed;
    long flushAt;
    long retainedBytes;
    Freeze freezing;
    final ArrayDeque<LuaState> rejected = new ArrayDeque<>();
    int onUpdateCount;

    DataStores(RbxEnv env) {
        this.env = env;
        for (Kind k : Kind.values()) {
            budgets.put(k, new Budget(k));
            queues.put(k, new ArrayDeque<>());
        }
    }

    void setDirectory(Path directory) {
        this.directory = directory;
        loading = true;
        flushAt = System.nanoTime() + 30_000_000_000L;
        io.submit(this::loadDirectory);
    }

    void loadDirectory() {
        try {
            Files.createDirectories(directory);
            ArrayList<Store> loaded = new ArrayList<>();
            long bytes = 0;
            try (var list = Files.list(directory)) {
                for (Path path : list.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                    Store s = parseFile(path);
                    if (s != null) {
                        if (loaded.size() >= 256 || bytes + s.retainedBytes > MAX_TOTAL_BYTES) {
                            synchronized (this) { ioErrors.add("DataStore memory limit reached; remaining stores were not loaded"); }
                            break;
                        }
                        loaded.add(s);
                        bytes += s.retainedBytes;
                    }
                }
            }
            synchronized (this) {
                pendingLoad = loaded;
            }
        } catch (IOException | RuntimeException e) {
            synchronized (this) {
                ioErrors.add("DataStore files could not be read");
                loading = false;
            }
        }
    }

    boolean ready() {
        installLoaded();
        return !loading;
    }

    void installLoaded() {
        ArrayList<Store> loaded;
        ArrayList<String> errors = new ArrayList<>();
        synchronized (this) {
            loaded = pendingLoad;
            pendingLoad = null;
            while (!ioErrors.isEmpty()) errors.add(ioErrors.poll());
        }
        if (loaded != null) {
            for (Store s : loaded) {
                if (stores.size() >= 256) break;
                if (retainedBytes + s.retainedBytes > MAX_TOTAL_BYTES) {
                    env.output.warn("DataStore memory limit reached; remaining stores were not loaded", null);
                    break;
                }
                retainedBytes += s.retainedBytes;
                stores.put((s.ordered ? "o:" : "d:") + s.name + "\u0000" + s.scope, s);
            }
            loading = false;
        }
        for (String err : errors) env.output.warn(err, null);
    }

    void tick() {
        if (closed) return;
        installLoaded();
        if (loading) return;
        int rejections = 0;
        while (rejections++ < 64 && !rejected.isEmpty()) env.scheduler.resumeError(rejected.poll(), "Request was throttled");
        int players = env.players() == null ? 0 : env.players().players().size();
        double dt = Scheduler.FRAME;
        for (Kind k : Kind.values()) budgets.get(k).regen(dt, players);
        long start = System.nanoTime();
        int ran = 0;
        for (Kind k : Kind.values()) {
            ArrayDeque<Job> q = queues.get(k);
            int guard = q.size();
            while (guard-- > 0 && !q.isEmpty() && ran < 16 && System.nanoTime() - start < 12_000_000L) {
                Job job = q.peek();
                if (job.thread == null || env.scheduler.threads.get(job.thread) == null) {
                    q.poll();
                    continue;
                }
                if (!job.cached && budgets.get(k).left < 1) {
                    q.poll();
                    q.add(job);
                    continue;
                }
                if (job.pair != null && budgets.get(job.pair).left < 1) {
                    q.poll();
                    q.add(job);
                    continue;
                }
                if (job.write && cooling(job)) {
                    q.poll();
                    q.add(job);
                    continue;
                }
                q.poll();
                if (!job.cached) budgets.get(k).left -= 1;
                if (job.pair != null) budgets.get(job.pair).left -= 1;
                ran++;
                try {
                    finish(job);
                } catch (RuntimeException e) {
                    env.scheduler.resumeError(job.thread, e.getMessage() == null ? "Request was throttled" : e.getMessage());
                }
            }
        }
        if (dirty && directory != null && freezing == null && (write == null || write.isDone())) {
            dirty = false;
            freezing = new Freeze();
        }
        if (freezing != null && freezing.step()) {
            ArrayList<Frozen> bodies = freezing.bodies;
            freezing = null;
            write = io.submit(() -> writeFrozen(bodies));
        }
        if (directory != null && System.nanoTime() >= flushAt) {
            flushAt = System.nanoTime() + 30_000_000_000L;
            dirty = true;
        }
    }

    void flushBlocking() {
        if (directory == null) return;
        ArrayList<Frozen> bodies = freeze();
        dirty = false;
        try {
            Future<?> pending = write;
            if (pending != null) pending.get(20, TimeUnit.SECONDS);
            io.submit(() -> writeFrozen(bodies)).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            synchronized (this) { ioErrors.add("DataStore flush failed"); }
        }
    }

    void shutdown() {
        if (closed) return;
        closed = true;
        flushBlocking();
        io.shutdown();
    }

    void collect(List<Object> out) {
        out.addAll(rejected);
        for (Kind k : Kind.values()) for (Job j : queues.get(k)) {
            out.add(j.thread);
            if (j.transform != null) out.add(j.transform);
            if (j.value != null) out.add(j.value);
        }
        for (Store s : stores.values()) for (RbxSignal sig : s.subs.values()) sig.trace(out::add);
        out.addAll(handles.values().stream().map(h -> h.userdata(env)).toList());
    }

    static void register(RbxEnv env) {
        ClassDesc inst = env.cls("Instance");
        ClassDesc svc = env.cls("Instance");
        ClassDesc pages = env.register(new ClassDesc("Pages", inst, false, false, null));
        pages.method("GetCurrentPage", (e, s, a) -> ((PageInst) s).pushPage(a))
            .yielding("AdvanceToNextPageAsync", (e, s, a) -> ((PageInst) s).advance(a))
            .readonly("IsFinished", "bool", (e, s) -> ((PageInst) s).finished());
        env.register(new ClassDesc("DataStorePages", pages, false, false, null));
        env.register(new ClassDesc("DataStoreKeyPages", pages, false, false, null));
        env.register(new ClassDesc("DataStoreListingPages", pages, false, false, null));
        env.register(new ClassDesc("DataStoreVersionPages", pages, false, false, null));
        ClassDesc info = env.register(new ClassDesc("DataStoreKeyInfo", inst, false, false, null));
        info.readonly("CreatedTime", "double", (e, s) -> (double) ((KeyInfo) s).created)
            .readonly("UpdatedTime", "double", (e, s) -> (double) ((KeyInfo) s).updated)
            .readonly("Version", "string", (e, s) -> ((KeyInfo) s).version)
            .method("GetUserIds", (e, s, a) -> pushNumbers(a, ((KeyInfo) s).userIds))
            .method("GetMetadata", (e, s, a) -> pushMeta(a, ((KeyInfo) s).metadata));
        ClassDesc setOpt = env.register(new ClassDesc("DataStoreSetOptions", inst, true, false, e -> new SetOptions(e, e.cls("DataStoreSetOptions"))));
        setOpt.method("SetMetadata", DataStores::setMeta).method("GetMetadata", DataStores::getMeta);
        ClassDesc getOpt = env.register(new ClassDesc("DataStoreGetOptions", inst, true, false, e -> new GetOptions(e, e.cls("DataStoreGetOptions"))));
        getOpt.property("UseCache", "bool", (e, s) -> ((GetOptions) s).useCache, (e, s, v) -> {
            if (((GetOptions) s).useCache == (Boolean) v) return;
            ((GetOptions) s).useCache = (Boolean) v;
            s.changed("UseCache");
        }, Conv.BOOL);
        ClassDesc incOpt = env.register(new ClassDesc("DataStoreIncrementOptions", inst, true, false, e -> new IncrementOptions(e, e.cls("DataStoreIncrementOptions"))));
        incOpt.method("SetMetadata", DataStores::setMeta).method("GetMetadata", DataStores::getMeta);
        ClassDesc dsOpt = env.register(new ClassDesc("DataStoreOptions", inst, true, false, e -> new StoreOptions(e, e.cls("DataStoreOptions"))));
        dsOpt.property("AllScopes", "bool", (e, s) -> ((StoreOptions) s).allScopes, (e, s, v) -> {
            if (((StoreOptions) s).allScopes == (Boolean) v) return;
            ((StoreOptions) s).allScopes = (Boolean) v;
            s.changed("AllScopes");
        }, Conv.BOOL);
        env.register(new ClassDesc("DataStoreKey", inst, false, false, null))
            .readonly("KeyName", "string", (e, s) -> ((Named) s).text);
        env.register(new ClassDesc("DataStoreObjectVersionInfo", inst, false, false, null))
            .readonly("Version", "string", (e, s) -> ((VersionInfo) s).version)
            .readonly("CreatedTime", "double", (e, s) -> (double) ((VersionInfo) s).created)
            .readonly("IsDeleted", "bool", (e, s) -> ((VersionInfo) s).deleted);
        env.register(new ClassDesc("DataStoreInfo", inst, false, false, null))
            .readonly("DataStoreName", "string", (e, s) -> ((Named) s).text)
            .readonly("CreatedTime", "double", (e, s) -> (double) ((Named) s).time);
        ClassDesc global = env.register(new ClassDesc("GlobalDataStore", inst, false, false, null));
        global.yielding("GetAsync", DataStores::getAsync).yielding("SetAsync", DataStores::setAsync).yielding("UpdateAsync", DataStores::updateAsync)
            .yielding("IncrementAsync", DataStores::incrementAsync).yielding("RemoveAsync", DataStores::removeAsync)
            .method("OnUpdate", DataStores::onUpdate);
        ClassDesc data = env.register(new ClassDesc("DataStore", global, false, false, null));
        data.yielding("ListKeysAsync", DataStores::listKeys).yielding("GetVersionAsync", DataStores::getVersion)
            .yielding("ListVersionsAsync", DataStores::listVersions).yielding("RemoveVersionAsync", DataStores::removeVersion)
            .yielding("GetVersionAtTimeAsync", DataStores::getVersionAtTime);
        env.register(new ClassDesc("OrderedDataStore", global, false, false, null))
            .yielding("GetSortedAsync", DataStores::getSorted);
        ClassDesc service = env.register(new ClassDesc("DataStoreService", inst, false, true, e -> new ServiceInstance(e, e.cls("DataStoreService"))));
        service.method("GetDataStore", DataStores::getDataStore).method("GetGlobalDataStore", DataStores::getGlobal)
            .method("GetOrderedDataStore", DataStores::getOrdered).method("GetRequestBudgetForRequestType", DataStores::budget)
            .yielding("ListDataStoresAsync", DataStores::listStores);
        for (String name : new String[] {"GlobalDataStore", "DataStore", "OrderedDataStore"}) {
            ClassDesc store = env.cls(name);
            if (store == null) continue;
            for (var entry : new ArrayList<>(store.members.entrySet())) {
                if (!(entry.getValue() instanceof ClassDesc.Method m) || !m.yields) continue;
                ClassDesc.MethodBody body = m.body;
                store.members.put(entry.getKey(), new ClassDesc.Method(m.name, (e, s, a) -> {
                    if (e.client) throw a.fail("DataStore can't be accessed from client");
                    return body.call(e, s, a);
                }, true));
            }
        }
    }

    static int getDataStore(RbxEnv e, Instance s, Args a) {
        String name = a.string(1);
        String scope = a.optString(2, "global");
        boolean all = optionAt(a, 3, "DataStoreOptions") instanceof StoreOptions o && o.allScopes;
        checkLabel(a, name, "DataStore name");
        if (!all || !scope.isEmpty()) checkLabel(a, scope, "Scope");
        return a.pushInstance(e.dataStores.handle(name, scope, false, all));
    }

    static int getGlobal(RbxEnv e, Instance s, Args a) {
        return a.pushInstance(e.dataStores.handle("\u0000global", "global", false, false));
    }

    static int getOrdered(RbxEnv e, Instance s, Args a) {
        String name = a.string(1);
        String scope = a.optString(2, "global");
        checkLabel(a, name, "DataStore name");
        checkLabel(a, scope, "Scope");
        return a.pushInstance(e.dataStores.handle(name, scope, true, false));
    }

    static int budget(RbxEnv e, Instance s, Args a) {
        com.roblocraft.luau.env.types.RbxEnumItem item = com.roblocraft.luau.env.types.RbxEnumItem.resolve(
            com.roblocraft.luau.env.types.RbxEnum.get("DataStoreRequestType"), a.required(1));
        if (item == null) throw a.fail("Unable to cast value to DataStoreRequestType");
        int players = e.players() == null ? 0 : e.players().players().size();
        if (item.value == 2) {
            Budget read = e.dataStores.budgets.get(Kind.STD_READ);
            Budget write = e.dataStores.budgets.get(Kind.STD_WRITE);
            read.clamp(players);
            write.clamp(players);
            a.L.lua_pushnumber(Math.floor(Math.min(read.left, write.left)));
            return 1;
        }
        Kind kind = kindFor(item.value);
        Budget b = e.dataStores.budgets.get(kind);
        b.clamp(players);
        a.L.lua_pushnumber(Math.floor(b.left));
        return 1;
    }

    static int listStores(RbxEnv e, Instance s, Args a) {
        String prefix = a.optString(1, "");
        int page = pageSize(a, 2);
        String cursor = a.optString(3, "");
        LuaState thread = suspend(a);
        e.dataStores.enqueue(new Job(thread, Kind.STD_LIST, "", false, () -> e.dataStores.listStorePage(a, prefix, page, cursor)));
        return thread.lua_yield(0);
    }

    Instance handle(String name, String scope, boolean ordered, boolean allScopes) {
        String id = (ordered ? "o:" : "d:") + name + "\u0000" + scope + (allScopes ? "\u0001" : "");
        Instance have = handles.get(id);
        if (have != null) return have;
        if (handles.size() >= 1024) throw new IllegalStateException("Request was throttled");
        store(name, scope, ordered);
        String cls = ordered ? "OrderedDataStore" : "DataStore";
        Handle h = new Handle(env, env.cls(cls), name, scope, ordered, allScopes);
        if (name.equals("\u0000global")) h.name = "GlobalDataStore";
        handles.put(id, h);
        return h;
    }

    Store store(String name, String scope, boolean ordered) {
        String id = (ordered ? "o:" : "d:") + name + "\u0000" + scope;
        Store s = stores.get(id);
        if (s != null) return s;
        if (stores.size() >= 256) throw new IllegalStateException("Request was throttled");
        s = new Store(name, scope, ordered, System.currentTimeMillis());
        stores.put(id, s);
        return s;
    }

    static int getAsync(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        Instance opt = optionAt(a, 2, "DataStoreGetOptions");
        boolean cache = !(opt instanceof GetOptions o) || o.useCache;
        LuaState thread = suspend(a);
        Job job = new Job(thread, Kind.STD_READ, key, false, () -> e.dataStores.read(h, key, cache, thread));
        Entry entry = e.dataStores.entry(h, key);
        job.cached = cache && entry != null && entry.cachedUntil > System.currentTimeMillis();
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int setAsync(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        Object value = a.required(2);
        List<Long> users = userList(a, 3);
        Instance opt = optionAt(a, 4, "DataStoreSetOptions");
        if (h.ordered && opt != null) throw a.fail("105: Cannot store metadata in OrderedDataStore");
        Map<String, Object> meta = opt instanceof SetOptions set ? copyMeta(set.metadata) : Map.of();
        String json = encode(a, value, h.ordered);
        LuaState thread = suspend(a);
        List<Long> ids = users;
        Job job = new Job(thread, h.ordered ? Kind.ORD_WRITE : Kind.STD_WRITE, key, true, () -> e.dataStores.write(h, key, json, ids, meta, false, thread));
        job.handle = h;
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int updateAsync(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        Object fn = a.required(2);
        if (!(fn instanceof Closure)) throw a.fail("Unable to cast value to function");
        LuaState thread = suspend(a);
        Job job = new Job(thread, h.ordered ? Kind.ORD_WRITE : Kind.STD_WRITE, h.id() + key, true, null);
        job.pair = Kind.STD_READ;
        job.transform = fn;
        job.handle = h;
        job.key = key;
        job.action = () -> e.dataStores.update(job);
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int incrementAsync(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        double delta = a.optNumber(2, 1);
        if (!Double.isFinite(delta) || (h.ordered && !integral(delta))) {
            String shown = Double.isNaN(delta) ? "nan" : !Double.isFinite(delta) ? "inf" : LObject.num2str(delta);
            if (h.ordered) throw a.fail("105: Cannot store %s in OrderedDataStore", shown);
            throw a.fail("104: Cannot store %s in data store. Data stores can only accept valid UTF-8 characters.", shown);
        }
        List<Long> users = userList(a, 3);
        Instance opt = optionAt(a, 4, "DataStoreIncrementOptions");
        if (h.ordered && opt != null) throw a.fail("105: Cannot store metadata in OrderedDataStore");
        Map<String, Object> meta = opt instanceof IncrementOptions inc ? copyMeta(inc.metadata) : null;
        LuaState thread = suspend(a);
        List<Long> ids = users;
        Job job = new Job(thread, h.ordered ? Kind.ORD_WRITE : Kind.STD_WRITE, key, true, () -> e.dataStores.increment(h, key, delta, ids, meta, thread));
        job.handle = h;
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int removeAsync(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        LuaState thread = suspend(a);
        Job job = new Job(thread, h.ordered ? Kind.ORD_WRITE : Kind.STD_WRITE, key, true, () -> e.dataStores.remove(h, key, thread));
        job.handle = h;
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int listKeys(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String prefix = a.optString(1, "");
        int page = pageSize(a, 2);
        String cursor = a.optString(3, "");
        boolean exclude = a.bool(4, false);
        LuaState thread = suspend(a);
        e.dataStores.enqueue(new Job(thread, Kind.STD_LIST, "", false, () -> e.dataStores.keyPage(h, prefix, page, cursor, exclude, thread)));
        return thread.lua_yield(0);
    }

    static int getVersion(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        String version = a.string(2);
        LuaState thread = suspend(a);
        e.dataStores.enqueue(new Job(thread, Kind.STD_READ, key, false, () -> e.dataStores.version(h, key, version, thread)));
        return thread.lua_yield(0);
    }

    static int listVersions(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        boolean asc = true;
        Object dir = a.get(2);
        if (dir != null) {
            com.roblocraft.luau.env.types.RbxEnumItem item = com.roblocraft.luau.env.types.RbxEnumItem.resolve(
                com.roblocraft.luau.env.types.RbxEnum.get("SortDirection"), dir);
            if (item == null) throw a.fail("Unable to cast value to SortDirection");
            asc = item.value == 0;
        }
        long min = stamp(a, 3, Long.MIN_VALUE);
        long max = stamp(a, 4, Long.MAX_VALUE);
        int page = pageSize(a, 5);
        LuaState thread = suspend(a);
        boolean ascending = asc;
        e.dataStores.enqueue(new Job(thread, Kind.STD_LIST, key, false, () -> e.dataStores.versionPage(h, key, ascending, min, max, page, thread)));
        return thread.lua_yield(0);
    }

    static int removeVersion(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        String version = a.string(2);
        LuaState thread = suspend(a);
        Job job = new Job(thread, Kind.STD_REMOVE, key, true, () -> e.dataStores.dropVersion(h, key, version, thread));
        job.handle = h;
        e.dataStores.enqueue(job);
        return thread.lua_yield(0);
    }

    static int getVersionAtTime(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        long when = stamp(a, 2, 0);
        if (!a.has(2)) throw a.fail("Argument 2 missing or nil");
        LuaState thread = suspend(a);
        e.dataStores.enqueue(new Job(thread, Kind.STD_READ, key, false, () -> e.dataStores.versionAt(h, key, when, thread)));
        return thread.lua_yield(0);
    }

    static int getSorted(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        boolean asc = a.bool(1, true);
        int page = pageSize(a, 2);
        Double min = a.has(3) ? a.number(3) : null;
        Double max = a.has(4) ? a.number(4) : null;
        if (min != null && max != null && max < min) throw a.fail("106: MaxValue must be greater than or equal to MinValue");
        LuaState thread = suspend(a);
        e.dataStores.enqueue(new Job(thread, Kind.ORD_LIST, "", false, () -> e.dataStores.sortedPage(h, asc, page, min, max, thread)));
        return thread.lua_yield(0);
    }

    static int onUpdate(RbxEnv e, Instance s, Args a) {
        Handle h = (Handle) s;
        String key = checkKey(a, h, a.string(1));
        Object fn = a.required(2);
        if (!(fn instanceof Closure)) throw a.fail("Unable to cast value to function");
        String[] location = e.dataStores.locate(h, key);
        if (location == null) throw a.fail("101: Key name can't be empty");
        Store store = e.dataStores.store(h.storeName, location[0], h.ordered);
        String subscriptionKey = location[1];
        if (e.dataStores.onUpdateCount >= 1024 || !store.subs.containsKey(subscriptionKey) && store.subs.size() >= MAX_KEYS) throw a.fail("Request was throttled");
        RbxSignal signal = store.subs.computeIfAbsent(subscriptionKey, k -> new RbxSignal(e, "OnUpdate"));
        if (signal.connections.size() >= 64) throw a.fail("Request was throttled");
        a.L.pushvalueRaw(signal.connect(fn, false).userdata());
        e.dataStores.onUpdateCount++;
        return 1;
    }

    void enqueue(Job job) {
        ArrayDeque<Job> q = queues.get(job.kind);
        if (q.size() >= QUEUE_LIMIT) {
            env.output.warn("DataStore request was throttled. Request was dropped due to the request queue being full.", env.scheduler.scriptOf(job.thread));
            if (rejected.size() >= 256) throw env.error("Request was throttled");
            rejected.add(job.thread);
            return;
        }
        if (!job.cached && budgets.get(job.kind).left < 1 || job.write && cooling(job)) {
            env.output.warn("Request was added to queue. If request queue fills, further requests will be dropped.", env.scheduler.scriptOf(job.thread));
        }
        q.add(job);
    }

    boolean cooling(Job job) {
        if (!job.write || job.key == null || job.handle == null) return false;
        String[] loc = locate(job.handle, job.key);
        if (loc == null) return false;
        Double at = store(job.handle.storeName, loc[0], job.handle.ordered).written.get(loc[1]);
        return at != null && env.scheduler.gameTime() < at + WRITE_GAP;
    }

    void finish(Job job) {
        if (job.write && job.key != null && job.handle != null) {
            String[] loc = locate(job.handle, job.key);
            if (loc != null) store(job.handle.storeName, loc[0], job.handle.ordered).written.put(loc[1], env.scheduler.gameTime());
        }
        job.action.run();
    }

    String[] locate(Handle h, String key) {
        if (!h.allScopes) return new String[] {h.scope, key};
        int slash = key.indexOf('/');
        if (slash <= 0 || slash >= key.length() - 1) return null;
        String scope = key.substring(0, slash);
        String rest = key.substring(slash + 1);
        if (scope.length() > 50 || rest.length() > 50) return null;
        return new String[] {scope, rest};
    }

    void read(Handle h, String key, boolean cache, LuaState thread) {
        String[] loc = locate(h, key);
        if (loc == null) {
            env.scheduler.resumeError(thread, "101: Key name can't be empty");
            return;
        }
        Entry e = store(h.storeName, loc[0], h.ordered).keys.get(loc[1]);
        if (e == null || e.deleted || e.json == null) {
            env.scheduler.resumeWith(thread, new Object[] {null});
            return;
        }
        Object value = decode(thread, e.json);
        if (cache && e.cachedUntil <= System.currentTimeMillis()) e.cachedUntil = System.currentTimeMillis() + 4_000;
        Object[] result = h.ordered ? new Object[] {value} : new Object[] {value, info(e).userdata(env)};
        env.scheduler.resumeWith(thread, result);
    }

    String write(Handle h, String key, String json, List<Long> users, Map<String, Object> meta, boolean deleted, LuaState thread) {
        String[] loc = locate(h, key);
        if (loc == null) throw new IllegalStateException("101: Key name can't be empty");
        key = loc[1];
        Store s = store(h.storeName, loc[0], h.ordered);
        if (!deleted) guard(s, key, json);
        Entry e = s.keys.computeIfAbsent(key, k -> new Entry());
        long now = System.currentTimeMillis();
        if (e.created == 0) e.created = now;
        e.updated = now;
        e.json = deleted ? null : json;
        e.deleted = deleted;
        e.userIds = users;
        e.metadata = meta == null ? Map.of() : meta;
        e.version = version(now);
        e.cached = null;
        e.cachedUntil = now + 4_000;
        VersionRec rec = new VersionRec(e.version, json, now, deleted, users, e.metadata);
        if (h.ordered) {
            long removed = 0;
            for (VersionRec v : e.versions) removed += 256L + (v.json == null ? 0 : 2L * v.json.length());
            e.versions.clear();
            retainedBytes -= removed;
            s.retainedBytes -= removed;
        }
        e.versions.add(rec);
        long added = 256L + (json == null ? 0 : 2L * json.length());
        retainedBytes += added;
        s.retainedBytes += added;
        int before = e.versions.size();
        prune(e, now);
        if (e.versions.size() < before) recountBytes();
        notify(s, key, e);
        scheduleWrite(s);
        if (thread != null) {
            if (deleted) env.scheduler.resumeWith(thread, new Object[] {json == null ? null : decode(thread, json), info(e).userdata(env)});
            else env.scheduler.resumeWith(thread, h.ordered ? new Object[0] : new Object[] {e.version});
        }
        return e.version;
    }

    void update(Job job) {
        Handle h = job.handle;
        String[] loc = locate(h, job.key);
        if (loc == null) {
            env.scheduler.resumeError(job.thread, "101: Key name can't be empty");
            return;
        }
        Store s = store(h.storeName, loc[0], h.ordered);
        Entry e = s.keys.get(loc[1]);
        Object old = e == null || e.deleted || e.json == null ? null : decode(job.thread, e.json);
        KeyInfo info = e == null || e.deleted ? null : info(e);
        LuaState t = env.scheduler.newThread(env.scheduler.scriptOf(job.thread));
        t.pushvalueRaw(job.transform);
        t.pushvalueRaw(old);
        t.pushvalueRaw(info == null ? null : info.userdata(env));
        env.enterBudget(t);
        int status;
        try {
            status = t.lua_pcall(2, Lua.LUA_MULTRET, 0);
        } finally {
            env.leaveBudget();
        }
        if (status == Lua.LUA_YIELD || status == Lua.LUA_BREAK || (status != Lua.LUA_OK && String.valueOf(t.lua_tostring(-1)).toLowerCase(Locale.ROOT).contains("yield"))) {
            env.scheduler.cancel(t);
            env.scheduler.resumeError(job.thread, "UpdateAsync transform function may not yield");
            return;
        }
        if (status != Lua.LUA_OK) {
            String err = String.valueOf(t.lua_tostring(-1));
            env.scheduler.cancel(t);
            env.scheduler.resumeError(job.thread, err);
            return;
        }
        if (t.lua_gettop() == 0 || t.luaA_toobject(1) == null) {
            env.scheduler.cancel(t);
            env.scheduler.resumeWith(job.thread, new Object[] {null});
            return;
        }
        Object value = t.luaA_toobject(1);
        List<Long> users = e == null ? List.of() : e.userIds;
        Map<String, Object> meta = e == null ? Map.of() : e.metadata;
        String json;
        try {
            Args args = new Args(env, t, 1);
            json = encode(args, value, h.ordered);
            if (t.lua_gettop() >= 2 && t.luaA_toobject(2) != null) users = userList(args, 2);
            if (t.lua_gettop() >= 3 && t.luaA_toobject(3) != null) {
                if (h.ordered) throw args.fail("105: Cannot store metadata in OrderedDataStore");
                meta = readMeta(args, t.luaA_toobject(3));
            }
        } catch (RuntimeException ex) {
            env.scheduler.cancel(t);
            env.scheduler.resumeError(job.thread, ex.getMessage());
            return;
        }
        env.scheduler.cancel(t);
        write(h, job.key, json, users, meta, false, null);
        Entry now = s.keys.get(loc[1]);
        Object valueNow = decode(job.thread, json);
        env.scheduler.resumeWith(job.thread, h.ordered ? new Object[] {valueNow} : new Object[] {valueNow, info(now).userdata(env)});
    }

    void increment(Handle h, String key, double delta, List<Long> users, Map<String, Object> meta, LuaState thread) {
        String[] loc = locate(h, key);
        if (loc == null) {
            env.scheduler.resumeError(thread, "101: Key name can't be empty");
            return;
        }
        Store s = store(h.storeName, loc[0], h.ordered);
        Entry e = s.keys.get(loc[1]);
        double current = 0;
        if (e != null && !e.deleted && e.json != null) {
            Object v = decode(thread, e.json);
            if (!(v instanceof Double d) || !Double.isFinite(d)) {
                env.scheduler.resumeError(thread, "104: Cannot store " + RbxEnv.typeName(thread, v) + " in data store. Data stores can only accept valid UTF-8 characters.");
                return;
            }
            current = d;
        }
        double next = current + delta;
        if (!Double.isFinite(next) || (h.ordered && !integral(next))) {
            String shown = Double.isNaN(next) ? "nan" : !Double.isFinite(next) ? "inf" : LObject.num2str(next);
            env.scheduler.resumeError(thread, h.ordered ? "105: Cannot store " + shown + " in OrderedDataStore"
                : "104: Cannot store " + shown + " in data store. Data stores can only accept valid UTF-8 characters.");
            return;
        }
        String json = LObject.num2str(next);
        Map<String, Object> kept = meta != null ? meta : e == null ? Map.of() : e.metadata;
        write(h, key, json, users, kept, false, null);
        env.scheduler.resumeWith(thread, h.ordered ? new Object[] {next} : new Object[] {next, info(s.keys.get(loc[1])).userdata(env)});
    }

    void remove(Handle h, String key, LuaState thread) {
        Entry e = entry(h, key);
        if (e == null || e.deleted || e.json == null) {
            env.scheduler.resumeWith(thread, new Object[] {null});
            return;
        }
        Object old = decode(thread, e.json);
        KeyInfo info = info(e);
        write(h, key, null, e.userIds, e.metadata, true, null);
        env.scheduler.resumeWith(thread, h.ordered ? new Object[] {old} : new Object[] {old, info.userdata(env)});
    }

    void version(Handle h, String key, String version, LuaState thread) {
        Entry e = entry(h, key);
        VersionRec rec = e == null ? null : findVersion(e, version);
        if (rec == null) {
            env.scheduler.resumeError(thread, "Version does not exist");
            return;
        }
        Object value = rec.deleted || rec.json == null ? null : decode(thread, rec.json);
        env.scheduler.resumeWith(thread, new Object[] {value, versionInfo(e, rec).userdata(env)});
    }

    void versionAt(Handle h, String key, long when, LuaState thread) {
        Entry e = entry(h, key);
        pruneBeforeRead(e);
        VersionRec best = null;
        if (e != null) for (VersionRec rec : e.versions) if (rec.created <= when && (best == null || rec.created >= best.created)) best = rec;
        if (best == null || best.deleted || best.json == null) {
            if (best == null) env.scheduler.resumeWith(thread, new Object[] {null});
            else env.scheduler.resumeWith(thread, new Object[] {null, versionInfo(e, best).userdata(env)});
            return;
        }
        env.scheduler.resumeWith(thread, new Object[] {decode(thread, best.json), versionInfo(e, best).userdata(env)});
    }

    KeyInfo versionInfo(Entry e, VersionRec rec) {
        return new KeyInfo(env, e.created, rec.created, rec.version, rec.userIds, rec.metadata);
    }

    void dropVersion(Handle h, String key, String version, LuaState thread) {
        String[] loc = locate(h, key);
        Store st = loc == null ? null : store(h.storeName, loc[0], h.ordered);
        Entry e = st == null ? null : st.keys.get(loc[1]);
        VersionRec rec = e == null ? null : findVersion(e, version);
        if (rec == null) {
            env.scheduler.resumeError(thread, "Version does not exist");
            return;
        }
        rec.deleted = true;
        e.cached = null;
        e.cachedUntil = 0;
        if (version.equals(e.version)) {
            e.deleted = true;
            e.json = null;
        }
        scheduleWrite(st);
        env.scheduler.resumeWith(thread, new Object[0]);
    }

    void keyPage(Handle h, String prefix, int page, String cursor, boolean exclude, LuaState thread) {
        ArrayList<String> keys = new ArrayList<>();
        if (h.allScopes) {
            for (Store s : stores.values()) if (s.name.equals(h.storeName) && s.ordered == h.ordered) collectKeys(s, prefix, exclude, keys, s.scope + "/");
        } else collectKeys(store(h.storeName, h.scope, h.ordered), prefix, exclude, keys, "");
        keys.sort(Comparator.naturalOrder());
        deliver(thread, "DataStoreKeyPages", keys, page, cursor, (a, item) -> {
            Named n = new Named(env, env.cls("DataStoreKey"), (String) item, 0);
            a.L.pushvalueRaw(n.userdata(env));
        });
    }

    void versionPage(Handle h, String key, boolean asc, long min, long max, int page, LuaState thread) {
        Entry e = entry(h, key);
        pruneBeforeRead(e);
        ArrayList<VersionRec> list = new ArrayList<>();
        if (e != null) for (VersionRec rec : e.versions) if (rec.created >= min && rec.created <= max) list.add(rec);
        list.sort(asc ? Comparator.comparingLong(v -> v.created) : Comparator.comparingLong((VersionRec v) -> v.created).reversed());
        deliver(thread, "DataStoreVersionPages", list, page, "", (a, item) -> {
            VersionRec rec = (VersionRec) item;
            VersionInfo info = new VersionInfo(env, rec.version, rec.created, rec.deleted);
            a.L.pushvalueRaw(info.userdata(env));
        });
    }

    void sortedPage(Handle h, boolean asc, int page, Double min, Double max, LuaState thread) {
        Store s = store(h.storeName, h.scope, true);
        ArrayList<Object[]> rows = new ArrayList<>();
        for (var en : s.keys.entrySet()) {
            Entry e = en.getValue();
            if (e.deleted || e.json == null) continue;
            Double v = LObject.str2num(e.json);
            if (v == null) continue;
            if (min != null && v < min) continue;
            if (max != null && v > max) continue;
            rows.add(new Object[] {en.getKey(), v});
        }
        rows.sort(asc ? Comparator.comparingDouble(r -> (Double) r[1]) : Comparator.comparingDouble((Object[] r) -> (Double) r[1]).reversed());
        deliver(thread, "DataStorePages", rows, page, "", (a, item) -> {
            Object[] row = (Object[]) item;
            a.L.lua_createtable(0, 2);
            a.L.lua_pushstring((String) row[0]);
            a.L.lua_setfield(-2, "key");
            a.L.lua_pushnumber((Double) row[1]);
            a.L.lua_setfield(-2, "value");
        });
    }

    void listStorePage(Args a, String prefix, int page, String cursor) {
        ArrayList<Store> list = new ArrayList<>();
        LinkedHashMap<String, Store> seen = new LinkedHashMap<>();
        for (Store s : stores.values()) {
            if (s.ordered) continue;
            if (!prefix.isEmpty() && !s.name.startsWith(prefix)) continue;
            seen.putIfAbsent(s.name, s);
        }
        list.addAll(seen.values());
        list.sort(Comparator.comparing(s -> s.name));
        deliver(a.L, "DataStoreListingPages", list, page, cursor, (args, item) -> {
            Store s = (Store) item;
            Named n = new Named(env, env.cls("DataStoreInfo"), s.name.equals("\u0000global") ? "global" : s.name, s.created);
            args.L.pushvalueRaw(n.userdata(env));
        });
    }

    interface Pusher {
        void push(Args a, Object item);
    }

    void deliver(LuaState thread, String cls, List<?> items, int page, String cursor, Pusher pusher) {
        int index = 0;
        if (cursor != null && !cursor.isEmpty()) {
            try {
                index = Integer.parseInt(cursor);
            } catch (NumberFormatException e) {
                env.scheduler.resumeError(thread, "Invalid cursor");
                return;
            }
            if (index < 0 || index > items.size()) {
                env.scheduler.resumeError(thread, "Invalid cursor");
                return;
            }
        }
        PageInst p = new PageInst(env, env.cls(cls), items, index, page, pusher);
        env.scheduler.resumeWith(thread, new Object[] {p.userdata(env)});
    }

    void collectKeys(Store s, String prefix, boolean exclude, List<String> out, String scopePrefix) {
        for (var en : s.keys.entrySet()) {
            if (exclude && en.getValue().deleted) continue;
            String shown = scopePrefix + en.getKey();
            if (!prefix.isEmpty() && !shown.startsWith(prefix)) continue;
            if (!exclude && en.getValue().deleted && en.getValue().json == null && en.getValue().versions.isEmpty()) continue;
            out.add(shown);
        }
    }

    Entry entry(Handle h, String key) {
        String[] loc = locate(h, key);
        if (loc == null) return null;
        return store(h.storeName, loc[0], h.ordered).keys.get(loc[1]);
    }

    VersionRec findVersion(Entry e, String version) {
        pruneBeforeRead(e);
        for (VersionRec rec : e.versions) if (rec.version.equals(version)) return rec;
        return null;
    }

    KeyInfo info(Entry e) {
        KeyInfo k = new KeyInfo(env, e.created, e.updated, e.version == null ? "" : e.version, e.userIds, e.metadata);
        return k;
    }

    void notify(Store s, String key, Entry e) {
        RbxSignal signal = s.subs.get(key);
        if (signal == null) return;
        Object value = e.deleted || e.json == null ? null : decode(env.L, e.json);
        signal.fire(value);
    }

    void guard(Store s, String key, String json) {
        if (!s.keys.containsKey(key) && s.keys.size() >= MAX_KEYS) throw new IllegalStateException("Request was throttled");
        long added = 256L + (json == null ? 0 : 2L * json.length());
        if (s.ordered && s.keys.containsKey(key)) for (VersionRec v : s.keys.get(key).versions)
            added -= 256L + (v.json == null ? 0 : 2L * v.json.length());
        if (s.retainedBytes + added > MAX_STORE_BYTES || retainedBytes + added > MAX_TOTAL_BYTES)
            throw new IllegalStateException("Request was throttled");
        Entry entry = s.keys.get(key);
        if (entry != null && entry.versions.size() >= 4096) throw new IllegalStateException("Request was throttled");
    }

    void recountBytes() {
        retainedBytes = 0;
        for (Store store : stores.values()) {
            store.retainedBytes = 0;
            for (Entry entry : store.keys.values()) for (VersionRec v : entry.versions)
                store.retainedBytes += 256L + (v.json == null ? 0 : 2L * v.json.length());
            retainedBytes += store.retainedBytes;
        }
    }

    void prune(Entry e, long now) {
        e.versions.removeIf(v -> now - v.created > VERSION_KEEP_MS && (e.deleted || !v.version.equals(e.version)));
    }

    void pruneBeforeRead(Entry e) {
        if (e == null) return;
        int before = e.versions.size();
        prune(e, System.currentTimeMillis());
        if (before != e.versions.size()) recountBytes();
    }

    Object decode(LuaState thread, String json) {
        int top = thread.lua_gettop();
        int[] pos = {0};
        HttpLib.decode(new Args(env, thread, 1), json, pos);
        Object v = thread.luaA_toobject(-1);
        thread.lua_settop(top);
        return v;
    }

    void scheduleWrite(Store s) {
        if (directory == null || closed) return;
        if (s != null) s.dirty = true;
        dirty = true;
    }

    ArrayList<Frozen> freeze() {
        ArrayList<Frozen> out = new ArrayList<>();
        for (Store s : stores.values()) if (s.dirty) {
            s.dirty = false;
            out.add(Frozen.copy(s));
        }
        return out;
    }

    final class Freeze {
        final ArrayList<Store> remaining = new ArrayList<>(stores.values());
        final ArrayList<Frozen> bodies = new ArrayList<>();
        int storeAt;
        int keyAt;
        List<String> names = List.of();
        Store current;
        Frozen body;

        boolean step() {
            long start = System.nanoTime();
            while (System.nanoTime() - start < 4_000_000L) {
                if (current == null) {
                    if (storeAt >= remaining.size()) return true;
                    current = remaining.get(storeAt++);
                    if (!current.dirty) {
                        current = null;
                        continue;
                    }
                    body = new Frozen(current.fileName(), current.name, current.scope, current.ordered, current.created);
                    names = new ArrayList<>(current.keys.keySet());
                    keyAt = 0;
                }
                if (keyAt >= names.size()) {
                    current.dirty = false;
                    bodies.add(body);
                    current = null;
                    continue;
                }
                String key = names.get(keyAt++);
                Entry entry = current.keys.get(key);
                if (entry != null) body.add(key, entry);
            }
            return false;
        }
    }

    void writeFrozen(ArrayList<Frozen> bodies) {
        if (directory == null) return;
        for (Frozen body : bodies) {
            try {
                String json = body.toJson();
                Path dest = directory.resolve(body.file);
                Path tmp = directory.resolve(body.file + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                synchronized (DataStores.this) {
                    ioErrors.add("DataStore write failed");
                }
            }
        }
    }

    Store parseFile(Path path) {
        try {
            if (Files.size(path) > MAX_STORE_BYTES) return null;
            JsonObject o = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            Store s = new Store(o.get("name").getAsString(), o.get("scope").getAsString(), o.get("ordered").getAsBoolean(), o.get("created").getAsLong());
            s.persistedFile = path.getFileName().toString();
            JsonObject keys = o.getAsJsonObject("keys");
            for (var en : keys.entrySet()) {
                JsonObject k = en.getValue().getAsJsonObject();
                Entry e = new Entry();
                e.created = k.get("created").getAsLong();
                e.updated = k.get("updated").getAsLong();
                e.version = k.get("version").getAsString();
                e.deleted = k.get("deleted").getAsBoolean();
                e.json = k.get("json").isJsonNull() ? null : vmBytes(k.get("json").getAsString());
                e.userIds = new ArrayList<>();
                for (JsonElement id : k.getAsJsonArray("userIds")) e.userIds.add(id.getAsLong());
                e.metadata = new LinkedHashMap<>();
                JsonObject meta = k.getAsJsonObject("metadata");
                for (var m : meta.entrySet()) e.metadata.put(vmBytes(m.getKey()), metaValue(m.getValue()));
                for (JsonElement v : k.getAsJsonArray("versions")) {
                    JsonObject vr = v.getAsJsonObject();
                    Map<String, Object> md = new LinkedHashMap<>();
                    if (vr.has("metadata")) for (var m : vr.getAsJsonObject("metadata").entrySet()) md.put(vmBytes(m.getKey()), metaValue(m.getValue()));
                    List<Long> ids = new ArrayList<>();
                    if (vr.has("userIds")) for (JsonElement id : vr.getAsJsonArray("userIds")) ids.add(id.getAsLong());
                    e.versions.add(new VersionRec(vr.get("version").getAsString(), vr.get("json").isJsonNull() ? null : vmBytes(vr.get("json").getAsString()),
                        vr.get("created").getAsLong(), vr.get("deleted").getAsBoolean(), ids, md));
                }
                prune(e, System.currentTimeMillis());
                for (VersionRec v : e.versions) s.retainedBytes += 256L + (v.json == null ? 0 : 2L * v.json.length());
                if (s.retainedBytes > MAX_STORE_BYTES || s.keys.size() >= MAX_KEYS) return null;
                s.keys.put(en.getKey(), e);
            }
            return s;
        } catch (RuntimeException | IOException e) {
            synchronized (this) {
                ioErrors.add("Skipped a DataStore file that could not be parsed");
            }
            return null;
        }
    }

    static Object metaValue(JsonElement e) {
        if (e.isJsonNull()) return null;
        if (e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean();
        if (e.getAsJsonPrimitive().isNumber()) return e.getAsDouble();
        return vmBytes(e.getAsString());
    }

    static String version(long now) {
        return Long.toHexString(now) + "." + Long.toHexString(System.nanoTime());
    }

    static boolean integral(double d) {
        return d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) <= 9.007199254740992E15;
    }

    static LuaState suspend(Args a) {
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        return a.L;
    }

    static String checkKey(Args a, Handle h, String key) {
        if (!h.allScopes) return checkKey(a, key);
        int split = key.indexOf('/');
        if (split <= 0 || split == key.length() - 1) throw a.fail("101: Key name can't be empty");
        if (split > 50 || key.length() - split - 1 > 50) throw a.fail("102: Key name exceeds the 50 character limit.");
        return key;
    }

    static String checkKey(Args a, String key) {
        if (key.isEmpty()) throw a.fail("101: Key name can't be empty");
        if (key.length() > 50) throw a.fail("102: Key name exceeds the 50 character limit.");
        return key;
    }

    static void checkLabel(Args a, String value, String what) {
        if (value.isEmpty()) throw a.fail("103: %s can't be empty", what);
        if (value.length() > 50) throw a.fail("103: %s exceeds the 50 character limit.", what);
    }

    static int pageSize(Args a, int n) {
        if (!a.has(n)) return PAGE_DEFAULT;
        int v = (int) a.number(n);
        if (v <= 0) return PAGE_DEFAULT;
        return Math.min(v, PAGE_MAX);
    }

    static long stamp(Args a, int n, long def) {
        if (!a.has(n)) return def;
        double v = a.number(n);
        if (!Double.isFinite(v)) throw a.fail("Unable to cast value to int64");
        return (long) v;
    }

    static List<Long> readUsers(Args a, int n) {
        Object o = a.get(n);
        if (!(o instanceof LuaTable t)) return null;
        ArrayList<Long> ids = new ArrayList<>();
        int len = t.getn();
        for (int i = 1; i <= len; i++) {
            Object v = t.getnum(i);
            if (!(v instanceof Double d) || !integral(d)) throw a.fail("Unable to cast value to int64");
            ids.add(d.longValue());
        }
        return ids;
    }

    static Map<String, Object> optionsMeta(Object o) {
        if (o instanceof SetOptions s) return s.metadata == null ? Map.of() : s.metadata;
        return Map.of();
    }

    static Map<String, Object> readMeta(Args a, Object o) {
        if (!(o instanceof LuaTable t)) throw a.fail("Unable to cast value to dictionary");
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        Object[] kv = new Object[2];
        for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
            if (!(kv[0] instanceof String key)) throw a.fail("Metadata keys must be strings");
            if (!utf8(key)) throw a.fail("104: Cannot store string in data store. Data stores can only accept valid UTF-8 characters.");
            if (key.length() > 50) throw a.fail("103: Metadata key exceeds the 50 character limit.");
            Object v = kv[1];
            if (v instanceof Double d && !Double.isFinite(d)) throw a.fail("104: Cannot store %s in data store. Data stores can only accept valid UTF-8 characters.", d.isNaN() ? "nan" : "inf");
            if (!(v instanceof String || v instanceof Double || v instanceof Boolean))
                throw a.fail("104: Cannot store %s in data store. Data stores can only accept valid UTF-8 characters.", RbxEnv.typeName(a.L, v));
            int extra = key.length();
            if (v instanceof String s) {
                if (!utf8(s)) throw a.fail("104: Cannot store string in data store. Data stores can only accept valid UTF-8 characters.");
                if (s.length() > 250) throw a.fail("103: Metadata value exceeds the 250 character limit.");
                extra += s.length();
            }
            int used = extra;
            for (var have : out.entrySet()) {
                used += have.getKey().length();
                if (have.getValue() instanceof String hs) used += hs.length();
            }
            if (used > 300) throw a.fail("103: Metadata exceeds the 300 character limit.");
            out.put(key, v);
        }
        return out;
    }

    static int setMeta(RbxEnv e, Instance s, Args a) {
        Map<String, Object> meta = readMeta(a, a.required(1));
        if (s instanceof SetOptions o) o.metadata = meta;
        else if (s instanceof IncrementOptions o) o.metadata = meta;
        return 0;
    }

    static int getMeta(RbxEnv e, Instance s, Args a) {
        Map<String, Object> meta = s instanceof SetOptions o ? o.metadata : s instanceof IncrementOptions o ? o.metadata : Map.of();
        return pushMeta(a, meta);
    }

    static Instance optionAt(Args a, int n, String className) {
        Object o = a.get(n);
        if (o == null) return null;
        Instance i = Instance.from(o);
        if (i == null || !i.isA(className)) throw a.fail("Unable to cast value to %s", className);
        return i;
    }

    static List<Long> userList(Args a, int n) {
        Object o = a.get(n);
        if (o == null) return List.of();
        if (!(o instanceof LuaTable)) throw a.fail("Unable to cast value to Array");
        List<Long> ids = readUsers(a, n);
        if (ids.size() > 4) throw a.fail("UserId array exceeds the 4 item limit");
        return ids;
    }

    static Map<String, Object> copyMeta(Map<String, Object> meta) {
        return meta == null || meta.isEmpty() ? Map.of() : new LinkedHashMap<>(meta);
    }

    static int pushNumbers(Args a, List<Long> ids) {
        List<Long> list = ids == null ? List.of() : ids;
        a.L.lua_createtable(list.size(), 0);
        for (int i = 0; i < list.size(); i++) {
            a.L.lua_pushnumber(list.get(i).doubleValue());
            a.L.lua_rawseti(-2, i + 1);
        }
        return 1;
    }

    static int pushMeta(Args a, Map<String, Object> meta) {
        Map<String, Object> map = meta == null ? Map.of() : meta;
        a.L.lua_createtable(0, map.size());
        for (var en : map.entrySet()) {
            a.L.pushvalueRaw(en.getValue());
            a.L.lua_setfield(-2, en.getKey());
        }
        return 1;
    }

    static String encode(Args a, Object value, boolean ordered) {
        if (ordered) {
            if (!(value instanceof Double d) || !integral(d)) {
                String shown = value instanceof Double d ? LObject.num2str(d) : RbxEnv.typeName(a.L, value);
                throw a.fail("105: Cannot store %s in OrderedDataStore", shown);
            }
            return LObject.num2str((Double) value);
        }
        StringBuilder sb = new StringBuilder();
        encodeValue(a, value, sb, new IdentityHashMap<>());
        if (sb.toString().getBytes(StandardCharsets.ISO_8859_1).length > MAX_BYTES) throw a.fail("105: Serialized value exceeds 4MB limit.");
        return sb.toString();
    }

    static void encodeValue(Args a, Object v, StringBuilder sb, IdentityHashMap<Object, Boolean> seen) {
        if (sb.length() > MAX_BYTES) throw a.fail("105: Serialized value exceeds 4MB limit.");
        if (seen.size() >= 128) throw a.fail("104: Cannot store table in data store. Data stores can only accept valid UTF-8 characters.");
        if (v == null) throw a.fail("104: Cannot store nil in data store. Data stores can only accept valid UTF-8 characters.");
        if (v instanceof Boolean b) {
            sb.append(b ? "true" : "false");
            return;
        }
        if (v instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) throw a.fail("104: Cannot store %s in data store. Data stores can only accept valid UTF-8 characters.", d.isNaN() ? "nan" : "inf");
            sb.append(LObject.num2str(d));
            return;
        }
        if (v instanceof String s) {
            if (s.length() > MAX_BYTES) throw a.fail("105: Serialized value exceeds 4MB limit.");
            if (!utf8(s)) throw a.fail("104: Cannot store string in data store. Data stores can only accept valid UTF-8 characters.");
            HttpLib.quote(s, sb);
            return;
        }
        if (v instanceof LuaTable t) {
            if (seen.put(t, Boolean.TRUE) != null) throw a.fail("104: Cannot store cyclic table in data store. Data stores can only accept valid UTF-8 characters.");
            int n = t.getn();
            int count = 0;
            boolean allStrings = true;
            Object[] kv = new Object[2];
            for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                count++;
                if (!(kv[0] instanceof String key)) allStrings = false;
                else if (!utf8(key)) throw a.fail("104: Cannot store string in data store. Data stores can only accept valid UTF-8 characters.");
            }
            if (count == 0) sb.append("[]");
            else if (n == count) {
                sb.append('[');
                for (int i = 1; i <= n; i++) {
                    if (i > 1) sb.append(',');
                    encodeValue(a, t.getnum(i), sb, seen);
                }
                sb.append(']');
            } else if (allStrings) {
                sb.append('{');
                boolean first = true;
                for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                    if (!first) sb.append(',');
                    first = false;
                    String key = (String) kv[0];
                    if (!utf8(key)) throw a.fail("104: Cannot store string in data store. Data stores can only accept valid UTF-8 characters.");
                    HttpLib.quote(key, sb);
                    sb.append(':');
                    encodeValue(a, kv[1], sb, seen);
                }
                sb.append('}');
            } else throw a.fail("104: Cannot store mixed tables in data store. Data stores can only accept valid UTF-8 characters.");
            seen.remove(t);
            return;
        }
        String type = v instanceof Closure ? "function" : Instance.from(v) != null ? "Instance" : RbxEnv.typeName(a.L, v);
        throw a.fail("104: Cannot store %s in data store. Data stores can only accept valid UTF-8 characters.", type);
    }

    static boolean utf8(String s) {
        try {
            for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 255) return false;
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(s.getBytes(StandardCharsets.ISO_8859_1)));
            return true;
        } catch (java.nio.charset.CharacterCodingException e) {
            return false;
        }
    }

    static String unicode(String bytes) {
        return new String(bytes.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    static String vmBytes(String unicode) {
        return new String(unicode.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    static Kind kindFor(int value) {
        return switch (value) {
            case 0, 5, 7, 9 -> Kind.STD_READ;
            case 1, 2, 10 -> Kind.STD_WRITE;
            case 3, 15 -> Kind.ORD_LIST;
            case 4, 14 -> Kind.ORD_WRITE;
            case 6, 11 -> Kind.STD_LIST;
            case 8, 12 -> Kind.STD_REMOVE;
            case 13 -> Kind.STD_READ;
            case 16 -> Kind.ORD_REMOVE;
            default -> Kind.STD_LIST;
        };
    }

    enum Kind {
        STD_READ(60, 10), STD_WRITE(60, 10), STD_LIST(5, 2), STD_REMOVE(5, 2),
        ORD_READ(60, 10), ORD_WRITE(30, 5), ORD_LIST(5, 2), ORD_REMOVE(30, 5);
        final int base;
        final int per;

        Kind(int base, int per) {
            this.base = base;
            this.per = per;
        }
    }

    static final class Budget {
        final Kind kind;
        double left;
        double carry;

        Budget(Kind kind) {
            this.kind = kind;
            this.left = kind.base;
        }

        void regen(double dt, int players) {
            double cap = kind.base + (double) kind.per * Math.max(0, players);
            carry += dt;
            while (carry >= 1) {
                carry -= 1;
                left = Math.min(cap, left + cap / 60.0);
            }
            if (left > cap) left = cap;
        }

        void clamp(int players) {
            double cap = kind.base + (double) kind.per * Math.max(0, players);
            if (left > cap) left = cap;
        }
    }

    static final class Job {
        final LuaState thread;
        final Kind kind;
        String key;
        final boolean write;
        Runnable action;
        Object transform;
        Handle handle;
        Object value;
        Kind pair;
        boolean cached;

        Job(LuaState thread, Kind kind, String key, boolean write, Runnable action) {
            this.thread = thread;
            this.kind = kind;
            this.key = key;
            this.write = write;
            this.action = action;
        }
    }

    static final class Frozen {
        final String file;
        final String name;
        final String scope;
        final boolean ordered;
        final long created;
        final ArrayList<String> keyNames = new ArrayList<>();
        final ArrayList<Entry> keys = new ArrayList<>();

        Frozen(String file, String name, String scope, boolean ordered, long created) {
            this.file = file;
            this.name = name;
            this.scope = scope;
            this.ordered = ordered;
            this.created = created;
        }

        static Frozen copy(Store s) {
            Frozen f = new Frozen(s.fileName(), s.name, s.scope, s.ordered, s.created);
            for (var en : s.keys.entrySet()) {
                f.add(en.getKey(), en.getValue());
            }
            return f;
        }

        void add(String key, Entry src) {
                Entry e = new Entry();
                e.created = src.created;
                e.updated = src.updated;
                e.version = src.version;
                e.json = src.json;
                e.deleted = src.deleted;
                e.userIds = new ArrayList<>(src.userIds);
                e.metadata = new LinkedHashMap<>(src.metadata);
                for (VersionRec v : src.versions)
                    e.versions.add(new VersionRec(v.version, v.json, v.created, v.deleted, new ArrayList<>(v.userIds), new LinkedHashMap<>(v.metadata)));
                keyNames.add(key);
                keys.add(e);
        }

        String toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("scope", scope);
            o.addProperty("ordered", ordered);
            o.addProperty("created", created);
            JsonObject ks = new JsonObject();
            for (int i = 0; i < keys.size(); i++) ks.add(keyNames.get(i), keys.get(i).toJson());
            o.add("keys", ks);
            return o.toString();
        }
    }

    static final class Store {
        final String name;
        final String scope;
        final boolean ordered;
        final long created;
        final LinkedHashMap<String, Entry> keys = new LinkedHashMap<>();
        final HashMap<String, Double> written = new HashMap<>();
        final HashMap<String, RbxSignal> subs = new HashMap<>();
        long retainedBytes;
        boolean dirty;
        String persistedFile;

        Store(String name, String scope, boolean ordered, long created) {
            this.name = name;
            this.scope = scope;
            this.ordered = ordered;
            this.created = created;
        }

        String fileName() {
            if (persistedFile != null) return persistedFile;
            String raw = (ordered ? "o\n" : "d\n") + name + "\n" + scope;
            try {
                return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))) + ".json";
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        String toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("scope", scope);
            o.addProperty("ordered", ordered);
            o.addProperty("created", created);
            JsonObject ks = new JsonObject();
            for (var en : keys.entrySet()) ks.add(en.getKey(), en.getValue().toJson());
            o.add("keys", ks);
            return o.toString();
        }
    }

    static final class Entry {
        long created;
        long updated;
        String version = "";
        String json;
        boolean deleted;
        List<Long> userIds = List.of();
        Map<String, Object> metadata = Map.of();
        final ArrayList<VersionRec> versions = new ArrayList<>();
        Object[] cached;
        long cachedUntil;

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("created", created);
            o.addProperty("updated", updated);
            o.addProperty("version", version);
            o.addProperty("deleted", deleted);
            if (json == null) o.add("json", com.google.gson.JsonNull.INSTANCE);
            else o.addProperty("json", unicode(json));
            JsonArray ids = new JsonArray();
            for (Long id : userIds) ids.add(id);
            o.add("userIds", ids);
            o.add("metadata", metaJson(metadata));
            JsonArray vs = new JsonArray();
            for (VersionRec v : versions) vs.add(v.toJson());
            o.add("versions", vs);
            return o;
        }
    }

    static JsonObject metaJson(Map<String, Object> meta) {
        JsonObject o = new JsonObject();
        if (meta == null) return o;
        for (var en : meta.entrySet()) {
            Object v = en.getValue();
            if (v instanceof Boolean b) o.addProperty(unicode(en.getKey()), b);
            else if (v instanceof Double d) o.addProperty(unicode(en.getKey()), d);
            else if (v != null) o.addProperty(unicode(en.getKey()), unicode(String.valueOf(v)));
        }
        return o;
    }

    static final class VersionRec {
        final String version;
        final String json;
        final long created;
        boolean deleted;
        final List<Long> userIds;
        final Map<String, Object> metadata;

        VersionRec(String version, String json, long created, boolean deleted, List<Long> userIds, Map<String, Object> metadata) {
            this.version = version;
            this.json = json;
            this.created = created;
            this.deleted = deleted;
            this.userIds = userIds == null ? List.of() : userIds;
            this.metadata = metadata == null ? Map.of() : metadata;
        }

        JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("version", version);
            if (json == null) o.add("json", com.google.gson.JsonNull.INSTANCE);
            else o.addProperty("json", unicode(json));
            o.addProperty("created", created);
            o.addProperty("deleted", deleted);
            JsonArray ids = new JsonArray();
            for (Long id : userIds) ids.add(id);
            o.add("userIds", ids);
            o.add("metadata", metaJson(metadata));
            return o;
        }
    }

    static final class Handle extends Instance {
        final String storeName;
        final String scope;
        final boolean ordered;
        final boolean allScopes;

        Handle(RbxEnv env, ClassDesc cls, String storeName, String scope, boolean ordered, boolean allScopes) {
            super(env, cls);
            this.storeName = storeName;
            this.scope = scope;
            this.ordered = ordered;
            this.allScopes = allScopes;
            this.name = storeName.equals("\u0000global") ? "GlobalDataStore" : storeName;
        }

        String id() {
            return storeName + "\u0000" + scope + "\u0000";
        }

        @Override
        protected Instance cloneCopy() {
            return new Handle(env, cls, storeName, scope, ordered, allScopes);
        }

        @Override
        protected int memorySize() {
            return 512;
        }
    }

    static final class KeyInfo extends Instance {
        final long created;
        final long updated;
        final String version;
        final List<Long> userIds;
        final Map<String, Object> metadata;

        KeyInfo(RbxEnv env, long created, long updated, String version, List<Long> userIds, Map<String, Object> metadata) {
            super(env, env.cls("DataStoreKeyInfo"));
            this.created = created;
            this.updated = updated;
            this.version = version;
            this.userIds = userIds == null ? List.of() : List.copyOf(userIds);
            this.metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
            this.name = "DataStoreKeyInfo";
        }

        @Override
        protected Instance cloneCopy() {
            return new KeyInfo(env, created, updated, version, userIds, metadata);
        }

        @Override
        protected int memorySize() {
            return 16384;
        }
    }

    static final class Named extends Instance {
        final String text;
        final long time;

        Named(RbxEnv env, ClassDesc cls, String text, long time) {
            super(env, cls);
            this.text = text;
            this.time = time;
            this.name = text;
        }

        @Override
        protected Instance cloneCopy() {
            return new Named(env, cls, text, time);
        }

        @Override
        protected int memorySize() {
            return 512;
        }
    }

    static final class VersionInfo extends Instance {
        final String version;
        final long created;
        final boolean deleted;

        VersionInfo(RbxEnv env, String version, long created, boolean deleted) {
            super(env, env.cls("DataStoreObjectVersionInfo"));
            this.version = version;
            this.created = created;
            this.deleted = deleted;
            this.name = "DataStoreObjectVersionInfo";
        }

        @Override
        protected Instance cloneCopy() {
            return new VersionInfo(env, version, created, deleted);
        }

        @Override
        protected int memorySize() {
            return 512;
        }
    }

    static final class IncrementOptions extends Instance {
        Map<String, Object> metadata = Map.of();

        IncrementOptions(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override
        protected void copyPropertiesTo(Instance copy) {
            ((IncrementOptions) copy).metadata = metadata;
        }

        @Override
        protected int memorySize() {
            return 16384;
        }
    }

    static final class SetOptions extends Instance {
        Map<String, Object> metadata = Map.of();

        SetOptions(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override
        protected void copyPropertiesTo(Instance copy) {
            ((SetOptions) copy).metadata = metadata;
        }

        @Override
        protected int memorySize() {
            return 16384;
        }
    }

    static final class GetOptions extends Instance {
        boolean useCache = true;

        GetOptions(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override
        protected void copyPropertiesTo(Instance copy) {
            ((GetOptions) copy).useCache = useCache;
        }

        @Override
        protected int memorySize() {
            return 512;
        }
    }

    static final class StoreOptions extends Instance {
        boolean allScopes;

        StoreOptions(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }

        @Override
        protected void copyPropertiesTo(Instance copy) {
            ((StoreOptions) copy).allScopes = allScopes;
        }

        @Override
        protected int memorySize() {
            return 512;
        }
    }

    static final class PageInst extends Instance {
        final List<?> items;
        int index;
        final int size;
        final Pusher pusher;

        PageInst(RbxEnv env, ClassDesc cls, List<?> items, int index, int size, Pusher pusher) {
            super(env, cls);
            this.items = items == null ? List.of() : items;
            this.index = index;
            this.size = size;
            this.pusher = pusher;
            this.name = cls.name;
            int extra = memorySize() - 512;
            if (extra > 0) env.L.global.charge(extra);
        }

        boolean finished() {
            return items == null || index >= items.size() || index + size >= items.size();
        }

        int pushPage(Args a) {
            int end = Math.min(items.size(), index + size);
            a.L.lua_createtable(end - index, 0);
            Args args = new Args(env, a.L, 1);
            for (int i = index; i < end; i++) {
                pusher.push(args, items.get(i));
                a.L.lua_rawseti(-2, i - index + 1);
            }
            return 1;
        }

        int advance(Args a) {
            if (finished()) throw a.fail("Pages.IsFinished is true so AdvanceToNextPageAsync cannot be called");
            LuaState thread = suspend(a);
            env.addTimer(env.scheduler.gameTime() + Scheduler.FRAME, () -> {
                boolean was = finished();
                index = Math.min(items.size(), index + size);
                if (was != finished()) changed("IsFinished");
                env.scheduler.resumeWith(thread, new Object[0]);
            });
            return thread.lua_yield(0);
        }

        @Override
        protected Instance cloneCopy() {
            return new PageInst(env, cls, items, index, size, pusher);
        }

        @Override
        protected int memorySize() {
            int n = items == null ? 0 : items.size();
            return 512 + n * 48;
        }
    }
}
