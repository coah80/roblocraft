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

public final class CharacterSoundScripts {
    static final String PACKAGE = "extracontent-scripts.zip";
    static final String SOUNDS = "PlayerScripts/StarterPlayerScriptsCommon/RbxCharacterSounds.lua";
    static final String BINDING = "PlayerScripts/StarterPlayerScriptsCommon/RbxCharacterSounds/AtomicBinding.lua";
    static final String INSTALL = "ExtraContent/scripts/";
    private static final long MAX_BYTES = 256 * 1024;
    private static volatile byte[] sounds, binding;
    private static volatile Path cacheRoot;
    private static volatile boolean scanned;
    private static volatile boolean attempted;
    private static volatile boolean warned;

    private CharacterSoundScripts() {}

    public static void cacheRoot(Path directory) {
        if (directory != null) cacheRoot = directory;
    }

    public static synchronized void warm() {
        scan();
        if (sounds != null && binding != null) return;
        download();
    }

    public static byte[][] get() {
        scan();
        return sounds == null || binding == null ? null : new byte[][] {sounds, binding};
    }

    private static synchronized void scan() {
        if (scanned) return;
        scanned = true;
        Path root = locate();
        if (root == null) return;
        try {
            Path a = root.resolve(SOUNDS), b = root.resolve(BINDING);
            if (Files.size(a) > MAX_BYTES || Files.size(b) > MAX_BYTES) return;
            sounds = Files.readAllBytes(a);
            binding = Files.readAllBytes(b);
        } catch (IOException ignored) {
            sounds = binding = null;
        }
    }

    private static Path locate() {
        String property = System.getProperty("roblocraft.contentRoot");
        if (property != null && !property.isBlank()) {
            Path found = candidate(Path.of(property));
            if (found != null) return found;
        }
        try {
            Path game = FabricLoader.getInstance().getGameDir();
            Path found = candidate(game.resolve("roblocraft-content"));
            if (found != null) return found;
        } catch (RuntimeException ignored) {}
        if (Boolean.getBoolean("roblocraft.skipInstalledContent")) return null;
        String local = System.getenv("LOCALAPPDATA");
        if (local == null || local.isBlank()) return null;
        Path versions = Path.of(local, "Roblox", "Versions");
        if (!Files.isDirectory(versions)) return null;
        Path best = null;
        String bestVersion = "";
        try (var list = Files.list(versions)) {
            for (Path version : list.toList()) {
                Path found = candidate(version.resolve(INSTALL));
                String name = version.getFileName().toString();
                if (found != null && (best == null || name.compareTo(bestVersion) > 0)) {
                    best = found;
                    bestVersion = name;
                }
            }
        } catch (IOException ignored) {}
        return best;
    }

    private static Path candidate(Path root) {
        return root != null && Files.isRegularFile(root.resolve(SOUNDS)) && Files.isRegularFile(root.resolve(BINDING)) ? root : null;
    }

    private static synchronized void download() {
        if (attempted || sounds != null && binding != null) return;
        attempted = true;
        AvatarHttp http = new AvatarHttp();
        Path base = cacheRoot;
        if (base == null) {
            try {
                base = FabricLoader.getInstance().getGameDir();
            } catch (RuntimeException ignored) {}
        }
        if (base == null) {
            warn("Default character sounds are unavailable: no cache directory", null);
            return;
        }
        try {
            String version = FxAssets.studioVersion(http);
            byte[] zip = FxAssets.deploymentArchiveLarge(http, new AvatarCache(base), version, PACKAGE, 64L * 1024 * 1024);
            extract(zip);
            if (sounds == null || binding == null) {
                sounds = binding = null;
                warn("Default character sounds are missing from " + PACKAGE, null);
                return;
            }
            Roblocraft.LOGGER.info("Default character sounds from {}-{}", version, PACKAGE);
        } catch (IOException | RuntimeException e) {
            warn("Default character sounds could not be downloaded", e);
        }
    }

    private static void extract(byte[] zip) throws IOException {
        String soundsEntry = SOUNDS.toLowerCase(Locale.ROOT), bindingEntry = BINDING.toLowerCase(Locale.ROOT);
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                String path = entry.getName().replace('\\', '/').toLowerCase(Locale.ROOT);
                boolean isSounds = path.equals(soundsEntry) || path.endsWith("/" + soundsEntry);
                boolean isBinding = path.equals(bindingEntry) || path.endsWith("/" + bindingEntry);
                if (!isSounds && !isBinding) continue;
                byte[] bytes = AvatarHttp.bounded(in);
                if (bytes.length == 0 || bytes.length > MAX_BYTES) continue;
                if (isSounds) sounds = bytes;
                else binding = bytes;
            }
        }
    }

    private static void warn(String message, Exception error) {
        if (warned) return;
        warned = true;
        if (error == null) Roblocraft.LOGGER.warn(message);
        else Roblocraft.LOGGER.warn("{}: {}", message, error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
    }
}
