package com.roblocraft.client.capture;

import net.minecraft.client.Minecraft;
import java.util.Map;

public final class GearCaptures {
    private static final Map<String, GearCapture> ALL = Map.of(
            "coils", new CoilsCapture(),
            "swords", new SwordsCapture(),
            "ranged", new RangedCapture(),
            "consumables", new ConsumablesCapture(),
            "food", new FoodCapture());
    private static GearCapture active;
    public static boolean enabled() { return scenario() != null; }
    private static String scenario() {
        String s = System.getProperty("roblocraft.autotest.scenario");
        return s != null && s.startsWith("gearcapture-") ? s.substring("gearcapture-".length()) : null;
    }
    private static GearCapture active() {
        if (active == null && scenario() != null) active = ALL.get(scenario());
        return active;
    }
    public static void tick(Minecraft mc) { var c = active(); if (c != null) { c.ticks++; c.tick(mc); } }
    public static boolean forward() { var c = active(); return c != null && c.forward(); }
    public static boolean jump() { var c = active(); return c != null && c.jump(); }
    private GearCaptures() {}
}
