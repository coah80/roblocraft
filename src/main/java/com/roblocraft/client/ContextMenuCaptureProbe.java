package com.roblocraft.client;

import com.mojang.authlib.GameProfile;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.*;
import com.roblocraft.roblox.AvatarFixture;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.roblox.UsernamePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Manual capture run for the avatar context menu and the inspect menu against the offline avatar fixture: five remote players, the menu opened by a synthetic click on one of them, every option, the carousel, the world selection,
 * then the inspect menu in all three views with a card opened. No checks, only evidence shots in run/screenshots/ctx-*.png.
 * Launch with: ./gradlew runClient -Pautotest -PautotestScenario=ctxcapture
 */
final class ContextMenuCaptureProbe {
    private enum Phase { WORLD, SPAWN, LOAD, CLICK, OPENING_SHOT, OPEN_SHOT, HOVER, NEXT, WORLD_SELECT, ESCAPE, WAVE, CHAT, REOPEN, VIEW, INSPECT_SHOT, SCROLL, DETAIL, BACK, MANY, EMPTY, R15, COMPACT, LANDSCAPE, SHIFT_LOCK, SHIFT_OPEN, SHIFT_CLOSE, FINISH, DONE }
    private static Phase phase = Phase.WORLD;
    private static int ticks, phaseTicks, pending;
    private static java.util.concurrent.CompletableFuture<Void> world;
    private static AvatarFixture fixture;
    private static Path temporary;
    private static String savedUsername;
    private static boolean savedRig, savedShiftLock, started;
    private static net.minecraft.world.phys.Vec3 shiftTarget;
    private static double savedScale;
    private static final Map<String, RemotePlayer> PLAYERS = new LinkedHashMap<>();
    private static final double[][] OFFSETS = {{-4.2, 0}, {-1.8, 0}, {1.8, 0}, {4.2, 0}, {0, 3}};
    private static final boolean LIVE = Boolean.getBoolean("roblocraft.ctxcapture.live");
    private static final String[][] SPAWNS = LIVE ? new String[][] {{"many", "Shedletsky"}, {"coah_remote", "Roblox"}, {"builder", "builderman"}, {"r15", "Telamon"}, {"extra", "Cole6781"}}
        : new String[][] {{"many", "FixtureMany"}, {"coah_remote", "FixtureUser"}, {"builder", "builderman"}, {"r15", "FixtureR15"}, {"extra", "FixtureUser"}};
    private static String prefix() { return LIVE ? "live-" : ""; }

