package com.roblocraft.parts;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.roblocraft.physics.Material;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

public final class PartBenchCommands {
    private static final BlockState[] BLOCKS = {Blocks.STONE.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.SAND.defaultBlockState(), Blocks.BRICKS.defaultBlockState(), Blocks.GLASS.defaultBlockState()};
    private static final Material[] MATERIALS = {Material.Plastic, Material.Wood, Material.Brick, Material.Metal, Material.SmoothPlastic, Material.Neon, Material.Plastic};
    private static final Vector3f[] SIZES = {new Vector3f(1.44f, .432f, .72f), new Vector3f(.72f, .72f, .72f), new Vector3f(1.08f, .432f, .72f)};
    private static Vec3 center = Vec3.ZERO;
    private static final java.util.ArrayList<PhysicsPartEntity> STREAM = new java.util.ArrayList<>();
    private static double[] streamBase = new double[0];
    private static long streamStart;

    public static void initialize() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_WORLD_TICK.register(PartBenchCommands::tickStream);
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("roblocraft").then(Commands.literal("partbench").requires(source -> source.hasPermission(2))
                .then(Commands.literal("spawn").then(Commands.argument("count", IntegerArgumentType.integer(1, PhysicsLimit.MAX)).then(Commands.argument("kind", StringArgumentType.word()).then(Commands.argument("x", DoubleArgumentType.doubleArg()).then(Commands.argument("groundY", DoubleArgumentType.doubleArg()).then(Commands.argument("z", DoubleArgumentType.doubleArg()).executes(c -> {
                    var level = c.getSource().getLevel();
                    int count = IntegerArgumentType.getInteger(c, "count");
                    center = new Vec3(DoubleArgumentType.getDouble(c, "x"), DoubleArgumentType.getDouble(c, "groundY"), DoubleArgumentType.getDouble(c, "z"));
                    int spawned = spawn(level, count, StringArgumentType.getString(c, "kind"));
                    c.getSource().sendSuccess(() -> Component.literal("partbench spawned " + spawned), false);
                    return spawned;
                })))))))
                .then(Commands.literal("stream").then(Commands.argument("count", IntegerArgumentType.integer(0, PhysicsLimit.MAX)).executes(c -> {
                    var level = c.getSource().getLevel();
                    stopStream();
                    int wanted = IntegerArgumentType.getInteger(c, "count");
                    var manager = PhysicsParts.manager(level);
                    for (var part : manager.parts()) {
                        if (STREAM.size() >= wanted) break;
                        if (part.body == null || part.f3x()) continue;
                        STREAM.add(part);
                    }
                    streamBase = new double[STREAM.size() * 3];
                    for (int i = 0; i < STREAM.size(); i++) {
                        var part = STREAM.get(i);
                        part.anchored = true;
                        part.body.anchored = true;
                        part.body.sleeping = false;
                        streamBase[i * 3] = part.body.position.x;
                        streamBase[i * 3 + 1] = part.body.position.y;
                        streamBase[i * 3 + 2] = part.body.position.z;
                    }
                    streamStart = level.getGameTime();
                    c.getSource().sendSuccess(() -> Component.literal("partbench streaming " + STREAM.size()), false);
                    return STREAM.size();
                })))
                .then(Commands.literal("wake").then(Commands.argument("radius", DoubleArgumentType.doubleArg(.5, 12)).executes(c -> {
                    var level = c.getSource().getLevel();
                    var manager = PhysicsParts.manager(level);
                    long before = manager.world.sleepingCount();
                    PhysicsParts.blastImpulse(level, center.add(0, 1, 0), DoubleArgumentType.getDouble(c, "radius"), 500000);
                    long awake = manager.parts().size() - manager.world.sleepingCount();
                    c.getSource().sendSuccess(() -> Component.literal("partbench woke " + (before - manager.world.sleepingCount()) + " awake=" + awake), false);
                    return (int) awake;
                }))))));
    }

    private static void stopStream() {
        for (int i = 0; i < STREAM.size(); i++) {
            var part = STREAM.get(i);
            if (part.isRemoved() || part.body == null) continue;
            part.anchored = false;
            part.body.anchored = false;
            part.body.position.set(streamBase[i * 3], streamBase[i * 3 + 1], streamBase[i * 3 + 2]);
            part.body.orientation.identity();
            part.body.refresh();
            part.body.sleep();
            part.syncBody();
            part.pushPose();
        }
        STREAM.clear();
    }

    private static void tickStream(net.minecraft.server.level.ServerLevel level) {
        if (STREAM.isEmpty()) return;
        long tick = level.getGameTime();
        double time = (tick - streamStart) / 20.0;
        var manager = PhysicsParts.manager(level);
        for (int i = 0; i < STREAM.size(); i++) {
            var part = STREAM.get(i);
            if (part.isRemoved() || part.body == null || part.level() != level) continue;
            double phase = i * .37, angle = time * 2.2 + phase;
            var body = part.body;
            body.position.set(streamBase[i * 3] + Math.cos(angle) * 2.2, streamBase[i * 3 + 1] + 1.5 + Math.sin(angle * .7) * 1.2, streamBase[i * 3 + 2] + Math.sin(angle) * 2.2);
            body.orientation.rotationXYZ(time * 2.6 + phase, time * 1.9, time * 1.3 + phase).normalize();
            body.refresh();
            part.setPos(body.position.x, body.position.y, body.position.z);
            manager.sender().offer(part, (int) tick);
        }
    }

    private static int spawn(net.minecraft.server.level.ServerLevel level, int count, String kind) {
        var random = new Random(1337);
        int columns = 25, layers = Math.max(1, (int) Math.ceil(count / (double) (columns * columns)));
        double spacing = 1.7;
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            int layer = i / (columns * columns), cell = i % (columns * columns);
            double x = center.x + (cell % columns - (columns - 1) / 2.0) * spacing, z = center.z + (cell / columns - (columns - 1) / 2.0) * spacing;
            boolean block = kind.equals("block") || kind.equals("mixed") && (i & 1) == 0;
            var rotation = new Quaternionf().rotationY(random.nextFloat() * 6.2831855f);
            PhysicsPartEntity part;
            if (block) {
                var state = BLOCKS[i % BLOCKS.length];
                part = PhysicsParts.spawnBox(level, new Vec3(x, center.y + .5 + layer * 1.2, z), new Vector3f(1), rotation, Vec3.ZERO, Vec3.ZERO, PhysicsParts.material(state), state, -1, true);
            } else {
                var size = SIZES[i % SIZES.length];
                part = PhysicsParts.spawnBox(level, new Vec3(x, center.y + size.y * .5 + layer * 1.2, z), size, rotation, Vec3.ZERO, Vec3.ZERO, MATERIALS[i % MATERIALS.length], random.nextInt(0x1000000), -1, true);
            }
            if (part != null) spawned++;
        }
        return spawned;
    }
}
