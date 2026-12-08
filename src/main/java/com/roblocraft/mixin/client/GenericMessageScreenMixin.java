package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;

/** The message screens of opening a world (reading data, loading resources, starting the server) and of saving it on the way out become the Roblox loading screen; any other message keeps its vanilla look. */
@Mixin(GenericMessageScreen.class)
public abstract class GenericMessageScreenMixin extends Screen {
    protected GenericMessageScreenMixin(Component title){super(title);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        String key=getTitle().getContents() instanceof TranslatableContents t?t.getKey():"";
        if(LoadingScreens.enabled()&&(key.equals("selectWorld.data_read")||key.equals("selectWorld.resource_load")||key.equals("menu.loadingLevel")||key.equals("menu.savingLevel"))){LoadingScreens.screen(g,LoadingScreens.voice(getTitle()),-1,null,false,LoadingScreens.ux(mx),LoadingScreens.uy(my));return;}
        super.render(g,mx,my,partial);
    }
}
