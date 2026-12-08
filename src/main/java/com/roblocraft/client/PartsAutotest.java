package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.humanoid.HumanoidController.State;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

public final class PartsAutotest {
    private static boolean started;
    private static volatile int screenshot;
    private static volatile boolean done;
    private static volatile int ticks;
    private static int blastTick;
    private static boolean cameraReady;
    private static int exitDelay;
    private static boolean cleanupQueued;
    private static int restTick;
    private static volatile boolean interactionsVerified;
    private static PhysicsPartEntity top;
    private static Vec3 initial;
    private static double maxMilliseconds, totalMilliseconds;
    private static int samples;
    private static volatile boolean finished;
    private static boolean shaderShot;
    private static long shaderReady;
    private static final float TILT = (float) Math.toRadians(15);
    private static final double SLAB_TOP = -59.5, RAMP_FEET = -59.241 + .25 / Math.cos(TILT);
    private static int standStage, standTicks;
    private static volatile boolean standDone, standJump;
    private static double standApex;

    public static boolean jump() { return standJump; }

    public static void clientTick(Minecraft mc) {
        if(PartsPerformanceProbe.ENABLED){PartsPerformanceProbe.clientTick(mc);return;}
        if (!started) {
            started = true;
            ServerTickEvents.END_WORLD_TICK.register(PartsAutotest::serverTick);
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            server.execute(
                    () -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var level = player.serverLevel();
                        PhysicsParts.manager(level).clear();
                        for (var item :
                                level.getEntitiesOfClass(
                                        ItemEntity.class,
                                        new net.minecraft.world.phys.AABB(
                                                -12, -65, -4, 12, -50, 24))) item.discard();
                        level.setDayTime(6000);
                        level.setWeatherParameters(0, 6000, false, false);
                        for (int x = -12; x <= 12; x++)
                            for (int z = -4; z <= 24; z++) {
                                level.setBlockAndUpdate(
                                        new BlockPos(x, -61, z), Blocks.STONE.defaultBlockState());
                                for (int y = -60; y <= -50; y++)
                                    level.setBlockAndUpdate(
                                            new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                            }
                        player.teleportTo(7, -60, 2);
                        player.setYRot(35);
                        player.setXRot(5);
                        PartCommands.stack(level, new Vec3(-3, -60, 10), 10);
                        top =
                                PhysicsParts.manager(level).parts().stream()
                                        .max(Comparator.comparingDouble(PhysicsPartEntity::getY))
                                        .orElseThrow();
                        initial = top.position();
                        for (int x = -1; x <= 1; x++)
                            for (int z = 10; z <= 12; z++)
                                for (int y = -60; y <= -58; y++)
                                    level.setBlockAndUpdate(
                                            new BlockPos(x, y, z),
                                            (y == -59 ? Blocks.DIRT : Blocks.STONE)
                                                    .defaultBlockState());
                        Roblocraft.LOGGER.info(
                                "[RoblocraftTest] parts prepared 10-stack and 27-block stone/dirt"
                                        + " structure");
                    });
        }
        if (ticks >= 20 && !cameraReady) {
            cameraReady = true;
            mc.player.setYRot(35);
            mc.player.setXRot(5);
            com.roblocraft.client.camera.RobloxCamera.INSTANCE.spawn(mc.player);
            com.roblocraft.client.camera.RobloxCamera.INSTANCE.zoomBy(4);
        }
        int request = screenshot;
        if (request != 0) {
            screenshot = 0;
            String name =
                    request == 1
                            ? "parts-stack.png"
                            : request == 2
                                    ? "parts-explosion.png"
                                    : request == 4
                                            ? "parts-debris-0.2.png"
                                            : request == 5
                                                    ? "parts-debris-1.png"
                                                    : request == 6
                                                            ? "parts-debris-3.png"
                                                            : "parts-rest.png";
            Screenshot.grab(
                    mc.gameDirectory,
                    name,
                    mc.getMainRenderTarget(),
                    message ->
                            Roblocraft.LOGGER.info(
                                    "[RoblocraftTest] screenshot={}", message.getString()));
        }
        if (finished && interactionsVerified && !shaderShot && screenshot == 0) {
            if (shaderReady == 0) {
                shaderReady = System.nanoTime();
                complementary(mc);
            }
            boolean on = shadersOn();
            long waited = System.nanoTime() - shaderReady;
            if ((on && waited >= 1_500_000_000L) || waited >= 12_000_000_000L) {
                shaderShot = true;
                Roblocraft.LOGGER.info("[RoblocraftTest] complementary active={} waitedMs={}", on, waited / 1_000_000L);
                Screenshot.grab(mc.gameDirectory, "parts-rest-complementary.png", mc.getMainRenderTarget(), message -> Roblocraft.LOGGER.info("[RoblocraftTest] screenshot={}", message.getString()));
            }
        }
        if (shaderShot && screenshot == 0 && !standDone) stand(mc);
        if (finished
                && interactionsVerified
                && shaderShot
                && standDone
                && screenshot == 0
                && ++exitDelay >= 30
                && !cleanupQueued) {
            cleanupQueued = true;
            mc.getSingleplayerServer()
                    .execute(
                            () -> {
                                PhysicsParts.manager(mc.getSingleplayerServer().overworld())
                                        .clear();
                                done = true;
                            });
        }
        if (done) {
            Roblocraft.LOGGER.info("[RoblocraftTest] parts stopping cleanly");
            mc.stop();
        }
    }

