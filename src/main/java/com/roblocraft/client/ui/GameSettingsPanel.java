package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import org.lwjgl.glfw.GLFW;

/** GameSettings.lua rows built by Utility.lua AddNewRow: 800x50 rows, 502x50 selector/slider at x+298. */
final class GameSettingsPanel {
    /** Utility.lua CONTROLLER_SCROLL_DELTA: a held slider arrow or key repeats a step every 0.2 s. */
    private static final long REPEAT=200_000_000L;
    /** SelectedCoreObject row: the first row when the page is shown, then the last row the mouse entered or the keys moved to. */
    int selected=0,drag=-1;
    private int changed=-1,direction,pressRow=-1,pressDir,holdRow=-1,holdDir,lastHover=-1;
    private String previous="";
    private long changeTime,lastStep;
    /** Page displayed (open or tab back): SelectARow picks the first row. */
    void show(){selected=0;lastHover=-1;}
    /** Disabled rows are ZIndex 1, i.e. painted under the 0.8 alpha shield, so the menu draws them (pass 0) before the shield and the enabled rows (pass 1) after it. */
    void render(GuiGraphics g,int x,int y,double mx,double my,boolean enabledPass){
        if(enabledPass)stepHold();
        int hoverRow=mx>=x&&mx<x+800&&my>=y&&my<y+GameSettings.ROWS*50?(int)((my-y)/50):-1;
        if(enabledPass){if(hoverRow!=lastHover){lastHover=hoverRow;if(hoverRow>=0&&GameSettings.enabled(hoverRow))selected=hoverRow;}}
        for(int row=0;row<GameSettings.ROWS;row++){
            boolean enabled=GameSettings.enabled(row);if(enabled!=enabledPass)continue;
            int ry=y+row*50,cx=x+298;boolean focused=enabled&&selected==row;
            if(focused)UiDraw.fill(g,x,ry,x+800,ry+50,0x80A3A2A5);
            UiDraw.flatText(g,GameSettings.label(row),x+10,ry,285,50,24,-1,true,XAlign.LEFT,YAlign.CENTER);
            int value=GameSettings.step(row);boolean slider=GameSettings.slider(row);
            if(slider){
                if(value>GameSettings.minStep(row))UiSelector.arrow(g,"left",cx+26,ry);
                if(value<10)UiSelector.arrow(g,"right",cx+458,ry);
                float alpha=focused||!enabled?1f:163/255f;
                for(int i=1;i<=10;i++){int sx=cx+58+(i-1)*39;boolean lit=enabled&&i<=value;if(i==1||i==10)UiDraw.image(g,"settings/slider/"+(lit?"selected":"")+"bar"+(i==1?"left":"right"),sx,ry+13,35,24,35,24,alpha);else UiDraw.fill(g,sx,ry+13,sx+35,ry+37,((int)(alpha*255))<<24|(lit?0x00A2FF:0x4E5460));}
            }else UiSelector.draw(g,cx,ry,GameSettings.value(row),changed==row?previous:null,direction,changeTime,focused?255:128);
        }
    }
    /** Selector regions are UiSelector.region; slider arrows [0,50) and [452,502), steps from 58, every 39. Returns true when the press landed on a row. */
    boolean press(double mx,double my,int x,int y){
        int row=(int)Math.floor((my-y)/50);if(row<0||row>=GameSettings.ROWS||mx<x||mx>=x+800)return false;
        pressRow=-1;if(!GameSettings.enabled(row))return true;
        double local=mx-x-298;int value=GameSettings.step(row);selected=row;
        if(GameSettings.slider(row)){
            if(local>=0&&local<50){if(value>GameSettings.minStep(row))startHold(row,-1);}
            else if(local>=452&&local<502){if(value<10)startHold(row,1);}
            else{int i=stepAt(local,false);if(i>0)GameSettings.setStep(row,i);drag=row;}
        }else{pressRow=row;pressDir=region(local);}
        return true;
    }
    private static int region(double local){return UiSelector.region(local);}
    /** MouseButton1Click fires on release over the same region the press began on. */
    void release(double mx,double my,int x,int y){
        int row=(int)Math.floor((my-y)/50);
        if(pressRow>=0&&row==pressRow&&pressDir!=0&&region(mx-x-298)==pressDir)change(pressRow,pressDir);
        pressRow=-1;drag=-1;holdRow=-1;holdDir=0;
    }
    private void startHold(int row,int dir){holdRow=row;holdDir=dir;lastStep=System.nanoTime();GameSettings.setStep(row,GameSettings.step(row)+dir);}
    private void stepHold(){if(holdRow<0||holdDir==0)return;long now=System.nanoTime();if(now-lastStep>=REPEAT){lastStep=now;GameSettings.setStep(holdRow,GameSettings.step(holdRow)+holdDir);}}
    /** Step whose [x,x+35] holds the mouse (1-10); 0 in a gap; while dragging also -1 left of step 1 (min step) and 10 right of the last step's x. */
    private static int stepAt(double local,boolean drag){double rel=local-58;if(rel<0)return drag?-1:0;if(rel>=351)return drag||rel<=386?10:0;int i=(int)Math.floor(rel/39);return rel-i*39<=35?i+1:0;}
    private void change(int row,int dir){previous=GameSettings.value(row);direction=dir;changed=row;changeTime=System.nanoTime();GameSettings.change(row,dir);}
    /** Up/Down move the selected row (nearest selectable, no wrap); Left/Right/A/D step the selected row once and sliders repeat while held. */
    boolean key(int key){
        if(key==GLFW.GLFW_KEY_DOWN||key==GLFW.GLFW_KEY_UP){int step=key==GLFW.GLFW_KEY_DOWN?1:-1;for(int r=selected+step;r>=0&&r<GameSettings.ROWS;r+=step)if(GameSettings.enabled(r)){selected=r;break;}return true;}
        boolean left=key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_A,right=key==GLFW.GLFW_KEY_RIGHT||key==GLFW.GLFW_KEY_D;
        if(selected>=0&&(left||right)){int dir=left?-1:1;if(!GameSettings.enabled(selected))return true;if(GameSettings.slider(selected))startHold(selected,dir);else change(selected,dir);return true;}
        return false;
    }
    void keyReleased(int key){if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_A||key==GLFW.GLFW_KEY_RIGHT||key==GLFW.GLFW_KEY_D){holdRow=-1;holdDir=0;}}
    /** SliderFrame InputChanged while the button is down: only a real step change counts, gaps keep the value. */
    boolean drag(double mx,int x){if(drag<0)return false;int i=stepAt(mx-x-298,true);if(i<0)GameSettings.setStep(drag,GameSettings.minStep(drag));else if(i>0)GameSettings.setStep(drag,i);return true;}
}
