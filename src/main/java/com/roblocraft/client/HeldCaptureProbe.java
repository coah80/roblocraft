package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.util.function.Consumer;

final class HeldCaptureProbe {
    private static int ticks;
    private static boolean prepared;
    private static int pending;
    private static long shaderReady;
    private static boolean wantShaders;
    private static boolean cycled;
    private static net.minecraft.client.player.RemotePlayer witness;
    private static void shaders(Minecraft mc) {
        if (shaderReady != 0) return;
        try {
            var iris = Class.forName("net.irisshaders.iris.Iris"); var config = iris.getMethod("getIrisConfig").invoke(null);
            boolean enabled = (boolean) config.getClass().getMethod("areShadersEnabled").invoke(config);
            if (enabled == wantShaders) { shaderReady = -1; return; }
            if (wantShaders) config.getClass().getMethod("setShaderPackName", String.class).invoke(config, "ComplementaryReimagined_r5.9.3.zip");
            config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, wantShaders);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
            shaderReady = System.nanoTime() + (wantShaders ? 25_000_000_000L : 15_000_000_000L);
            Roblocraft.LOGGER.info("[HeldCapture] shaders={}, waiting for reload", wantShaders);
        } catch (ReflectiveOperationException e) { Roblocraft.LOGGER.error("[HeldCapture] shader toggle failed", e); shaderReady = -1; }
    }
    private static void server(Minecraft mc, Consumer<net.minecraft.server.level.ServerPlayer> action) {
        var server = mc.getSingleplayerServer(); var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) action.accept(p); });
    }
    private static void hold(Minecraft mc, ItemStack stack) {
        server(mc, p -> p.setItemSlot(EquipmentSlot.MAINHAND, stack));
    }
    private static void shot(Minecraft mc, String name) {
        pending++;
        Roblocraft.LOGGER.info("[HeldCapture] shot={} hand={}", name, mc.player.getMainHandItem());
        Screenshot.grab(mc.gameDirectory, "held-" + (wantShaders ? "shaders-" : "") + name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--; Roblocraft.LOGGER.info("[HeldCapture] screenshot={} {}", name, message.getString());
        }));
    }
    static void tick(Minecraft mc) { tick(mc, false); }
    static void tick(Minecraft mc, boolean shaders) {
        wantShaders = wantShaders || shaders;
        shaders(mc);
        if (shaderReady > 0 && System.nanoTime() < shaderReady) return;
        ticks++;
        if (!prepared) {
            prepared = true;
            mc.options.hideGui = true;
            mc.options.fov().set(70);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720); mc.resizeDisplay();
            if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
            server(mc, p -> {
                var level = p.serverLevel(); p.setGameMode(GameType.SURVIVAL); level.setDayTime(6000);
                for (int x = -8; x <= 8; x++) for (int z = -12; z <= 48; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int y = -60; y <= -54; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                p.teleportTo(.5, -60, .5); p.setYRot(0); p.setXRot(0); p.getInventory().clearContent();
            });
            RobloxCamera.INSTANCE.setView(180, 8, 10);
            Roblocraft.LOGGER.info("[HeldCapture] prepared");
        }
        if (ticks == 20) {
            witness = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("77777777-0000-0000-0000-000000000003"), "HeldWitness"));
            witness.setId(-77779); witness.setPos(2.5, -60, -.5); witness.xo = 2.5; witness.yo = -60; witness.zo = -.5; witness.yBodyRot = 180;
            mc.level.addEntity(witness);
            witness.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE));
        }
        if (ticks == 25) hold(mc, new ItemStack(Items.STONE));
        if (ticks == 40) shot(mc, "stone-tp");
        if (ticks == 45) RobloxCamera.INSTANCE.setView(180, 0, .5f);
        if (ticks == 55) shot(mc, "stone-fp");
        if (ticks == 60) { RobloxCamera.INSTANCE.setView(180, 8, 10); hold(mc, new ItemStack(GearServer.ITEMS.get(GearKind.SWORD))); }
        if (ticks == 75) shot(mc, "sword-tp");
        if (ticks == 80) RobloxCamera.INSTANCE.setView(180, 0, .5f);
        if (ticks == 90) shot(mc, "sword-fp");
        if (ticks == 95) { RobloxCamera.INSTANCE.setView(180, 8, 10); hold(mc, new ItemStack(GearServer.ITEMS.get(GearKind.ROCKET_LAUNCHER))); }
        if (ticks == 110) shot(mc, "rocket-tp");
        if (ticks == 115) RobloxCamera.INSTANCE.setView(180, 0, .5f);
        if (ticks == 125) shot(mc, "rocket-fp");
        if (ticks == 130) { RobloxCamera.INSTANCE.setView(180, 8, 10); hold(mc, new ItemStack(Items.DIAMOND_PICKAXE)); }
        if (ticks == 145) shot(mc, "pickaxe-tp");
        if (ticks == 150) RobloxCamera.INSTANCE.setView(180, 0, .5f);
        if (ticks == 160) shot(mc, "pickaxe-fp");
        if (ticks == 163) RobloxCamera.INSTANCE.setView(180, 8, 10);
        if (ticks == 170) shot(mc, "witness-stone");
        if (ticks == 175) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
        if (ticks == 185) shot(mc, "inventory-pickaxe");
        if (ticks == 190) {
            mc.setScreen(null); if (witness != null) { witness.discard(); witness = null; }
            if (!cycled && !wantShaders) {
                cycled = true; wantShaders = true; shaderReady = 0; prepared = false; ticks = 0;
                Roblocraft.LOGGER.info("[HeldCapture] switching to shaders");
                return;
            }
            Roblocraft.LOGGER.info("[HeldCapture] complete pending={}", pending);
        }
        if (ticks > 205 && pending == 0 && (cycled || wantShaders)) { Roblocraft.LOGGER.info("[HeldCapture] stopping"); mc.stop(); ticks = -100000; }
    }
}
