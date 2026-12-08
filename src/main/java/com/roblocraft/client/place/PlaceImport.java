package com.roblocraft.client.place;

import com.roblocraft.PlaceWorlds;
import com.roblocraft.luau.env.RbxXml;
import com.roblocraft.roblox.RbxModel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class PlaceImport {
    private static final byte[] TAG = "<roblox".getBytes(StandardCharsets.US_ASCII);

    private PlaceImport() {
    }

    public record Parsed(String name, String sha256) {
    }

    public static Path pickFile() throws IOException {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            String[] patterns = {"*.rbxl", "*.rbxlx", "*.rbxm", "*.rbxmx"};
            PointerBuffer filters = stack.mallocPointer(patterns.length);
            for (String pattern : patterns) filters.put(stack.UTF8(pattern));
            filters.flip();
            String path = TinyFileDialogs.tinyfd_openFileDialog("Import Roblox place", "", filters,
                    "Roblox places (*.rbxl, *.rbxlx, *.rbxm, *.rbxmx)", false);
            return path == null ? null : Path.of(path);
        } catch (RuntimeException | LinkageError e) {
            throw new IOException("The file picker could not open (" + e.getMessage() + ")", e);
        }
    }

    public static Parsed parse(Path file) throws IOException {
        String fileName = file.getFileName().toString();
        long size = Files.size(file);
        if (size > RbxModel.Limits.LARGE.fileBytes) {
            throw new IOException("File is too big: " + size / (1024 * 1024) + " MB (the limit is "
                    + RbxModel.Limits.LARGE.fileBytes / (1024 * 1024) + " MB)");
        }
        byte[] data = Files.readAllBytes(file);
        int start = 0;
        while (start < data.length && (data[start] == 9 || data[start] == 10 || data[start] == 13 || data[start] == 32)) {
            start++;
        }
        boolean tagged = data.length - start >= TAG.length;
        for (int i = 0; tagged && i < TAG.length; i++) {
            tagged = data[start + i] == TAG[i];
        }
        if (!tagged) {
            throw new IOException("Not a Roblox file: " + fileName + " is not a .rbxl, .rbxlx, .rbxm or .rbxmx place");
        }
        String sha = sha256(data);
        RbxModel.Parsed stats = RbxModel.parseStats(data, RbxModel.Limits.LARGE);
        data = null;
        requireMemory(stats);
        String name = null;
        for (RbxModel.Node root : stats.roots) {
            if ("DataModel".equals(root.className)) {
                String candidate = root.name();
                if (candidate != null && !candidate.isBlank() && !"?".equals(candidate)) {
                    name = candidate.trim();
                }
                break;
            }
        }
        return new Parsed(name, sha);
    }

    private static final java.util.Set<String> SHAPED = java.util.Set.of("MeshPart", "UnionOperation", "PartOperation", "IntersectOperation", "NegateOperation");
    private static final double USABLE = .6;
    private static final long PART_BYTES = 16 * 1024, SHAPED_BYTES = 100 * 1024, INSTANCE_BYTES = 1024, GIGABYTE = 1024L * 1024 * 1024;

    static long memoryNeeded(RbxModel.Parsed stats) {
        long bytes = 0;
        java.util.ArrayDeque<RbxModel.Node> stack = new java.util.ArrayDeque<>(stats.roots);
        while (!stack.isEmpty()) {
            RbxModel.Node node = stack.pop();
            bytes += SHAPED.contains(node.className) ? SHAPED_BYTES : node.properties.containsKey("CFrame") && (node.properties.containsKey("size") || node.properties.containsKey("Size")) ? PART_BYTES : INSTANCE_BYTES;
            stack.addAll(node.children);
        }
        return bytes;
    }

    private static void requireMemory(RbxModel.Parsed stats) throws IOException {
        long needed = memoryNeeded(stats);
        Runtime runtime = Runtime.getRuntime();
        long limit = runtime.maxMemory();
        if (needed <= (limit - (runtime.totalMemory() - runtime.freeMemory())) * USABLE) return;
        System.gc();
        long used = runtime.totalMemory() - runtime.freeMemory();
        if (needed <= (limit - used) * USABLE) return;
        long wanted = (long) Math.ceil((needed / USABLE + used) / GIGABYTE);
        throw new IOException(String.format(java.util.Locale.ROOT, "Not enough memory. This place needs about %.1f GB and Minecraft has %.1f GB. Set at least %d GB in your launcher.", (needed / USABLE + used) / GIGABYTE, (double) limit / GIGABYTE, wanted));
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean modelFile(String fileName) {
        String lower = fileName.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(".rbxm") || lower.endsWith(".rbxmx");
    }

    public static void writeBaseplate(Path importDir) throws IOException {
        Files.createDirectories(importDir);
        Path file = importDir.resolve("Baseplate.rbxmx");
        for (int i = 2; Files.exists(file); i++) file = importDir.resolve("Baseplate" + i + ".rbxmx");
        Files.writeString(file, baseplate(), StandardCharsets.UTF_8);
    }

    private static String baseplate() {
        RbxModel.Node plate = new RbxModel.Node("Part");
        plate.properties.put("Name", "Baseplate");
        plate.properties.put("Size", new double[] {512, 20, 512});
        plate.properties.put("CFrame", new double[] {0, -10, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1});
        plate.properties.put("Anchored", true);
        RbxModel.Node spawn = new RbxModel.Node("SpawnLocation");
        spawn.properties.put("Name", "SpawnLocation");
        spawn.properties.put("Size", new double[] {12, 1, 12});
        spawn.properties.put("CFrame", new double[] {0, 0.5, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1});
        spawn.properties.put("Anchored", true);
        return RbxXml.write(List.of(plate, spawn)).xml;
    }

    public static String create(Minecraft minecraft, Screen parent, Path file, Parsed parsed, String worldId, String fileName) {
        Path worldDir = minecraft.getLevelSource().getLevelPath(worldId);
        try {
            Path dir = PlaceWorlds.importDir(worldDir);
            Files.createDirectories(dir);
            Files.copy(file, dir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            if (modelFile(fileName)) writeBaseplate(dir);
            PlaceWorlds.write(worldDir, new PlaceWorlds.Config(fileName, parsed.sha256(), Instant.now().toString(),
                    PlaceWorlds.modVersion(), PlaceWorlds.DEFAULT_ANCHORED_PARTS));
        } catch (IOException e) {
            return "Could not create the world: " + e.getMessage();
        }
        try {
            minecraft.createWorldOpenFlows().createFreshLevel(worldId, settings(worldId), options(), dimensions(), parent);
        } catch (RuntimeException e) {
            return "Could not create the world: " + e.getMessage();
        }
        return null;
    }

    private static LevelSettings settings(String worldId) {
        return new LevelSettings(worldId, GameType.ADVENTURE, false, Difficulty.PEACEFUL, true, rules(),
                WorldDataConfiguration.DEFAULT);
    }

    private static GameRules rules() {
        GameRules rules = new GameRules();
        flag(rules, GameRules.RULE_DOMOBSPAWNING, false);
        flag(rules, GameRules.RULE_DO_PATROL_SPAWNING, false);
        flag(rules, GameRules.RULE_DO_TRADER_SPAWNING, false);
        flag(rules, GameRules.RULE_DO_WARDEN_SPAWNING, false);
        flag(rules, GameRules.RULE_DAYLIGHT, false);
        flag(rules, GameRules.RULE_WEATHER_CYCLE, false);
        flag(rules, GameRules.RULE_MOBGRIEFING, false);
        flag(rules, GameRules.RULE_DOFIRETICK, false);
        flag(rules, GameRules.RULE_ANNOUNCE_ADVANCEMENTS, false);
        rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, null);
        flag(rules, GameRules.RULE_DO_IMMEDIATE_RESPAWN, true);
        flag(rules, GameRules.RULE_KEEPINVENTORY, true);
        return rules;
    }

    private static void flag(GameRules rules, GameRules.Key<GameRules.BooleanValue> key, boolean value) {
        rules.getRule(key).set(value, null);
    }

    private static WorldOptions options() {
        return new WorldOptions(WorldOptions.randomSeed(), false, false);
    }

    private static Function<RegistryAccess, WorldDimensions> dimensions() {
        return registryAccess -> {
            Holder<Biome> biome = registryAccess.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_VOID);
            ChunkGenerator generator = new FlatLevelSource(
                    new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of()));
            return WorldPresets.createNormalWorldDimensions(registryAccess).replaceOverworldGenerator(registryAccess, generator);
        };
    }
}
