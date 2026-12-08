package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.lwjgl.glfw.GLFW;

final class SettingsCaptureProbe {
    private static final String[] TABS = {"Avatar", "Controls", "Gameplay", "Graphics", "API key tutorial"};
    private static final int[][] SIZES = {{1920, 1080}, {1280, 720}, {854, 480}};
    private static int ticks, step, pending, tab = -1;

    static void tick(Minecraft mc) {
        ticks++;
        mc.getToasts().clear();
        int size = step / (TABS.length + 2), index = step % (TABS.length + 2);
        if (size >= SIZES.length) { if (pending == 0 && ticks > 10) { Roblocraft.LOGGER.info("[SettingsCapture] complete"); mc.stop(); } return; }
        if (ticks == 1) {
            mc.options.hideGui = false;
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), SIZES[size][0], SIZES[size][1]);
            mc.resizeDisplay();
            tab = -1;
        }
        if (ticks == 20) {
            if (index == 0) mc.setScreen(new PauseScreen(true));
            else if (index == 1) mc.setScreen(new TitleScreen());
            else if (!(mc.screen instanceof RoblocraftSettingsScreen)) mc.setScreen(new RoblocraftSettingsScreen(null));
            if (index >= 2 && tab != index - 2) {
                tab = index - 2;
                mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(button -> button.getMessage().getString().equals(TABS[tab])).findFirst().orElseThrow().onPress();
            }
        }
        if (ticks == (index == 2 ? 120 : 40)) {
            String name = index == 0 ? "pause" : index == 1 ? "title" : TABS[index - 2].toLowerCase().replace(' ', '-');
            shot(mc, "settings-" + name + "-" + SIZES[size][0] + "x" + SIZES[size][1]);
        }
        if (ticks == (index == 2 ? 125 : 45)) {
            step++;
            ticks = index == TABS.length + 1 ? 0 : 19;
            if (ticks == 0) mc.setScreen(null);
        }
    }

    private static void shot(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--; Roblocraft.LOGGER.info("[SettingsCapture] screenshot={} {} window={}x{}", name, message.getString(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
        }));
    }
}
