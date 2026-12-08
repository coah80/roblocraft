package com.roblocraft.client;

import com.google.gson.JsonParser;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.roblox.AvatarHttp;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manual avatar capture sweep (not a test): loads every username in the plan with the Open Cloud key, logs what loaded, and
 * captures front and 3/4 views on a flat, well-lit floor. Launch with: ./gradlew runClient -Pautotest -PautotestScenario=avatarsweep
 * Environment: SWEEP_PLAN (default evidence/avatar-sweep/sweep-plan.txt, lines of "name" or "name:r6"/"name:r15", default is the rig the avatar uses on Roblox),
 * SWEEP_OUT (subfolder of evidence/avatar-sweep for the shots, default "before"), SWEEP_SHADERS ("on" or "off" switches Complementary Reimagined through Iris, default untouched),
SWEEP_FACE ("JawDrop=1,LeftEyeClosed=1" forces FACS controls on the dynamic head), SWEEP_EMOTE (an emote name or asset:ID played after the front shot, captured mid-emote),
 * SWEEP_CLOSEUP (camera distance in studs, 4.6 or more so the local fade stays off, with a 30 degree FOV for a head close-up, default off),
 * SWEEP_ANGLES (extra camera yaws in degrees, comma separated, one "viewN" shot each),
 * SWEEP_SELFVIEW ("1" runs the Self View script on every user instead of the angle shots: HUD on, window opened, idle mood, an emote face (SWEEP_EMOTE), dragged, toggled and expanded).
 */
final class AvatarSweepProbe {
    private enum Phase { WORLD, NEXT, LOAD, SETTLE, EMOTE, ANGLE, SELFVIEW, DONE }
    private static final String FACE = System.getenv().getOrDefault("SWEEP_FACE", ""), EMOTE = System.getenv().getOrDefault("SWEEP_EMOTE", "");
    private static final int EMOTE_FIRST = Integer.parseInt(System.getenv().getOrDefault("SWEEP_EMOTE_FIRST", "25")), EMOTE_SECOND = Integer.parseInt(System.getenv().getOrDefault("SWEEP_EMOTE_SECOND", "55"));
    private record Entry(String label, String name, String rig, String assets, String emote, String colors) {}
    private static String entryEmote() {
        if (entry != null && !entry.emote().isEmpty()) return "asset:" + entry.emote();
        return EMOTE;
    }
    private record Meta(long id, boolean r15, String error) {}
    private static final Map<String, Meta> META = new ConcurrentHashMap<>();
    private static Phase phase = Phase.WORLD;
    private static int ticks, phaseTicks, pending, index, shieldTicks;
    private static long deadline;
    private static boolean savedRig;
    private static String savedUsername;
    private static List<Entry> plan = List.of();
    private static Path base, out;
    private static Entry entry;
    private static boolean wantR15;
    private static float distance;
    private static final String SHADERS = System.getenv().getOrDefault("SWEEP_SHADERS", "");
    private static final float CLOSEUP = Float.parseFloat(System.getenv().getOrDefault("SWEEP_CLOSEUP", "0"));
    private static final boolean SELFVIEW = "1".equals(System.getenv("SWEEP_SELFVIEW"));
    private static final float[] EXTRA_ANGLES = parseAngles();
    private static boolean shadersSet, faceSet, pbrLogged;
    private static double[] dragStart;
    private static int faceTick;

