package com.roblocraft.client.ui.modern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

abstract class MenuPage {
    final ModernMenu menu;
    final Minecraft minecraft=Minecraft.getInstance();
    MenuPage(ModernMenu menu){this.menu=menu;}
    abstract int canvas();
    abstract void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down);
    String target(float x,float y,int mx,int my){return null;}
    void fire(String id){}
    boolean press(String id,float x,float y,int mx,int my){return false;}
    void drag(float x,int mx){}
    void release(){}
    boolean key(int key,int mods){return false;}
    boolean chars(char c){return false;}
    void clicked(){}
    void tick(){}
    void closed(){}
    void overlay(GuiGraphics g,int mx,int my,String hover){}
    String overlayTarget(int mx,int my){return null;}
    boolean scrolled(int mx,int my,double dy){return false;}
    static boolean in(int x,int y,float bx,float by,float w,float h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
}
