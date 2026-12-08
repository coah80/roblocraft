package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import com.roblocraft.luau.env.ImportFiles;
import com.roblocraft.luau.env.RbxEnv;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

public final class LuauImports {
    private LuauImports() {}

    static Path importDir;
    static Path pluginsDir;
    static Thread watcher;
    static volatile boolean running;
    static volatile Path lastImportDir;
    static volatile Path lastPluginsDir;
    static volatile long quietUntil;
    static final ConcurrentLinkedQueue<String> notices = new ConcurrentLinkedQueue<>();
    static volatile String pendingReload;
    static volatile boolean booting;
    static volatile boolean rebaseline;
    static final List<ImportFiles.Entry> entries = new ArrayList<>();

    public static Path importDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("roblocraft").resolve("import").toAbsolutePath().normalize();
    }

    public static Path pluginsDir(MinecraftServer server) {
        return FabricLoader.getInstance().getGameDir().resolve("roblocraft").resolve("plugins").toAbsolutePath().normalize();
    }

    static String version() {
        return FabricLoader.getInstance().getModContainer("roblocraft").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    static synchronized void start(MinecraftServer server) {
        Path in = importDir(server), pl = pluginsDir(server);
        if (running && in.equals(importDir) && pl.equals(pluginsDir)) return;
        stopThread();
        importDir = in;
        pluginsDir = pl;
        try {
            ImportFiles.ensureDir(importDir, ImportFiles.README_IMPORT);
            ImportFiles.ensureDir(pluginsDir, ImportFiles.README_PLUGINS);
        } catch (IOException e) {
            Roblocraft.LOGGER.warn("Could not create import folders: {}", e.getMessage());
        }
        running = true;
        watcher = new Thread(LuauImports::loop, "roblocraft-imports");
        watcher.setDaemon(true);
        watcher.start();
    }

    static synchronized void stop() {
        stopThread();
        importDir = null;
        pluginsDir = null;
        pendingReload = null;
        booting = false;
        rebaseline = false;
        synchronized (LuauImports.class) {
            entries.clear();
        }
    }

    static void stopThread() {
        running = false;
        Thread w = watcher;
        if (w != null) {
            w.interrupt();
            try {
                w.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        watcher = null;
    }

    static ImportFiles.Scan scanNow(RbxEnv env) {
        ImportFiles.Scan scan = ImportFiles.scan(importDir, pluginsDir, version(), env);
        synchronized (LuauImports.class) {
            entries.clear();
            entries.addAll(scan.entries);
        }
        notices.addAll(scan.warnings);
        return scan;
    }

    static ImportFiles.Scan bootScan(RbxEnv env) {
        booting = true;
        try {
            return scanNow(env);
        } finally {
            booting = false;
            rebaseline = true;
        }
    }

    static List<ImportFiles.Entry> entries() {
        synchronized (LuauImports.class) {
            return List.copyOf(entries);
        }
    }

    static void tick(MinecraftServer server) {
        String notice;
        while ((notice = notices.poll()) != null) {
            Roblocraft.LOGGER.info("[Roblocraft] {}", notice);
            if (server != null) for (ServerPlayer p : server.getPlayerList().getPlayers())
                if (LuauServer.allowed(p)) p.sendSystemMessage(Component.literal("[Roblocraft] " + notice));
        }
        String reason = pendingReload;
        if (reason == null) return;
        if (LuauServer.env == null || LuauServer.closing != null) return;
        if (LuauServer.env.modelBoot != null) return;
        pendingReload = null;
        Roblocraft.LOGGER.info("[Roblocraft] Reloaded Luau game: {} changed", reason);
        if (server != null) for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (LuauServer.allowed(p)) p.sendSystemMessage(Component.literal("[Roblocraft] Reloaded Luau game: " + reason + " changed"));
        LuauServer.reload();
    }

    static boolean inside(Path path, Path dir) {
        return dir != null && path.startsWith(dir);
    }

    static void route(Map<WatchKey, Path> keys, Path base, Path changed, WatchEvent.Kind<?> kind, long now) {
        Path dir = inside(changed, importDir) ? importDir : inside(changed, pluginsDir) ? pluginsDir : null;
        if (dir == null) return;
        Path rel = dir.relativize(changed);
        if (rel.getNameCount() == 0) return;
        String top = rel.getName(0).toString();
        if (top.equals(".backup") || top.startsWith(".unpack-")) return;
        if (rel.getNameCount() == 1) {
            if (ImportFiles.ignored(top)) return;
            if (ImportFiles.supported(top)) dirty.add(changed);
            innerDirty = true;
            lastChange = now;
            return;
        }
        if (Files.isDirectory(changed) && kind == StandardWatchEventKinds.ENTRY_CREATE) registerTree(keys, changed);
        String fileName = changed.getFileName().toString();
        if (fileName.startsWith(".") && !fileName.endsWith(".meta.json")) return;
        innerDirty = true;
        lastChange = now;
    }

    static boolean innerDirty;
    static final Set<Path> dirty = new HashSet<>();
    static volatile long lastChange;
    static boolean overflow;

    static void registerTree(Map<WatchKey, Path> keys, Set<Path> registered, WatchService ws, Path dir) {
        if (!Files.isDirectory(dir) || !registered.add(dir)) return;
        try {
            keys.put(dir.register(ws, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.OVERFLOW), dir);
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.toList()) if (Files.isDirectory(p) && !p.getFileName().toString().startsWith(".")) registerTree(keys, registered, ws, p);
            }
        } catch (IOException ignored) {
        }
    }

    static void registerTree(Map<WatchKey, Path> keys, Path dir) {
        registerTree(keys, registeredDirs, wsService, dir);
    }

    static WatchService wsService;
    static final Set<Path> registeredDirs = new HashSet<>();

    static Map<String, long[]> capture(Path importRoot, Path pluginsRoot) {
        Map<String, long[]> map = new HashMap<>();
        for (Path dir : new Path[] {importRoot, pluginsRoot}) {
            if (dir == null || !Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.toList()) {
                    String name = p.getFileName().toString();
                    if (ImportFiles.ignored(name)) continue;
                    if (Files.isRegularFile(p)) {
                        if (ImportFiles.supported(name)) map.put(p.toString(), sig(p));
                    } else if (Files.isDirectory(p)) {
                        for (Path f : walk(p)) {
                            String fn = f.getFileName().toString();
                            if (!fn.startsWith(".") || fn.endsWith(".meta.json")) map.put(f.toString(), sig(f));
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return map;
    }

    static List<Path> walk(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        Files.walkFileTree(dir, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult preVisitDirectory(Path d, java.nio.file.attribute.BasicFileAttributes a) {
                if (d.getFileName() != null && d.getFileName().toString().equals(".backup")) return java.nio.file.FileVisitResult.SKIP_SUBTREE;
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFile(Path f, java.nio.file.attribute.BasicFileAttributes a) {
                out.add(f);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
        return out;
    }

    static long[] sig(Path p) {
        try {
            return new long[] {Files.size(p), Files.getLastModifiedTime(p).toMillis()};
        } catch (IOException e) {
            return new long[] {-1, -1};
        }
    }

    static Map<String, long[]> poll(Map<String, long[]> snapshot, long now) {
        Map<String, long[]> fresh = capture(importDir, pluginsDir);
        Set<String> all = new HashSet<>(fresh.keySet());
        all.addAll(snapshot.keySet());
        for (String key : all) {
            long[] oldSig = snapshot.get(key), newSig = fresh.get(key);
            boolean changedEntry = oldSig == null || newSig == null || oldSig[0] != newSig[0] || oldSig[1] != newSig[1];
            if (!changedEntry) continue;
            Path p = Path.of(key);
            Path dir = inside(p, importDir) ? importDir : inside(p, pluginsDir) ? pluginsDir : null;
            if (dir == null) continue;
            Path rel = dir.relativize(p);
            if (rel.getNameCount() == 1) dirty.add(p);
            else innerDirty = true;
            lastChange = now;
        }
        return fresh;
    }

    static void loop() {
        Map<WatchKey, Path> keys = new HashMap<>();
        registeredDirs.clear();
        long lastPoll = 0;
        try (WatchService ws = FileSystems.getDefault().newWatchService()) {
            wsService = ws;
            registerTree(keys, registeredDirs, ws, importDir);
            registerTree(keys, registeredDirs, ws, pluginsDir);
            Map<String, long[]> snapshot = capture(importDir, pluginsDir);
            while (running) {
                WatchKey key;
                try {
                    key = ws.poll(250, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    break;
                }
                long now = System.currentTimeMillis();
                if (rebaseline) {
                    rebaseline = false;
                    dirty.clear();
                    innerDirty = false;
                    overflow = false;
                    lastChange = now;
                    quietUntil = now + 1500;
                    while (ws.poll() != null) {
                    }
                    snapshot = capture(importDir, pluginsDir);
                }
                if (key != null) {
                    Path base = keys.get(key);
                    if (base != null) for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                            overflow = true;
                            lastChange = now;
                            continue;
                        }
                        if (now < quietUntil) continue;
                        route(keys, base, base.resolve((Path) event.context()), event.kind(), now);
                    }
                    if (!key.reset()) keys.remove(key);
                }
                if (now - lastPoll > 2000) {
                    lastPoll = now;
                    snapshot = poll(snapshot, now);
                }
                if ((!dirty.isEmpty() || innerDirty || overflow) && now - lastChange > 1000) {
                    String reason;
                    if (overflow && dirty.isEmpty()) reason = "import folder contents";
                    else if (!dirty.isEmpty()) {
                        Path first = dirty.stream().min(Comparator.comparing(Path::toString)).orElse(null);
                        reason = first == null ? "import folder" : first.getFileName().toString();
                    } else reason = "unpacked import content";
                    dirty.clear();
                    innerDirty = false;
                    overflow = false;
                    try {
                        scanNow(LuauServer.env);
                    } catch (RuntimeException e) {
                        notices.add("Import rescan failed: " + e.getMessage());
                    }
                    quietUntil = System.currentTimeMillis() + 1500;
                    while (ws.poll() != null) {
                    }
                    snapshot = capture(importDir, pluginsDir);
                    if (!booting) pendingReload = reason;
                }
            }
        } catch (IOException e) {
            notices.add("Import watcher stopped: " + e.getMessage());
        } finally {
            wsService = null;
        }
    }

    static void list(CommandSourceStack src) {
        List<ImportFiles.Entry> list = entries();
        if (list.isEmpty()) {
            src.sendSuccess(() -> Component.literal("No Luau imports or plugins"), false);
            return;
        }
        src.sendSuccess(() -> Component.literal("Luau imports (" + list.size() + "):"), false);
        for (ImportFiles.Entry e : list) {
            String where = e.folderDir != null && pluginsDir != null && e.folderDir.equals(pluginsDir) ? "plugins" : "import";
            String srcName = e.folder ? "(folder)" : e.source != null ? e.source.getFileName().toString() : "?";
            String when = e.unpacked > 0 ? java.time.LocalTime.ofInstant(java.time.Instant.ofEpochMilli(e.unpacked), java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")) : "-";
            String state = stale(e);
            String line = "  " + where + "/" + srcName + " -> " + e.name + ": " + state + ", " + e.nodes + " nodes, unpacked " + when + (e.error == null ? "" : " (" + e.error + ")");
            src.sendSuccess(() -> Component.literal(line), false);
        }
    }

    static String stale(ImportFiles.Entry e) {
        if (!"loaded".equals(e.state) || e.source == null || e.dir == null) return e.state;
        try {
            com.google.gson.JsonObject manifest = ImportFiles.manifest(e.dir);
            if (manifest != null && manifest.has("sha256") && Files.isRegularFile(e.source)
                && !manifest.get("sha256").getAsString().equals(ImportFiles.sha256(e.source))) return "stale";
        } catch (IOException ignored) {
        }
        return e.state;
    }

    static void unpackCmd(CommandSourceStack src, String arg) {
        Path file = find(arg);
        if (file == null) {
            src.sendFailure(Component.literal("No packed file named '" + arg + "' in the import or plugins folder"));
            return;
        }
        Path target = file;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                forceUnpack(target, LuauServer.env);
                pendingReload = target.getFileName().toString();
                src.getServer().execute(() -> src.sendSuccess(() -> Component.literal("Unpacked " + target.getFileName()), false));
            } catch (IOException | RuntimeException e) {
                src.getServer().execute(() -> src.sendFailure(Component.literal("Unpack failed: " + e.getMessage())));
            }
        });
    }

    static Path find(String name) {
        for (Path dir : new Path[] {importDir, pluginsDir}) {
            if (dir == null) continue;
            Path direct = dir.resolve(name).normalize();
            if (direct.startsWith(dir) && Files.isRegularFile(direct) && ImportFiles.supported(direct.getFileName().toString())) return direct;
            for (String ext : ImportFiles.EXTENSIONS) {
                Path cand = dir.resolve(name + ext).normalize();
                if (cand.startsWith(dir) && Files.isRegularFile(cand)) return cand;
            }
            Path exact = dir.resolve(name);
            if (Files.isRegularFile(exact) && ImportFiles.supported(name)) return exact;
        }
        return null;
    }

    public static synchronized boolean forceUnpack(Path file, RbxEnv env) throws IOException {
        String base = ImportFiles.baseName(file.getFileName().toString());
        Path dir = file.getParent();
        Path target = dir.resolve(base);
        if (!hasManifest(target) && Files.isDirectory(target)) {
            Path alt = dir.resolve(base + ".unpacked");
            if (hasManifest(alt) || !Files.isDirectory(alt)) target = alt;
        }
        ImportFiles.Scan scan = new ImportFiles.Scan();
        scan.env = env;
        ImportFiles.Entry entry = new ImportFiles.Entry();
        entry.name = target.getFileName().toString();
        entry.dir = target;
        entry.source = file;
        entry.folderDir = dir;
        boolean place = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".rbxl")
            || file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".rbxlx");
        ImportFiles.unpack(scan, file, target, version(), entry, place, ImportFiles.sha256(file));
        notices.addAll(scan.warnings);
        Path unpackedDir = target;
        synchronized (LuauImports.class) {
            entries.removeIf(e -> e.dir != null && e.dir.equals(unpackedDir));
            entries.add(entry);
        }
        return true;
    }

    static boolean hasManifest(Path dir) {
        return Files.isRegularFile(dir.resolve(ImportFiles.MANIFEST));
    }
}
