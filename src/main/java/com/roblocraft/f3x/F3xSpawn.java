package com.roblocraft.f3x;

import com.roblocraft.parts.PhysicsPartEntity;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class F3xSpawn {
    private static final Map<UUID, UUID> TOUCHING = new HashMap<>();
    private static final Map<UUID, Integer> PENDING = new HashMap<>();
    private record Contact(UUID part, BlockPos cell, String dimension) {}
    public record ResolvedSpawn(ServerLevel level, Vec3 position) {}
    private static final class Contacts extends SavedData {
        final Map<UUID, Contact> players = new HashMap<>();
        static Contacts load(CompoundTag tag, HolderLookup.Provider registries) {
            var data = new Contacts();
            for (var entry : tag.getList("Players", Tag.TAG_COMPOUND)) {
                var row = (CompoundTag) entry;
                if (row.hasUUID("Player") && row.hasUUID("Part"))
                    data.players.put(row.getUUID("Player"), new Contact(row.getUUID("Part"), BlockPos.of(row.getLong("Cell")), row.getString("Dimension")));
            }
            return data;
        }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var rows = new ListTag();
            players.forEach((id, contact) -> {
                var row = new CompoundTag(); row.putUUID("Player", id); row.putUUID("Part", contact.part());
                row.putLong("Cell", contact.cell().asLong()); row.putString("Dimension", contact.dimension()); rows.add(row);
            });
            tag.put("Players", rows); return tag;
        }
    }
    private F3xSpawn() {}
    private static Contacts contacts(ServerPlayer player) {
        return player.server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(Contacts::new, Contacts::load, DataFixTypes.LEVEL), "roblocraft_f3x_spawns");
    }
    private static boolean matches(ServerPlayer player, Contact contact) {
        return player.isRespawnForced() && contact.cell().equals(player.getRespawnPosition())
            && contact.dimension().equals(player.getRespawnDimension().location().toString());
    }
    private static Vec3 above(PhysicsPartEntity part, ServerPlayer player) {
        double half = player.getBbWidth()/2.0;
        double top = part.collisionSlices().stream().filter(b -> b.maxX>part.getX()-half && b.minX<part.getX()+half
            && b.maxZ>part.getZ()-half && b.minZ<part.getZ()+half).mapToDouble(b -> b.maxY).max().orElse(Double.NaN);
        return new Vec3(part.getX(), top+.02, part.getZ());
    }
    private static boolean clear(ServerLevel level, ServerPlayer player, Vec3 position) {
        if (!Double.isFinite(position.y)) return false;
        AABB body = player.getBoundingBox().move(position.subtract(player.position()));
        if (body.minY<level.getMinBuildHeight() || body.maxY>level.getMaxBuildHeight()
            || !level.getWorldBorder().isWithinBounds(body)) return false;
        BlockPos lo = BlockPos.containing(body.minX, body.minY, body.minZ), hi = BlockPos.containing(body.maxX, body.maxY, body.maxZ);
        if (!level.hasChunkAt(lo) || !level.hasChunkAt(hi) || !level.noCollision(player, body)) return false;
        for (var part : level.getEntitiesOfClass(PhysicsPartEntity.class, body, PhysicsPartEntity::canCollide))
            if (part.collisionSlices().stream().anyMatch(body::intersects)) return false;
        return true;
    }
    public static Optional<ResolvedSpawn> resolve(ServerPlayer player) {
        Contact contact = contacts(player).players.get(player.getUUID());
        if (contact==null || !matches(player, contact)) return Optional.empty();
        ServerLevel level = player.server.getLevel(player.getRespawnDimension());
        if (level==null) return Optional.empty();
        level.getChunk(contact.cell().getX()>>4, contact.cell().getZ()>>4);
        if (!(level.getEntity(contact.part()) instanceof PhysicsPartEntity part)
            || !part.buildingShape().equals("Spawn") || !part.canCollide()) return Optional.empty();
        Vec3 position = above(part, player);
        return clear(level, player, position) ? Optional.of(new ResolvedSpawn(level, position)) : Optional.empty();
    }
    private static boolean relocate(ServerPlayer player) {
        var resolved = resolve(player);
        if (resolved.isEmpty()) return false;
        var spawn = resolved.get();
        player.absMoveTo(spawn.position().x, spawn.position().y, spawn.position().z, player.getYRot(), player.getXRot());
        player.teleportTo(spawn.level(), spawn.position().x, spawn.position().y, spawn.position().z, Set.of(), player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO); player.fallDistance=0;
        return true;
    }
    public static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { TOUCHING.clear(); PENDING.clear(); });
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            for (ServerPlayer player : List.copyOf(level.players())) {
                if (!player.isAlive() || player.isSpectator()) continue;
                Integer retries = PENDING.remove(player.getUUID());
                if (retries!=null) {
                    if (relocate(player)) continue;
                    if (retries>1) PENDING.put(player.getUUID(), retries-1);
                }
                Contacts data = contacts(player);
                Contact previous = data.players.get(player.getUUID());
                if (previous!=null && !matches(player, previous)) { data.players.remove(player.getUUID()); data.setDirty(); }
                UUID touching = TOUCHING.remove(player.getUUID());
                AABB feet = player.getBoundingBox().inflate(.02, .08, .02);
                for (var part : level.getEntitiesOfClass(PhysicsPartEntity.class, feet, p -> p.buildingShape().equals("Spawn") && p.canCollide())) {
                    if (part.collisionSlices().stream().noneMatch(feet::intersects)) continue;
                    Vec3 position = above(part, player);
                    if (!clear(level, player, position)) continue;
                    BlockPos cell = BlockPos.containing(position.x, Math.ceil(position.y), position.z);
                    Contact contact = new Contact(part.getUUID(), cell, level.dimension().location().toString());
                    TOUCHING.put(player.getUUID(), part.getUUID());
                    if (!part.getUUID().equals(touching) && !contact.equals(data.players.get(player.getUUID()))) {
                        player.setRespawnPosition(level.dimension(), cell, player.getYRot(), true, false);
                        data.players.put(player.getUUID(), contact); data.setDirty();
                    }
                    break;
                }
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (alive) return;
            Contact contact = contacts(newPlayer).players.get(newPlayer.getUUID());
            if (contact!=null && matches(newPlayer, contact) && !relocate(newPlayer))
                PENDING.put(newPlayer.getUUID(), 100);
        });
    }
}
