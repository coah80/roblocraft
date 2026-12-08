package com.roblocraft.mixin.client;

import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
    private void robloxFreeMouse(CallbackInfo ci) {
        if ((com.roblocraft.client.ui.AvatarContextMenu.open() || RobloxCamera.INSTANCE.active() && !RobloxCamera.INSTANCE.wantsGrab()) && Minecraft.getInstance().screen == null) ci.cancel();
    }
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void robloxOrbit(double elapsed, CallbackInfo ci) {
        if (RobloxCamera.INSTANCE.active()) { RobloxCamera.INSTANCE.rotate(accumulatedDX, accumulatedDY); ci.cancel(); }
    }
    @Inject(method = "onPress", at = @At("HEAD"), cancellable=true)
    private void robloxRightDrag(long window, int button, int action, int mods, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if(window==mc.getWindow().getWindow()&&button==GLFW.GLFW_MOUSE_BUTTON_LEFT)com.roblocraft.client.ui.modern.ModernDraw.mouseDown=action==GLFW.GLFW_PRESS;
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ClientInput.button(button,action)){ci.cancel();return;}
        if(window==mc.getWindow().getWindow())com.roblocraft.client.camera.MacInput.pressed(button,action);
        button=window==mc.getWindow().getWindow()?com.roblocraft.client.camera.MacInput.button(button,action,mods):button;
        if(window==mc.getWindow().getWindow()&&(mc.screen==null||mc.screen instanceof com.roblocraft.client.ui.RobloxChatScreen))com.roblocraft.client.ui.ChatWindow.mouseButton(button,action);
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.F3xClient.mouse(button,action)){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ui.AvatarContextMenu.mouse(button,action,mc.mouseHandler.xpos(),mc.mouseHandler.ypos())){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ui.SelfView.mouse(button,action,mc.mouseHandler.xpos(),mc.mouseHandler.ypos())){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&(action==GLFW.GLFW_PRESS?com.roblocraft.client.ui.CoreGui.click(mc.mouseHandler.xpos(),mc.mouseHandler.ypos(),button):action==GLFW.GLFW_RELEASE&&com.roblocraft.client.ui.CoreGui.release(mc.mouseHandler.xpos(),mc.mouseHandler.ypos(),button))){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ui.AvatarContextMenu.world(button,action,mc.mouseHandler.xpos(),mc.mouseHandler.ypos())){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&button==GLFW.GLFW_MOUSE_BUTTON_LEFT&&action==GLFW.GLFW_RELEASE){com.roblocraft.luau.client.ToolClient.release();if(!com.roblocraft.client.gear.GearClient.mcMode(mc))com.roblocraft.client.gear.GearClient.release();}
        if (window == mc.getWindow().getWindow() && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && com.roblocraft.client.camera.RightClickInput.button(action == GLFW.GLFW_PRESS, mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), System.nanoTime())) ci.cancel();
    }
    @Inject(method = "onMove", at = @At("HEAD"), cancellable=true)
    private void robloxLockOrbit(long window,double x,double y,CallbackInfo ci) {
        var mc=Minecraft.getInstance();
        if(window==mc.getWindow().getWindow()&&"LockCenter".equals(RobloxCamera.INSTANCE.cursorMode)&&mc.screen==null)GLFW.glfwSetCursorPos(window,mc.getWindow().getScreenWidth()/2.0,mc.getWindow().getScreenHeight()/2.0);
        if(window==mc.getWindow().getWindow()&&"LockCurrentPosition".equals(RobloxCamera.INSTANCE.cursorMode)&&mc.screen==null)GLFW.glfwSetCursorPos(window,RobloxCamera.INSTANCE.lockX,RobloxCamera.INSTANCE.lockY);
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ClientInput.move(x,y,x-mc.mouseHandler.xpos(),y-mc.mouseHandler.ypos()))ci.cancel();
        if(window==Minecraft.getInstance().getWindow().getWindow()&&RobloxCamera.INSTANCE.orbitMove(x,y))ci.cancel();
    }
    @Inject(method = "onMove", at = @At("TAIL"))
    private void robloxTrackMove(long window,double x,double y,CallbackInfo ci) {
        if(window==Minecraft.getInstance().getWindow().getWindow())com.roblocraft.client.camera.RightClickInput.move(x,y,System.nanoTime());
    }
    @Inject(method = "releaseMouse", at = @At("HEAD"), cancellable=true)
    private void robloxRestoreCursor(CallbackInfo ci) {
        if(RobloxCamera.INSTANCE.releaseOrbitMouse())ci.cancel();
    }
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void robloxZoom(long window, double x, double y, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        var mac = window == mc.getWindow().getWindow() && com.roblocraft.client.camera.MacInput.active() ? com.roblocraft.client.camera.MacInput.matchScroll(x, y) : null;
        if (window == mc.getWindow().getWindow() && mc.screen == null && com.roblocraft.client.ui.AvatarContextMenu.scrolled(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), y)) { ci.cancel(); return; }
        if (window == mc.getWindow().getWindow() && com.roblocraft.client.ui.CoreGui.listScrolled(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), y)) { ci.cancel(); return; }
        if (window == mc.getWindow().getWindow() && mc.screen == null && com.roblocraft.client.ui.CoreGui.active() && !mc.options.hideGui && com.roblocraft.client.ui.ChatWindow.wheel(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), y)) { ci.cancel(); return; }
        if (window == mc.getWindow().getWindow() && com.roblocraft.client.ClientInput.wheel(y)) { ci.cancel(); return; }
        if (window == mc.getWindow().getWindow() && mc.screen == null && RobloxCamera.INSTANCE.active()) {
            if (com.roblocraft.client.camera.TrackpadScroll.INSTANCE.handle(window, x, y, mac)) { ci.cancel(); return; }
            if (y != 0) RobloxCamera.INSTANCE.zoomBy(Math.max(-1, Math.min(1, -y)) * com.roblocraft.humanoid.RobloxConstants.CAMERA_WHEEL_STEP);
            ci.cancel();
        }
    }
}