    private static void advance(Phase next) { phase = next; phaseTicks = 0; Roblocraft.LOGGER.info("[CtxCapture] phase={}", next); }
    private static void shot(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, "ctx-" + prefix() + name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> { pending--; Roblocraft.LOGGER.info("[CtxCapture] screenshot={} {}", name, message.getString()); }));
    }
    private static void aim(Minecraft mc, double x, double y) {
        var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
        mouse.robloxCursorX(x); mouse.robloxCursorY(y);
    }
    private static void click(Minecraft mc, double[] point) {
        aim(mc, point[0], point[1]);
        if (!AvatarContextMenu.mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, point[0], point[1])) Roblocraft.LOGGER.info("[CtxCapture] menu ignored a press at {},{}", point[0], point[1]);
        AvatarContextMenu.mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, point[0], point[1]);
    }
    /** A press and release in the world through the same entry points the mouse mixin uses. */
    private static boolean worldClick(Minecraft mc, RemotePlayer player) {
        var p = WorldProjection.project(player.position().add(0, .9, 0));
        if (p == null) return false;
        double x = p.x() * UiConfig.scale() * mc.getWindow().getScreenWidth() / mc.getWindow().getWidth(), y = p.y() * UiConfig.scale() * mc.getWindow().getScreenHeight() / mc.getWindow().getHeight();
        aim(mc, x, y);
        boolean used = AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, x, y);
        AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, x, y);
        Roblocraft.LOGGER.info("[CtxCapture] world click on {} at {},{} consumed={}", player.getGameProfile().getName(), x, y, used);
        return true;
    }
    private static void window(Minecraft mc, int width, int height) {
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), width, height); mc.resizeDisplay();
    }

    static void tick(Minecraft mc) {
        ticks++; phaseTicks++;
        mc.getToasts().clear();
        if (!started) {
            started = true;
            savedUsername = AvatarConfig.robloxUsername; savedRig = AvatarConfig.r15; savedScale = UiConfig.uiScale; savedShiftLock = UiConfig.shiftLockEnabled;
            UsernameClient.setRig(false); UiConfig.uiScale = 1; UiConfig.shiftLockEnabled = false; UiConfig.avatarContextMenu = true;
            try {
                temporary = Files.createTempDirectory("roblocraft-ctxcapture-");
                if (LIVE) UsernameClient.manualLive(temporary.resolve("case"));
                else { fixture = new AvatarFixture(temporary); UsernameClient.fixture(new AvatarHttp(fixture.uri()), temporary.resolve("case")); }
            } catch (Exception e) { Roblocraft.LOGGER.error("[CtxCapture] fixture failed", e); mc.stop(); return; }
            UsernameClient.setUsername("");
            mc.options.hideGui = false; window(mc, 1280, 720);
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> restore());
        }
        if (phase != Phase.DONE && phase != Phase.WORLD) for (var entry : PLAYERS.entrySet()) {
            int i = new ArrayList<>(PLAYERS.keySet()).indexOf(entry.getKey());
            if (shiftTarget != null && entry.getKey().equals("builder")) entry.getValue().setPos(shiftTarget); else entry.getValue().setPos(mc.player.position().add(OFFSETS[i][0], 0, OFFSETS[i][1]));
        }
        switch (phase) {
            case WORLD -> {
                if (world == null) {
                    var server = mc.getSingleplayerServer(); if (server == null) return;
                    world = new java.util.concurrent.CompletableFuture<>(); var id = mc.player.getUUID();
                    server.execute(() -> {
                        try {
                            var player = server.getPlayerList().getPlayer(id); var level = player.serverLevel();
                            for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) { level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState()); for (int y = -60; y <= -51; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()); }
                            level.setDayTime(6000); player.setGameMode(GameType.CREATIVE); player.getInventory().clearContent(); player.setHealth(player.getMaxHealth()); player.teleportTo(.5, -60, .5); player.setYRot(0); player.setXRot(0);
                            world.complete(null);
                        } catch (Exception e) { world.completeExceptionally(e); }
                    });
                }
                if (!world.isDone() || phaseTicks < 30 || Math.abs(mc.player.getY() + 60) > .1 || mc.screen != null) return;
                if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
                UsernameClient.setUsername(LIVE ? "builderman" : "FixtureUser");
                RobloxCamera.INSTANCE.setView(180, 12, 12);
                advance(Phase.SPAWN);
            }
            case SPAWN -> {
                if (phaseTicks < 40) return;
                for (int i = 0; i < SPAWNS.length; i++) {
                    var p = new RemotePlayer(mc.level, new GameProfile(UUID.fromString("c19070c0-aab4-4a25-a56f-00a94955c0" + (10 + i)), "mc_" + SPAWNS[i][0]));
                    p.setId(-300 - i); p.setNoGravity(true); p.setOnGround(true); mc.level.addEntity(p); PLAYERS.put(SPAWNS[i][0], p);
                    UsernameClient.receive(new UsernamePayload(p.getUUID(), SPAWNS[i][1], 0, i == 3 ? 1 : 0, i == 3 ? 5f : 0f));
                }
                advance(Phase.LOAD);
            }
            case LOAD -> {
                boolean ready = true; for (var p : PLAYERS.values()) ready &= UsernameClient.definition(p.getUUID()) != null && UsernameClient.userId(p.getUUID()) > 0;
                if (!ready || phaseTicks < 60) return;
                Roblocraft.LOGGER.info("[CtxCapture] avatars ready, ids={}", PLAYERS.values().stream().map(p -> UsernameClient.userId(p.getUUID())).toList());
                advance(Phase.CLICK);
            }
            case CLICK -> {
                if (phaseTicks < 20) return;
                if (!worldClick(mc, PLAYERS.get("coah_remote"))) return;
                Roblocraft.LOGGER.info("[CtxCapture] menu open={} selected={}", AvatarContextMenu.open(), AvatarContextMenu.selected());
                advance(Phase.OPENING_SHOT);
            }
            case OPENING_SHOT -> { if (phaseTicks == 2) { shot(mc, "menu-opening"); advance(Phase.OPEN_SHOT); } }
            case OPEN_SHOT -> {
                if (phaseTicks < 30) return;
                shot(mc, "menu-open"); advance(Phase.HOVER);
            }
            case HOVER -> {
                var p = AvatarContextMenu.capturePoint(phaseTicks < 10 ? "item:2" : "item:1"); aim(mc, p[0], p[1]);
                if (phaseTicks == 5) shot(mc, "menu-hover-wave");
                if (phaseTicks == 15) { shot(mc, "menu-hover-view"); }
                if (phaseTicks == 20) { click(mc, AvatarContextMenu.capturePoint("next")); advance(Phase.NEXT); }
            }
            case NEXT -> {
                if (phaseTicks == 3) shot(mc, "menu-carousel-moving");
                if (phaseTicks == 15) { shot(mc, "menu-next"); Roblocraft.LOGGER.info("[CtxCapture] after next selected={}", AvatarContextMenu.selected()); worldClick(mc, PLAYERS.get("r15")); advance(Phase.WORLD_SELECT); }
            }
            case WORLD_SELECT -> {
                if (phaseTicks == 20) { shot(mc, "menu-world-select"); Roblocraft.LOGGER.info("[CtxCapture] world select selected={}", AvatarContextMenu.selected()); }
                if (phaseTicks == 24) { var a = AvatarContextMenu.capturePoint("menu"); aim(mc, a[0], a[1]); AvatarContextMenu.key(GLFW.GLFW_KEY_ESCAPE); advance(Phase.ESCAPE); }
            }
            case ESCAPE -> {
                if (phaseTicks == 3) shot(mc, "menu-closing");
                if (phaseTicks == 20) { Roblocraft.LOGGER.info("[CtxCapture] after escape open={}", AvatarContextMenu.open()); shot(mc, "menu-closed"); advance(Phase.WAVE); }
            }
            case WAVE -> {
                if (phaseTicks == 1) { worldClick(mc, PLAYERS.get("coah_remote")); }
                if (phaseTicks == 30) { click(mc, AvatarContextMenu.capturePoint("item:2")); }
                if (phaseTicks == 40) { shot(mc, "wave-playing"); Roblocraft.LOGGER.info("[CtxCapture] wave emoting={}", AvatarClient.animator(mc.player).standing()); advance(Phase.CHAT); }
            }
            case CHAT -> {
                if (phaseTicks == 40) { worldClick(mc, PLAYERS.get("coah_remote")); }
                if (phaseTicks == 70) { click(mc, AvatarContextMenu.capturePoint("item:0")); }
                if (phaseTicks == 85) { shot(mc, "chat-whisper"); Roblocraft.LOGGER.info("[CtxCapture] chat screen={} mode={} target={}", mc.screen == null ? null : mc.screen.getClass().getSimpleName(), ChatInput.mode, ChatInput.target); mc.setScreen(null); advance(Phase.REOPEN); }
            }
            case REOPEN -> {
                if (phaseTicks == 10) worldClick(mc, PLAYERS.get("coah_remote"));
                if (phaseTicks == 40) advance(Phase.VIEW);
            }
            case VIEW -> {
                if (phaseTicks == 1) click(mc, AvatarContextMenu.capturePoint("item:1"));
                if (phaseTicks == 5) { Roblocraft.LOGGER.info("[CtxCapture] view screen={}", mc.screen == null ? null : mc.screen.getClass().getSimpleName()); advance(Phase.INSPECT_SHOT); }
            }
            case INSPECT_SHOT -> {
                if (phaseTicks == 3) shot(mc, "inspect-loading");
                if (phaseTicks == 120) { shot(mc, "inspect-wide"); advance(Phase.DETAIL); }
            }
            case DETAIL -> {
                if (phaseTicks == 1 && mc.screen instanceof InspectScreen s) { var p = s.capturePoint("card:2"); s.mouseClicked(p[0], p[1], 0); s.mouseReleased(p[0], p[1], 0); }
                if (phaseTicks == 90) { shot(mc, "inspect-detail-hat"); advance(Phase.BACK); }
            }
            case BACK -> {
                if (phaseTicks == 1 && mc.screen instanceof InspectScreen s) { var p = s.capturePoint("close"); s.mouseClicked(p[0], p[1], 0); s.mouseReleased(p[0], p[1], 0); }
                if (phaseTicks == 5) { shot(mc, "inspect-after-back"); mc.setScreen(null); advance(Phase.MANY); }
            }
            case MANY -> {
                if (phaseTicks == 1) mc.setScreen(new InspectScreen(PLAYERS.get("many").getUUID()));
                if (phaseTicks == 150) { shot(mc, "inspect-many"); }
                if (phaseTicks == 160 && mc.screen instanceof InspectScreen s) { s.mouseScrolled(400, 400, 0, -3); }
                if (phaseTicks == 175) { shot(mc, "inspect-many-scrolled"); }
                if (phaseTicks == 177 && mc.screen instanceof InspectScreen s) { s.mouseScrolled(400, 400, 0, 3); }
                if (phaseTicks == 180 && mc.screen instanceof InspectScreen s) { var p = s.capturePoint("card:0"); s.mouseClicked(p[0], p[1], 0); s.mouseReleased(p[0], p[1], 0); }
                if (phaseTicks == 240) { shot(mc, "inspect-detail-long-name"); mc.setScreen(null); advance(Phase.EMPTY); }
            }
            case EMPTY -> {
                if (phaseTicks == 1) mc.setScreen(new InspectScreen(PLAYERS.get("builder").getUUID()));
                if (phaseTicks == 60) { shot(mc, "inspect-empty"); mc.setScreen(null); advance(Phase.R15); }
            }
            case R15 -> {
                if (phaseTicks == 1) mc.setScreen(new InspectScreen(PLAYERS.get("r15").getUUID()));
                if (phaseTicks == 120) { shot(mc, "inspect-r15"); advance(Phase.COMPACT); }
            }
            case COMPACT -> {
                if (phaseTicks == 1) window(mc, 520, 820);
                if (phaseTicks == 40) shot(mc, "inspect-compact");
                if (phaseTicks == 45 && mc.screen instanceof InspectScreen s) { var p = s.capturePoint("card:1"); s.mouseClicked(p[0], p[1], 0); }
                if (phaseTicks == 100) { shot(mc, "inspect-compact-detail"); advance(Phase.LANDSCAPE); }
            }
            case LANDSCAPE -> {
                if (phaseTicks == 1) window(mc, 760, 560);
                if (phaseTicks == 40) { shot(mc, "inspect-landscape"); advance(Phase.SHIFT_LOCK); }
            }
            case SHIFT_LOCK -> {
                if (phaseTicks == 1) { mc.setScreen(null); window(mc, 1280, 720); UiConfig.shiftLockEnabled = true; }
                if (phaseTicks == 20) { RobloxCamera.INSTANCE.shiftLock(); }
                if (phaseTicks == 40) {
                    var camera = mc.gameRenderer.getMainCamera(); var target = PLAYERS.get("builder");
                    PLAYERS.put("builder", target); shiftTarget = camera.getPosition().add(new net.minecraft.world.phys.Vec3(camera.getLookVector()).scale(4)).subtract(0, 1.1, 0);
                    Roblocraft.LOGGER.info("[CtxCapture] shiftlock={} grabbed={}", RobloxCamera.INSTANCE.shiftLocked(), mc.mouseHandler.isMouseGrabbed());
                }
                if (phaseTicks == 60) { var t = PLAYERS.get("builder"); Roblocraft.LOGGER.info("[CtxCapture] shift click consumed={}", AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, 0, 0)); AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, 0, 0); advance(Phase.SHIFT_OPEN); }
            }
            case SHIFT_OPEN -> {
                if (phaseTicks == 30) { shot(mc, "shiftlock-open"); Roblocraft.LOGGER.info("[CtxCapture] shift open={} grabbed={}", AvatarContextMenu.open(), mc.mouseHandler.isMouseGrabbed()); click(mc, AvatarContextMenu.capturePoint("close")); advance(Phase.SHIFT_CLOSE); }
            }
            case SHIFT_CLOSE -> {
                if (phaseTicks == 15) { Roblocraft.LOGGER.info("[CtxCapture] shift closed open={} grabbed={}", AvatarContextMenu.open(), mc.mouseHandler.isMouseGrabbed()); RobloxCamera.INSTANCE.shiftLock(); advance(Phase.FINISH); }
            }
            case FINISH -> {
                if (pending != 0 || phaseTicks < 10) return;
                mc.setScreen(null); window(mc, 1280, 720);
                Roblocraft.LOGGER.info("[CtxCapture] complete"); restore(); phase = Phase.DONE; mc.stop();
            }
            case DONE -> {}
        }
    }
    private static void restore() {
        if (savedUsername != null) AvatarConfig.username(savedUsername);
        AvatarConfig.rig(savedRig); UiConfig.uiScale = savedScale; UiConfig.shiftLockEnabled = savedShiftLock;
        if (fixture != null) { fixture.close(); fixture = null; }
        for (var p : PLAYERS.values()) p.discard();
        PLAYERS.clear();
    }
}
