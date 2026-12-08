package com.roblocraft.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class UiButton extends Button {
    /** MENU* are the 2016 SettingsHub widgets: MenuButton 9-slice buttons (blue MenuButtonSelected on hover, no pressed art) and hub bar tabs; the rest is the Minecraft-style look the F3X dialogs keep. */
    public enum Style{NORMAL,PRIMARY,TAB,TAB_SELECTED,MENU,MENU_TAB,MENU_TAB_SELECTED}
    private final boolean bold;
    /** MouseButton1Click: a MENU* button fires on release over the button the press began on. */
    private boolean armed;
    private Style style;
    public UiButton(String text,int x,int y,int w,int h,boolean bold,OnPress action){this(text,x,y,w,h,bold,Style.NORMAL,action);}
    public UiButton(String text,int x,int y,int w,int h,boolean bold,Style style,OnPress action){
        super(x,y,w,h,Component.literal(text),action,DEFAULT_NARRATION);this.bold=bold;this.style=style;
    }
    public void setStyle(Style style){this.style=style;}
    private static boolean mouseDown(){return GLFW.glfwGetMouseButton(Minecraft.getInstance().getWindow().getWindow(),GLFW.GLFW_MOUSE_BUTTON_LEFT)==GLFW.GLFW_PRESS;}
    private boolean menu(){return style==Style.MENU||style==Style.MENU_TAB||style==Style.MENU_TAB_SELECTED;}
    @Override public void onClick(double x,double y){if(menu())armed=true;else super.onClick(x,y);}
    @Override public void onRelease(double x,double y){if(!armed)return;armed=false;if(isMouseOver(x,y))onPress();}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int x=getX(),y=getY(),r=x+getWidth(),b=y+getHeight();
        if(style==Style.MENU){UiDraw.menuButton(g,x,y,getWidth(),getHeight(),active&&isHovered(),active?1f:.2f);UiDraw.wrappedFlat(g,getMessage().getString(),x,y,getWidth(),getHeight()-8,24,(active?0xFF:0x33)<<24|0xFFFFFF,true,XAlign.CENTER,YAlign.CENTER);return;}
        if(style==Style.MENU_TAB||style==Style.MENU_TAB_SELECTED){boolean selected=style==Style.MENU_TAB_SELECTED;UiDraw.fittedFlat(g,getMessage().getString(),x+4,y,getWidth()-8,getHeight(),24,(selected?0xFF:0x80)<<24|0xFFFFFF,true,XAlign.CENTER,YAlign.CENTER);if(selected)UiDraw.menuSelection(g,x,y+54,getWidth(),6);return;}
        boolean hover=active&&isHoveredOrFocused(),pressed=active&&isHovered()&&mouseDown();
        if(style==Style.TAB||style==Style.TAB_SELECTED){
            boolean selected=style==Style.TAB_SELECTED;
            if(selected){UiDraw.fill(g,x,y,r,b,UiDraw.PANEL);UiDraw.fill(g,x,b-3,r,b,UiDraw.ACCENT);}
            else if(hover)UiDraw.fill(g,x,y,r,b,0xFF2B2B2B);
            UiDraw.text(g,getMessage().getString(),x,y,getWidth(),getHeight(),14,selected?0xFFFFFFFF:hover?0xFFE6E6E6:0xFFA8A8A8,selected||bold,XAlign.CENTER,YAlign.CENTER);
            return;
        }
        int fill,light,dark,color;boolean heavy=bold;
        if(!active){fill=0xFF2A2A2A;light=0xFF363636;dark=0xFF1A1A1A;color=0xFF8C8C8C;}
        else if(style==Style.PRIMARY){fill=hover?0xFF2AA9F5:0xFF0F8FE0;light=hover?0xFF86D6FF:0xFF5CC2FF;dark=0xFF0A5C98;color=0xFFFFFFFF;heavy=true;}
        else{fill=hover?0xFF4B4B4B:0xFF3B3B3B;light=hover?0xFF727272:0xFF5E5E5E;dark=0xFF1B1B1B;color=0xFFFFFFFF;}
        if(pressed){int swap=light;light=dark;dark=swap;fill=style==Style.PRIMARY?0xFF0B78BE:0xFF303030;}
        UiDraw.frame(g,x,y,r,b,fill,light,dark);
        UiDraw.text(g,getMessage().getString(),x,y+(pressed?1:0),getWidth(),getHeight(),14,color,heavy,XAlign.CENTER,YAlign.CENTER);
    }
}
