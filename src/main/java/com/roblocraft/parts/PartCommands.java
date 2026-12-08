package com.roblocraft.parts;

import com.mojang.brigadier.arguments.*;
import com.roblocraft.physics.Material;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;

import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PartCommands {
    public static void initialize() {
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registry, environment) -> {
                    var box =
                            Commands.literal("box")
                                    .then(
                                            Commands.argument(
                                                            "sx",
                                                            FloatArgumentType.floatArg(.1f, 32))
                                                    .then(
                                                            Commands.argument(
                                                                            "sy",
                                                                            FloatArgumentType
                                                                                    .floatArg(
                                                                                            .1f,
                                                                                            32))
                                                                    .then(
                                                                            Commands.argument(
                                                                                            "sz",
                                                                                            FloatArgumentType
                                                                                                    .floatArg(
                                                                                                            .1f,
                                                                                                            32))
                                                                                    .executes(
                                                                                            c ->
                                                                                                    boxes(
                                                                                                            c
                                                                                                                    .getSource(),
                                                                                                            FloatArgumentType
                                                                                                                    .getFloat(
                                                                                                                            c,
                                                                                                                            "sx"),
                                                                                                            FloatArgumentType
                                                                                                                    .getFloat(
                                                                                                                            c,
                                                                                                                            "sy"),
                                                                                                            FloatArgumentType
                                                                                                                    .getFloat(
                                                                                                                            c,
                                                                                                                            "sz"),
                                                                                                            1))
                                                                                    .then(
                                                                                            Commands
                                                                                                    .argument(
                                                                                                            "count",
                                                                                                            IntegerArgumentType
                                                                                                                    .integer(
                                                                                                                            1,
                                                                                                                            300))
                                                                                                    .executes(
                                                                                                            c ->
                                                                                                                    boxes(
                                                                                                                            c
                                                                                                                                    .getSource(),
                                                                                                                            FloatArgumentType
                                                                                                                                    .getFloat(
                                                                                                                                            c,
                                                                                                                                            "sx"),
                                                                                                                            FloatArgumentType
                                                                                                                                    .getFloat(
                                                                                                                                            c,
                                                                                                                                            "sy"),
                                                                                                                            FloatArgumentType
                                                                                                                                    .getFloat(
                                                                                                                                            c,
                                                                                                                                            "sz"),
                                                                                                                            IntegerArgumentType
                                                                                                                                    .getInteger(
                                                                                                                                            c,
                                                                                                                                            "count")))))));
                    var stack =
                            Commands.literal("stack")
                                    .then(
                                            Commands.argument(
                                                            "n",
                                                            IntegerArgumentType.integer(1, 100))
                                                    .executes(
                                                            c -> {
                                                                var player =
                                                                        c.getSource()
                                                                                .getPlayerOrException();
                                                                Vec3 center =
                                                                        player.position()
                                                                                .add(
                                                                                        player.getLookAngle()
                                                                                                .multiply(
                                                                                                        1,
                                                                                                        0,
                                                                                                        1)
                                                                                                .normalize()
                                                                                                .scale(
                                                                                                        3));
                                                                stack(
                                                                        c.getSource().getLevel(),
                                                                        center,
                                                                        IntegerArgumentType
                                                                                .getInteger(
                                                                                        c, "n"));
                                                                return 1;
                                                            }));
                    var explosion =
                            Commands.literal("explode")
                                    .then(
                                            Commands.argument(
                                                            "radius",
                                                            DoubleArgumentType.doubleArg(.1, 12))
                                                    .executes(
                                                            c -> {
                                                                var player =
                                                                        c.getSource()
                                                                                .getPlayerOrException();
                                                                HitResult hit =
                                                                        player.pick(20, 1, false);
                                                                if (hit.getType()
                                                                        != HitResult.Type.BLOCK) {
                                                                    c.getSource()
                                                                            .sendFailure(
                                                                                    Component
                                                                                            .literal(
                                                                                                    "Look at"
                                                                                                        + " a block"
                                                                                                        + " within"
                                                                                                        + " 20 blocks."));
                                                                    return 0;
                                                                }
                                                                return explode(
                                                                        c.getSource().getLevel(),
                                                                        hit.getLocation(),
                                                                        DoubleArgumentType
                                                                                .getDouble(
                                                                                        c,
                                                                                        "radius"));
                                                            }));
                    var part =
                            Commands.literal("part")
                                    .then(box)
                                    .then(stack)
                                    .then(explosion)
                                    .then(
                                            Commands.literal("clear")
                                                    .executes(
                                                            c -> {
                                                                PhysicsParts.manager(
                                                                                c.getSource()
                                                                                        .getLevel())
                                                                        .clear();
                                                                return 1;
                                                            }))
                                    .then(
                                            Commands.literal("stats")
                                                    .executes(
                                                            c -> {
                                                                var manager =
                                                                        PhysicsParts.manager(
                                                                                c.getSource()
                                                                                        .getLevel());
                                                                long sleeping =
                                                                        manager.world
                                                                                .sleepingCount();
                                                                c.getSource()
                                                                        .sendSuccess(
                                                                                () ->
                                                                                        Component
                                                                                                .literal(
                                                                                                        String
                                                                                                                .format(
                                                                                                                        java
                                                                                                                                .util
                                                                                                                                .Locale
                                                                                                                                .ROOT,
                                                                                                                        "parts=%d"
                                                                                                                            + " active=%d"
                                                                                                                            + " sleeping=%d"
                                                                                                                            + " ms/tick=%.3f",
                                                                                                                        manager.parts()
                                                                                                                                .size(),
                                                                                                                        manager.parts()
                                                                                                                                        .size()
                                                                                                                                - sleeping,
                                                                                                                        sleeping,
                                                                                                                        manager
                                                                                                                                .milliseconds())),
                                                                                false);
                                                                return 1;
                                                            }));
                    dispatcher.register(
                            Commands.literal("roblocraft")
                                    .then(part.requires(source -> source.hasPermission(2)))
                                    .then(
                                            Commands.literal("physicslimit")
                                                    .requires(source -> source.hasPermission(2))
                                                    .executes(
                                                            c -> {
                                                                c.getSource()
                                                                        .sendSuccess(
                                                                                () ->
                                                                                        Component.literal(
                                                                                                "Physics part limit: "
                                                                                                        + PhysicsLimit.get()
                                                                                                        + " per level ("
                                                                                                        + PhysicsLimit.MIN
                                                                                                        + " to "
                                                                                                        + PhysicsLimit.MAX
                                                                                                        + ")"),
                                                                                false);
                                                                return PhysicsLimit.get();
                                                            })
                                                    .then(
                                                            Commands.argument(
                                                                            "limit",
                                                                            IntegerArgumentType
                                                                                    .integer(
                                                                                            PhysicsLimit
                                                                                                    .MIN,
                                                                                            PhysicsLimit
                                                                                                    .MAX))
                                                                    .executes(
                                                                            c -> {
                                                                                PhysicsLimit.set(
                                                                                        c.getSource()
                                                                                                .getServer(),
                                                                                        IntegerArgumentType
                                                                                                .getInteger(
                                                                                                        c,
                                                                                                        "limit"));
                                                                                c.getSource()
                                                                                        .sendSuccess(
                                                                                                () ->
                                                                                                        Component
                                                                                                                .literal(
                                                                                                                        "Physics part limit set to "
                                                                                                                                + PhysicsLimit
                                                                                                                                        .get()),
                                                                                                true);
                                                                                return PhysicsLimit
                                                                                        .get();
                                                                            }))));
                });
    }

    private static int boxes(CommandSourceStack source, float x, float y, float z, int count)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = source.getPlayerOrException();
        for (int i = 0; i < count; i++)
            PhysicsParts.spawnBox(
                    source.getLevel(),
                    player.position()
                            .add(
                                    (i % 8 - 3.5) * (x * .36 + .1),
                                    4 + (i / 64) * (y * .36 + .1),
                                    (i / 8 % 8 - 3.5) * (z * .36 + .1)),
                    new Vector3f(x, y, z).mul(.36f),
                    new Quaternionf().rotationXYZ(.1f * i, .17f * i, .07f * i),
                    Vec3.ZERO,
                    Vec3.ZERO,
                    Material.Plastic,
                    source.getLevel().random.nextInt(0x1000000),
                    -1,
                    false);
        return count;
    }

    public static void stack(ServerLevel level, Vec3 base, int n) {
        for (int i = 0; i < n; i++)
            PhysicsParts.spawnBox(
                    level,
                    base.add(0, .216 + i * .432, 0),
                    new Vector3f(1.44f, .432f, .72f),
                    new Quaternionf(),
                    Vec3.ZERO,
                    Vec3.ZERO,
                    Material.Brick,
                    0xbf5736,
                    -1,
                    true);
    }

    public static int explode(ServerLevel level, Vec3 center, double radius) {
        int count = 0;
        BlockPos origin = BlockPos.containing(center);
        int r = (int) Math.ceil(radius);
        for (BlockPos pos :
                BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r)))
            if (Vec3.atCenterOf(pos).distanceToSqr(center) <= radius * radius && count < 80) {
                if (PhysicsParts.convertBlockToPart(level, pos.immutable(), Vec3.ZERO) != null)
                    count++;
            }
        PhysicsParts.blastImpulse(level, center, radius, 500000);
        return count;
    }
}
