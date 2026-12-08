package com.roblocraft.client.ui.modern;

import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.*;

public final class ModernPlayerList {
    private ModernPlayerList(){}
    public static final int SIDE_PADDING=4,ENTRY_BASE=150,ENTRY_PER_STAT=11,EXTRA=16,STAT_SLOT=66,STAT_W=64,PLAYER_H=40,TEAM_H=24,TOP_H=18,TITLE_H=20,BOTTOM_H=7,RADIUS=7,INITIAL_PAD=12,ICON=16,NAME_X=40,TEAM_TEXT_PAD=15,TEXT=15,HEADER_TEXT=12,SCROLL_W=2,DROPDOWN_W=300,DROPDOWN_OFF=4,DROPDOWN_HEADER=80,DROPDOWN_BUTTON=56,DROPDOWN_ICON=24;
    public static final double PANEL_ALPHA=.7;
    private static int scroll;
    private static UUID selected;
    private static final long[] wheelAt=new long[2];
    private static final double[] wheelMult={1,1};
    public static void reset(){scroll=0;selected=null;}
    public static boolean dropdownOpen(){return selected!=null;}
    public static void closeDropdown(){selected=null;}
    public static void toggleDropdown(UUID id){selected=id.equals(selected)?null:id;}
    static int stats(){return CoreGui.statColumns();}
    public static int entryWidth(){return ENTRY_BASE+Math.min(4,stats())*ENTRY_PER_STAT;}
    public static int width(){return entryWidth()+EXTRA+STAT_SLOT*stats();}
    private static int panelWidth(){return width()-1;}
    public static int x(){return UiDraw.width()-SIDE_PADDING-width();}
    public static int y(){return CoreGui.inset()+SIDE_PADDING;}
    public static int maxHeight(){return Math.round((UiDraw.height()-CoreGui.inset())*.5f);}
    private static boolean titleBar(){return stats()>0;}
    private static List<CoreGui.ListRow> rows(){return CoreGui.listRows(PLAYER_H,TEAM_H);}
    private static int canvas(List<CoreGui.ListRow> rows){return rows.isEmpty()?0:rows.getLast().top()+(rows.getLast().header()?TEAM_H:PLAYER_H);}
    private static int listTop(){return y()+TOP_H+(titleBar()?TITLE_H:0);}
    private static int view(List<CoreGui.ListRow> rows){return Math.min(canvas(rows),maxHeight()-TOP_H-BOTTOM_H-(titleBar()?TITLE_H:0));}
    private static boolean overDismiss(int x,int y){return x>=x()+1&&x<x()+21&&y>=y()+1&&y<y()+21;}
    public static boolean over(int x,int y){var mc=Minecraft.getInstance();if(mc.getConnection()==null||mc.level==null)return false;var rows=rows();int h=TOP_H+(titleBar()?TITLE_H:0)+view(rows)+BOTTOM_H;return x>=x()&&x<x()+panelWidth()&&y>=y()&&y<y()+h||dropdownOpen()&&dropdownTarget(x,y)!=null;}
    public static UUID rowAt(int x,int y){
        var mc=Minecraft.getInstance();if(mc.getConnection()==null||mc.level==null||mc.player==null)return null;
        var rows=rows();int view=view(rows),top=listTop();scroll=Math.clamp(scroll,0,Math.max(0,canvas(rows)-view));
        if(x<x()||x>=x()+panelWidth()||y<top||y>=top+view)return null;
        for(var r:rows)if(!r.header()&&y>=top+r.top()-scroll&&y<top+r.top()-scroll+PLAYER_H)return r.player().getProfile().getId().equals(mc.player.getUUID())?null:r.player().getProfile().getId();
        return null;
    }
    public static String headerTarget(int x,int y){return CoreGui.players&&overDismiss(x,y)?"listclose":null;}
    public static boolean scrolled(int x,int y,double dy){
        var mc=Minecraft.getInstance();if(!CoreGui.players||mc.getConnection()==null||mc.level==null||dy==0)return false;
        var rows=rows();int view=view(rows),canvas=canvas(rows);if(canvas<=view||!over(x,y))return false;
        int dir=dy>0?0:1;long now=System.nanoTime();double delta=10;
        if(now-wheelAt[dir]<=250_000_000L){delta*=wheelMult[dir];wheelMult[dir]=Math.min(wheelMult[dir]==1?2:wheelMult[dir]*4,Math.max(1,canvas*.1/10));}else wheelMult[dir]=1;
        wheelAt[dir]=now;scroll=Math.clamp(scroll+(dy>0?-1:1)*(int)Math.round(delta),0,canvas-view);return true;
    }
    private static String hovered(){var mc=Minecraft.getInstance();if(mc.screen!=null||mc.mouseHandler.isMouseGrabbed())return null;int x=CoreGui.uiX(mc.mouseHandler.xpos()),y=CoreGui.uiY(mc.mouseHandler.ypos());var d=dropdownTarget(x,y);if(d!=null)return d;if(overDismiss(x,y))return "listclose";UUID row=rowAt(x,y);return row==null?null:"row"+row;}
    private static void panel(GuiGraphics g,int x,int y,int w,int h,int bg){
        ModernDraw.clip(g,x,y,x+w,y+TOP_H);ModernDraw.roundRect(g,x,y,w,TOP_H*2,RADIUS,bg);ModernDraw.unclip(g);
        ModernDraw.fill(g,x,y+TOP_H,x+w,y+h-BOTTOM_H,bg);
        ModernDraw.clip(g,x,y+h-BOTTOM_H,x+w,y+h-1);ModernDraw.roundRect(g,x,y+h-1-BOTTOM_H*2,w,BOTTOM_H*2,RADIUS,bg);ModernDraw.unclip(g);
    }
    public static void render(GuiGraphics g){
        var mc=Minecraft.getInstance();if(mc.getConnection()==null)return;
        var rows=rows();int x=x(),y=y(),w=panelWidth(),view=view(rows),canvas=canvas(rows),top=listTop();boolean scrollable=canvas>view;scroll=Math.clamp(scroll,0,Math.max(0,canvas-view));
        int h=TOP_H+(titleBar()?TITLE_H:0)+view+BOTTOM_H;String hover=hovered();
        panel(g,x,y,w,h,ModernDraw.surface(ModernDraw.SURFACE,PANEL_ALPHA));
        if("listclose".equals(hover))ModernDraw.roundRect(g,x+1,y+1,20,20,4,ModernDraw.STATE_08);
        ModernDraw.glyph(g,"x",x+3,y+3,ICON,1,ModernDraw.EMPHASIS);
        if(titleBar()){int ty=y+TOP_H-2;String[] names=CoreGui.statNames();ModernDraw.label(g,"People",x+TEAM_TEXT_PAD,ty,entryWidth()-TEAM_TEXT_PAD,TITLE_H,HEADER_TEXT,ModernDraw.MEDIUM,ModernDraw.MUTED,XAlign.LEFT,YAlign.CENTER);for(int i=0;i<names.length;i++)ModernDraw.label(g,names[i],statX(i),ty,STAT_W,TITLE_H,HEADER_TEXT,ModernDraw.MEDIUM,ModernDraw.MUTED,XAlign.CENTER,YAlign.CENTER);}
        var list=CoreGui.sortedPlayers();
        ModernDraw.clip(g,x,top,x+w,top+view);
        for(var r:rows){int ry=top+r.top()-scroll;int rh=r.header()?TEAM_H:PLAYER_H;if(ry+rh<=top||ry>=top+view)continue;
            if(r.player()!=null){playerRow(g,r.player(),x,ry,w,("row"+r.player().getProfile().getId()).equals(hover),r.player().getProfile().getId().equals(selected));continue;}
            if(r.title()!=null){int color=r.rgb()<0?0xF2F3F3:r.rgb();teamRow(g,x,ry,w,color,r.title(),list,m->r.key().equals(com.roblocraft.client.LuauClient.headerKey(m.getProfile().getId())));continue;}
            var team=r.team();int color=team==null||team.getColor().getColor()==null?team==null?0xF2F3F3:0xffffff:team.getColor().getColor();teamRow(g,x,ry,w,color,team==null?"Neutral":team.getDisplayName().getString(),list,m->m.getTeam()==team);
        }
        ModernDraw.unclip(g);
        if(scrollable){int thumb=Math.max(20,view*view/canvas),ty=top+(view-thumb)*scroll/Math.max(1,canvas-view);ModernDraw.fill(g,x+w-4,ty,x+w-4+SCROLL_W,ty+thumb,ModernDraw.STATE_16);}
        dropdown(g,hover);
    }
    private static int statX(int i){return x()+entryWidth()+STAT_W*i;}
    private static void playerRow(GuiGraphics g,PlayerInfo p,int x,int y,int w,boolean hover,boolean isSelected){
        if(hover||isSelected)UiDraw.fill(g,x,y,x+w,y+PLAYER_H,ModernDraw.STATE_08);
        String name=RobloxNames.name(p.getProfile().getId(),p.getProfile().getName());
        if(ChatInput.hidden(name))ModernDraw.glyph(g,"circle-slash",x+INITIAL_PAD,y+(PLAYER_H-ICON)/2f,ICON,1,ModernDraw.CONTENT);
        int nameW=entryWidth()-NAME_X-6;
        ModernDraw.label(g,ModernDraw.truncate(name,TEXT,ModernDraw.MEDIUM,nameW),x+NAME_X,y,nameW,PLAYER_H,TEXT,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
        for(int i=0;i<stats();i++)ModernDraw.label(g,CoreGui.statValue(p,i),statX(i),y,STAT_W,PLAYER_H,TEXT,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.CENTER,YAlign.CENTER);
    }
    private static void teamRow(GuiGraphics g,int x,int y,int w,int rgb,String title,List<PlayerInfo> list,java.util.function.Predicate<PlayerInfo> member){
        UiDraw.fill(g,x,y,x+w,y+TEAM_H,0x80000000|rgb);
        UiDraw.fill(g,x,y,x+w,y+1,0x33FFFFFF);
        ModernDraw.label(g,ModernDraw.truncate(title,TEXT,ModernDraw.MEDIUM,entryWidth()-TEAM_TEXT_PAD-4),x+TEAM_TEXT_PAD,y,entryWidth()-TEAM_TEXT_PAD,TEAM_H,TEXT,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
        for(int i=0;i<stats();i++)ModernDraw.label(g,CoreGui.teamStat(list,member,i),statX(i),y,STAT_W,TEAM_H,TEXT,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.CENTER,YAlign.CENTER);
    }
    private record Option(String id,String label,String glyph){}
    private static List<Option> options(PlayerInfo p){
        String name=RobloxNames.name(p.getProfile().getId(),p.getProfile().getName());boolean hidden=ChatInput.hidden(name);
        return List.of(new Option("whisper","Whisper","speech-bubble-align-center"),new Option("view","View Avatar","two-people"),new Option(hidden?"unmute":"mute",hidden?"Unmute":"Mute","speaker-slash"),new Option(hidden?"unblock":"block",hidden?"Unblock":"Block","circle-slash"));
    }
    private static PlayerInfo selectedInfo(){var c=Minecraft.getInstance().getConnection();return c==null||selected==null?null:c.getPlayerInfo(selected);}
    private static int[] dropdownRect(){
        var info=selectedInfo();if(info==null)return null;int rows=options(info).size();int h=DROPDOWN_HEADER+rows*DROPDOWN_BUTTON;int dx=x()-DROPDOWN_OFF-DROPDOWN_W;int dy=Math.min(y(),Math.max(CoreGui.inset(),UiDraw.height()-h-SIDE_PADDING));
        return new int[]{dx,dy,DROPDOWN_W,h};
    }
    public static String dropdownTarget(int x,int y){
        var r=dropdownRect();if(r==null)return null;if(x<r[0]||x>=r[0]+r[2]||y<r[1]||y>=r[1]+r[3])return null;
        int i=(y-r[1]-DROPDOWN_HEADER)/DROPDOWN_BUTTON;var opts=options(selectedInfo());return i>=0&&i<opts.size()?"drop:"+opts.get(i).id():"drop:";
    }
    public static void fire(String id){
        var info=selectedInfo();var mc=Minecraft.getInstance();if(info==null)return;String name=RobloxNames.name(info.getProfile().getId(),info.getProfile().getName());
        switch(id){
            case "whisper"->{closeDropdown();ChatInput.whisper(name);ModernChat.open('\0');}
            case "view"->{closeDropdown();mc.setScreen(new InspectScreen(info.getProfile().getId()));}
            case "mute"->{closeDropdown();ModernChat.transport.send("/mute "+info.getProfile().getName());}
            case "unmute"->{closeDropdown();ModernChat.transport.send("/unmute "+info.getProfile().getName());}
            case "block"->{closeDropdown();ModernChat.transport.send("/block "+info.getProfile().getName());}
            case "unblock"->{closeDropdown();ModernChat.transport.send("/unblock "+info.getProfile().getName());}
            default->{}
        }
    }
    private static void dropdown(GuiGraphics g,String hover){
        var info=selectedInfo();var r=dropdownRect();if(info==null||r==null){selected=null;return;}
        int x=r[0],y=r[1],w=r[2],h=r[3];
        ModernDraw.roundRect(g,x,y,w,h,8,ModernDraw.surface(ModernDraw.SURFACE,ModernTopBar.SURFACE_ALPHA));
        String name=RobloxNames.name(info.getProfile().getId(),info.getProfile().getName());
        long userId=com.roblocraft.client.roblox.UsernameClient.userId(info.getProfile().getId());
        var headshot=userId>0?Thumbnails.headshot(userId,48):null;
        ModernDraw.circle(g,x+16+24,y+DROPDOWN_HEADER/2f,24,ModernDraw.STATE_12);
        if(headshot!=null)ModernDraw.image(g,headshot,x+16,y+DROPDOWN_HEADER/2f-24,48,48,0,0,48,48,48,48,1,0xFFFFFF);
        ModernDraw.label(g,ModernDraw.truncate(name,18,ModernDraw.MEDIUM,w-80-16),x+80,y+DROPDOWN_HEADER/2-18,w-96,18,18,ModernDraw.MEDIUM,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.label(g,ModernDraw.truncate("@"+info.getProfile().getName(),13,ModernDraw.MEDIUM,w-80-16),x+80,y+DROPDOWN_HEADER/2+2,w-96,16,13,ModernDraw.MEDIUM,ModernDraw.MUTED,XAlign.LEFT,YAlign.CENTER);
        UiDraw.fill(g,x,y+DROPDOWN_HEADER-1,x+w,y+DROPDOWN_HEADER,ModernDraw.STATE_12);
        var opts=options(info);
        for(int i=0;i<opts.size();i++){int ry=y+DROPDOWN_HEADER+i*DROPDOWN_BUTTON;var o=opts.get(i);
            if(("drop:"+o.id()).equals(hover))UiDraw.fill(g,x,ry,x+w,ry+DROPDOWN_BUTTON,ModernDraw.STATE_08);
            ModernDraw.glyph(g,o.glyph(),x+16,ry+(DROPDOWN_BUTTON-DROPDOWN_ICON)/2f,DROPDOWN_ICON,1,ModernDraw.EMPHASIS);
            ModernDraw.label(g,o.label(),x+16+DROPDOWN_ICON+12,ry,w-80,DROPDOWN_BUTTON,18,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
        }
    }
}
