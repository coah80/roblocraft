package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.RobloxNotifications;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;

final class MenuReportPage extends MenuPage {
    private record Option(String glyph,String title,String desc,int y,int height,int hover,int glyphY,int titleY,int descY,int chevronY){}
    private static final Option[] OPTIONS={
        new Option("speech-bubble-align-center","Text chat",null,50,65,64,70,73,0,72),
        new Option("person","Someone playing","Their username, avatar, or behavior",115,73,72,139,131,153,141),
        new Option("controller","The game or experience","Objects, sounds, or the whole experience",188,72,72,212,204,226,214)};
    private static final float COLUMN_X=166.5f,GLYPH_X=202.5f,TEXT_X=246.5f,CHEVRON_X=586.5f;
    private static final int COLUMN_W=468,TITLE_Y=16,TITLE_H=22,TITLE_TEXT=20,INFO_X=761,INFO=20,GLYPH=24,ROW_TEXT=18,CHEVRON=20,FOOTER_ICON_Y=285,FOOTER_Y=286,FOOTER_TEXT=15,FOOTER_ICON=15,DIVIDER=0x1FFFFFFF,CANVAS=320;
    private static final String FOOTER="Report non-consensual intimate imagery as defined by 47 U.S. Code § 223a ";
    MenuReportPage(ModernMenu menu){super(menu);}
    @Override int canvas(){return CANVAS;}
    @Override void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down){
        float cx=x+COLUMN_X;
        ModernDraw.label(g,"What do you want to report?",cx,y+TITLE_Y,COLUMN_W,TITLE_H,TITLE_TEXT,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.glyph(g,"circle-i",x+INFO_X,y+TITLE_Y,INFO,1,ModernDraw.CONTENT);
        for(int i=0;i<OPTIONS.length;i++){
            var o=OPTIONS[i];
            if(("report:"+i).equals(hover))ModernDraw.roundRect(g,cx,y+o.y(),COLUMN_W,o.hover(),8,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
            ModernDraw.glyph(g,o.glyph(),x+GLYPH_X,y+o.glyphY(),GLYPH,1,ModernDraw.CONTENT);
            ModernDraw.label(g,o.title(),x+TEXT_X,y+o.titleY(),COLUMN_W,ROW_TEXT,ROW_TEXT,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.TOP);
            if(o.desc()!=null)ModernDraw.label(g,o.desc(),x+TEXT_X,y+o.descY(),COLUMN_W,ROW_TEXT,ROW_TEXT,ModernDraw.REGULAR,ModernDraw.CONTENT,XAlign.LEFT,YAlign.TOP);
            ModernDraw.glyph(g,"chevron-large-right",x+CHEVRON_X,y+o.chevronY(),CHEVRON,1,ModernDraw.CONTENT);
            if(i<OPTIONS.length-1)ModernDraw.fill(g,cx,y+o.y()+o.hover(),cx+COLUMN_W,y+o.y()+o.hover()+1,DIVIDER);
        }
        int tw=ModernDraw.width(FOOTER,FOOTER_TEXT,ModernDraw.REGULAR);
        ModernDraw.label(g,FOOTER,cx,y+FOOTER_Y,tw,FOOTER_TEXT,FOOTER_TEXT,ModernDraw.REGULAR,ModernDraw.CONTENT,XAlign.LEFT,YAlign.TOP);
        ModernDraw.glyph(g,"arrow-up-right-from-square",cx+tw,y+FOOTER_ICON_Y,FOOTER_ICON,1,ModernDraw.CONTENT);
    }
    @Override String target(float x,float y,int mx,int my){
        for(int i=0;i<OPTIONS.length;i++)if(in(mx,my,x+COLUMN_X,y+OPTIONS[i].y(),COLUMN_W,OPTIONS[i].height()))return "report:"+i;
        return null;
    }
    @Override void fire(String id){
        if(id.endsWith("2"))RobloxNotifications.post("Report","Reporting a place isn't available here",3);
        else minecraft.setScreen(new SocialInteractionsScreen());
    }
}
