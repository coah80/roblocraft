package com.roblocraft.client.ui.modern;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import java.util.List;

final class MenuHelpPage extends MenuPage {
    private record Group(int column,int y,String title,String[][] rows){}
    private static final List<Group> GROUPS=List.of(
        new Group(0,5,"Avatar controls",new String[][]{{"Move forward","W","/","Up arrow"},{"Move backward","S","/","Down arrow"},{"Move left","A","/","Left arrow"},{"Move right","D","/","Right arrow"},{"Jump","Space"}}),
        new Group(1,5,"Accessories",new String[][]{{"Equip/unequip tools","1,2,3..."},{"Drop tool","Backspace"},{"Use tool","Left mouse button"}}),
        new Group(2,5,"Miscellaneous",new String[][]{{"UI selection toggle","\\"},{"Screenshot","Alt"," + 1"},{"Record video","F12"},{"Dev console","F9"},{"Mouse lock","Shift"},{"Graphics level","F10"},{"Fullscreen","F11"},{"Perf. stats","Ctrl"," + Shift"," + F7"}}),
        new Group(0,411,"Camera movement",new String[][]{{"Rotate","Right mouse button"},{"Zoom in/out","Mouse wheel"},{"Zoom in","I"},{"Zoom out","O"}}),
        new Group(1,411,"Menu items",new String[][]{{"Roblox menu","Esc"},{"Backpack","`"},{"Leaderboard","Tab"},{"Chat","/"}}));
    private static final float COLUMN_W=796/3f,ROW_W=784/3f,ACTION_W=356/3f,INPUT_X=404/3f;
    private static final int INSET=2,TITLE_X=8,TITLE_Y=8,TITLE_TEXT=18,ROWS_Y=38,ROW_H=44,ROW_PITCH=46,ROW_BG=0xFF353741,ACTION_X=8,ROW_TEXT=15,LABEL_PAD=2,LINE_PITCH=18,CANVAS=628;
    MenuHelpPage(ModernMenu menu){super(menu);}
    @Override int canvas(){return CANVAS;}
    @Override void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down){
        for(var group:GROUPS){
            float gx=x+group.column()*COLUMN_W+INSET,gy=y+group.y();
            ModernDraw.label(g,group.title(),gx+TITLE_X,gy+INSET+TITLE_Y,ROW_W,TITLE_TEXT,TITLE_TEXT,ModernDraw.BOLD,0xFFFFFFFF,XAlign.LEFT,YAlign.TOP);
            for(int i=0;i<group.rows().length;i++){
                var row=group.rows()[i];float ry=gy+ROWS_Y+i*ROW_PITCH;
                ModernDraw.fill(g,gx,ry,gx+ROW_W,ry+ROW_H,ROW_BG);
                var lines=ModernDraw.wrap(row[0],ROW_TEXT,ModernDraw.BOLD,(int)ACTION_W);
                float box=ry+(ROW_H-(ROW_TEXT+LABEL_PAD+(lines.size()-1)*LINE_PITCH))/2f;
                for(int l=0;l<lines.size();l++)ModernDraw.label(g,lines.get(l),gx+ACTION_X,box+l*LINE_PITCH,ACTION_W,ROW_TEXT+LABEL_PAD,ROW_TEXT,0xFFFFFFFF,XAlign.LEFT,YAlign.CENTER);
                float pen=gx+INPUT_X,input=ry+(ROW_H-ROW_TEXT-LABEL_PAD)/2f;
                for(int p=1;p<row.length;p++){
                    ModernDraw.label(g,row[p],pen,input,ROW_W,ROW_TEXT+LABEL_PAD,ROW_TEXT,ModernDraw.REGULAR,0xFFFFFFFF,XAlign.LEFT,YAlign.CENTER);
                    pen+=ModernDraw.width(row[p],ROW_TEXT,ModernDraw.REGULAR);
                }
            }
        }
    }
}
