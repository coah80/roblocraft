package com.roblocraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class PlaceWorlds {
    public static final String FILE = "place.json";
    public static final int DEFAULT_ANCHORED_PARTS = 50_000;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private PlaceWorlds() {
    }

    public record Config(String source, String sha256, String imported, String mod, int anchoredPartCap) {
    }

    public static Path importDir(Path worldDir) {
        return worldDir.resolve("roblocraft").resolve("import");
    }

    public static Path json(Path worldDir) {
        return worldDir.resolve("roblocraft").resolve(FILE);
    }

    public static boolean isPlace(Path worldDir) {
        return Files.isRegularFile(json(worldDir));
    }

    public static Config load(Path worldDir) {
        Path file = json(worldDir);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, Config.class);
        } catch (IOException | JsonParseException e) {
            Roblocraft.LOGGER.warn("Could not read {}", file, e);
            return null;
        }
    }

    public static void write(Path worldDir, Config config) throws IOException {
        Path file = json(worldDir);
        Files.createDirectories(file.getParent());
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(config, writer);
        }
    }

    public static int anchoredPartCap(Path worldDir) {
        Config config = load(worldDir);
        return config == null || config.anchoredPartCap() <= 0 ? DEFAULT_ANCHORED_PARTS : config.anchoredPartCap();
    }

    public static String modVersion() {
        return FabricLoader.getInstance().getModContainer("roblocraft")
                .map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    }
}
