package com.roblocraft.client;

import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CursorInteractionProbe {
    private static final BlockPos BREAK = new BlockPos(0, -59, 9), SUPPORT = new BlockPos(2, -59, 9), BEYOND = new BlockPos(-2, -59, 13);
    private static BlockHitResult placement;
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("ui", "cursor_" + name, ok, value); }
    private static void server(Minecraft mc, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> work) {
        var id = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> work.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id)));
    }
    static void tick(Minecraft mc, int tick) {
        if (tick == 0) {
            EquipClient.set(false);
            RobloxCamera.INSTANCE.setView(0, 0, 18);
            server(mc, p -> {
                p.setGameMode(GameType.SURVIVAL);
                p.teleportTo(.5, -60, .5);
                for (int x = -3; x <= 4; x++) for (int z = 0; z <= 42; z++) {
                    p.serverLevel().setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int y = -60; y <= -55; y++) p.serverLevel().setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                p.serverLevel().setBlockAndUpdate(BREAK, Blocks.STONE.defaultBlockState());
                p.serverLevel().setBlockAndUpdate(SUPPORT, Blocks.STONE.defaultBlockState());
                p.serverLevel().setBlockAndUpdate(BEYOND, Blocks.STONE.defaultBlockState());
                p.getInventory().setItem(5, new ItemStack(Items.IRON_PICKAXE));
                p.getInventory().setItem(4, new ItemStack(Items.DIRT, 64));
                p.getInventory().selected = 5;
                ((com.roblocraft.EquipState)p).robloxUnequipped(false);
            });
        }
        if (tick == 8) mc.player.getInventory().selected = 5;
        if (tick == 9) {
            RobloxAutotest.pickAt(mc, Vec3.atCenterOf(BEYOND).add(0, 0, -.5));
            check("past_reach_no_pick", !(mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK && h.getBlockPos().equals(BEYOND)), mc.hitResult);
        }
        if (tick >= 10 && tick <= 35) {
            RobloxAutotest.pickAt(mc, Vec3.atCenterOf(BREAK).add(0, 0, -.5));
            if (tick == 10) {
                check("far_pick", mc.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(BREAK), mc.hitResult);
                check("entity_reach", mc.player.entityInteractionRange() == 10, mc.player.entityInteractionRange());
                mc.gameMode.startDestroyBlock(BREAK, Direction.NORTH);
            } else mc.gameMode.continueDestroyBlock(BREAK, Direction.NORTH);
        }
        if (tick == 11) server(mc, p -> check("survival_not_instant", p.serverLevel().getBlockState(BREAK).is(Blocks.STONE), p.serverLevel().getBlockState(BREAK)));
        if (tick == 38) {
            mc.gameMode.stopDestroyBlock();
            server(mc, p -> {
                check("break_server_reach", p.serverLevel().getBlockState(BREAK).isAir(), p.serverLevel().getBlockState(BREAK));
                var drops = p.serverLevel().getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(BREAK).inflate(2), e -> e.getItem().is(Items.COBBLESTONE));
                check("drop_at_far_block", !drops.isEmpty(), drops.size());
            });
        }
        if (tick == 40) mc.player.getInventory().selected = 4;
        if (tick == 44) {
            RobloxAutotest.pickAt(mc, Vec3.atCenterOf(SUPPORT).add(0, 0, -.5));
            placement = mc.hitResult instanceof BlockHitResult h ? h : BlockHitResult.miss(Vec3.atCenterOf(SUPPORT), Direction.NORTH, SUPPORT);
            check("place_pick_face", placement.getType() == HitResult.Type.BLOCK && placement.getBlockPos().equals(SUPPORT) && placement.getDirection() == Direction.NORTH, placement);
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, placement);
        }
        if (tick == 49) server(mc, p -> check("place_server_reach_face", p.serverLevel().getBlockState(SUPPORT.north()).is(Blocks.DIRT) && p.getInventory().getItem(4).getCount() == 63, p.getInventory().getItem(4)));
        if (tick == 52 || tick == 56) {
            Vec3 aim = Vec3.atCenterOf(SUPPORT.north()).subtract(mc.player.position().add(0, 1.62, 0));
            float yaw = (float)Math.toDegrees(Math.atan2(-aim.x, aim.z));
            float pitch = (float)-Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance()));
            RobloxCamera.INSTANCE.setView(yaw, pitch, tick == 52 ? .5 : 18);
            if (tick == 56) {
                RobloxCamera.INSTANCE.shiftLock();
                for (int i = 0; i < 3; i++) {
                    Vec3 focus = mc.player.position().add(-Math.cos(Math.toRadians(yaw)) * .63, 1.62, -Math.sin(Math.toRadians(yaw)) * .63);
                    aim = Vec3.atCenterOf(SUPPORT.north()).subtract(focus);
                    yaw = (float)Math.toDegrees(Math.atan2(-aim.x, aim.z));
                    pitch = (float)-Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance()));
                }
                RobloxCamera.INSTANCE.setView(yaw, pitch, 18);
            }
            mc.gameRenderer.pick(1);
            check(tick == 52 ? "first_person_far" : "shift_lock_far", mc.hitResult.getType() == HitResult.Type.BLOCK && mc.hitResult.getLocation().distanceTo(mc.player.position()) > 6, mc.hitResult.getType()+" at="+mc.hitResult.getLocation());
        }
        if (tick == 60) { RobloxCamera.INSTANCE.shiftLock(); RobloxPlayerState.INSTANCE.toggle(); }
        if (tick == 64) {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            Vec3 aim = Vec3.atCenterOf(SUPPORT).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float)Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            mc.player.setXRot((float)-Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
            mc.gameRenderer.pick(1);
            check("vanilla_pick_limited", mc.hitResult.getType() == HitResult.Type.MISS && mc.player.blockInteractionRange() == 4.5, mc.player.blockInteractionRange());
            mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, SUPPORT, Direction.NORTH));
            mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, SUPPORT, Direction.NORTH));
        }
        if (tick == 68) server(mc, p -> check("vanilla_server_rejects_far", p.blockInteractionRange() == 4.5 && p.serverLevel().getBlockState(SUPPORT).is(Blocks.STONE), p.blockInteractionRange()));
        if (tick == 70) { RobloxPlayerState.INSTANCE.toggle(); server(mc, p -> { p.setGameMode(GameType.CREATIVE); p.serverLevel().setBlockAndUpdate(BREAK, Blocks.STONE.defaultBlockState()); }); }
        if (tick == 76) {
            RobloxCamera.INSTANCE.setView(0, 0, 18);
            RobloxAutotest.pickAt(mc, Vec3.atCenterOf(BREAK).add(0, 0, -.5));
            mc.gameMode.startDestroyBlock(BREAK, Direction.NORTH);
            mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, BEYOND, Direction.NORTH));
        }
        if (tick == 79) server(mc, p -> {
            check("creative_far_instant", p.serverLevel().getBlockState(BREAK).isAir(), p.serverLevel().getBlockState(BREAK));
            check("server_rejects_past_reach", p.serverLevel().getBlockState(BEYOND).is(Blocks.STONE), p.serverLevel().getBlockState(BEYOND));
        });
        if (tick == 82) Screenshot.grab(mc.gameDirectory, "ui-cursor-far.png", mc.getMainRenderTarget(), message -> {});
    }
}
