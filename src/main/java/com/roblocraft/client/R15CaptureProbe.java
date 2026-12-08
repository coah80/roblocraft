package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import com.roblocraft.client.ui.EmoteWheelScreen;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.util.function.Consumer;

/**
 * Manual capture run for the R15 feature against the live Roblox account named in -Droblocraft.r15capture.user.
 * Launch with: ./gradlew runClient -Pautotest -PautotestScenario=r15capture (needs config/roblocraft-secrets.json for emotes).
 * With -Droblocraft.r15capture.shader=true it only takes the one capture used to check shaderpacks.
 */
final class R15CaptureProbe {
    private enum Phase { WORLD, LOAD, IDLE, WALK, R6, BACK, CHAT_EMOTE, EQUIPPED_EMOTE, WHEEL, SWORD, SWIM, SETTINGS, DONE }
    private static final String USER = System.getProperty("roblocraft.r15capture.user", "Cole6781");
    private static final boolean SHADER = Boolean.getBoolean("roblocraft.r15capture.shader");
    private static final String PREFIX = SHADER ? "r15-shader-" : "r15-";
    private static Phase phase = Phase.WORLD;
    private static int ticks, phaseTicks, pending;
    private static long deadline;
    private static boolean walking;
    private static int emoteStart, shieldTicks;
    private static boolean savedRig;
    private static String savedUsername;

    static boolean forward() { return walking; }

