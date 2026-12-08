package com.roblocraft.client.ui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public abstract class RobloxScreen extends Screen {
    protected RobloxScreen(String title){super(Component.literal(title));}
    protected double px(double x){return x*minecraft.getWindow().getGuiScale()/UiConfig.scale();}
    protected double py(double y){return y*minecraft.getWindow().getGuiScale()/UiConfig.scale();}
    public void renderBackground(GuiGraphics g,int x,int y,float partial){}
    protected static boolean in(double x,double y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
    protected static String edit(String s,int key,int mods){
        if(key==GLFW.GLFW_KEY_BACKSPACE)return s.isEmpty()?s:s.substring(0,s.offsetByCodePoints(s.length(),-1));
        if(pasteChord(key,mods))return s+clipboard();
        return s;
    }
    /** TextBox.cpp paste: Ctrl+V only, {@code event->mod == ctrl} exactly (Ctrl+Shift+V does nothing). */
    protected static boolean pasteChord(int key,int mods){return key==GLFW.GLFW_KEY_V&&(mods&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SHIFT|GLFW.GLFW_MOD_ALT|GLFW.GLFW_MOD_SUPER))==GLFW.GLFW_MOD_CONTROL;}
    /** The clipboard as a single line (the engine would insert a raw newline, which has no use in a one-line box). */
    protected static String clipboard(){return net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n]","");}
}
