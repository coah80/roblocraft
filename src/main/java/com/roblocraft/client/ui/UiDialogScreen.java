package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;

public abstract class UiDialogScreen extends RobloxScreen {
    protected UiDialogScreen(String title){super(title);}
    protected abstract void draw(GuiGraphics g,int mx,int my,float partial);
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);draw(g,(int)px(mx),(int)py(my),partial);super.render(g,(int)px(mx),(int)py(my),partial);UiDraw.end(g);
    }
    @Override public boolean mouseClicked(double x,double y,int button){return super.mouseClicked(px(x),py(y),button);}
    @Override public boolean mouseReleased(double x,double y,int button){return super.mouseReleased(px(x),py(y),button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return super.mouseDragged(px(x),py(y),button,px(dx),py(dy));}
}
