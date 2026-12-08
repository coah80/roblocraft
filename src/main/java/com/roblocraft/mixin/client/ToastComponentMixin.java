package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ToastComponent.class)
public abstract class ToastComponentMixin {
    @Inject(method="addToast",at=@At("HEAD"),cancellable=true)
    private void add(Toast toast,CallbackInfo ci){if(CoreGui.active()){RobloxNotifications.add(toast);ci.cancel();}}
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void render(GuiGraphics g,CallbackInfo ci){if(CoreGui.active()){ci.cancel();}}
    @Inject(method="getToast",at=@At("HEAD"),cancellable=true)
    private <T extends Toast> void get(Class<? extends T> type,Object token,CallbackInfoReturnable<T> ci){if(CoreGui.active())ci.setReturnValue(RobloxNotifications.find(type,token));}
    @Inject(method="clear",at=@At("HEAD"))
    private void clear(CallbackInfo ci){RobloxNotifications.clear();}
}
