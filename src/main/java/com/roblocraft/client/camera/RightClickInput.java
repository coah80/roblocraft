package com.roblocraft.client.camera;

import com.roblocraft.mixin.client.MinecraftAccess;
import net.minecraft.client.Minecraft;

public final class RightClickInput {
    private static final RightClickGesture GESTURE = new RightClickGesture();
    private static double pressX, pressY;
    public static boolean tracking() { return GESTURE.state()!=RightClickGesture.State.IDLE; }
    public static boolean button(boolean down, double x, double y, long now) {
        var mc=Minecraft.getInstance();
        var camera=RobloxCamera.INSTANCE;
        if (down) {
            if (!camera.active() || camera.cameraRelative() || mc.screen!=null || mc.getOverlay()!=null) return false;
            double[] cursorX=new double[1],cursorY=new double[1];
            org.lwjgl.glfw.GLFW.glfwGetCursorPos(mc.getWindow().getWindow(),cursorX,cursorY);
            pressX=cursorX[0]; pressY=cursorY[0]; GESTURE.press(pressX,pressY,now);
            mc.options.keyUse.setDown(false);
        } else {
            if (!tracking()) return false;
            boolean tap=GESTURE.release(x,y,now);
            camera.orbit(false);
            mc.options.keyUse.setDown(false);
            if (mc.player!=null && mc.player.isUsingItem()) mc.gameMode.releaseUsingItem(mc.player);
            if (tap && camera.active() && mc.screen==null) {
                camera.pick(1);
                ((MinecraftAccess)mc).robloxUse();
            }
        }
        return true;
    }
    public static void move(double x,double y,long now) {
        var previous=GESTURE.state();
        var next=GESTURE.update(x,y,now);
        if (previous!=next && next==RightClickGesture.State.ORBIT) {
            RobloxCamera.INSTANCE.orbitAt(pressX,pressY);
            RobloxCamera.INSTANCE.rotate(x-pressX,y-pressY);
        } else if (next==RightClickGesture.State.HOLD) Minecraft.getInstance().options.keyUse.setDown(true);
    }
    public static void tick() {
        if (!tracking()) return;
        var mc=Minecraft.getInstance();
        if (!RobloxCamera.INSTANCE.active() || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive() || RobloxCamera.INSTANCE.cameraRelative()) { cancel(); return; }
        move(mc.mouseHandler.xpos(),mc.mouseHandler.ypos(),System.nanoTime());
    }
    public static void cancel() {
        if (!tracking()) return;
        GESTURE.cancel();
        var mc=Minecraft.getInstance();
        mc.options.keyUse.setDown(false);
        RobloxCamera.INSTANCE.orbit(false);
        if(mc.player!=null && mc.gameMode!=null && mc.player.isUsingItem())mc.gameMode.releaseUsingItem(mc.player);
    }
}
