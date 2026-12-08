package com.roblocraft.client.ui.modern;

import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.List;

final class MenuPeoplePage extends MenuPage {
    private static final int TITLE_X=12,TITLE_TEXT=25,TOGGLE_X=698,TOGGLE_Y=5,TOGGLE_W=90,TOGGLE_H=48,MODE_W=40,MODE_Y=9,GRID_X=702,LIST_X=744,MODE_ICON=20,MODE_ICON_AT=10,CONTENT_Y=69,CARD_W=145,CARD_H=201,COLUMNS=5,THUMB=145,AVATAR=121,AVATAR_INSET=12,CARD_TEXT_X=8,CARD_NAME_Y=155,CARD_HANDLE_Y=173,CARD_TEXT=18,ROW_W=776,ROW_H=60,ROW_GAP=16,HEAD=48,HEAD_X=8,HEAD_Y=6,NAME_X=68,NAME_H=16,HANDLE_TEXT=13,ACTION=40,ACTION_Y=10,ACTION_RIGHT=8,ACTION_GAP=8,ACTION_ICON=24,CARD_ACTION=30,CARD_ACTION_GAP=4,CARD_ACTION_ICON=20,CARD_BG=0xFF191A1F,ROW_BG=0xFF202227,RING=0xFF129C0A;
    private static final float CARD_PITCH=157.75f,CARD_ROW=213.75f,TITLE_Y=16.5f,NAME_Y=11.5f,HANDLE_Y=35.5f;
    private static final String[] GLYPHS={"speech-bubble-align-center","magnifying-glass-plus","speaker-slash","circle-slash"};
    private boolean list;
    MenuPeoplePage(ModernMenu menu){super(menu);}
    private List<PlayerInfo> players(){return minecraft.getConnection()==null?List.of():CoreGui.sortedPlayers();}
    private boolean local(PlayerInfo p){return minecraft.player!=null&&p.getProfile().getId().equals(minecraft.player.getUUID());}
    @Override int canvas(){int n=players().size();if(list)return CONTENT_Y+n*(ROW_H+ROW_GAP);return CONTENT_Y+Math.round((n+COLUMNS-1)/COLUMNS*CARD_ROW);}
    private static String display(PlayerInfo p){return RobloxNames.name(p.getProfile().getId(),p.getProfile().getName());}
    @Override void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down){
        ModernDraw.label(g,"In this server",x+TITLE_X,y+TITLE_Y,500,TITLE_TEXT,TITLE_TEXT,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.roundRect(g,x+TOGGLE_X,y+TOGGLE_Y,TOGGLE_W,TOGGLE_H,8,ModernDraw.STATE_04);
        mode(g,"grid",x+GRID_X,y+MODE_Y,!list,hover,down);
        mode(g,"list-bulleted",x+LIST_X,y+MODE_Y,list,hover,down);
        var all=players();
        for(int i=0;i<all.size();i++){if(list)row(g,all.get(i),i,x,y,hover,down);else card(g,all.get(i),i,x,y,hover,down);}
    }
    private void mode(GuiGraphics g,String glyph,float x,float y,boolean on,String hover,boolean down){
        if(on)ModernDraw.roundRect(g,x,y,MODE_W,MODE_W,8,ModernDraw.STATE_12);
        if(("mode:"+glyph).equals(hover))ModernDraw.roundRect(g,x,y,MODE_W,MODE_W,8,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.glyph(g,glyph,x+MODE_ICON_AT,y+MODE_ICON_AT,MODE_ICON,1,ModernDraw.CONTENT);
    }
    private static float cardX(float x,int i){return x+TITLE_X+(i%COLUMNS)*CARD_PITCH;}
    private static float cardY(float y,int i){return y+CONTENT_Y+(i/COLUMNS)*CARD_ROW;}
    private void card(GuiGraphics g,PlayerInfo p,int i,float x,float y,String hover,boolean down){
        float cx=cardX(x,i),cy=cardY(y,i);long userId=UsernameClient.userId(p.getProfile().getId());
        ModernDraw.roundRect(g,cx,cy,CARD_W,CARD_H,8,CARD_BG);
        var thumb=userId>0?Thumbnails.avatar(userId,150):null;
        if(thumb!=null)ModernDraw.image(g,thumb,ModernDraw.snap(cx+AVATAR_INSET),ModernDraw.snap(cy+AVATAR_INSET),AVATAR,AVATAR,0,0,150,150,150,150,1,0xFFFFFF);
        ModernDraw.label(g,ModernDraw.truncate(display(p),CARD_TEXT,ModernDraw.BOLD,CARD_W-CARD_TEXT_X*2),cx+CARD_TEXT_X,cy+CARD_NAME_Y,CARD_W,CARD_TEXT,CARD_TEXT,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.TOP);
        ModernDraw.label(g,ModernDraw.truncate("@"+p.getProfile().getName(),CARD_TEXT,ModernDraw.REGULAR,CARD_W-CARD_TEXT_X*2),cx+CARD_TEXT_X,cy+CARD_HANDLE_Y,CARD_W,CARD_TEXT,CARD_TEXT,ModernDraw.REGULAR,ModernDraw.CONTENT,XAlign.LEFT,YAlign.TOP);
        boolean over=hover!=null&&hover.endsWith(":"+i)&&(hover.startsWith("card:")||hover.startsWith("act"));
        if(!over||local(p))return;
        for(int b=0;b<GLYPHS.length;b++)action(g,p,b,i,cardActionX(cx,b),cy+THUMB-CARD_ACTION-4,CARD_ACTION,CARD_ACTION_ICON,hover,down);
    }
    private static float cardActionX(float cx,int b){return cx+(CARD_W-(GLYPHS.length*CARD_ACTION+(GLYPHS.length-1)*CARD_ACTION_GAP))/2+b*(CARD_ACTION+CARD_ACTION_GAP);}
    private void row(GuiGraphics g,PlayerInfo p,int i,float x,float y,String hover,boolean down){
        float rx=x+TITLE_X,ry=y+CONTENT_Y+i*(ROW_H+ROW_GAP);long userId=UsernameClient.userId(p.getProfile().getId());
        ModernDraw.roundRect(g,rx,ry,ROW_W,ROW_H,8,ROW_BG);
        ModernDraw.circle(g,rx+HEAD_X+HEAD/2f,ry+HEAD_Y+HEAD/2f,HEAD/2f,ModernDraw.STATE_12);
        var head=userId>0?Thumbnails.circleHeadshot(userId,150):null;
        if(head!=null)ModernDraw.image(g,head,ModernDraw.snap(rx+HEAD_X),ModernDraw.snap(ry+HEAD_Y),HEAD,HEAD,0,0,150,150,150,150,1,0xFFFFFF);
        ModernDraw.roundStroke(g,rx+HEAD_X,ry+HEAD_Y,HEAD,HEAD,HEAD/2f,3,RING);
        ModernDraw.label(g,display(p),rx+NAME_X,ry+NAME_Y,500,NAME_H,CARD_TEXT,ModernDraw.MEDIUM,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.label(g,"@"+p.getProfile().getName(),rx+NAME_X,ry+HANDLE_Y,500,HANDLE_TEXT,HANDLE_TEXT,ModernDraw.MEDIUM,ModernDraw.MUTED,XAlign.LEFT,YAlign.CENTER);
        for(int b=0;b<GLYPHS.length;b++){if(local(p)&&b!=1)continue;action(g,p,b,i,rowActionX(rx,b),ry+ACTION_Y,ACTION,ACTION_ICON,hover,down);}
    }
    private static float rowActionX(float rx,int b){int slot=b==1?0:b==0?1:b==2?2:3;return rx+ROW_W-ACTION_RIGHT-ACTION-slot*(ACTION+ACTION_GAP);}
    private void action(GuiGraphics g,PlayerInfo p,int b,int i,float x,float y,int size,int icon,String hover,boolean down){
        boolean over=("act"+b+":"+i).equals(hover);String name=display(p);boolean on=b>=2&&ChatInput.hidden(name);
        ModernDraw.roundRect(g,x,y,size,size,8,ModernDraw.fade(ModernDraw.SURFACE|0xFF000000,list?0:.85));
        ModernDraw.roundRect(g,x,y,size,size,8,over?(down?ModernDraw.STATE_16:ModernDraw.STATE_12):list?ModernDraw.STATE_12:ModernDraw.STATE_08);
        float at=(size-icon)/2f;
        if(on)ModernDraw.filled(g,GLYPHS[b],x+at,y+at,icon,1,ModernDraw.EMPHASIS);else ModernDraw.glyph(g,GLYPHS[b],x+at,y+at,icon,1,ModernDraw.EMPHASIS);
    }
    @Override String target(float x,float y,int mx,int my){
        if(in(mx,my,x+GRID_X,y+MODE_Y,MODE_W,MODE_W))return "mode:grid";
        if(in(mx,my,x+LIST_X,y+MODE_Y,MODE_W,MODE_W))return "mode:list-bulleted";
        var all=players();
        for(int i=0;i<all.size();i++){
            boolean self=local(all.get(i));
            if(list){float rx=x+TITLE_X,ry=y+CONTENT_Y+i*(ROW_H+ROW_GAP);for(int b=0;b<GLYPHS.length;b++){if(self&&b!=1)continue;if(in(mx,my,rowActionX(rx,b),ry+ACTION_Y,ACTION,ACTION))return "act"+b+":"+i;}continue;}
            float cx=cardX(x,i),cy=cardY(y,i);
            if(!in(mx,my,cx,cy,CARD_W,CARD_H))continue;
            if(!self)for(int b=0;b<GLYPHS.length;b++)if(in(mx,my,cardActionX(cx,b),cy+THUMB-CARD_ACTION-4,CARD_ACTION,CARD_ACTION))return "act"+b+":"+i;
            return "card:"+i;
        }
        return null;
    }
    @Override void fire(String id){
        if(id.equals("mode:grid")){list=false;return;}
        if(id.equals("mode:list-bulleted")){list=true;return;}
        var all=players();int i=Integer.parseInt(id.substring(id.indexOf(':')+1));if(i>=all.size())return;var p=all.get(i);
        if(id.startsWith("card:")){minecraft.setScreen(new InspectScreen(p.getProfile().getId()));return;}
        String name=display(p);boolean hidden=ChatInput.hidden(name);
        switch(id.charAt(3)-'0'){
            case 0->{minecraft.setScreen(null);ChatInput.whisper(name);ModernChat.open('\0');}
            case 1->minecraft.setScreen(new InspectScreen(p.getProfile().getId()));
            case 2->ModernChat.transport.send((hidden?"/unmute ":"/mute ")+p.getProfile().getName());
            default->ModernChat.transport.send((hidden?"/unblock ":"/block ")+p.getProfile().getName());
        }
    }
}