    private static void advance(Phase next) {
        phase = next; phaseTicks = 0; deadline = System.nanoTime() + 150_000_000_000L;
        Roblocraft.LOGGER.info("[R15Capture] phase={}", next);
    }
    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) action.accept(p); });
    }
    private static void shot(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, PREFIX + name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--; Roblocraft.LOGGER.info("[R15Capture] screenshot={} {}", name, message.getString());
        }));
    }
    /** The join ForceField bubble must be gone, plus a second for its particles to fade, before a clean avatar capture. */
    private static boolean shieldGone(Minecraft mc) {
        if (com.roblocraft.gear.GearEffects.protectedByForceField(mc.player)) { shieldTicks = 0; return false; }
        return ++shieldTicks > 40;
    }
    private static boolean loaded(Minecraft mc) {
        var definition = UsernameClient.definition(mc.player.getUUID());
        return definition != null && definition.isR15() == AvatarConfig.r15 && UsernameClient.status().startsWith("Loaded ");
    }

    /** Turns Complementary Reimagined on through Iris so the shaderpack capture goes through the same entity render path as players use. */
    private static void shaders(boolean enabled) {
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris");var config = iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShaderPackName", String.class).invoke(config, "ComplementaryReimagined_r5.9.3.zip");
            config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, enabled);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");var instance = api.getMethod("getInstance").invoke(null);
            Roblocraft.LOGGER.info("[R15Capture] Complementary enabled={} inUse={}", enabled, api.getMethod("isShaderPackInUse").invoke(instance));
        } catch (ReflectiveOperationException e) { Roblocraft.LOGGER.error("[R15Capture] Iris unavailable", e); }
    }

    static void tick(Minecraft mc) {
        ticks++; phaseTicks++;
        mc.getToasts().clear();
        if (!walking) RobloxPlayerState.INSTANCE.getController().setYaw(0);
        if (System.nanoTime() > deadline && phase != Phase.WORLD) {
            Roblocraft.LOGGER.error("[R15Capture] timeout in {} status={}", phase, UsernameClient.status());
            phase = Phase.DONE; mc.stop(); return;
        }
        switch (phase) {
            case WORLD -> {
                if (ticks == 1) {
                    mc.options.fov().set(70); mc.options.hideGui = true; mc.options.entityShadows().set(true);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720);
                    server(mc, p -> {
                        var level = p.serverLevel(); p.setGameMode(GameType.CREATIVE); p.setHealth(20); level.setDayTime(6000);
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, p.server); p.server.setDifficulty(Difficulty.PEACEFUL, true);
                        for (var e : new java.util.ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false).toList())) if (e != p && e.getType() != EntityType.PLAYER) e.discard();
                        for (int x = -14; x <= 40; x++) for (int z = -14; z <= 24; z++) { level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState()); for (int y = -60; y <= -48; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()); }
                        p.teleportTo(.5, -60, .5); p.setYRot(0); p.setXRot(0); p.getInventory().clearContent();
                    });
                }
                if (ticks < 40) return;
                savedRig = AvatarConfig.r15; savedUsername = AvatarConfig.robloxUsername;
                if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
                AvatarConfig.rig(true);
                UsernameClient.setUsername(USER);
                RobloxCamera.INSTANCE.setView(180, 10, 10);
                if (SHADER) shaders(true);
                advance(Phase.LOAD);
            }
            case LOAD -> {
                if (!loaded(mc)) return;
                Roblocraft.LOGGER.info("[R15Capture] status={} rig=R15", UsernameClient.status());
                advance(Phase.IDLE);
            }
            case IDLE -> {
                RobloxCamera.INSTANCE.setView(180, 8, 9);
                var animator = AvatarClient.r15Animator(mc.player);
                if (!animator.slot().equals("idle") || phaseTicks < (SHADER ? 240 : 80) || !shieldGone(mc)) return;
                shot(mc, "idle");
                if (SHADER) { advance(Phase.DONE); return; }
                advance(Phase.WALK);
            }
            case WALK -> {
                RobloxCamera.INSTANCE.setView(270, 6, 11);
                walking = phaseTicks > 5 && phaseTicks < 60;
                if (phaseTicks == 38) shot(mc, "walk");
                if (phaseTicks >= 62) { walking = false; advance(Phase.R6); }
            }
            case R6 -> {
                if (phaseTicks == 1) { server(mc, p -> p.teleportTo(.5, -60, .5)); RobloxCamera.INSTANCE.setView(180, 8, 9); UsernameClient.setRig(false); return; }
                if (!loaded(mc) || phaseTicks < 120) return;
                shot(mc, "r6-idle");
                advance(Phase.BACK);
            }
            case BACK -> {
                if (phaseTicks == 1) { UsernameClient.setRig(true); return; }
                if (!loaded(mc) || phaseTicks < 60 || !AvatarClient.r15Animator(mc.player).slot().equals("idle")) return;
                advance(Phase.CHAT_EMOTE);
            }
            case CHAT_EMOTE -> {
                RobloxCamera.INSTANCE.setView(180, 8, 9);
                if (phaseTicks == 1) { Roblocraft.LOGGER.info("[R15Capture] chat emote /e dance2 accepted={}", AvatarClient.emote("dance2")); return; }
                if (phaseTicks == 40) shot(mc, "chat-emote-dance2");
                if (phaseTicks == 50) { server(mc, p -> p.teleportTo(.5, -60, .5)); advance(Phase.EQUIPPED_EMOTE); }
            }
            case EQUIPPED_EMOTE -> {
                RobloxCamera.INSTANCE.setView(180, 8, 9);
                if (phaseTicks == 1) { walking = true; return; }
                if (phaseTicks == 4) { walking = false; return; }
                if (phaseTicks == 30) {
                    var def = UsernameClient.definition(mc.player.getUUID());
                    var emotes = def == null || def.r15() == null ? java.util.List.<com.roblocraft.roblox.R15Data.Emote>of() : def.r15().emotes();
                    Roblocraft.LOGGER.info("[R15Capture] equipped emotes={}", emotes);
                    boolean played = !emotes.isEmpty() && AvatarClient.emote("asset:" + emotes.getFirst().assetId());
                    Roblocraft.LOGGER.info("[R15Capture] equipped emote accepted={}", played);
                }
                if (phaseTicks > 30 && emoteStart == 0 && AvatarClient.r15Animator(mc.player).emoting()) emoteStart = phaseTicks;
                if (emoteStart > 0 && phaseTicks == emoteStart + 15) {
                    Roblocraft.LOGGER.info("[R15Capture] equipped emote mid-play emoting={} slot={}", AvatarClient.r15Animator(mc.player).emoting(), AvatarClient.r15Animator(mc.player).slot());
                    shot(mc, "equipped-emote");
                }
                if (phaseTicks == 200) Roblocraft.LOGGER.info("[R15Capture] equipped emote started at tick {}", emoteStart);
                if (phaseTicks == 220) { walking = true; }
                if (phaseTicks == 224) { walking = false; mc.options.hideGui = false; mc.setScreen(new EmoteWheelScreen()); advance(Phase.WHEEL); }
            }
            case WHEEL -> {
                if (phaseTicks == 20) shot(mc, "emote-wheel");
                if (phaseTicks == 30) { mc.setScreen(null); mc.options.hideGui = true; advance(Phase.SWORD); }
            }
            case SWORD -> {
                if (phaseTicks == 1) { server(mc, p -> { p.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(GearKind.SWORD))); p.getInventory().selected = 0; p.teleportTo(.5, -60, .5); }); mc.player.getInventory().selected = 0; }
                if (phaseTicks <= 40) RobloxCamera.INSTANCE.setView(0, 12, .5);
                if (phaseTicks == 40) shot(mc, "first-person-sword");
                if (phaseTicks == 41) RobloxCamera.INSTANCE.setView(150, 8, 9);
                if (phaseTicks == 70) shot(mc, "third-person-sword");
                if (phaseTicks == 75) {
                    server(mc, p -> { p.getInventory().clearContent(); var level = p.serverLevel(); for (int x = -4; x <= 30; x++) for (int z = 2; z <= 7; z++) for (int y = -60; y <= -58; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.WATER.defaultBlockState()); p.teleportTo(.5, -59.4, 4.5); });
                    advance(Phase.SWIM);
                }
            }
            case SWIM -> {
                RobloxCamera.INSTANCE.setView(270, 6, 10);
                walking = phaseTicks > 15 && phaseTicks < 90;
                if (phaseTicks % 10 == 0) Roblocraft.LOGGER.info("[R15Capture] swim tick={} pos={} block={} motion={} slot={}", phaseTicks, mc.player.position(), mc.level.getBlockState(mc.player.blockPosition()).getBlock(), AvatarClient.motion(mc.player), AvatarClient.r15Animator(mc.player).slot());
                if (phaseTicks == 45) shot(mc, "swim");
                if (phaseTicks == 100) { walking = false; mc.options.hideGui = false; mc.setScreen(new RoblocraftSettingsScreen(null)); advance(Phase.SETTINGS); }
            }
            case SETTINGS -> {
                if (phaseTicks == 120) shot(mc, "settings-r15");
                if (phaseTicks == 130) { mc.setScreen(null); advance(Phase.DONE); }
            }
            case DONE -> {
                if (pending == 0 && phaseTicks > 10) { AvatarConfig.rig(savedRig); AvatarConfig.username(savedUsername); Roblocraft.LOGGER.info("[R15Capture] complete"); mc.stop(); phaseTicks = -100000; }
            }
        }
    }
}
