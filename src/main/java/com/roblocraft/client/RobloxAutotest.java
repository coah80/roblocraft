package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.humanoid.HumanoidController.State;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

public final class RobloxAutotest {
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment() && Boolean.getBoolean("roblocraft.autotest");
    private static final boolean PARTS = "parts".equals(System.getProperty("roblocraft.autotest.scenario", "physics"));
    private static final boolean GEARS = "gears".equals(System.getProperty("roblocraft.autotest.scenario", "physics"));
    private static final boolean AVATAR = "avatar".equals(System.getProperty("roblocraft.autotest.scenario", "physics"));
    public static boolean avatarScenario() { return ENABLED && AVATAR; }
    private static final boolean UI="ui".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean WORLDFX="worldfx".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean MOBDEATH="mobdeath".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean F3X="f3x".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean FONT="font".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean SMOOTH="smooth".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean FLY="fly".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean ROBLOXUSER="robloxuser".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean FX="fx".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean RECIPES="recipes".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean R15CAPTURE="r15capture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean MENUCAPTURE="menucapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean SETTINGSCAPTURE="settingscapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean FIXCAPTURE="fixcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean AVATARSWEEP="avatarsweep".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean CTXCAPTURE="ctxcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean LOADCAPTURE="loadcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean HELDCAPTURE="heldcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean HELDSHADERS="heldshaders".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean UICAPTURE="uicapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean FONTCAPTURE="fontcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean HUDCAPTURE="hudcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final boolean GEARCAPTURE=com.roblocraft.client.capture.GearCaptures.enabled();
    private static final boolean LIGHTCAPTURE="lightcapture".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static boolean opened;
    private static boolean prepared;
    private static int ticks;
    private static double jumpY;
    private static double apex;
    private static double apexTime;
    private static int jumpSamples;
    private static double previousX;
    private static double previousZ;
    private static double speedSum;
    private static int speedSamples;
    public static boolean running() { return ENABLED && (HELDSHADERS || HELDCAPTURE || FONTCAPTURE || GEARCAPTURE || LIGHTCAPTURE || UICAPTURE || HUDCAPTURE || CTXCAPTURE || R15CAPTURE || FIXCAPTURE || AVATARSWEEP || FX || ROBLOXUSER || FONT || SMOOTH || F3X || PARTS || AVATAR || GEARS || UI || MOBDEATH || WORLDFX || FLY || prepared && ticks >= 20); }
    public static double forward() { if(GEARCAPTURE)return com.roblocraft.client.capture.GearCaptures.forward()?1:0; if(R15CAPTURE)return R15CaptureProbe.forward()?1:0; if(HUDCAPTURE)return com.roblocraft.client.capture.SurvivalHudCapture.forward(); if(HELDSHADERS||HELDCAPTURE||FX||ROBLOXUSER||FONT||MENUCAPTURE||SETTINGSCAPTURE||FIXCAPTURE||AVATARSWEEP||CTXCAPTURE||UICAPTURE||LIGHTCAPTURE)return 0; if(SMOOTH)return SmoothAutotest.forward(); if(FLY||F3X)return 0; if (AVATAR) return AvatarAutotest.forward(); if (PARTS || GEARS || UI || MOBDEATH || WORLDFX) return 0; return ticks >= 30 && ticks < 70 ? 1 : 0; }
    public static boolean jump() { if(GEARCAPTURE)return com.roblocraft.client.capture.GearCaptures.jump(); if(HELDSHADERS||HELDCAPTURE||R15CAPTURE||FIXCAPTURE||AVATARSWEEP||CTXCAPTURE||UICAPTURE||LIGHTCAPTURE)return false; if(HUDCAPTURE)return com.roblocraft.client.capture.SurvivalHudCapture.jump(); if(FX||ROBLOXUSER||FONT)return false; if(SMOOTH)return SmoothAutotest.jump(); if(F3X)return false; if(PARTS)return PartsAutotest.jump(); if(FLY)return Minecraft.getInstance().options.keyJump.isDown(); return AVATAR ? AvatarAutotest.jump() : !PARTS && !GEARS && !UI && !MOBDEATH && !WORLDFX && ticks == 80; }
    public static void transition(State before, State after) { Roblocraft.LOGGER.info("[RoblocraftTest] tick={} state={} -> {}", ticks, before, after); }
    public static void sample(net.minecraft.client.player.LocalPlayer player) {
        if (AVATAR || GEARS || !running() || ticks < 80) return;
        jumpSamples++;
        double height = player.getY() - jumpY;
        if (height > apex) { apex = height; apexTime = jumpSamples / 60.0; }
    }
    public static void pickAt(Minecraft mc, net.minecraft.world.phys.Vec3 point) {
        var camera = mc.gameRenderer.getMainCamera();
        camera.setup(mc.level, mc.player, true, false, 1);
        var local = point.subtract(camera.getPosition()).toVector3f().rotate(new org.joml.Quaternionf(camera.rotation()).conjugate());
        double fov = ((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera, 1, true);
        double tan = Math.tan(Math.toRadians(fov) / 2);
        double width = mc.getWindow().getScreenWidth(), height = mc.getWindow().getScreenHeight();
        var mouse = (com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler;
        mouse.robloxCursorX((local.x / -local.z / (tan * width / height) + 1) * width / 2);
        mouse.robloxCursorY((1 - local.y / -local.z / tan) * height / 2);
        mc.gameRenderer.pick(1);
    }
    private static int bootTicks;
    public static void tick(Minecraft mc) {
        if (!ENABLED) return;
        if (bootTicks++ == 0) Roblocraft.LOGGER.info("[RoblocraftTest] screen={} overlay={}", mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(), mc.getOverlay() == null ? "none" : mc.getOverlay().getClass().getSimpleName());
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) { mc.options.onboardAccessibility = false; mc.setScreen(new TitleScreen()); }
        AutotestResults.start(System.getProperty("roblocraft.autotest.scenario", "physics"));
        if (ROBLOXUSER && !RobloxUserAutotest.prepare(mc)) return;
        mc.options.pauseOnLostFocus = false;
        if(LOADCAPTURE){LoadingCaptureProbe.tick(mc);return;}
        if (!opened && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            opened = true;
            String name = "RoblocraftTest";
            boolean ores = "gearcapture-consumables".equals(System.getProperty("roblocraft.autotest.scenario"));
            if (mc.getLevelSource().levelExists(name)) mc.createWorldOpenFlows().openWorld(name, () -> mc.setScreen(new TitleScreen()));
            else mc.createWorldOpenFlows().createFreshLevel(name,
                new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(1337L, false, false),
                registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(ores ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            Roblocraft.LOGGER.info("[RoblocraftTest] loading {} survival peaceful seed=1337", ores ? "overworld" : "superflat");
        }
        if(mc.player!=null&&mc.level!=null){if(HELDSHADERS){HeldCaptureProbe.tick(mc,true);return;}if(HELDCAPTURE){HeldCaptureProbe.tick(mc);return;}if(GEARCAPTURE){com.roblocraft.client.capture.GearCaptures.tick(mc);return;}if(LIGHTCAPTURE){LightCaptureProbe.tick(mc);return;}if(R15CAPTURE){R15CaptureProbe.tick(mc);return;}if(FIXCAPTURE){FixCaptureProbe.tick(mc);return;}if(AVATARSWEEP){AvatarSweepProbe.tick(mc);return;}if(MENUCAPTURE){MenuCaptureProbe.tick(mc);return;}if(SETTINGSCAPTURE){SettingsCaptureProbe.tick(mc);return;}if(CTXCAPTURE){ContextMenuCaptureProbe.tick(mc);return;}if(UICAPTURE){UiCaptureProbe.tick(mc);return;}if(FONTCAPTURE){FontCaptureProbe.tick(mc);return;}if(HUDCAPTURE){com.roblocraft.client.capture.SurvivalHudCapture.tick(mc);return;}if(RECIPES){RecipeCapture.tick(mc);return;}if(ROBLOXUSER){RobloxUserAutotest.tick(mc);return;}if(FONT){FontAutotest.tick(mc);return;}if(UI){UiAutotest.tick(mc);return;}if(MOBDEATH){MobDeathAutotest.tick(mc);return;}}
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (FX) { FxAutotest.tick(mc); return; }
        if (SMOOTH) { SmoothAutotest.tick(mc); return; }
        if (F3X) { F3xAutotest.tick(mc); return; }
        if (FLY) { FlyAutotest.tick(mc); return; }
        if (WORLDFX) { WorldfxAutotest.clientTick(mc); return; }
        if (GEARS) { GearAutotest.clientTick(mc); return; }
        if (AVATAR) { AvatarAutotest.tick(mc); return; }
        if (PARTS) { PartsAutotest.clientTick(mc); return; }
        if (!prepared) {
            var server = mc.getSingleplayerServer();
            if (server == null) return;
            prepared = true;
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                if (player == null) return;
                var level = player.serverLevel();
                for (int x = -4; x <= 4; x++) for (int z = -4; z <= 25; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int y = -60; y <= -54; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                player.getInventory().clearContent();
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(0.5, -60, 0.5);
                player.setYRot(0); player.setXRot(0);
            });
            Roblocraft.LOGGER.info("[RoblocraftTest] prepared flat runway; settling 1.5s");
        }
        ticks++;
        if (ticks == 25) com.roblocraft.client.camera.RobloxCamera.INSTANCE.spawn(mc.player);
        if (ticks >= 33 && ticks <= 70) {
            speedSum += Math.hypot(mc.player.getX() - previousX, mc.player.getZ() - previousZ) * 20;
            speedSamples++;
        }
        previousX = mc.player.getX(); previousZ = mc.player.getZ();
        if (ticks == 55) Screenshot.grab(mc.gameDirectory, "roblocraft-autotest.png", mc.getMainRenderTarget(), message -> Roblocraft.LOGGER.info("[RoblocraftTest] screenshot={}", message.getString()));
        if (ticks == 71) Roblocraft.LOGGER.info("[RoblocraftTest] walk speed={} blocks/s expected=5.76", String.format(java.util.Locale.ROOT, "%.4f", speedSum / speedSamples));
        if (ticks == 80) { jumpY = mc.player.getY(); jumpSamples = 0; apex = 0; }
        if (ticks == 105) {
            Roblocraft.LOGGER.info("[RoblocraftTest] jump apex={} blocks expected=1.488 time={}s expected=0.167", String.format(java.util.Locale.ROOT, "%.4f", apex), String.format(java.util.Locale.ROOT, "%.4f", apexTime));
            AutotestResults.check("physics","walk_speed",Math.abs(speedSum / speedSamples - 5.76) < .05,speedSum / speedSamples);
            AutotestResults.check("physics","jump_apex_time",Math.abs(apex - 1.488) < .06 && Math.abs(apexTime - .167) < .04,apex+"/"+apexTime);
        }
        if (ticks == 107) {
            var look = mc.gameRenderer.getMainCamera().getLookVector();
            var ahead = new net.minecraft.world.phys.Vec3(look.x(), 0, look.z()).normalize();
            pickAt(mc, mc.player.position().add(ahead.x, -0.001, ahead.z));
            boolean near = mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
            pickAt(mc, mc.player.position().add(ahead.x * 8, -0.001, ahead.z * 8));
            boolean far = mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
            AutotestResults.check("physics","cursor_near_far_loaded",near&&far,near+"/"+far+" hit="+(mc.hitResult==null?null:mc.hitResult.getType()+"@"+mc.hitResult.getLocation())+" player="+mc.player.position()+" camera="+mc.gameRenderer.getMainCamera().getPosition()+" ground="+mc.player.onGround());
        }
        if (ticks == 108) {
            var camera = com.roblocraft.client.camera.RobloxCamera.INSTANCE;
            boolean allowed = com.roblocraft.client.ui.UiConfig.shiftLockEnabled;
            com.roblocraft.client.ui.UiConfig.shiftLockEnabled = true;
            camera.shiftLock();
            AutotestResults.check("physics","shift_lock",camera.cameraRelative()&&mc.mouseHandler.isMouseGrabbed(),camera.cameraRelative());
            camera.shiftLock();
            com.roblocraft.client.ui.UiConfig.shiftLockEnabled = allowed;
            camera.zoomBy(-100);
            AutotestResults.check("physics","first_person_zoom",camera.firstPerson()&&mc.mouseHandler.isMouseGrabbed(),camera.firstPerson());
            camera.zoomBy(100);
            RobloxPlayerState.INSTANCE.toggle();
            AutotestResults.check("physics","vanilla_toggle",!RobloxPlayerState.INSTANCE.active()&&Math.abs(mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT)-.6)<1e-6,RobloxPlayerState.INSTANCE.active());
        }
        if (ticks == 110) {
            var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                AutotestResults.check("physics","server_vanilla",!com.roblocraft.RobloxServer.enabled(player)&&Math.abs(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT)-.6)<1e-6,player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT));
            });
            RobloxPlayerState.INSTANCE.toggle();
        }
        if (ticks == 115) {
            var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                AutotestResults.check("physics","server_roblox",com.roblocraft.RobloxServer.enabled(player)&&Math.abs(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT)-.72)<1e-6,player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT));
            });
        }
        if (ticks == 120) { AutotestResults.finish("physics"); Roblocraft.LOGGER.info("[RoblocraftTest] stopping cleanly"); mc.stop(); }
    }
}
