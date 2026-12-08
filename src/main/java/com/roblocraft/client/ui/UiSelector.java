package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

/** Utility.lua CreateSelector: a 502x50 value changer with an 18x30 arrow at each end and a SourceSans 24 value label that slides and fades between values (TweenTime 0.15). */
public final class UiSelector extends AbstractWidget {
    private final String[] values;
    private final java.util.function.IntSupplier index;
    private final java.util.function.IntConsumer change;
    private String previous;
    private int direction,pressDir;
    private long changeTime;
    /** {@code x} is the selector's left edge; the widget also covers the 10 px the previous button reaches to the left. */
    public UiSelector(int x,int y,String[] values,java.util.function.IntSupplier index,java.util.function.IntConsumer change){super(x-10,y,512,50,Component.literal("Selector"));this.values=values;this.index=index;this.change=change;}
    /** Slider/Left.png and Right.png are 18x31 art drawn 18x30; ImageTransparency is always 0. */
    static void arrow(GuiGraphics g,String side,int x,int ry){UiDraw.image(g,"settings/slider/"+side,x,ry+10,18,30,18,31);}
    static void arrow(GuiGraphics g,String side,int x,int ry,float alpha){UiDraw.image(g,"settings/slider/"+side,x,ry+10,18,30,18,31,alpha);}
    /** Selector-relative hit regions: previous [-10,50), next [60,442) (clicking the value label advances too) and [452,502); gaps are dead. */
    static int region(double local){return local>=-10&&local<50?-1:(local>=60&&local<442)||(local>=452&&local<502)?1:0;}
    /** Both arrows and the value label. The incoming label starts at x=180 (dir>0) or -84.5 (dir<0) and Quad-Ins to 60 over 0.15 s while fading in over 0.165 s; the outgoing one leaves to -84.5 / 180 with Quad Out over 0.135 s. {@code previous} null draws the settled label. */
    static void draw(GuiGraphics g,int cx,int ry,String value,String previous,int direction,long changeTime,int base){
        float arrowAlpha=base<128?base/255f:1f;arrow(g,"left",cx+26,ry,arrowAlpha);arrow(g,"right",cx+458,ry,arrowAlpha);
        double now=Math.max(0,(System.nanoTime()-changeTime)/1e9);
        if(previous!=null&&now<.165){
            double in=Math.min(1,now/.15),out=Math.min(1,now/.135),fade=Math.min(1,now/.165),start=direction>0?180:-84.5,end=direction>0?-84.5:180;
            UiDraw.flatText(g,value,cx+(int)Math.round(60+(start-60)*(1-in*in)),ry,382,50,24,((int)Math.round(base*(1-(1-fade)*(1-fade))))<<24|0xFFFFFF,false,XAlign.CENTER,YAlign.CENTER);
            UiDraw.flatText(g,previous,cx+(int)Math.round(60+(end-60)*(out*(2-out))),ry,382,50,24,((int)Math.round(base*(1-fade)*(1-fade)))<<24|0xFFFFFF,false,XAlign.CENTER,YAlign.CENTER);
        }else UiDraw.flatText(g,value,cx+60,ry,382,50,24,base<<24|0xFFFFFF,false,XAlign.CENTER,YAlign.CENTER);
    }
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        int current=Math.floorMod(index.getAsInt(),values.length);
        draw(g,getX()+10,getY(),values[current],previous,direction,changeTime,!active?89:isHoveredOrFocused()?255:128);
    }
    /** MouseButton1Click: the step fires when the release lands on the region the press began on. */
    @Override public void onClick(double x,double y){pressDir=active?region(x-getX()-10):0;}
    @Override public void onRelease(double x,double y){int dir=pressDir;pressDir=0;if(dir!=0&&region(x-getX()-10)==dir)step(dir);}
    private void step(int dir){int current=Math.floorMod(index.getAsInt(),values.length);previous=values[current];direction=dir;changeTime=System.nanoTime();change.accept(Math.floorMod(current+dir,values.length));}
    @Override protected void updateWidgetNarration(NarrationElementOutput output){output.add(NarratedElementType.TITLE,Component.literal(values[Math.floorMod(index.getAsInt(),values.length)]));}
}
