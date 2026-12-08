package com.roblocraft.parts;

import com.roblocraft.Roblocraft;
import com.roblocraft.physics.Material;

import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.*;

public final class PhysicsParts {
    public static final int DEBRIS_LIFETIME_TICKS = 20 * 5;
    public static final EntityType<PhysicsPartEntity> TYPE =
            Registry.register(
                    BuiltInRegistries.ENTITY_TYPE,
                    ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "physics_part"),
                    net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder
                            .<PhysicsPartEntity>create(MobCategory.MISC, PhysicsPartEntity::new)
                            .dimensions(EntityDimensions.fixed(1, 1))
                            .trackRangeBlocks(160)
                            .trackedUpdateRate(Integer.MAX_VALUE)
                            .build());
    private static final Map<ServerLevel, PhysicsPartManager> WORLDS = new IdentityHashMap<>();

    public static PhysicsPartManager manager(ServerLevel level) {
        return WORLDS.computeIfAbsent(level, PhysicsPartManager::new);
    }

    public static void forEachManager(java.util.function.Consumer<PhysicsPartManager> action) {
        for (var manager : java.util.List.copyOf(WORLDS.values())) action.accept(manager);
    }

    public static void clearAll(ServerLevel level) {
        var all = new java.util.ArrayList<PhysicsPartEntity>();
        for (var entity : level.getAllEntities()) if (entity instanceof PhysicsPartEntity part) all.add(part);
        var ownership = manager(level).ownership();
        for (var part : all) ownership.forget(part);
        manager(level).clear();
        for (var part : all) if (!part.isRemoved()) part.discard();
    }

    public static void initialize() {
        com.roblocraft.netown.NetOwnServer.initialize();
        PayloadTypeRegistry.playS2C().register(PartPosePayload.TYPE, PartPosePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PartPoseStreamPayload.TYPE, PartPoseStreamPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PartSpawnPayload.TYPE,PartSpawnPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PhysicsLimitPayload.TYPE, PhysicsLimitPayload.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> PhysicsLimit.load());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> PhysicsLimit.send(handler.player));
        ServerTickEvents.END_WORLD_TICK.register(level -> manager(level).tick());
        ServerTickEvents.START_WORLD_TICK.register(level->{var m=WORLDS.get(level);if(m!=null)m.collectStep();});
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> ((BlockEpoch) level).roblocraft$bump());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> ((BlockEpoch) level).roblocraft$bump());
        ServerEntityEvents.ENTITY_UNLOAD.register(
                (entity, level) -> {
                    if(!(entity instanceof PhysicsPartEntity))manager(level).removeNonPart(entity);
                    if(entity instanceof LivingEntity living)manager(level).removeLiving(living);
                    if (entity instanceof PhysicsPartEntity p && p.body != null) {
                        var m = WORLDS.get(level);
                        if (m != null) m.remove(p);
                    }
                });
        ServerEntityEvents.ENTITY_LOAD.register(
                (entity, level) -> {
                    if(!(entity instanceof PhysicsPartEntity))manager(level).addNonPart(entity);
                    if (entity instanceof PhysicsPartEntity p) manager(level).add(p);
                    if(entity instanceof LivingEntity living)manager(level).addLiving(living);
                });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {for(var m:WORLDS.values())m.close();WORLDS.clear();LargeParts.clear(true);});
        EntityTrackingEvents.START_TRACKING.register(
                (entity, player) -> {
                    if(entity instanceof PhysicsPartEntity p){
                        if(!p.trackingPlayers.contains(player))p.trackingPlayers.add(player);
                        if(p.body!=null&&p.level() instanceof ServerLevel serverLevel)manager(serverLevel).sender().sendExact(player,p,(int)serverLevel.getGameTime());
                    }
                });
        EntityTrackingEvents.STOP_TRACKING.register((entity,player)->{if(entity instanceof PhysicsPartEntity p){p.trackingPlayers.remove(player);if(p.level() instanceof ServerLevel serverLevel)manager(serverLevel).sender().forget(player,p.getId());}});
        PartCommands.initialize();
        PartBench.initialize();
        PartBenchCommands.initialize();
    }

    public static PhysicsPartEntity spawnBox(
            ServerLevel level,
            Vec3 center,
            Vector3f sizeBlocks,
            Quaternionf rotation,
            Vec3 velocity,
            Vec3 angular,
            Material material,
            int rgb,
            int lifetimeTicks,
            boolean startAsleep) {
        return spawn(
                level,
                center,
                sizeBlocks,
                rotation,
                velocity,
                angular,
                material,
                rgb,
                null,
                lifetimeTicks,
                startAsleep);
    }

    public static PhysicsPartEntity spawnBox(
            ServerLevel level,
            Vec3 center,
            Vector3f sizeBlocks,
            Quaternionf rotation,
            Vec3 velocity,
            Vec3 angular,
            Material material,
            BlockState state,
            int lifetimeTicks,
            boolean startAsleep) {
        return spawn(
                level,
                center,
                sizeBlocks,
                rotation,
                velocity,
                angular,
                material,
                0xffffff,
                state,
                lifetimeTicks,
                startAsleep);
    }

    public static PhysicsPartEntity spawnAvatarPart(
            ServerLevel level,
            Vec3 center,
            Vector3f sizeBlocks,
            Quaternionf rotation,
            Vec3 velocity,
            Vec3 angular,
            int rgb,
            int lifetimeTicks,
            java.util.UUID owner,
            int avatar,
            int part) {
        return spawn(
                level,
                center,
                sizeBlocks,
                rotation,
                velocity,
                angular,
                Material.Plastic,
                rgb,
                null,
                lifetimeTicks,
                false,
                entity -> {
                    entity.setAvatarOwner(owner);
                    entity.setAvatarPart(avatar, part);
                });
    }

    private static PhysicsPartEntity spawn(
            ServerLevel level,
            Vec3 center,
            Vector3f size,
            Quaternionf rotation,
            Vec3 velocity,
            Vec3 angular,
            Material material,
            int rgb,
            BlockState state,
            int lifetime,
            boolean asleep) {
        return spawn(level, center, size, rotation, velocity, angular, material, rgb, state, lifetime, asleep, entity -> {});
    }

    private static PhysicsPartEntity spawn(
            ServerLevel level,
            Vec3 center,
            Vector3f size,
            Quaternionf rotation,
            Vec3 velocity,
            Vec3 angular,
            Material material,
            int rgb,
            BlockState state,
            int lifetime,
            boolean asleep,
            java.util.function.Consumer<PhysicsPartEntity> beforeTracking) {
        if (!size.isFinite()
                || size.x <= 0
                || size.y <= 0
                || size.z <= 0
                || size.x > 32
                || size.y > 32
                || size.z > 32)
            throw new IllegalArgumentException("Part size must be between 0 and 32 blocks");
        if (!manager(level).makeRoom()) return null;
        PhysicsPartEntity p = new PhysicsPartEntity(TYPE, level);
        p.setPos(center);
        p.configure(size, rotation, material, rgb, state, lifetime, asleep);
        beforeTracking.accept(p);
        level.addFreshEntity(p);
        manager(level).add(p);
        p.body.linearVelocity.set(velocity.x, velocity.y, velocity.z);
        p.body.angularVelocity.set(angular.x, angular.y, angular.z);
        if (asleep) p.body.sleep();
        return p;
    }

    public static void applyImpulse(PhysicsPartEntity part, Vec3 impulse, Vec3 point) { applyImpulse(part, impulse, point, true); }

    public static void applyImpulse(PhysicsPartEntity part, Vec3 impulse, Vec3 point, boolean claim) {
        if (part.level() instanceof ServerLevel level && part.body != null) {
            if (claim) manager(level).ownership().claim(part);
            manager(level).world.applyImpulse(part.body,impulse.x,impulse.y,impulse.z,point.x,point.y,point.z);
        }
    }

    public static void breakJoints(PhysicsPartEntity part){
        if(part.level() instanceof ServerLevel level)manager(level).breakJoints(List.of(part));
    }

    public static void blastImpulse(
            ServerLevel level, Vec3 center, double radiusBlocks, double pressure) {
        com.roblocraft.gear.RobloxExplosion.blastParts(level,center,radiusBlocks,pressure,1);
    }

    public static PhysicsPartEntity convertBlockToPart(ServerLevel level, BlockPos pos, Vec3 velocity) {
        return convertBlockToPart(level,pos,velocity,1);
    }

    public static PhysicsPartEntity convertBlockToPart(ServerLevel level, BlockPos pos, Vec3 velocity,float size) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (!com.roblocraft.gear.GearRules.convertible(state,level,pos)) return null;
        PhysicsPartEntity part = spawnBox(level,Vec3.atCenterOf(pos),new Vector3f(size),new Quaternionf(),velocity,Vec3.ZERO,material(state),state,DEBRIS_LIFETIME_TICKS,false);
        if (part == null) return null;
        part.converted = true;
        level.removeBlock(pos,false);
        return part;
    }

    public static Material material(BlockState state) {
        if (state.is(BlockTags.WOOL)) return Material.Fabric;
        if (state.is(BlockTags.SAND)) return Material.Sand;
        if (state.is(BlockTags.ICE)) return Material.Ice;
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS)) return Material.Wood;
        var sound = state.getSoundType();
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (name.contains("glass")) return Material.Glass;
        if (name.contains("concrete")) return Material.Concrete;
        if (name.contains("cobblestone")) return Material.Cobblestone;
        if (name.contains("brick")) return Material.Brick;
        if (name.contains("grass")) return Material.Grass;
        if (name.contains("dirt") || name.contains("mud"))
            return name.contains("mud") ? Material.Mud : Material.Ground;
        if (sound == SoundType.WOOD) return Material.Wood;
        if (sound == SoundType.METAL
                || name.contains("copper")
                || name.contains("iron")
                || name.contains("gold")) return Material.Metal;
        if (sound == SoundType.STONE) return Material.Slate;
        return Material.Plastic;
    }
}
