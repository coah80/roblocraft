package com.roblocraft.roblox;

import com.roblocraft.Roblocraft;
import com.roblocraft.luau.mc.FxAssets;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.FabricLoader;

public final class ServerCoreScripts {
    static final String PACKAGE = "extracontent-models.zip";
    static final String ENTRY = "servercorescripts.rbxm";
    static final String INSTALL = "extracontent/models/ServerCoreScripts.rbxm";
    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private static volatile byte[] data;
    private static volatile Path root;
    private static volatile Path cacheRoot;
    private static volatile boolean scanned;
    private static volatile boolean attempted;
    private static volatile boolean warned;

    private ServerCoreScripts() {}

    public static void cacheRoot(Path directory) {
        if (directory != null) cacheRoot = directory;
    }

    public static synchronized void warm() {
        scan();
        if (data != null) return;
        download();
    }

    public static byte[] get() {
        scan();
        if (data != null) return data;
        download();
        return data;
    }

    private static synchronized void scan() {
        if (scanned) return;
        scanned = true;
        Path found = locate();
        if (found == null) return;
        root = found;
        try {
            if (Files.size(found) > MAX_BYTES) return;
            data = Files.readAllBytes(found);
        } catch (IOException ignored) {}
    }

    private static Path locate() {
        Path property = candidate(propertyRoot());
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

    private static Path propertyRoot() {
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
                Path file = version.resolve(INSTALL);
                if (!Files.isRegularFile(file)) continue;
                String name = version.getFileName().toString();
                if (best == null || name.compareTo(bestVersion) > 0) {
                    best = file;
                    bestVersion = name;
                }
            }
        } catch (IOException ignored) {}
        return best;
    }

    private static Path candidate(Path start) {
        if (start == null || !Files.isDirectory(start)) return null;
        for (String relative : new String[] {INSTALL, "models/ServerCoreScripts.rbxm", "ServerCoreScripts.rbxm"}) {
            Path file = start.resolve(relative);
            if (Files.isRegularFile(file)) return file;
        }
        return null;
    }

    private static synchronized void download() {
        if (attempted || data != null) return;
        attempted = true;
        AvatarHttp http = new AvatarHttp();
        Path base = cacheRoot != null ? cacheRoot : gameDirectory();
        if (base == null) {
            warn("Legacy chat scripts are unavailable: no cache directory", null);
            return;
        }
        AvatarCache cache = new AvatarCache(base);
        try {
            String version = FxAssets.studioVersion(http);
            byte[] zip = FxAssets.deploymentArchiveLarge(http, cache, version, PACKAGE, 64L * 1024 * 1024);
            byte[] found = extract(zip);
            if (found == null) {
                warn("Legacy chat scripts are missing from " + PACKAGE, null);
                return;
            }
            data = found;
            Roblocraft.LOGGER.info("Legacy chat scripts from {}-{}", version, PACKAGE);
        } catch (IOException | RuntimeException e) {
            warn("Legacy chat scripts could not be downloaded", e);
        }
    }

    private static byte[] extract(byte[] zip) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                String path = entry.getName().replace('\\', '/').toLowerCase(Locale.ROOT);
                if (!path.equals(ENTRY) && !path.endsWith("/" + ENTRY)) continue;
                byte[] bytes = AvatarHttp.bounded(in);
                return bytes.length == 0 || bytes.length > MAX_BYTES ? null : bytes;
            }
        }
        return null;
    }

    private static void warn(String message, Exception error) {
        if (warned) return;
        warned = true;
        if (error == null) Roblocraft.LOGGER.warn(message);
        else Roblocraft.LOGGER.warn("{}: {}", message, error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
    }
}
