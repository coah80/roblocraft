package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.vehicle.Boat;
import java.util.function.Consumer;

/** Throwaway shots for the inventory facing and mount seating fixes. ./gradlew runClient -Pautotest -PautotestScenario=fixcapture */
final class FixCaptureProbe {
    private enum Phase { WORLD, INV, HORSE, BOAT, RIG, DONE }
    private static Phase phase = Phase.WORLD;
    private static int ticks, phaseTicks, pending, rig;
    private static boolean savedRig, savedFollow, hooked;
    private static String savedUsername;
    private static void hook() {
        if (hooked) return;
        hooked = true;
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (phase == Phase.HORSE || phase == Phase.BOAT) lock(client);
        });
    }
    private static void lock(Minecraft mc) {
        if (mc.player == null) return;
        var vehicle = mc.player.getVehicle();
        if (vehicle != null) { vehicle.setYRot(0); vehicle.yRotO = 0; }
        if (vehicle instanceof net.minecraft.world.entity.LivingEntity mount) { mount.yBodyRot = 0; mount.yBodyRotO = 0; mount.setYHeadRot(0); mount.yHeadRotO = 0; }
        mc.player.setYRot(0); mc.player.yRotO = 0; mc.player.setXRot(0); mc.player.xRotO = 0; mc.player.yBodyRot = 0; mc.player.yBodyRotO = 0; mc.player.yHeadRot = 0; mc.player.yHeadRotO = 0;
    }
    private static void advance(Phase next) { phase = next; phaseTicks = 0; Roblocraft.LOGGER.info("[FixCapture] phase={} rig={}", next, rig == 0 ? "R6" : "R15"); }
    private static void server(Minecraft mc, Consumer<net.minecraft.server.level.ServerPlayer> action) {
        var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) action.accept(p); });
    }
    private static void shot(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, "fix-" + name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--; Roblocraft.LOGGER.info("[FixCapture] screenshot={} {}", name, message.getString());
        }));
    }
    private static int gui(Object screen, String name) {
        for (var type = screen.getClass(); type != null; type = type.getSuperclass()) try {
            var field = type.getDeclaredField(name); field.setAccessible(true); return field.getInt(screen);
        } catch (NoSuchFieldException ignored) {} catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        throw new IllegalStateException(name);
    }
    private static void aim(Minecraft mc, int guiX, int guiY) {
        var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
        double x = guiX * (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        double y = guiY * (double) mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight();
        mouse.robloxCursorX(x); mouse.robloxCursorY(y);
    }
    private static void face(Minecraft mc) {
        if (mc.player.getVehicle() instanceof net.minecraft.world.entity.LivingEntity mount) { mount.setYRot(0); mount.yBodyRot = 0; mount.yBodyRotO = 0; mount.setYHeadRot(0); }
        if (mc.player.getVehicle() instanceof Boat boat) { boat.setYRot(0); boat.yRotO = 0; }
        mc.player.setYRot(0); mc.player.setXRot(0);
    }
    private static String rigName() { return rig == 0 ? "r6" : "r15"; }

    static void tick(Minecraft mc) {
        ticks++; phaseTicks++;
        mc.getToasts().clear();
        if (phase == Phase.DONE) { if (pending == 0 && phaseTicks > 15) { AvatarConfig.rig(savedRig); AvatarConfig.username(savedUsername); com.roblocraft.client.ui.UiConfig.followCamera = savedFollow; Roblocraft.LOGGER.info("[FixCapture] complete"); mc.stop(); phaseTicks = -100000; } return; }
        if (phaseTicks > 400 && phase != Phase.WORLD) { Roblocraft.LOGGER.error("[FixCapture] timeout in {}", phase); advance(Phase.DONE); return; }
        switch (phase) {
            case WORLD -> {
                if (ticks == 1) {
                    mc.options.fov().set(70); mc.options.hideGui = false; mc.options.guiScale().set(2);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720); mc.resizeDisplay();
                    savedRig = AvatarConfig.r15; savedUsername = AvatarConfig.robloxUsername; savedFollow = com.roblocraft.client.ui.UiConfig.followCamera; com.roblocraft.client.ui.UiConfig.followCamera = false; hook();
                    if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
                    UsernameClient.setUsername(""); UsernameClient.setRig(false);
                    server(mc, p -> {
                        var level = p.serverLevel(); p.setGameMode(GameType.SURVIVAL); level.setDayTime(6000);
                        for (var e : new java.util.ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false).toList())) if (e != p) e.discard();
                        for (int x = -8; x <= 20; x++) for (int z = -8; z <= 8; z++) { level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState()); for (int y = -60; y <= -48; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()); }
                        p.teleportTo(.5, -60, .5); p.setYRot(0); p.setXRot(0); ((com.roblocraft.gear.GearEffects)p).roblocraft$forceUntil(0);
                    });
                }
                if (ticks == 30) { RobloxCamera.INSTANCE.setView(180, 10, 12); advance(Phase.INV); }
            }
            case INV -> {
                mc.options.hideGui = false;
                if (phaseTicks == 1) { mc.setScreen(new InventoryScreen(mc.player)); return; }
                if (!(mc.screen instanceof InventoryScreen)) return;
                int left = gui(mc.screen, "leftPos"), top = gui(mc.screen, "topPos");
                if (phaseTicks == 5) aim(mc, left + 51, top + 43);
                if (phaseTicks == 8) shot(mc, rigName() + "-inventory");
                if (phaseTicks == 9) aim(mc, left + 90, top + 18);
                if (phaseTicks == 12) shot(mc, rigName() + "-inventory-mouse");
                if (phaseTicks == 14) { mc.setScreen(null); mc.options.hideGui = true; advance(Phase.HORSE); }
            }
            case HORSE -> {
                face(mc); RobloxCamera.INSTANCE.setView(phaseTicks < 50 ? 180 : 90, phaseTicks < 50 ? 16 : 8, 11);
                if (phaseTicks == 1) server(mc, p -> {
                    p.stopRiding(); p.teleportTo(.5, -60, .5); ((com.roblocraft.gear.GearEffects)p).roblocraft$forceUntil(0);
                    var level = p.serverLevel();
                    var horse = EntityType.HORSE.create(level); horse.setPos(.5, -60, .5); horse.setYRot(0); horse.yBodyRot = 0; horse.setTamed(true); horse.setNoAi(true);
                    horse.equipSaddle(new ItemStack(Items.SADDLE), null); level.addFreshEntity(horse); p.startRiding(horse);
                    Roblocraft.LOGGER.info("[FixCapture] mount saddled={} passenger={}", horse.isSaddled(), p.isPassenger());
                });
                if (phaseTicks == 30) Roblocraft.LOGGER.info("[FixCapture] horse passenger={} motion={} bb={} body={} vehicle={} cam={} slot={}", mc.player.isPassenger(), AvatarClient.motion(mc.player).state(), mc.player.getBbHeight(), mc.player.yBodyRot, mc.player.getVehicle()==null?0:mc.player.getVehicle().getYRot(), RobloxCamera.INSTANCE.getYaw(), AvatarClient.r15(mc.player) ? AvatarClient.r15Animator(mc.player).slot() : "r6");
                if (phaseTicks == 40) shot(mc, rigName() + "-horse-front");
                if (phaseTicks == 55) shot(mc, rigName() + "-horse-side");
                if (phaseTicks == 60) advance(Phase.BOAT);
            }
            case BOAT -> {
                face(mc); RobloxCamera.INSTANCE.setView(phaseTicks < 45 ? 180 : 90, 12, 10);
                if (phaseTicks == 1) server(mc, p -> {
                    p.stopRiding();
                    var level = p.serverLevel();
                    for (var e : new java.util.ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false).toList())) if (e != p && e.getType() == EntityType.HORSE) e.discard();
                    for (int x = 6; x <= 12; x++) for (int z = -3; z <= 3; z++) level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.WATER.defaultBlockState());
                    var boat = EntityType.BOAT.create(level); boat.setVariant(Boat.Type.OAK); boat.setYRot(0); boat.setPos(9.5, -60.2, .5); level.addFreshEntity(boat); p.startRiding(boat);
                });
                if (phaseTicks == 20) Roblocraft.LOGGER.info("[FixCapture] boat passenger={} motion={} body={} cam={}", mc.player.isPassenger(), AvatarClient.motion(mc.player).state(), mc.player.yBodyRot, RobloxCamera.INSTANCE.getYaw());
                if (phaseTicks == 30) shot(mc, rigName() + "-boat");
                if (phaseTicks == 50) shot(mc, rigName() + "-boat-side");
                if (phaseTicks == 55) { if (rig == 0) { rig = 1; UsernameClient.setRig(true); advance(Phase.RIG); } else advance(Phase.DONE); }
            }
            case RIG -> {
                float expected = UsernameClient.classic(true).layout().height * .36f;
                if (!AvatarClient.r15(mc.player) || Math.abs(mc.player.getBbHeight() - expected) > .05f) { if (phaseTicks == 80) Roblocraft.LOGGER.info("[FixCapture] waiting r15 bb={} expected={}", mc.player.getBbHeight(), expected); return; }
                Roblocraft.LOGGER.info("[FixCapture] r15 ready bb={} hip={}", mc.player.getBbHeight(), AvatarClient.hipHeight(mc.player));
                server(mc, p -> { p.stopRiding(); p.teleportTo(.5, -60, .5); });
                advance(Phase.INV);
            }
            default -> {}
        }
    }
}
