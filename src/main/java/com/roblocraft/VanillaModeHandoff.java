package com.roblocraft;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class VanillaModeHandoff {
    private static final double STEP = 1.0 / 16;
    private static final double HEIGHT = 1.6;
    private static final double RADIUS = .6;
    private static final ResourceLocation SCALE = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "r15_scale");

    private VanillaModeHandoff() {}

    public static void resolve(Player player) {
        var scale = player.getAttribute(Attributes.SCALE);
        if (scale != null && scale.getModifier(SCALE) != null) scale.removeModifier(SCALE);
        player.refreshDimensions();
        Vec3 origin = player.position();
        AABB box = player.getDimensions(player.getPose()).makeBoundingBox(origin);
        if (player.level().noCollision(player, box)) return;
        Vec3 best = null;
        boolean bestSupported = false;
        for (int y = 1; y <= 26; y++) {
            Vec3 offset = new Vec3(0, Math.min(y * STEP, HEIGHT), 0);
            AABB candidate = box.move(offset);
            if (!player.level().noCollision(player, candidate)) continue;
            boolean supported = supported(player, candidate);
            if (best == null || supported && !bestSupported || supported == bestSupported && offset.lengthSqr() < best.lengthSqr()) {
                best = offset;
                bestSupported = supported;
            }
        }
        for (int y = 0; y <= 26; y++) {
            double dy = Math.min(y * STEP, HEIGHT);
            for (int ring = 1; ring <= 10; ring++) {
                double radius = Math.min(ring * STEP, RADIUS);
                if (bestSupported && radius * radius + dy * dy >= best.lengthSqr()) continue;
                for (int angle = 0; angle < 16; angle++) {
                    double radians = angle * Math.PI / 8;
                    Vec3 offset = new Vec3(Math.cos(radians) * radius, dy, Math.sin(radians) * radius);
                    AABB candidate = box.move(offset);
                    if (!player.level().noCollision(player, candidate)) continue;
                    boolean supported = supported(player, candidate);
                    if (best == null || supported && !bestSupported || supported == bestSupported && offset.lengthSqr() < best.lengthSqr()) {
                        best = offset;
                        bestSupported = supported;
                    }
                }
            }
        }
        if (best == null) {
            for (Pose pose : new Pose[]{Pose.CROUCHING, Pose.SWIMMING}) {
                if (!player.level().noCollision(player, player.getDimensions(pose).makeBoundingBox(origin))) continue;
                player.setPose(pose);
                player.refreshDimensions();
                clearDownwardVelocity(player);
                Roblocraft.LOGGER.info("[Roblocraft] mode switch unstuck by {},{},{}", 0, 0, 0);
                return;
            }
            return;
        }
        player.setPos(origin.add(best));
        clearDownwardVelocity(player);
        player.resetFallDistance();
        if (player instanceof ServerPlayer sp && sp.connection != null) {
            sp.connection.resetPosition();
            sp.serverLevel().getChunkSource().move(sp);
        }
        Roblocraft.LOGGER.info("[Roblocraft] mode switch unstuck by {},{},{}", best.x, best.y, best.z);
    }

    private static boolean supported(Player player, AABB box) {
        AABB feet = new AABB(box.minX + 1e-5, box.minY - STEP - 1e-5, box.minZ + 1e-5, box.maxX - 1e-5, box.minY, box.maxZ - 1e-5);
        return player.level().getBlockCollisions(player, feet).iterator().hasNext();
    }

    private static void clearDownwardVelocity(Player player) {
        Vec3 velocity = player.getDeltaMovement();
        if (velocity.y < 0) player.setDeltaMovement(velocity.x, 0, velocity.z);
    }
}
