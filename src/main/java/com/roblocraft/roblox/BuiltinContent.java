package com.roblocraft.roblox;

import com.roblocraft.Roblocraft;
import com.roblocraft.luau.mc.FxAssets;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.FabricLoader;

public final class BuiltinContent {
    public static final String HEALTH = "avatar/scripts/humanoidHealthRegenScript.rbxmx";
    public static final String ANIMATE_R6 = "avatar/scripts/humanoidAnimatePlayEmote.rbxm";
    public static final String ANIMATE_R15 = "avatar/scripts/humanoidAnimateR15.lua";
    public static final String ANIMATE_R15_CHILDREN = "avatar/animations/humanoidR15AnimateChildren.rbxm";
    static final String PACKAGE = "content-avatar.zip";
    static final List<String> NAMES = List.of(HEALTH, ANIMATE_R6, ANIMATE_R15, ANIMATE_R15_CHILDREN);
    private static final Map<String, byte[]> FILES = new ConcurrentHashMap<>();
    private static volatile Path root;
    private static volatile Path cacheRoot;
    private static volatile boolean scanned;
    private static volatile boolean attempted;
    private static volatile boolean warned;

    private BuiltinContent() {}

    public static void cacheRoot(Path directory) {
        if (directory != null) cacheRoot = directory;
    }

    public static synchronized void warm() {
        scan();
        if (complete()) return;
        download();
    }

    public static boolean complete() {
        for (String name : NAMES) if (FILES.get(name) == null) return false;
        return true;
    }

    public static byte[] get(String name) {
        scan();
        return FILES.get(name);
    }

    public static Path root() {
        scan();
        return root;
    }

    private static synchronized void scan() {
        if (scanned) return;
        scanned = true;
        Path found = locate();
        if (found == null) return;
        root = found;
        for (String name : NAMES) {
            Path file = found.resolve(name);
            if (!Files.isRegularFile(file)) continue;
            try {
                if (Files.size(file) > 2 * 1024 * 1024) continue;
                FILES.putIfAbsent(name, Files.readAllBytes(file));
            } catch (IOException ignored) {}
        }
    }

    private static Path locate() {
        Path property = candidate(property());
        if (property != null) return property;
        Path game = gameDirectory();
        if (game != null) {
            Path direct = candidate(game.resolve("roblocraft-content"));
            if (direct == null) direct = candidate(game);
            if (direct != null) return direct;
        }
        if (Boolean.getBoolean("roblocraft.skipInstalledContent")) return null;
        return installed();
    }

    private static Path property() {
        String property = System.getProperty("roblocraft.contentRoot");
        return property == null || property.isBlank() ? null : Path.of(property);
    }

    private static Path gameDirectory() {
        try {
            return FabricLoader.getInstance().getGameDir();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Path installed() {
        String local = System.getenv("LOCALAPPDATA");
        if (local == null || local.isBlank()) return null;
        Path versions = Path.of(local, "Roblox", "Versions");
        if (!Files.isDirectory(versions)) return null;
        Path best = null;
        String bestVersion = "";
        try (var list = Files.list(versions)) {
            for (Path version : list.toList()) {
                Path content = candidate(version.resolve("content"));
                if (content == null) continue;
                String name = version.getFileName().toString();
                if (best == null || name.compareTo(bestVersion) > 0) {
                    best = content;
                    bestVersion = name;
                }
            }
        } catch (IOException ignored) {}
        return best;
    }

    private static Path candidate(Path start) {
        if (start == null || !Files.isDirectory(start)) return null;
        if (score(start) > 0) return start;
        Path content = start.resolve("content");
        return score(content) > 0 ? content : null;
    }

    private static int score(Path content) {
        int found = 0;
        for (String name : NAMES) if (Files.isRegularFile(content.resolve(name))) found++;
        return found;
    }

    private static synchronized void download() {
        if (attempted) return;
        attempted = true;
        AvatarHttp http = new AvatarHttp();
        Path base = cacheRoot != null ? cacheRoot : gameDirectory();
        if (base == null) {
            warn("Default character scripts are unavailable: no cache directory", null);
            return;
        }
        AvatarCache cache = new AvatarCache(base);
        try {
            String version = FxAssets.clientVersion(http);
            byte[] zip = FxAssets.deploymentArchive(http, cache, PACKAGE);
            int found = extract(zip);
            if (found < NAMES.size()) {
                warn("Default character script package is incomplete (" + found + " of " + NAMES.size() + " files)", null);
                return;
            }
            Roblocraft.LOGGER.info("Default character scripts from {}-{}", version, PACKAGE);
        } catch (IOException | RuntimeException e) {
            warn("Default character scripts could not be downloaded", e);
        }
    }

    private static int extract(byte[] zip) throws IOException {
        int found = 0;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                String path = entry.getName().replace('\\', '/').toLowerCase(Locale.ROOT);
                for (String name : NAMES) {
                    String relative = name.toLowerCase(Locale.ROOT).substring("avatar/".length());
                    if (!path.equals(relative) && !path.endsWith("/" + relative)) continue;
                    byte[] data = AvatarHttp.bounded(in);
                    if (data.length == 0 || data.length > 2 * 1024 * 1024) continue;
                    FILES.putIfAbsent(name, data);
                    found++;
                }
            }
        }
        return found;
    }

    private static void warn(String message, Exception error) {
        if (warned) return;
        warned = true;
        if (error == null) Roblocraft.LOGGER.warn(message);
        else Roblocraft.LOGGER.warn("{}: {}", message, error.getClass().getSimpleName());
    }
}
