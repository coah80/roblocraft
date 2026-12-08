package com.roblocraft.luau.env;

import com.roblocraft.luau.compiler.CompileOptions;
import com.roblocraft.luau.compiler.Compiler;
import com.roblocraft.luau.lib.LuaLibs;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaException;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class RbxEnv {
    public static final int TAG_INSTANCE = 1;
    public static final int TAG_SIGNAL = 2;
    public static final int TAG_CONNECTION = 3;

    public static final String TIMEOUT_MESSAGE = "Script timeout: exhausted allowed execution time";

    public final LuaState L;
    public final Scheduler scheduler;
    public final Output output;
    public final Tweens tweens;
    public final FxRuntime fx;
    final ParallelLuau.Vm parallel = new ParallelLuau.Vm();
    final AudioGraph.Vm audio = new AudioGraph.Vm();
    final java.util.LinkedHashSet<Tool> worldTools = new java.util.LinkedHashSet<>();
    boolean worldToolLimitWarned;
    int localToolId = -1_000_000;
    public final Map<String, ClassDesc> classes = new HashMap<>();
    public final DataModel game;
    public final Host host;
    LuaTable instanceMeta;
    LuaTable signalMeta;
    LuaTable connectionMeta;
    final long startNanos = System.nanoTime();
    public long budgetUnits = 400_000_000L;
    public long budgetNanos = 10_000_000_000L;
    public long loadBudgetNanos = 10_000_000_000L;
    int heavyDepth;
    public boolean loadStringEnabled;
    public boolean assetRequireEnabled = true;
    public java.nio.file.Path assetGameDirectory = java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "roblocraft");
    public java.nio.file.Path assetConfigDirectory;
    final ArrayDeque<Budget> budgets = new ArrayDeque<>();
    final ArrayDeque<LuaState> running = new ArrayDeque<>();
    final List<Runnable> frameHooks = new ArrayList<>();
    final Modules modules;
    final TouchTracker touches;
    final SpatialQueries queries;
    PathGrid pathGrid;
    final WorldEffects effects;
    public final TransparencyController transparency;
    public final Joints joints = new Joints(this);
    public final OwnerWrites ownerWrites = new OwnerWrites(this);
    public final InputActions inputActions = new InputActions(this);
    final ArrayList<Seat> seatedSeats = new ArrayList<>();
    final java.util.HashSet<Seat> trackedSeats = new java.util.HashSet<>();
    ArrayList<Humanoid> seatNpcCache;
    double seatNpcTime = -1;
    int seatTicks;
    double terrainWindow;
    int terrainChanges;
    public boolean placeWorld;
    public boolean characterScripts;
    public final Visuals.State visuals = new Visuals.State();
    public volatile boolean terrainBusy;
    public java.nio.file.Path terrainStore;
    public final java.util.ArrayList<com.roblocraft.roblox.RbxModel.Node> terrainNodes = new java.util.ArrayList<>();
    public final CollisionGroups collisionGroups=new CollisionGroups();
    public boolean collide(BasePart a,BasePart b){return collisionGroups.collide(a.collisionGroup,b.collisionGroup);}
    public boolean closed;
    public boolean client;
    public boolean applying;
    public boolean loadingScripts;
    public boolean deferScripts;
    public boolean deferRefs;
    public boolean replicaBatch;
    boolean replicaSignals;
    final ArrayDeque<Runnable> replicaNotifications = new ArrayDeque<>();
    public boolean snapshotReady = true;
    public LiveView view;
    DefaultPlayerModule defaultPlayerModule;
    public Net net;
    public Replica replica;
    public Player localPlayer;
    public String localName;
    public int nextNet = 1;
    public int invokeSeq;
    public final HashMap<Integer, Instance> byNet = new HashMap<>();
    public final HashMap<Integer, BasePart> byEntity = new HashMap<>();
    public final HashSet<BasePart> paintedParts = new HashSet<>();
    public boolean guiDirty = true;
    public boolean guiOutputs, guiSettling;
    public int guiRevision;
    public final java.util.LinkedHashSet<GuiClasses.GuiInstance> worldGuis = new java.util.LinkedHashSet<>();
    public int guiInset;
    public final java.util.IdentityHashMap<GuiClasses.GuiInstance, double[]> guiCanvas = new java.util.IdentityHashMap<>();
    public boolean guiActiveCanvas;
    public final HashMap<String, Object> coreValues = new HashMap<>();
    public final HashSet<Humanoid> npcs = new HashSet<>();
    public final HashMap<Instance, Integer> npcParents = new HashMap<>();
    public final HashMap<Integer, LuaState> invokeWaits = new HashMap<>();
    public final HashMap<Integer, Player> invokePlayers = new HashMap<>();
    public final HashMap<Integer, Integer> invokeRemotes = new HashMap<>();
    public final ArrayList<Object> pins = new ArrayList<>();
    public final ArrayList<Snap.Pend> pends = new ArrayList<>();
    public final IdentityHashMap<Instance, ArrayList<Calls.Wait>> bindWaits = new IdentityHashMap<>();
    public int remoteWaitCount;
    public int remoteWaitBytes;
    public final ArrayList<Script> pendingScripts = new ArrayList<>();
    final ArrayList<Snap.CharacterNote> characterNotes = new ArrayList<>();
    public final ArrayList<RenderStep> renderSteps = new ArrayList<>();
    public final InputHub input = new InputHub();
    public final Interactions interactions = new Interactions(this);
    final HashMap<Object, Object> methodCache = new HashMap<>();
    final ArrayList<Object> closeCallbacks = new ArrayList<>();
    public DataStores dataStores;
    public ModelFiles.Boot modelBoot;
    public java.util.function.Supplier<ImportFiles.Scan> importScan;
    public boolean suppressScriptStart;
    public boolean anyTools;
    public static final int MAX_SCRIPT_PARTS = 4096;
    public boolean deferPartLimitWarning;
    public boolean partLimitAnnounced;
    public int skippedScriptParts;
    public boolean syncModelLoad = true;
    public boolean muteSignals;
    public final java.util.concurrent.ConcurrentLinkedQueue<Runnable> external = new java.util.concurrent.ConcurrentLinkedQueue<>();
    final Inserts.State inserts = new Inserts.State();
    final ArrayDeque<ModelFiles.Job> modelJobs = new ArrayDeque<>();
    public int pendingModelReads;
    final HashMap<String, java.util.LinkedHashSet<Instance>> tagged = new HashMap<>();
    final HashMap<String, RbxSignal> tagAdded = new HashMap<>();
    final HashMap<String, RbxSignal> tagRemoved = new HashMap<>();

    static final class Budget {
        final LuaState thread;
        final long start;
        final long limit;
        long units;

        Budget(LuaState thread, long limit) {
            this.thread = thread;
            this.start = System.nanoTime();
            this.limit = limit;
        }
    }

    public RbxEnv(Host host) {
        this.host = host;
        L = LuaState.luaL_newstate();
        scheduler = new Scheduler(this);
        output = new Output(this);
        tweens = new Tweens(this);
        fx = new FxRuntime(this);
        modules = new Modules(this);
        touches = new TouchTracker(this);
        queries = new SpatialQueries(this);
        effects = new WorldEffects(this);
        transparency = new TransparencyController(this);
        L.global.memlimit = Math.max(256L * 1024 * 1024, INSTANCE_LIMIT_BYTES + 96L * 1024 * 1024);
        L.global.reallocLimit = 128L * 1024 * 1024;
        L.global.extraRoots = this::roots;
        L.global.cb.interrupt = this::interrupt;
        L.global.printSink = (l, text) -> output.print(text, currentScript());
        LuaLibs.openAll(L);
        com.roblocraft.luau.env.types.RbxTypes.open(L);
        InstanceLib.open(this);
        Classes.register(this);
        game = (DataModel) create("DataModel");
        game.name = "Game";
        game.setupServices();
        Globals.open(this);
        dataStores = new DataStores(this);
        L.luaL_sandbox();
        for (String shared : new String[] {"_G", "shared"}) {
            L.lua_getglobal(shared);
            L.lua_setreadonly(-1, false);
            L.lua_pop(1);
        }
    }

    java.util.Collection<Object> roots() {
        ArrayList<Object> out = new ArrayList<>();
        if (game != null) out.add(game.userdata(this));
        out.addAll(methodCache.values());
        out.addAll(closeCallbacks);
        scheduler.collectRoots(out);
        modules.collectRoots(out);
        if (defaultPlayerModule != null) defaultPlayerModule.roots(out);
        for (ModelFiles.Job job : modelJobs) ModelFiles.collectRoots(this, job, out);
        if (modelBoot != null && modelBoot.parse.isDone()) {
            for (ModelFiles.Job job : modelBoot.jobs) ModelFiles.collectRoots(this, job, out);
            if (modelBoot.live != null) ModelFiles.collectRoots(this, modelBoot.live, out);
        }
        if (dataStores != null) dataStores.collect(out);
        HumanoidDescriptions.roots(this, out);
        MemoryStores.roots(this, out);
        PlatformServices.roots(this, out);
        host.collectRoots(out);
        ModernApi.roots(this, out);
        tweens.roots(out);
        fx.roots(out);
        out.addAll(pins);
        if (replicaBatch) for (Instance i : byNet.values()) out.add(i.userdata(this));
        out.addAll(invokeWaits.values());
        for (RenderStep step : renderSteps) if (step.fn != null) out.add(step.fn);
        for (InputHub.Bound b : input.actions) if (b.fn != null) out.add(b.fn);
        for (ArrayList<Calls.Wait> waits : bindWaits.values()) for (Calls.Wait w : waits) {
            if (w.caller != null) out.add(w.caller);
            if (w.args == null) continue;
            for (Object a : w.args) if (a != null) out.add(a);
        }
        return out;
    }

    public Instance create(String className) {
        ClassDesc c = classes.get(className);
        if (c == null || c.factory == null) return null;
        return c.factory.apply(this);
    }

    public ClassDesc register(ClassDesc c) {
        classes.put(c.name, c);
        return c;
    }

    public ClassDesc cls(String name) {
        return classes.get(name);
    }

    public boolean deferredSignals(String signalName) {
        return game != null && game.workspace != null && game.workspace.deferredSignals(signalName);
    }

    void afterReplication(Runnable notification) {
        if (replicaSignals) replicaNotifications.add(notification);
        else notification.run();
    }

    void flushReplication() {
        while (!replicaNotifications.isEmpty()) replicaNotifications.remove().run();
    }

    public double elapsedTime() {
        return (System.nanoTime() - startNanos) / 1e9;
    }

    public LuaState currentThread() {
        return running.isEmpty() ? null : running.peek();
    }

    public Script currentScript() {
        LuaState T = currentThread();
        return T == null ? null : scheduler.scriptOf(T);
    }

    void enterBudget(LuaState T) {
        running.push(T);
        budgets.push(new Budget(T, heavyDepth > 0 ? loadBudgetNanos : budgetNanos));
    }

    void leaveBudget() {
        running.pop();
        budgets.pop();
    }

    LuaState enterCall(LuaState T) {
        running.push(T);
        return T;
    }

    void leaveCall() {
        running.pop();
    }

    private void interrupt(LuaState T, int gc) {
        if (gc >= 0) return;
        Budget b = budgets.peek();
        if (b == null) return;
        b.units++;
        if (b.units > budgetUnits || ((b.units & 1023) == 0 && System.nanoTime() - b.start > b.limit)) {
            b.units = 0;
            T.lua_pushstring(TIMEOUT_MESSAGE);
            T.lua_error();
        }
    }

    public RuntimeException error(String fmt, Object... args) {
        LuaState T = currentThread();
        if (T == null) throw new IllegalStateException(LObject.vfstring(fmt, args));
        T.luaL_errorPlain(fmt, args);
        return new IllegalStateException();
    }

    public static String typeName(LuaState L, Object o) {
        if (o == null) return "nil";
        return LObject.objtypename(L, o);
    }

    public static String pointer(Object o) {
        return String.format("0x%016x", (long) System.identityHashCode(o) * 8L);
    }

    public byte[] compile(String source) {
        CompileOptions o = new CompileOptions();
        o.optimizationLevel = 1;
        o.debugLevel = 1;
        o.vectorLib = "Vector3";
        o.vectorCtor = "new";
        o.vectorType = "Vector3";
        o.mutableGlobals = new String[] {"game", "Game", "workspace", "Workspace", "script", "shared"};
        return Compiler.compile(source, o);
    }

    public LuaState loadChunk(String source, String chunkname, Script script) {
        LuaState T = scheduler.newThread(script);
        T.luaL_sandboxthread();
        if (script != null) {
            T.pushvalueRaw(script.userdata(this));
            T.lua_setglobal("script");
            for (String shared : new String[] {"_G", "shared"}) {
                T.lua_getglobal(shared);
                T.lua_setglobal(shared);
            }
        }
        byte[] bc = compile(source);
        if (T.luau_load(chunkname, bc, 0) != 0) {
            output.error(String.valueOf(T.lua_tostring(-1)), script);
            scheduler.threads.remove(T);
            return null;
        }
        return T;
    }

    public void runScript(Script script, String source) {
        LuaState T = loadChunk(source, "=" + script.fullName(), script);
        if (T == null) return;
        script.thread = T;
        heavyDepth++;
        try {
            scheduler.resume(T, 0);
        } finally {
            heavyDepth--;
        }
    }

    public Script consoleScript() {
        Script s = (Script) create("Script");
        s.name = "CommandBar";
        s.console = true;
        return s;
    }

    public void runConsole(Script s, String source) {
        LuaState T = loadChunk(source, "=CommandBar", s);
        if (T == null) return;
        T.lua_pushnil();
        T.lua_setglobal("script");
        heavyDepth++;
        try {
            scheduler.resume(T, 0);
        } finally {
            heavyDepth--;
        }
    }

    public void setDataDirectory(java.nio.file.Path directory) {
        dataStores.setDirectory(directory);
    }

    public Instance workspace() {
        return game.workspace;
    }

    public Instance service(String name) {
        return game.findService(name);
    }

    public void post(Runnable r) {
        if (!closed) external.add(r);
    }

    public boolean modelsReady(long nanos) {
        boolean models = ModelFiles.pump(this, nanos);
        return models && (dataStores == null || dataStores.ready()) && !terrainBusy;
    }

    public int terrainImportPercent() {
        return game.workspace != null ? game.workspace.terrain.importPercent() : -1;
    }

    void terrainImportFinished() {
        host.terrainPrefetchDone();
        Terrain t = game.workspace.terrain;
        java.nio.file.Path file = terrainStore;
        if (file != null) {
            if (t.importedBlobs.isEmpty()) deleteTerrainStore();
            else {
                java.util.ArrayList<byte[]> blobs = new java.util.ArrayList<>(t.importedBlobs);
                java.util.concurrent.CompletableFuture.runAsync(() -> Terrain.writeStore(file, blobs));
            }
        }
        if (t.importedCells > 0) output.warn("Imported terrain: " + t.importedCells + " cells", null);
    }

    void deleteTerrainStore() {
        java.nio.file.Path file = terrainStore;
        if (file != null) java.util.concurrent.CompletableFuture.runAsync(() -> {
            try { java.nio.file.Files.deleteIfExists(file); } catch (java.io.IOException ignored) {}
        });
    }

    private void drainPosted() {
        Runnable posted;
        long postedStart = System.nanoTime();
        int postedCount = 0;
        while (postedCount++ < 64 && System.nanoTime() - postedStart < 4_000_000L && (posted = external.poll()) != null) posted.run();
    }

    public void tick() {
        if (closed || replicaBatch) return;
        drainPosted();
        ModelFiles.pumpRuntime(this, 8_000_000L);
        if (dataStores != null) dataStores.tick();
        try {
            for (Runnable r : new ArrayList<>(frameHooks)) r.run();
            effects.step();
            scheduler.step();
            for (Player p : players().players()) players().syncCharacter(p);
            ToolClasses.step(this);
            touches.step();
            game.workspace.terrain.step();
            Seats.step(this);
            NpcFallback.step(this);
            joints.step();
            tweens.step();
            fx.step();
            int subframes = scheduler.subframes;
            double frameDt = scheduler.frameDt();
            game.runService.fireFrame(frameDt);
            scheduler.drainDeferred();
            if (joints.rebind) joints.step();
            for (int sub = 1; sub < subframes; sub++) {
                CharacterPush.fall(this, frameDt);
                drainPosted();
                scheduler.step();
                tweens.step();
                game.runService.fireFrame(frameDt);
                scheduler.drainDeferred();
                if (joints.rebind) joints.step();
            }
        } catch (LuaException e) {
            output.error("internal error: unhandled Lua error outside a script", null);
        }
    }

    public static final long INSTANCE_LIMIT_BYTES = Math.max(160L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 5);

    void checkInstanceRoom(LuaState l) {
        l.global.alloc(0);
        if (l.global.totalbytes <= INSTANCE_LIMIT_BYTES) return;
        com.roblocraft.luau.vm.LuaGC.fullgc(l);
        if (l.global.totalbytes > INSTANCE_LIMIT_BYTES) l.luaL_error("Instance limit reached: too many instances or connections exist in this game");
    }

    public int threadCount() {
        return scheduler.threads.size();
    }

    public boolean assetLoadsPending() {
        if (inserts.inflight > 0 || visuals.pending > 0 || PlatformServices.pending(this) || EditableAssets.loadsPending(this)) return true;
        if (game != null && game.players != null) for (Player p : game.players.players()) if (p.identity.pending() > 0) return true;
        return false;
    }

    public long memoryBytes() {
        L.global.alloc(0);
        return L.global.totalbytes;
    }

    public double fallenPartsDestroyHeight() {
        return game.workspace.fallenPartsDestroyHeight;
    }

    public Players players() {
        return game.players;
    }
    public com.roblocraft.luau.env.types.RbxRaycastResult raycast(com.roblocraft.luau.vm.LuaVector origin,com.roblocraft.luau.vm.LuaVector direction,Player ignore){
        var q=new com.roblocraft.luau.env.types.RbxRaycastParams(true);
        return queries.cast(QueryGeometry.point(origin),direction,q,ignore!=null&&ignore.character!=null&&ignore.character.primaryPart instanceof BasePart p?p:null,15000);
    }

    public void addTimer(double due, Runnable r) {
        scheduler.addTimer(due, r);
    }

    public void addFrameHook(Runnable r) {
        frameHooks.add(r);
    }

    public void pushZoom() {
        EnvPhase2.zoom(this);
    }

    public void descendants(java.util.List<Instance> out) {
        game.descendants(out);
    }

    private final Map<List<String>,List<Instance>> instanceGroups=new HashMap<>();

    void treeChanged(Instance changed) {
        if (instanceGroups.isEmpty()) return;
        instanceGroups.keySet().removeIf(classes -> holds(changed, classes));
    }

    private static boolean holds(Instance i, List<String> classes) {
        for (int n = 0; n < classes.size(); n++) if (i.isA(classes.get(n))) return true;
        for (Instance c : i.children) if (holds(c, classes)) return true;
        return false;
    }

    public List<Instance> instancesOf(String... classes) {
        List<String> key=List.of(classes);
        return instanceGroups.computeIfAbsent(key,k->{
            ArrayList<Instance> found=new ArrayList<>();
            descendants(found);
            found.removeIf(i->k.stream().noneMatch(i::isA));
            return List.copyOf(found);
        });
    }

    public int descendantCount() {
        return game.descendantCount();
    }

    public Camera currentCamera() {
        return game.workspace == null ? null : game.workspace.current;
    }

    public void runCloseCallbacks() {
        if (closed || closeCallbacks.isEmpty()) return;
        ArrayList<LuaState> threads = new ArrayList<>();
        heavyDepth++;
        try {
            for (Object f : new ArrayList<>(closeCallbacks)) threads.add(scheduler.spawnCall(null, f, new Object[0]));
            for (int i = 0; i < 600; i++) {
                boolean pending = false;
                for (LuaState t : threads) if (t.status == Lua.LUA_YIELD) pending = true;
                if (!pending) break;
                if (dataStores != null) dataStores.tick();
                scheduler.step();
            }
        } finally {
            heavyDepth--;
        }
    }

    public void close() {
        if (closed) return;
        closed = true;
        characterNotes.clear();
        modelJobs.clear();
        external.clear();
        inserts.clear();
        joints.close();
        ModernApi.close(this);
        if (dataStores != null) dataStores.shutdown();
        TextChatServices.shutdown(this);
        PlatformServices.shutdown(this);
        HumanoidDescriptions.shutdown(this);
        GuiLayout.forget(this);
        GuiWorld.forget(this);
        GuiClasses.forget(this);
        reportCloseErrors();
        host.shutdown(this);
        L.global.cb.interrupt = null;
    }

    public java.util.concurrent.CompletableFuture<Void> closeAsync() {
        if (closed) return java.util.concurrent.CompletableFuture.completedFuture(null);
        closed = true;
        characterNotes.clear();
        modelJobs.clear();
        external.clear();
        inserts.clear();
        TextChatServices.shutdown(this);
        PlatformServices.shutdown(this);
        HumanoidDescriptions.shutdown(this);
        GuiLayout.forget(this);
        GuiWorld.forget(this);
        GuiClasses.forget(this);
        joints.close();
        ModernApi.close(this);
        host.shutdown(this);
        L.global.cb.interrupt = null;
        return java.util.concurrent.CompletableFuture.runAsync(() -> {
            if (dataStores != null) dataStores.shutdown();
        });
    }

    public void reportCloseErrors() {
        if (dataStores != null) dataStores.installLoaded();
    }

    public static final class RenderStep {
        public String name;
        public int priority;
        public long order;
        public Object fn;
        public Script owner;
    }

    public interface Net {
        default void interaction(Instance target, int action, Object[] args) {}
        void fire(Remote remote, Player player, boolean all, byte[] body, boolean unreliable);

        void invoke(Remote remote, Player player, int id, byte[] body);

        void result(Remote remote, Player player, int id, boolean error, byte[] body);
    }

    public interface Replica {
        void parented(Instance instance);

        void changed(Instance instance, String property);

        void attribute(Instance instance, String key);

        void tagged(Instance instance, String tag, boolean added);

        void destroyed(Instance instance);
    }

    public interface Host {
        default boolean clientSide() { return false; }
        default void clearChat() {}
        default void playEmote(String name) {}
        default void chatTarget(String mode, String recipient) {}
        default void toolEquipped(BackpackItem tool, Player player, boolean equipped) {}
        default void toolAction(BackpackItem tool, int action) {}
        default void toolAnimation(Tool tool, Player player, String name) {}
        default void toolFrame(Tool tool, Player player) {}
        default void toolDropped(Tool tool, Player player) {}
        default void npcDied(Humanoid humanoid) {}
        default void npcRigReleased(Instance model) {}
        default void npcToolEquipped(Tool tool, Humanoid humanoid, boolean equipped) {}
        default com.roblocraft.luau.env.types.RbxRaycastResult castTerrain(QueryGeometry.Shape shape, com.roblocraft.luau.vm.LuaVector direction, boolean ignoreWater) { return null; }

        default String terrainMaterial(int x, int y, int z) { return "Air"; }

        default boolean terrainEdit(int x, int y, int z, String material) { return true; }

        default boolean terrainImport(int x, int y, int z, String material) { return terrainEdit(x, y, z, material); }
        default void terrainPrefetch(long[] columns) {}
        default void terrainChunks(java.util.List<byte[]> messages) {}
        default void terrainPrefetchDone() {}
        default boolean terrainLightBusy(boolean writing) { return false; }

        default void gravityChanged(double value) {}
        default void lightingTime(double hours) {}
        default com.roblocraft.physics.PhysicsWorld physicsWorld() { return null; }
        default com.roblocraft.physics.PhysicsWorld moverWorld(BasePart part) { return physicsWorld(); }
        default com.roblocraft.physics.RigidBox moverBody(BasePart part) { return null; }
        default void explode(com.roblocraft.luau.vm.LuaVector position,double radius,double pressure,double joints,String type,boolean visible,double timeScale) {}
        default int awakeParts(){return 0;}
        default double physicsFps(){return 240;}
        void collectRoots(java.util.Collection<Object> out);

        void shutdown(RbxEnv env);

        void partAdded(BasePart part);

        void partRemoved(BasePart part);

        void partChanged(BasePart part, String property);

        default void loadSound(FxInstance sound) {}

        default void loadAnimation(FxInstance track) {}

        default void playOnRemove(FxInstance sound) {}

        default void fxRemoved(FxInstance instance) {}

        default void shapeGui(GuiClasses.GuiInstance self) {}

        default void coreGuiEnabled(String type, boolean enabled) {}
        default void collisionGroupsChanged() {}
        default boolean coreGuiEnabled(String type) { return true; }
        default void setCore(String name, Object value) {}

        default void openDeveloperConsole() {}

        default double masterVolume() { return 1; }

        default void masterVolume(double value) {}

        default double mouseSensitivity() { return 0.2; }

        default void mouseSensitivity(double value) {}

        default String rotationType() { return "MovementRelative"; }

        default void rotationType(String name) {}

        default String savedQualityLevel() { return "Automatic"; }

        default void savedQualityLevel(String name) {}

        default void preloadContent(String kind, String id, java.util.function.Consumer<Boolean> done) {
            if (!"image".equals(kind)) {
                done.accept(id != null && !id.isEmpty() && !id.startsWith("m4:"));
                return;
            }
            preloadGuiImage(id, done);
        }

        default boolean guiImageCached(String content) {
            return content == null || content.isEmpty();
        }

        default void preloadGuiImage(String content, java.util.function.Consumer<Boolean> done) {
            done.accept(true);
        }

        default Player networkOwner(BasePart part) {
            return null;
        }

        default void setNetworkOwner(BasePart part, Player owner) {}

        default void setNetworkOwnershipAuto(BasePart part) {}

        default void seatAction(int action) {}

        default boolean networkOwnershipAuto(BasePart part) {
            return true;
        }
    }

    public static Object toLuaCallable(Object o) {
        return o instanceof Closure ? o : null;
    }

    static LuaCFunction fn(LuaCFunction f) {
        return f;
    }
}
