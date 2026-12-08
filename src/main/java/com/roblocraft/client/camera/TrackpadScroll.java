package com.roblocraft.client.camera;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.humanoid.RobloxConstants;
import org.lwjgl.glfw.GLFW;

public final class TrackpadScroll {
    public static final TrackpadScroll INSTANCE = new TrackpadScroll();
    public static final double DEGREES_PER_UNIT = 2.0;
    public static final double PITCH_RATIO = 0.77;
    private static final long LATCH = 250_000_000L;
    private static final double WHOLE = 0.01;
    private long latchUntil;
    private boolean loggedPan, loggedWheel, loggedPinch;
    private int gestureEvents;
    private double gestureX, gestureY, gestureAbsX, gestureAbsY;

    private static boolean fractional(double v) {
        return Math.abs(v - Math.rint(v)) > WHOLE;
    }

    public String lastGesture() {
        return String.format(java.util.Locale.ROOT, "events=%d sumX=%.3f sumY=%.3f absX=%.3f absY=%.3f", gestureEvents, gestureX, gestureY, gestureAbsX, gestureAbsY);
    }

    public static final double PINCH_CLICKS_PER_UNIT = 10;

    public void frame() {
        double magnification = MacInput.takePinch();
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (magnification == 0 || !UiConfig.trackpadCamera || mc.screen != null || !RobloxCamera.INSTANCE.active()) return;
        if (!loggedPinch) { loggedPinch = true; Roblocraft.LOGGER.info("[Trackpad] pinch zoom: magnification={}", magnification); }
        RobloxCamera.INSTANCE.zoomBy(-magnification * PINCH_CLICKS_PER_UNIT * RobloxConstants.CAMERA_WHEEL_STEP);
    }

    public boolean handle(long window, double x, double y, MacInput.Scroll mac) {
        if (!UiConfig.trackpadCamera || x == 0 && y == 0) return false;
        long now = System.nanoTime();
        if (mac != null) {
            if (mac.momentum()) return true;
            if (mac.precise()) { apply(window, x, y, now, "precise"); return true; }
            if (x != 0) apply(window, x, y, now, "horizontal"); else zoomWheel(y);
            return true;
        }
        String reason = x != 0 ? "horizontal" : fractional(y) ? "fractional" : now < latchUntil ? "latched" : null;
        if (reason == null) zoomWheel(y); else apply(window, x, y, now, reason);
        return true;
    }

    private void zoomWheel(double y) {
        if (!loggedWheel) { loggedWheel = true; Roblocraft.LOGGER.info("[Trackpad] scroll classified as mouse wheel: y={}", y); }
        RobloxCamera.INSTANCE.zoomBy(Math.max(-1, Math.min(1, -y)) * RobloxConstants.CAMERA_WHEEL_STEP);
    }

    private void apply(long window, double x, double y, long now, String reason) {
        if (now >= latchUntil) { gestureEvents = 0; gestureX = gestureY = gestureAbsX = gestureAbsY = 0; }
        gestureEvents++; gestureX += x; gestureY += y; gestureAbsX += Math.abs(x); gestureAbsY += Math.abs(y);
        latchUntil = now + LATCH;
        if (!loggedPan) { loggedPan = true; Roblocraft.LOGGER.info("[Trackpad] scroll classified as trackpad pan ({}): x={} y={}", reason, x, y); }
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS) {
            if (y != 0) RobloxCamera.INSTANCE.zoomBy(Math.max(-1, Math.min(1, -y)) * RobloxConstants.CAMERA_WHEEL_STEP);
            return;
        }
        RobloxCamera.INSTANCE.pan(x * DEGREES_PER_UNIT, y * DEGREES_PER_UNIT * PITCH_RATIO);
    }
}
