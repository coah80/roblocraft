package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import com.roblocraft.client.loading.LoadingSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Connecting to a server shows the Roblox loading screen with the server name, address and favicon. The vanilla Cancel button stays in the
 * widget list but hidden: the 2016 CloseButton (and Esc once it has faded in) presses it, so aborting works exactly as before.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin extends Screen {
    protected ConnectScreenMixin(Component title){super(title);}
    @Shadow private Component status;
    @Unique private Button robloxCancel;
    @Inject(method="startConnecting",at=@At("HEAD"))
    private static void robloxServer(Screen parent,Minecraft mc,ServerAddress address,ServerData data,boolean quickPlay,TransferState transfer,CallbackInfo ci){LoadingSession.server(data);}
    @Inject(method="init",at=@At("TAIL"))
    private void robloxHideCancel(CallbackInfo ci){if(!LoadingScreens.enabled())return;for(var child:children())if(child instanceof Button button){button.visible=false;robloxCancel=button;}}
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void robloxRender(GuiGraphics g,int mx,int my,float partial,CallbackInfo ci){if(!LoadingScreens.enabled())return;LoadingScreens.screen(g,LoadingScreens.voice(status),-1,null,true,LoadingScreens.ux(mx),LoadingScreens.uy(my));ci.cancel();}
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&robloxCancel!=null&&LoadingScreens.cancelAt(LoadingScreens.ux(mx),LoadingScreens.uy(my))){robloxCancel.onPress();return true;}
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ESCAPE&&robloxCancel!=null&&LoadingSession.cancelActive()){robloxCancel.onPress();return true;}
        return super.keyPressed(key,scan,mods);
    }
}
