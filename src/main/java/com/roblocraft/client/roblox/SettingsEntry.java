package com.roblocraft.client.roblox;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class SettingsEntry {
    private static final ResourceLocation BUTTON_TEXTURE = ResourceLocation.fromNamespaceAndPath("roblocraft", "textures/ui/settings_button.png");

    public static void initialize() {
        ScreenEvents.AFTER_INIT.register((client,screen,width,height)->{
            if(!(screen instanceof TitleScreen)&&!(screen instanceof PauseScreen))return;
            var buttons=Screens.getButtons(screen);
            var options=buttons.stream().filter(b->b.getMessage().equals(Component.translatable("menu.options"))).findFirst().orElse(null);
            if(options==null||options.getWidth()<60)return;
            var above=buttons.stream().filter(b->b.getY()<options.getY()&&b.getX()==options.getX())
                    .max(java.util.Comparator.comparingInt(AbstractWidget::getY)).orElse(null);
            var spot=place(screen,options,above);
            if(spot==null)return;
            int x=spot[0],y=spot[1];
            var button=new Button(x,y,20,20,Component.literal("Roblocraft settings"),b->client.setScreen(new RoblocraftSettingsScreen(screen)),supplier->supplier.get()){
                @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
                    g.flush();
                    Minecraft.getInstance().getTextureManager().getTexture(BUTTON_TEXTURE).setFilter(true,false);
                    RenderSystem.enableBlend();
                    g.blit(BUTTON_TEXTURE,getX(),getY(),getWidth(),getHeight(),0,0,160,160,160,160);
                    RenderSystem.disableBlend();
                    if(isHoveredOrFocused())g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),0x26FFFFFF);
                }
                @Override public void renderString(GuiGraphics g,net.minecraft.client.gui.Font font,int color){}
            };
            button.setTooltip(Tooltip.create(Component.literal("Roblocraft settings")));buttons.add(button);
        });
    }

    private static int[] place(Screen screen,AbstractWidget options,AbstractWidget above){
        int x=(above==null?options.getX():above.getX())-24;
        int y=above==null?options.getY()-24:above.getY();
        if(isFree(screen,x,y))return new int[]{x,y};
        y=options.getY();
        x=options.getX()-48;
        while(x>=0&&!isFree(screen,x,y))x-=24;
        return isFree(screen,x,y)?new int[]{x,y}:null;
    }

    private static boolean isFree(Screen screen,int x,int y){
        if(x<0||y<0||x+20>screen.width||y+20>screen.height)return false;
        for(var child:screen.children()){
            if(child instanceof AbstractWidget widget&&widget.visible
                    &&x<widget.getX()+widget.getWidth()&&x+20>widget.getX()
                    &&y<widget.getY()+widget.getHeight()&&y+20>widget.getY())return false;
        }
        return true;
    }
}
