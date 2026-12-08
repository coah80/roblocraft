package com.roblocraft.client;

import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.UiButton;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.roblocraft.client.ui.UiDialogScreen;
import net.minecraft.network.chat.Component;

public final class F3xNoticeScreen extends UiDialogScreen {
    public F3xNoticeScreen(String text){super(text);}
    @Override protected void init(){addRenderableWidget(new UiButton("OK",UiDraw.width()/2-145,UiDraw.height()/2+22,290,22,true,b->onClose()));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void draw(GuiGraphics g,int x,int y,float partial){g.fill(UiDraw.width()/2-150,UiDraw.height()/2-48,UiDraw.width()/2+150,UiDraw.height()/2+49,0xee333333);g.fill(UiDraw.width()/2-150,UiDraw.height()/2-48,UiDraw.width()/2+150,UiDraw.height()/2-46,0xffaaaaaa);UiDraw.wrapped(g,title.getString(),UiDraw.width()/2-139,UiDraw.height()/2-44,278,62,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);}
}