    /** Turns Complementary Reimagined on or off through Iris so captures go through the same entity render path players use. */
    private static void shaders(boolean enabled) {
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi"); var instance = api.getMethod("getInstance").invoke(null);
            var config = api.getMethod("getConfig").invoke(instance);
            config.getClass().getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, enabled);
            Roblocraft.LOGGER.info("[AvatarSweep] shaders enabled={} inUse={}", enabled, api.getMethod("isShaderPackInUse").invoke(instance));
        } catch (ReflectiveOperationException e) { Roblocraft.LOGGER.error("[AvatarSweep] Iris unavailable", e); }
    }

    private static void advance(Phase next) {
        phase = next; phaseTicks = 0; shieldTicks = 0;
        if (next == Phase.NEXT || next == Phase.LOAD) deadline = System.nanoTime() + 150_000_000_000L;
    }
    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    private static void server(Minecraft mc, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> action) {
        var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) action.accept(p); });
    }
    private static void shot(Minecraft mc, String view) {
        pending++;
        var image = Screenshot.takeScreenshot(mc.getMainRenderTarget());
        Path file = out.resolve(entry.label() + "-" + (wantR15 ? "r15" : "r6") + "-" + view + ".png");
        Util.ioPool().execute(() -> {
            try { Files.createDirectories(file.getParent()); image.writeToFile(file); }
            catch (IOException e) { Roblocraft.LOGGER.error("[AvatarSweep] could not write {}", file.getFileName(), e); }
            finally { image.close(); mc.execute(() -> pending--); }
        });
    }
    /** Resolves every name and keeps the public avatar JSON (no key involved) off the render thread, politely spaced. */
    private static void prefetch(List<Entry> entries) {
        var thread = new Thread(() -> {
            var http = new AvatarHttp();var pipeline = UsernameClient.pipeline();
            for (var e : entries) {
                if (META.containsKey(key(e.name()))) continue;
                try {
                    var user = pipeline.resolve(e.name());
                    var json = new String(http.request(URI.create("https://avatar.roblox.com/v1/users/" + user.id() + "/avatar"), "GET", null, ""), java.nio.charset.StandardCharsets.UTF_8);
                    Files.createDirectories(out.resolve("meta")); Files.writeString(out.resolve("meta").resolve(e.name() + ".json"), json);
                    boolean r15 = "R15".equals(JsonParser.parseString(json).getAsJsonObject().get("playerAvatarType").getAsString());
                    META.put(key(e.name()), new Meta(user.id(), r15, null));
                } catch (IOException | RuntimeException ex) { META.put(key(e.name()), new Meta(0, false, String.valueOf(ex.getMessage()))); }
                try { Thread.sleep(400); } catch (InterruptedException ex) { return; }
            }
        }, "AvatarSweep-prefetch");
        thread.setDaemon(true); thread.start();
    }

    /** Logs whether the active Iris pipeline binds PBR textures (it only asks loaders for maps when a program of the pack samples normals or specular). */
    private static void irisPbrState() {
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris"); var manager = iris.getMethod("getPipelineManager").invoke(null);
            var pipeline = manager.getClass().getMethod("getPipelineNullable").invoke(manager);
            var field = pipeline.getClass().getDeclaredField("shouldBindPBR"); field.setAccessible(true);
            var world = pipeline.getClass().getDeclaredField("isRenderingWorld"); world.setAccessible(true);
            Roblocraft.LOGGER.info("[AvatarSweep] iris pipeline {} shouldBindPBR={} isRenderingWorld={}", pipeline.getClass().getSimpleName(), field.get(pipeline), world.get(pipeline));
        } catch (ReflectiveOperationException | RuntimeException e) { Roblocraft.LOGGER.info("[AvatarSweep] iris pipeline state unavailable: {}", e.toString()); }
    }
    private static float[] parseAngles() {
        var text = System.getenv().getOrDefault("SWEEP_ANGLES", "").trim();
        if (text.isEmpty()) return new float[0];
        var parts = text.split(","); var out = new float[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i].trim());
        return out;
    }
    /** Puts the system cursor at a point given in UI units (the Self View window is placed and dragged in them). */
    private static void cursor(Minecraft mc, double ux, double uy) {
        var window = mc.getWindow(); var access = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
        access.robloxCursorX(ux * com.roblocraft.client.ui.UiConfig.scale() * window.getScreenWidth() / window.getWidth());
        access.robloxCursorY(uy * com.roblocraft.client.ui.UiConfig.scale() * window.getScreenHeight() / window.getHeight());
    }
    /** Self View evidence for one user: the window with the idle mood face, an emote face, a drag, close and reopen through its button and key, and the expanded window. */
    private static void selfView(Minecraft mc) {
        RobloxCamera.INSTANCE.setView(180, 8, distance);
        double[] b = com.roblocraft.client.ui.SelfView.bounds();
        switch (phaseTicks) {
            case 1 -> { mc.options.hideGui = false; com.roblocraft.client.ui.SelfView.reset(); com.roblocraft.client.ui.SelfView.setOpen(true); cursor(mc, 700, 400); }
            case 40 -> shot(mc, "sv-idle");
            case 41 -> { if (!entryEmote().isEmpty()) Roblocraft.LOGGER.info("[AvatarSweep] user={} emote {} accepted={}", entry.name(), entryEmote(), AvatarClient.emote(entryEmote())); }
            case 41 + 25 -> { if (!entryEmote().isEmpty()) shot(mc, "sv-emote1"); }
            case 41 + 55 -> { if (!entryEmote().isEmpty()) shot(mc, "sv-emote2"); }
            case 130 -> { dragStart = b; cursor(mc, b[0] + b[2] / 2, b[1] + b[3] / 2 + 10); }
            case 132 -> com.roblocraft.client.ui.SelfView.mouse(0, 1, 0, 0);
            case 133, 134, 135, 136, 137, 138, 139, 140 -> cursor(mc, dragStart[0] + dragStart[2] / 2 + (phaseTicks - 132) * 45, dragStart[1] + dragStart[3] / 2 + 10 + (phaseTicks - 132) * 28);
            case 142 -> shot(mc, "sv-dragging");
            case 143 -> com.roblocraft.client.ui.SelfView.mouse(0, 0, 0, 0);
            case 150 -> shot(mc, "sv-dragged");
            case 152 -> cursor(mc, b[0] + 22, b[1] + 22);
            case 156 -> shot(mc, "sv-hover-close");
            case 157 -> { com.roblocraft.client.ui.SelfView.mouse(0, 1, 0, 0); com.roblocraft.client.ui.SelfView.mouse(0, 0, 0, 0); }
            case 162 -> shot(mc, "sv-closed");
            case 163 -> com.roblocraft.client.ui.SelfView.toggle();
            case 172 -> shot(mc, "sv-reopened");
            case 174 -> cursor(mc, b[0] + b[2] - 22, b[1] + 22);
            case 178 -> { com.roblocraft.client.ui.SelfView.mouse(0, 1, 0, 0); com.roblocraft.client.ui.SelfView.mouse(0, 0, 0, 0); }
            case 200 -> shot(mc, "sv-large");
            case 205 -> { com.roblocraft.client.ui.SelfView.reset(); com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null); entry = null; advance(Phase.NEXT); }
            default -> { }
        }
    }

    static void tick(Minecraft mc) {
        ticks++; phaseTicks++;
        mc.getToasts().clear();
        RobloxPlayerState.INSTANCE.getController().setYaw(0);
        if ((phase == Phase.NEXT || phase == Phase.LOAD) && System.nanoTime() > deadline) {
            Roblocraft.LOGGER.error("[AvatarSweep] user={} timeout in {} status={}", entry == null ? "?" : entry.name(), phase, UsernameClient.status());
            com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null);
            advance(Phase.NEXT); entry = null; return;
        }
        switch (phase) {
            case WORLD -> {
                if (ticks == 1) {
                    base = mc.gameDirectory.toPath().resolve("../evidence/avatar-sweep").normalize();
                    out = base.resolve(System.getenv().getOrDefault("SWEEP_OUT", "before"));
                    try {
                        var lines = Files.readAllLines(Path.of(System.getenv().getOrDefault("SWEEP_PLAN", base.resolve("sweep-plan.txt").toString())));
                        var entries = new ArrayList<Entry>();
                        for (var line : lines) {
                            var t = line.trim(); if (t.isEmpty() || t.startsWith("#")) continue;
                            if (t.contains("|")) {
                                var fields = t.split("\\|", -1);
                                String label = fields[0].trim();
                                String user = fields.length > 1 ? fields[1].trim() : "";
                                if (user.isEmpty()) user = label;
                                String rig = "", assets = "", emote = "", colors = "";
                                for (int i = 2; i < fields.length; i++) {
                                    var f = fields[i].trim();
                                    if (f.equalsIgnoreCase("r15") || f.equalsIgnoreCase("r6")) rig = f.toLowerCase(Locale.ROOT);
                                    else if (f.startsWith("assets=")) assets = f.substring(7).trim();
                                    else if (f.startsWith("emote=")) emote = f.substring(6).trim();
                                    else if (f.startsWith("colors=")) colors = f.substring(7).trim();
                                }
                                entries.add(new Entry(label, user, rig, assets, emote, colors));
                            } else { var parts = t.split(":"); entries.add(new Entry(parts[0], parts[0], parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "", "", "", "")); }
                        }
                        plan = List.copyOf(entries);
                    } catch (IOException e) { Roblocraft.LOGGER.error("[AvatarSweep] no plan", e); phase = Phase.DONE; mc.stop(); return; }
                    mc.options.fov().set(CLOSEUP > 0 ? 30 : 70); mc.options.hideGui = true; mc.options.entityShadows().set(true);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720);
                    server(mc, p -> {
                        var level = p.serverLevel(); p.setGameMode(GameType.CREATIVE); p.setHealth(20); level.setDayTime(6000); level.setWeatherParameters(1_000_000, 0, false, false); level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, p.server);
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, p.server); level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server); p.server.setDifficulty(Difficulty.PEACEFUL, true);
                        for (var e : new ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false).toList())) if (e != p && e.getType() != EntityType.PLAYER) e.discard();
                        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) { level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.SMOOTH_STONE.defaultBlockState()); for (int y = -60; y <= -48; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()); }
                        p.teleportTo(.5, -60, .5); p.setYRot(0); p.setXRot(0); p.getInventory().clearContent();
                    });
                }
                if (ticks < 40) return;
                String startup = UsernameClient.status();
                if (ticks < 1200 && (startup.isEmpty() || startup.equals("Resolving") || startup.equals("Testing..."))) return;
                savedRig = AvatarConfig.r15; savedUsername = AvatarConfig.robloxUsername;
                if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
                prefetch(plan);
                com.roblocraft.client.avatar.VertexLighting.debugNormals = "normals".equals(System.getenv("SWEEP_DEBUG"));
                if (!SHADERS.isEmpty() && !shadersSet) { shadersSet = true; shaders(SHADERS.equals("on")); }
                Roblocraft.LOGGER.info("[AvatarSweep] plan={} out={}", plan.size(), out.getFileName());
                advance(Phase.NEXT);
            }
            case NEXT -> {
                if (entry == null) {
                    if (index >= plan.size()) { advance(Phase.DONE); return; }
                    entry = plan.get(index++); deadline = System.nanoTime() + 150_000_000_000L;
                    com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(entry.assets()); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(entry.colors());
                }
                var meta = META.get(key(entry.name()));
                if (meta == null) return;
                if (meta.error() != null) { Roblocraft.LOGGER.error("[AvatarSweep] user={} lookup failed: {}", entry.name(), meta.error()); com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null); entry = null; return; }
                wantR15 = entry.rig().isEmpty() ? meta.r15() : entry.rig().equals("r15");
                server(mc, p -> p.teleportTo(.5, -60, .5));
                UsernameClient.setRig(wantR15); UsernameClient.setUsername(entry.name());
                RobloxCamera.INSTANCE.setView(180, 8, 9);
                Roblocraft.LOGGER.info("[AvatarSweep] label={} user={} id={} robloxRig={} capturing={} assets={}", entry.label(), entry.name(), meta.id(), meta.r15() ? "R15" : "R6", wantR15 ? "R15" : "R6", entry.assets());
                advance(Phase.LOAD);
            }
            case LOAD -> {
                String status = UsernameClient.status();
                if (status.startsWith("Error") || status.startsWith("User not found")) { Roblocraft.LOGGER.error("[AvatarSweep] user={} status={}", entry.name(), status); com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null); entry = null; advance(Phase.NEXT); return; }
                var definition = UsernameClient.definition(mc.player.getUUID());
                var meta = META.get(key(entry.name()));
                if (definition == null || definition.id() != (int) meta.id() || definition.isR15() != wantR15 || AvatarConfig.r15 != wantR15 || !status.startsWith("Loaded ")) return;
                int body = wantR15 ? 15 : 6;
                Roblocraft.LOGGER.info("[AvatarSweep] label={} user={} loaded status=\"{}\" rig={} pieces={} accessories={} height={} skipped={} effects={} mood={}", entry.label(), entry.name(), status, wantR15 ? "R15" : "R6", definition.parts().size(), definition.parts().size() - body, wantR15 ? definition.layout().height : 0, wantR15 ? definition.r15().skipped() : List.of(), definition.effects().stream().map(e -> e.kind() + "@" + e.part()).toList(), wantR15 ? definition.r15().mood() : 0);
                server(mc, p -> ((com.roblocraft.gear.GearEffects) p).roblocraft$forceUntil(0));
                distance = CLOSEUP > 0 ? CLOSEUP : wantR15 ? Math.max(8, definition.layout().height * 1.9f) : 9;
                advance(Phase.SETTLE);
            }
            case SETTLE -> {
                RobloxCamera.INSTANCE.setView(180, 8, distance);
                if (com.roblocraft.gear.GearEffects.protectedByForceField(mc.player)) { shieldTicks = 0; return; }
                boolean idle = !wantR15 || AvatarClient.r15Animator(mc.player).slot().equals("idle");
                if (!idle || phaseTicks < (SHADERS.equals("on") ? 240 : 100) || ++shieldTicks < 20) return;
                if (!FACE.isEmpty() && !faceSet) {
                    float[] values = new float[com.roblocraft.roblox.FacsRig.UNITS.length];
                    for (var pair : FACE.split(",")) { var kv = pair.split("="); int unit = com.roblocraft.roblox.FacsRig.unit(kv[0]); if (unit >= 0) values[unit] = Float.parseFloat(kv[1]); }
                    com.roblocraft.client.avatar.FaceAnimator.debugOverride = values; faceSet = true; faceTick = phaseTicks; return;
                }
                if (faceSet && phaseTicks < faceTick + 15) return;
                if (SHADERS.equals("on") && !pbrLogged) { pbrLogged = true; irisPbrState(); }
                if (SELFVIEW) { advance(Phase.SELFVIEW); return; }
                shot(mc, "front");
                advance(entryEmote().isEmpty() ? Phase.ANGLE : Phase.EMOTE);
            }
            case EMOTE -> {
                if (phaseTicks == 1) Roblocraft.LOGGER.info("[AvatarSweep] user={} emote {} accepted={}", entry.name(), entryEmote(), AvatarClient.emote(entryEmote()));
                if (phaseTicks == EMOTE_FIRST) shot(mc, "emote1");
                if (phaseTicks == EMOTE_SECOND) shot(mc, "emote2");
                if (phaseTicks >= EMOTE_SECOND + 10) advance(Phase.ANGLE);
            }
            case ANGLE -> {
                if (phaseTicks <= 20) RobloxCamera.INSTANCE.setView(225, 12, distance);
                if (phaseTicks == 15) shot(mc, "angle");
                int extra = (phaseTicks - 21) / 12, step = (phaseTicks - 21) % 12;
                if (phaseTicks > 20 && extra < EXTRA_ANGLES.length) { RobloxCamera.INSTANCE.setView(EXTRA_ANGLES[extra], 8, distance); if (step == 10) shot(mc, "view" + (int) EXTRA_ANGLES[extra]); }
                if (phaseTicks >= 20 && (phaseTicks - 21) / 12 >= EXTRA_ANGLES.length) { com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null); entry = null; advance(Phase.NEXT); }
            }
            case SELFVIEW -> selfView(mc);
            case DONE -> {
                if (pending == 0 && phaseTicks > 10) { com.roblocraft.roblox.AvatarPipeline.setExtraAssetsOverride(null); com.roblocraft.roblox.AvatarPipeline.setBodyColorsOverride(null); AvatarConfig.rig(savedRig); AvatarConfig.username(savedUsername); Roblocraft.LOGGER.info("[AvatarSweep] complete"); mc.stop(); phaseTicks = -100000; }
            }
        }
    }
}
