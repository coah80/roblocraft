package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.ArrayList;
import java.util.List;

/** Disconnects show the 2016 ErrorFrame over the loading frame; the vanilla buttons are hidden and drawn as 2016 menu buttons that press them. */
@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {
    protected DisconnectedScreenMixin(Component title){super(title);}
    @Shadow @Final private DisconnectionDetails details;
    @Unique private final List<Button> robloxButtons=new ArrayList<>();
    @Inject(method="init",at=@At("TAIL"))
    private void robloxHideButtons(CallbackInfo ci){robloxButtons.clear();if(!LoadingScreens.enabled())return;for(var child:children())if(child instanceof Button button){button.visible=false;robloxButtons.add(button);}}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){if(!LoadingScreens.enabled()){super.render(g,mx,my,partial);return;}LoadingScreens.error(g,getTitle().getString(),details.reason().getString(),robloxButtons,LoadingScreens.ux(mx),LoadingScreens.uy(my));}
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&LoadingScreens.enabled()){int index=LoadingScreens.errorButtonAt(LoadingScreens.ux(mx),LoadingScreens.uy(my),details.reason().getString(),robloxButtons.size());if(index>=0){robloxButtons.get(index).onPress();return true;}}
        return super.mouseClicked(mx,my,button);
    }
}
