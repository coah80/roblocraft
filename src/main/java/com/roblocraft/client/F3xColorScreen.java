package com.roblocraft.client;

import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.UiButton;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.roblocraft.client.ui.UiDialogScreen;
import net.minecraft.network.chat.Component;
import java.awt.Color;

public final class F3xColorScreen extends UiDialogScreen {
    private float hue,saturation,value;
    private int dragging;
    private final java.util.function.IntConsumer apply;
    public F3xColorScreen(int rgb){this(rgb,c->{F3xClient.color=c;F3xClient.send("paint",0,0,0);});}
    public F3xColorScreen(int rgb,java.util.function.IntConsumer apply){super("CUSTOM COLOR");this.apply=apply;float[] hsv=Color.RGBtoHSB(rgb>>16&255,rgb>>8&255,rgb&255,null);hue=hsv[0];saturation=hsv[1];value=hsv[2];}
    @Override protected void init(){addRenderableWidget(new UiButton("OK",UiDraw.width()/2-105,UiDraw.height()/2+93,100,20,true,b->{int c=Color.HSBtoRGB(hue,saturation,value)&0xffffff;onClose();apply.accept(c);}));addRenderableWidget(new UiButton("CANCEL",UiDraw.width()/2+5,UiDraw.height()/2+93,100,20,true,b->onClose()));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void draw(GuiGraphics g,int x,int y,float partial){int ox=UiDraw.width()/2-105,oy=UiDraw.height()/2-90;g.fill(ox-12,oy-31,ox+223,oy+212,0xef333333);UiDraw.text(g,"CUSTOM COLOR",ox,oy-31,210,31,14,0xffffffff,true,XAlign.LEFT,YAlign.CENTER);for(int px=0;px<180;px+=2)for(int py=0;py<140;py+=2)g.fill(ox+px,oy+py,ox+px+2,oy+py+2,Color.HSBtoRGB(px/180f,1-py/140f,value));for(int py=0;py<140;py++)g.fill(ox+193,oy+py,ox+210,oy+py+1,Color.HSBtoRGB(hue,saturation,1-py/140f));g.fill(ox+(int)(hue*180)-2,oy+(int)((1-saturation)*140)-2,ox+(int)(hue*180)+2,oy+(int)((1-saturation)*140)+2,0xffffffff);g.fill(ox+191,oy+(int)((1-value)*140),ox+212,oy+(int)((1-value)*140)+2,0xffffffff);UiDraw.text(g,String.format(java.util.Locale.ROOT,"H %.0f   S %.0f%%   V %.0f%%",hue*360,saturation*100,value*100),ox,oy+140,210,26,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);g.fill(ox,oy+166,ox+210,oy+177,Color.HSBtoRGB(hue,saturation,value));}
    private void update(double x,double y){int ox=UiDraw.width()/2-105,oy=UiDraw.height()/2-90;if(dragging==1){hue=(float)Math.clamp((x-ox)/180,0,1);saturation=1-(float)Math.clamp((y-oy)/140,0,1);}else if(dragging==2)value=1-(float)Math.clamp((y-oy)/140,0,1);}
    @Override public boolean mouseClicked(double x,double y,int button){int ox=UiDraw.width()/2-105,oy=UiDraw.height()/2-90;double px=px(x),py=py(y);if(button==0&&py>=oy&&py<=oy+140){if(px>=ox&&px<=ox+180)dragging=1;else if(px>=ox+191&&px<=ox+212)dragging=2;if(dragging!=0){update(px(x),py(y));return true;}}return super.mouseClicked(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(dragging!=0){update(px(x),py(y));return true;}return super.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int button){dragging=0;return super.mouseReleased(x,y,button);}
}
