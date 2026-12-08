package com.roblocraft.mixin.client;

import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable=true)
    private void robloxShift(long window, int key, int scan, int action, int mods, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ClientInput.key(key,action)){ci.cancel();return;}
        com.roblocraft.client.ui.ChatWindow.repeat=action==GLFW.GLFW_REPEAT;
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.F3xClient.key(key,action,mods)){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.gear.GearClient.rotateKey(key,action)){ci.cancel();return;}
        if(window==mc.getWindow().getWindow()&&com.roblocraft.client.ui.DeveloperConsole.key(key,action)){ci.cancel();return;}
        if(window==mc.getWindow().getWindow() && com.roblocraft.client.ui.CoreGui.key(key,action)){ci.cancel();return;}
        if (window == mc.getWindow().getWindow() && mc.screen == null && RobloxCamera.INSTANCE.active() && action == GLFW.GLFW_PRESS) {
            if (key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT) { if ((mc.player == null || !mc.player.isPassenger())) RobloxCamera.INSTANCE.shiftLock(); }
            else if (!com.roblocraft.client.RoblocraftClient.emoteWheelConsumes(mc, key, scan)) RobloxCamera.INSTANCE.key(key);
        }
    }
    /** Chat.lua's '/' hotkey is layout aware (GuiService.processKeyDown checks the modified key): a typed '/' opens the bar when no screen is open. */
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable=true)
    private void robloxSlash(long window, int codePoint, int modifiers, CallbackInfo ci) {
        if(window==Minecraft.getInstance().getWindow().getWindow()){
            try{if(com.roblocraft.client.ui.GuiTextBox.charTyped(codePoint)){ci.cancel();return;}}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui text input failed",ex);}
            if(com.roblocraft.client.ui.ChatWindow.slashTyped(codePoint,modifiers))ci.cancel();
        }
    }
}