    private static void serverTick(ServerLevel level) {
        if (top == null || level != top.level()) return;
        if (finished) {
            ticks++;
            if (!interactionsVerified && ticks >= restTick + 10) {
                verifyInteractions(level);
                interactionsVerified = true;
            }
            return;
        }
        ticks++;
        var manager = PhysicsParts.manager(level);
        if (ticks == 200) {
            double drift = top.position().distanceTo(initial);
            boolean stable = drift < .02;
            AutotestResults.check("parts","stack_stable",stable,drift);
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts stack after 10s drift={} sleeping={} result={}",
                    drift,
                    manager.world.sleepingCount(),
                    stable ? "PASS" : "FAIL");
            screenshot = 1;
        }
        if (ticks == 220) {
            var player = level.players().get(0);
            Vec3 target = new Vec3(.5, -58.5, 11.5);
            Vec3 direction = target.subtract(player.getEyePosition());
            player.setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
            player.setXRot(
                    (float)
                            -Math.toDegrees(
                                    Math.atan2(direction.y, direction.horizontalDistance())));
            player.setYHeadRot(player.getYRot());
            player.yHeadRotO = player.getYRot();
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
            level.getServer()
                    .getCommands()
                    .performPrefixedCommand(
                            player.createCommandSourceStack().withPermission(2),
                            "roblocraft part explode 3");
            blastTick = ticks;
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts exploded count={}", manager.parts().size());
        }
        if (blastTick > 0) {
            if(manager.milliseconds()>maxMilliseconds)Roblocraft.LOGGER.info("[RoblocraftTest] parts peak ms={} coreMs={} phasesMs={}",manager.milliseconds(),manager.world.milliseconds(),manager.world.profile());
            maxMilliseconds = Math.max(maxMilliseconds, manager.milliseconds());
            totalMilliseconds += manager.milliseconds();
            samples++;
        }
        if (blastTick > 0 && ticks == blastTick + 4) screenshot = 4;
        if (blastTick > 0 && ticks == blastTick + 20) screenshot = 5;
        if (blastTick > 0 && ticks == blastTick + 60) screenshot = 6;
        if (ticks == 230) {
            screenshot = 2;
            long rotating =
                    manager.parts().stream()
                            .filter(p -> Math.abs(p.body.orientation.w) < .98)
                            .count();
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts mid-explosion rotated={} awake={}",
                    rotating,
                    manager.parts().size() - manager.world.sleepingCount());
            AutotestResults.check("parts","explosion_rotates",rotating>0,rotating);
        }
        if (blastTick > 0
                && ticks > blastTick + 30
                && (manager.world.sleepingCount() == manager.parts().size()
                        || ticks >= blastTick + 400)) {
            finished = true;
            long sleeping = manager.world.sleepingCount();
            boolean allSleep = sleeping == manager.parts().size();
            AutotestResults.check("parts","all_sleep",allSleep,sleeping);
            double penetration =
                    manager.parts().stream()
                            .mapToDouble(p -> Math.max(0, -63 - p.body.bounds().minY()))
                            .max()
                            .orElse(0);
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts rest seconds={} count={} sleeping={} meanMs={} maxMs={}"
                            + " bottomPenetration={} result={}",
                    (ticks - blastTick) / 20.0,
                    manager.parts().size(),
                    sleeping,
                    totalMilliseconds / samples,
                    maxMilliseconds,
                    penetration,
                    allSleep ? "PASS" : "FAIL");
            restTick = ticks;
            screenshot = 3;
        }
    }

    private static void verifyInteractions(ServerLevel level) {
        var manager = PhysicsParts.manager(level);
        PhysicsPartEntity debris =
                manager.parts().stream()
                        .filter(p -> p.blockState() != null)
                        .findFirst()
                        .orElse(null);
        if (debris != null) {
            long before =
                    level.getEntitiesOfClass(ItemEntity.class, debris.getBoundingBox().inflate(4))
                            .size();
            var player = level.players().get(0);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);player.getInventory().setItem(player.getInventory().selected,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE));
            debris.hurt(level.damageSources().playerAttack(player), 1);
            long after =
                    level.getEntitiesOfClass(ItemEntity.class, debris.getBoundingBox().inflate(4))
                            .size();
            boolean drop = debris.isRemoved() && after > before;
            AutotestResults.check("parts","parts_punch_drop",drop,after-before);
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts punch removed={} itemDrop={} result={}",
                    debris.isRemoved(),
                    after - before,
                    drop ? "PASS" : "FAIL");
        } else AutotestResults.fail("parts","missing_debris",manager.parts().size());
        if (debris != null) {
            var probePos=new net.minecraft.core.BlockPos(9,-60,2);
            level.setBlockAndUpdate(probePos,Blocks.STONE.defaultBlockState());
            var probe=PhysicsParts.convertBlockToPart(level,probePos,Vec3.ZERO);
            int before =
                    level.getEntitiesOfClass(ItemEntity.class, probe.getBoundingBox().inflate(2))
                            .size();
            probe.hurt(level.damageSources().playerAttack(level.players().get(0)), 1);
            int after =
                    level.getEntitiesOfClass(ItemEntity.class, probe.getBoundingBox().inflate(2))
                            .size();
            boolean stone = after > before;
            AutotestResults.check("parts","stone_punch_drop",stone,after-before);
            Roblocraft.LOGGER.info(
                    "[RoblocraftTest] parts stone punch itemDrop={} result={}",
                    after - before,
                    stone ? "PASS" : "FAIL");
        }
        Roblocraft.LOGGER.info("[RoblocraftTest] parts BENCHMARK maxMs={} steadyMs={}",maxMilliseconds,manager.milliseconds());
    }

    /** Drops the humanoid onto a resting part, jumps off it, then drops it onto a tilted anchored part; each landing must reach Running or Landed. */
    private static void stand(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        var state = RobloxPlayerState.INSTANCE.getController().getState();
        boolean grounded = state == State.Running || state == State.Landed;
        if (standStage == 0) {
            server.execute(
                    () -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var level = player.serverLevel();
                        level.getEntitiesOfClass(PhysicsPartEntity.class, new net.minecraft.world.phys.AABB(5, -61, 6, 10, -50, 16)).forEach(net.minecraft.world.entity.Entity::discard);
                        PhysicsParts.spawnBox(level, new Vec3(7.5, -59.75, 8.5), new Vector3f(3, .5f, 3), new Quaternionf(), Vec3.ZERO, Vec3.ZERO, Material.Plastic, 0xd0a060, -1, true);
                        var ramp = PhysicsParts.spawnBox(level, new Vec3(7.5, -59.241, 13.5), new Vector3f(4, .5f, 4), new Quaternionf().rotateZ(TILT), Vec3.ZERO, Vec3.ZERO, Material.Plastic, 0xd0a060, -1, true);
                        ramp.anchored = true;
                        ramp.body.anchored = true;
                        ramp.syncBody();
                        player.teleportTo(7.5, SLAB_TOP + 1.5, 8.5);
                    });
            standStage = 1;
            return;
        }
        standTicks++;
        if (standStage == 1 && standTicks == 40) {
            double y = mc.player.getY();
            AutotestResults.check("parts", "stand_on_part_grounded", grounded && Math.abs(y - SLAB_TOP) < .01, state + "/" + y);
            standJump = true;
            standStage = 2;
            standTicks = 0;
        } else if (standStage == 2) {
            standApex = Math.max(standApex, mc.player.getY() - SLAB_TOP);
            if (standTicks == 3) standJump = false;
            if (standTicks == 80) {
                double y = mc.player.getY();
                AutotestResults.check("parts", "jump_off_part_regrounded", standApex > 1 && grounded && Math.abs(y - SLAB_TOP) < .01, standApex + "/" + state + "/" + y);
                server.execute(() -> server.getPlayerList().getPlayer(uuid).teleportTo(7.5, -57.4, 13.5));
                standStage = 3;
                standTicks = 0;
            }
        } else if (standStage == 3 && standTicks == 40) {
            double y = mc.player.getY();
            AutotestResults.check("parts", "stand_on_tilted_part_grounded", grounded && Math.abs(y - RAMP_FEET) < .01, state + "/" + y);
            AutotestResults.finish("parts");
            standDone = true;
        }
    }

    private static void complementary(Minecraft mc) {
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris");
            var config = iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShaderPackName", String.class).invoke(config, "ComplementaryReimagined_r5.9.3.zip");
            config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, true);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
            Roblocraft.LOGGER.info("[RoblocraftTest] complementary reload requested");
        } catch (Throwable error) {
            shaderShot = true;
            Roblocraft.LOGGER.info("[RoblocraftTest] complementary capture skipped {}", error.toString());
        }
    }

    private static boolean shadersOn() {
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isShaderPackInUse").invoke(instance);
        } catch (Throwable error) {
            return false;
        }
    }
}
