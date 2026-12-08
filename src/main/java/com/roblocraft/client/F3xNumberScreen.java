package com.roblocraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import com.roblocraft.client.ui.UiDialogScreen;
import net.minecraft.network.chat.Component;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.UiButton;
import com.roblocraft.client.ui.UiEditBox;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import java.util.function.DoubleConsumer;

public final class F3xNumberScreen extends UiDialogScreen {
    private final double value;
    private final DoubleConsumer apply;
    private EditBox input;
    public F3xNumberScreen(String label,double value,DoubleConsumer apply){super(label);this.value=value;this.apply=apply;}
    @Override protected void init(){input=new UiEditBox(font,UiDraw.width()/2-80,UiDraw.height()/2-15,160,20,title);input.setValue(Double.toString(value));addRenderableWidget(input);setInitialFocus(input);input.setHighlightPos(0);addRenderableWidget(new UiButton("Apply",UiDraw.width()/2-80,UiDraw.height()/2+15,77,20,false,b->submit()));addRenderableWidget(new UiButton("Cancel",UiDraw.width()/2+3,UiDraw.height()/2+15,77,20,false,b->onClose()));}
    private void submit(){try{double v=Double.parseDouble(input.getValue());if(!Double.isFinite(v))throw new NumberFormatException();onClose();apply.accept(v);}catch(NumberFormatException e){input.setTextColor(0xff5555);}}
    @Override public boolean keyPressed(int key,int scan,int mods){if(key==257){submit();return true;}return super.keyPressed(key,scan,mods);}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void draw(GuiGraphics g,int x,int y,float partial){g.fill(UiDraw.width()/2-95,UiDraw.height()/2-48,UiDraw.width()/2+95,UiDraw.height()/2+47,0xee222222);UiDraw.text(g,title.getString(),UiDraw.width()/2-95,UiDraw.height()/2-48,190,30,14,0xffffffff,true,XAlign.CENTER,YAlign.CENTER);}
}
