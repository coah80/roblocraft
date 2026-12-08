package com.roblocraft.client.place;

import com.roblocraft.luau.mc.PlaceImportPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public final class PlaceProgress {
    private PlaceProgress() {}

    private static volatile String place;
    private static volatile int percent = -1;

    public static boolean active() { return place != null; }
    public static int percent() { return percent; }
    public static String text() {
        String p = place;
        if (p == null) return "";
        String t = "Importing " + p + ": terrain";
        return percent < 0 ? t : t + " " + percent + "%";
    }

    public static void receive(PlaceImportPayload payload) {
        place = payload.active() ? (payload.place().isEmpty() ? "place" : payload.place()) : null;
        percent = payload.active() ? Math.max(0, payload.percent()) : -1;
    }

    public static void clear() { place = null; percent = -1; }

    public static void vanillaOverlay(GuiGraphics g) {
        if (!active()) return;
        var mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, 0xB0000000);
        g.drawCenteredString(mc.font, Component.literal(text()), w / 2, h / 2 - 10, 0xFFFFFFFF);
        int bw = Math.min(200, w - 40);
        g.fill(w / 2 - bw / 2, h / 2 + 6, w / 2 + bw / 2, h / 2 + 12, 0xFF3A3A3A);
        if (percent > 0) g.fill(w / 2 - bw / 2, h / 2 + 6, w / 2 - bw / 2 + bw * percent / 100, h / 2 + 12, 0xFF00A2FF);
    }
}
