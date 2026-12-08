package com.roblocraft.f3x;

import com.roblocraft.parts.PhysicsPartEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.saveddata.SavedData;
import org.joml.Vector3f;
import java.util.*;

public final class F3xLighting {
    private static final Map<ServerLevel, Map<UUID, Source>> SOURCES = new IdentityHashMap<>();
    private static final class Source {
        final PhysicsPartEntity part;
        net.minecraft.world.phys.Vec3 position;
        org.joml.Quaternionf rotation;
        Map<BlockPos, Integer> cells = Map.of();
        Source(PhysicsPartEntity part) { this.part = part; }
    }
    private static final class Cells extends SavedData {
        final Map<BlockPos, Integer> placed = new HashMap<>();
        static Cells load(CompoundTag tag, HolderLookup.Provider registries) {
            var result = new Cells();
            for (var entry : tag.getList("Cells", Tag.TAG_COMPOUND)) {
                var cell = (CompoundTag) entry;
                result.placed.put(BlockPos.of(cell.getLong("Pos")), cell.getInt("Level"));
            }
            return result;
        }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var list = new ListTag();
            placed.forEach((pos, light) -> { var cell = new CompoundTag(); cell.putLong("Pos", pos.asLong()); cell.putInt("Level", light); list.add(cell); });
            tag.put("Cells", list); return tag;
        }
    }
    private static Cells cells(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Cells::new, Cells::load, DataFixTypes.LEVEL), "roblocraft_f3x_lights");
    }
    public static void initialize() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof PhysicsPartEntity part && part.buildingView().contains("Light"))
                SOURCES.computeIfAbsent(level, ignored -> new HashMap<>()).put(part.getUUID(), new Source(part));
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> { if (entity instanceof PhysicsPartEntity part) remove(part); });
        ServerTickEvents.END_WORLD_TICK.register(F3xLighting::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var level : server.getAllLevels()) { SOURCES.remove(level); reconcile(level, Map.of()); }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SOURCES.clear());
    }
    public static void remove(PhysicsPartEntity part) {
        if (part.level() instanceof ServerLevel level) {
            var sources = SOURCES.get(level);
            if (sources != null) sources.remove(part.getUUID());
            tick(level);
        }
    }
    public static Map<BlockPos, Integer> positions(PhysicsPartEntity part) {
        var light = part.building().getCompound("Light");
        if (light.isEmpty()) return Map.of();
        double range = light.getDouble("Range") * .36, brightness = light.getDouble("Brightness");
        int strength = (int) Math.clamp(Math.round(Math.min(15, range) * Math.min(1, brightness)), 0, 15);
        if (strength == 0) return Map.of();
        var result = new LinkedHashMap<BlockPos, Integer>();
        if (light.getString("Kind").equals("SpotLight")) {
            var direction = part.rotation().transform(switch (light.getInt("Face")) {
                case 0 -> new Vector3f(0, 1, 0); case 1 -> new Vector3f(0, -1, 0);
                case 2 -> new Vector3f(0, 0, 1); case 3 -> new Vector3f(0, 0, -1);
                case 4 -> new Vector3f(1, 0, 0); default -> new Vector3f(-1, 0, 0);
            });
            double angle = Math.toRadians(light.getDouble("Angle") * .5);
            for (double distance = .5; distance <= range; distance += 1) {
                var pos = BlockPos.containing(part.getX() + direction.x * distance, part.getY() + direction.y * distance, part.getZ() + direction.z * distance);
                int level = Math.max(1, Math.min(strength, (int) Math.ceil((range - distance + 1) * Math.sin(angle))));
                result.merge(pos, level, Math::max);
            }
        } else result.put(BlockPos.containing(part.position()), strength);
        return result;
    }
    public static void tick(ServerLevel level) {
        var desired = new HashMap<BlockPos, Integer>();
        var sources = SOURCES.get(level);
        if (sources != null) for (var source : sources.values()) {
            var part = source.part;
            if (part.isRemoved()) continue;
            var position = part.position(); var rotation = part.rotation();
            if (!position.equals(source.position) || !rotation.equals(source.rotation)) {
                source.position = position; source.rotation = rotation; source.cells = positions(part);
            }
            source.cells.forEach((pos, strength) -> desired.merge(pos, strength, Math::max));
        }
        reconcile(level, desired);
    }
    private static void reconcile(ServerLevel level, Map<BlockPos, Integer> desired) {
        var owned = cells(level);
        var iterator = owned.placed.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next(); var pos = entry.getKey();
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.LIGHT) || state.getValue(LightBlock.LEVEL) != entry.getValue()) { iterator.remove(); owned.setDirty(); continue; }
            if (!desired.containsKey(pos)) { level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16); iterator.remove(); owned.setDirty(); }
        }
        for (var entry : desired.entrySet()) {
            var pos = entry.getKey();
            if (!level.hasChunkAt(pos) || pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() || !level.getWorldBorder().isWithinBounds(pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.isAir() && !owned.placed.containsKey(pos)) continue;
            if (!Objects.equals(owned.placed.get(pos), entry.getValue())) {
                level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, entry.getValue()), 2 | 16);
                owned.placed.put(pos, entry.getValue()); owned.setDirty();
            }
        }
    }
}
