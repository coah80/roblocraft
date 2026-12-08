package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;

/**
 * Manual capture run for the options menu: every settings tab at Minecraft GUI scale 2 at 4K (3840x2160).
 * Launch with: ./gradlew runClient -Pautotest -PautotestScenario=menucapture. Shots land in run/screenshots/menu-*.png.
 * No checks: this only produces evidence for visual review.
 */
final class MenuCaptureProbe {
    private static final String[] TABS = {"Avatar", "Controls", "Gameplay", "Graphics", "API key tutorial"};
    private static final int[][] SIZES = {{2, 3840, 2160}};
    private static int ticks, step, pending, tab = -1;

    static void tick(Minecraft mc) {
        ticks++;
        mc.getToasts().clear();
        int size = step / TABS.length, index = step % TABS.length;
        if (size >= SIZES.length) { if (pending == 0 && ticks > 10) { Roblocraft.LOGGER.info("[MenuCapture] complete"); mc.stop(); } return; }
        // Windows can clamp a window larger than the monitor, so keep asking for the exact size before any shot.
        if (ticks > 1 && ticks < 20 && mc.getWindow().getWidth() != SIZES[size][1]) {
            org.lwjgl.glfw.GLFW.glfwSetWindowPos(mc.getWindow().getWindow(), 0, 0);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), SIZES[size][1], SIZES[size][2]);
            mc.resizeDisplay();
            ticks = 2;
        }
        if (ticks == 1) {
            mc.options.hideGui = false;
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), SIZES[size][1], SIZES[size][2]);
            mc.resizeDisplay();
            mc.options.guiScale().set(SIZES[size][0]);
            mc.resizeDisplay();
            mc.setScreen(new RoblocraftSettingsScreen(null));
            tab = -1;
        }
        if (ticks == 20 && tab != index) {
            tab = index;
            mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getMessage().getString().equals(TABS[index])).findFirst().orElseThrow().onPress();
        }
        if (ticks == (index == 0 ? 120 : 40)) shot(mc, "menu-" + TABS[index].toLowerCase().replace(' ', '-') + "-scale" + SIZES[size][0]);
        if (ticks == (index == 0 ? 125 : 45)) {
            step++;
            ticks = index == TABS.length - 1 ? 0 : 19;
            if (ticks == 0) mc.setScreen(null);
        }
    }

    private static void shot(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--; Roblocraft.LOGGER.info("[MenuCapture] screenshot={} {} guiScale={} window={}x{}", name, message.getString(), mc.getWindow().getGuiScale(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
        }));
    }
}
