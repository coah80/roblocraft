package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class UiSlider extends AbstractWidget {
    private static final long REPEAT=200_000_000L;
    private final int steps;
    private final java.util.function.IntSupplier index;
    private final java.util.function.IntConsumer change;
    private Runnable release=()->{};
    private boolean dragging;
    private int holdDir;
    private long lastStep;
    public UiSlider(int x,int y,int steps,java.util.function.IntSupplier index,java.util.function.IntConsumer change){super(x-10,y,512,50,Component.literal("Slider"));this.steps=Math.max(2,steps);this.index=index;this.change=change;}
    public UiSlider onRelease(Runnable release){this.release=release;return this;}
    private int current(){return Math.clamp(index.getAsInt(),0,steps-1);}
    private int barX(int i){return 58+Math.round(i*386f/steps);}
    private int barW(){return Math.max(4,Math.round(386f/steps)-4);}
    private void set(int i){int next=Math.clamp(i,0,steps-1);if(next!=current())change.accept(next);}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
        if(holdDir!=0&&active){long now=System.nanoTime();if(now-lastStep>=REPEAT){lastStep=now;set(current()+holdDir);}}
        int cx=getX()+10,ry=getY(),value=current();boolean focused=active&&isHoveredOrFocused();
        float alpha=!active?.35f:focused?1f:163/255f;
        if(active&&value>0)UiSelector.arrow(g,"left",cx+26,ry);
        if(active&&value<steps-1)UiSelector.arrow(g,"right",cx+458,ry);
        int w=barW();
        for(int i=0;i<steps;i++){int sx=cx+barX(i);boolean lit=i<=value;
            if(steps==10&&(i==0||i==9))UiDraw.image(g,"settings/slider/"+(lit?"selected":"")+"bar"+(i==0?"left":"right"),sx,ry+13,35,24,35,24,alpha);
            else UiDraw.fill(g,sx,ry+13,sx+w,ry+37,((int)(alpha*255))<<24|(lit?0x00A2FF:0x4E5460));}
    }
    private int stepAt(double local,boolean drag){double rel=local-58;if(rel<0)return drag?0:-1;for(int i=0;i<steps;i++){double sx=barX(i)-58;if(rel>=sx&&rel<sx+barW())return i;}return drag&&rel>=386?steps-1:drag?(int)Math.min(steps-1,Math.floor(rel/386*steps)):-1;}
    @Override public void onClick(double x,double y){
        if(!active)return;double local=x-getX()-10;
        if(local>=0&&local<50){if(current()>0){holdDir=-1;lastStep=System.nanoTime();set(current()-1);}}
        else if(local>=452&&local<502){if(current()<steps-1){holdDir=1;lastStep=System.nanoTime();set(current()+1);}}
        else{int i=stepAt(local,false);if(i>=0)set(i);dragging=true;}
    }
    @Override protected void onDrag(double x,double y,double dx,double dy){if(!dragging||!active)return;int i=stepAt(x-getX()-10,true);if(i>=0)set(i);}
    @Override public void onRelease(double x,double y){boolean was=dragging||holdDir!=0;dragging=false;holdDir=0;if(was)release.run();}
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(!active||!isFocused())return false;
        if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_A){set(current()-1);release.run();return true;}
        if(key==GLFW.GLFW_KEY_RIGHT||key==GLFW.GLFW_KEY_D){set(current()+1);release.run();return true;}
        return false;
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output){output.add(NarratedElementType.TITLE,Component.literal(Integer.toString(current()+1)));}
}
