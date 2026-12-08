package com.roblocraft.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class UiEditBox extends EditBox {
    /** DARK is the Minecraft-style inset the F3X dialogs keep; ROBLOX is the 2016 TextBox (Utility.lua AddNewRow TextBox + engine TextBox.cpp). */
    public enum Skin{DARK,ROBLOX}
    private int color=0xffffffff,anchor,first;
    private Skin skin=Skin.DARK;
    private java.util.function.BooleanSupplier mask;
    private boolean wasFocused,caretShown;
    private long lastSwap,heldSince,lastRepeat;
    private int heldKey=-1;
    public UiEditBox(Font font,int x,int y,int w,int h,Component title){super(font,x,y,w,h,title);}
    /** ROBLOX skin: translucent grey box, dark SourceSans 24 text, no selection, 1 px full-line caret blinking every 0.3 s. */
    public UiEditBox roblox(){skin=Skin.ROBLOX;color=0xFF313131;return this;}
    /** Shows {@code *} instead of the text while the supplier is true (the API key box). */
    public UiEditBox masked(java.util.function.BooleanSupplier mask){this.mask=mask;return this;}
    private boolean rbx(){return skin==Skin.ROBLOX;}
    private int size(){return rbx()?24:14;}
    private int pad(){return rbx()?0:6;}
    @Override public void setTextColor(int color){super.setTextColor(color);this.color=0xff000000|color;}
    /** TextBox has no selection: the highlight always collapses onto the caret. */
    @Override public void setHighlightPos(int pos){super.setHighlightPos(rbx()?getCursorPosition():pos);anchor=Math.clamp(rbx()?getCursorPosition():pos,0,getValue().length());}
    private String shown(int a,int b){String text=getValue().substring(a,b);return mask!=null&&mask.getAsBoolean()?"*".repeat(text.length()):text;}
    @Override public boolean mouseClicked(double x,double y,int button){if(button==0&&x>=getX()&&x<getX()+getWidth()&&y>=getY()&&y<getY()+getHeight()){setFocused(true);moveCursorTo(indexAt(x),!rbx()&&net.minecraft.client.gui.screens.Screen.hasShiftDown());return true;}return super.mouseClicked(x,y,button);}
    /** TypesetterBitmap: the caret goes before glyph i when the click is left of glyphEnd - 0.33*advance, else after it (DARK keeps the old before-the-glyph rule). */
    private int indexAt(double x){int length=getValue().length(),index=first;double rel=x-getX()-pad();
        while(index<length){int end=UiDraw.width(shown(first,index+1),size(),false),advance=end-UiDraw.width(shown(first,index),size(),false);if(rbx()?rel<end-.33*advance:end>=rel)break;index++;}
        return index;}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return !rbx()&&super.mouseDragged(x,y,button,dx,dy);}
    /** TextBox.cpp: no Ctrl+A/C/X, Home/End or shift-select; Enter releases focus (enterPressed), Escape releases it without; OS key repeat is replaced by the engine's 0.5 s delay / 0.05 s timer. */
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(!rbx())return super.keyPressed(key,scan,modifiers);
        if(!isFocused())return false;
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER||key==GLFW.GLFW_KEY_ESCAPE){setFocused(false);return true;}
        if(key==heldKey)return true;
        heldKey=key;heldSince=lastRepeat=System.nanoTime();
        return press(key,scan,modifiers);
    }
    private boolean press(int key,int scan,int modifiers){
        boolean ctrl=(modifiers&GLFW.GLFW_MOD_CONTROL)!=0;
        if(ctrl&&(key==GLFW.GLFW_KEY_A||key==GLFW.GLFW_KEY_C||key==GLFW.GLFW_KEY_X)||key==GLFW.GLFW_KEY_HOME||key==GLFW.GLFW_KEY_END)return true;
        boolean handled=super.keyPressed(key,scan,modifiers&~GLFW.GLFW_MOD_SHIFT);setHighlightPos(getCursorPosition());return handled;
    }
    @Override public boolean keyReleased(int key,int scan,int modifiers){if(key==heldKey)heldKey=-1;return super.keyReleased(key,scan,modifiers);}
    @Override protected net.minecraft.network.chat.MutableComponent createNarrationMessage(){return mask!=null&&mask.getAsBoolean()?Component.literal(getMessage().getString()+", masked"):super.createNarrationMessage();}
    @Override public void updateWidgetNarration(NarrationElementOutput output){if(mask!=null)output.add(NarratedElementType.TITLE,createNarrationMessage());else super.updateWidgetNarration(output);}
    @Override public void renderWidget(GuiGraphics g,int mx,int my,float partial){
        long now=System.nanoTime();boolean focused=isFocused();
        if(rbx()){
            if(focused&&!wasFocused){caretShown=false;lastSwap=now;}
            if(!focused)heldKey=-1;
            if(heldKey>=0&&now-heldSince>500_000_000L&&now-lastRepeat>50_000_000L&&(heldKey==GLFW.GLFW_KEY_BACKSPACE||heldKey==GLFW.GLFW_KEY_DELETE||heldKey==GLFW.GLFW_KEY_LEFT||heldKey==GLFW.GLFW_KEY_RIGHT)){lastRepeat=now;press(heldKey,0,0);}
            if(now-lastSwap>300_000_000L){caretShown=!caretShown;lastSwap=now;}
            UiDraw.fill(g,getX(),getY(),getX()+getWidth(),getY()+getHeight(),focused?0xE6A3A2A5:0x80A3A2A5);
        }else UiDraw.inset(g,getX(),getY(),getX()+getWidth(),getY()+getHeight(),focused?0xff1f1f1f:0xff1a1a1a,focused);
        wasFocused=focused;
        int size=size(),pad=pad(),cursor=getCursorPosition();String value=getValue();first=Math.clamp(first,0,value.length());first=Math.min(first,cursor);
        while(first<cursor&&UiDraw.width(shown(first,cursor),size,false)>getWidth()-2*pad-4)first++;
        int last=first;while(last<value.length()&&UiDraw.width(shown(first,last+1),size,false)<=getWidth()-2*pad)last++;
        String text=shown(first,last);
        var pos=com.roblocraft.ui.TextLayout.place(getX()+pad,getY(),getWidth()-2*pad,getHeight(),size,1,UiDraw.width(text,size,false),XAlign.LEFT,YAlign.CENTER);
        if(!rbx()){int lo=Math.clamp(Math.min(cursor,anchor),first,last),hi=Math.clamp(Math.max(cursor,anchor),first,last);
            if(lo<hi)UiDraw.fill(g,getX()+pad+UiDraw.width(shown(first,lo),size,false),Math.round(pos.baseline())-10,getX()+pad+UiDraw.width(shown(first,hi),size,false),Math.round(pos.baseline())+2,0xff3366aa);}
        if(rbx())UiDraw.flatText(g,text,getX()+pad,getY(),getWidth()-2*pad,getHeight(),size,color,false,XAlign.LEFT,YAlign.CENTER);else UiDraw.text(g,text,getX()+pad,getY(),getWidth()-2*pad,getHeight(),size,color,false,XAlign.LEFT,YAlign.CENTER);
        if(focused&&(rbx()?caretShown:System.currentTimeMillis()%1000<500)){int cx=getX()+pad+UiDraw.width(shown(first,Math.min(cursor,last)),size,false);
            if(rbx()){int top=Math.round(pos.baseline())-com.roblocraft.ui.TextLayout.ascender(size);UiDraw.fill(g,cx,top,cx+1,top+size,color);}
            else UiDraw.fill(g,cx,Math.round(pos.baseline())-10,cx+1,Math.round(pos.baseline())+2,0xffeeeeee);}
    }
}
