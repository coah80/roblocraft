package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;

public final class ModernTopBar {
    private ModernTopBar(){}
    public static final int SIDE=16,TOP=12,BUTTON=44,CELL=44,HIT=36,END_PAD=4,GLYPH=24,SUB_Y=64,SUB_W=192,ROW=56,SUB_RADIUS=8,SUB_BUFFER=102,SUB_PEEK=28,TRACK_W=12,TRACK_PAD=4,HANDLE_X=5,HANDLE_W=2,BADGE_VIEWS=5,ICON_HOST=44,LABEL_X=60,HEALTH_W=125,HEALTH_H=20,HEALTH_SIDE=16,NEW_W=42,NEW_H=24;
    public static final double SURFACE_ALPHA=.92;
    public record Item(String id,String label,String glyph){}
    private static final List<Item> SUBMENU=List.of(new Item("shop","Shop","shopping-basket"),new Item("selfie_view","Self View","photo-camera-face"),new Item("avatar_switcher","Switch avatar","circle-person"),new Item("music","Music","music-note"),new Item("captures","Captures","photo-camera"),new Item("trust_and_safety","Report","flag"),new Item("leaderboard","Leaderboard","trophy"),new Item("emotes","Emotes","square-face-waving-hand"),new Item("backpack","Inventory","backpack"),new Item("respawn","Respawn","person-standing-arrow-reverse"));
    private static boolean submenu,badge;
    private static long submenuAt;
    private static String pressed;
    private static int subScroll;
    public static void reset(){submenu=false;pressed=null;subScroll=0;ModernWindows.reset();}
    public static boolean submenuOpen(){return submenu;}
    public static boolean overSubmenu(int x,int y){return submenu&&in(x,y,SIDE,SUB_Y,SUB_W,subHeight());}
    public static void closeSubmenu(){if(submenu){submenu=false;submenuAt=System.nanoTime();}}
    public static void toggleSubmenu(){submenu=!submenu;submenuAt=System.nanoTime();subScroll=0;if(submenu){badge=UiConfig.shopBadgeViews<BADGE_VIEWS;if(badge){UiConfig.shopBadgeViews++;UiConfig.save();}}}
    public static void pressed(String target){pressed=target;ModernAvatarSwitcher.pressed(target);}
    private static List<Item> items(){
        var out=new ArrayList<Item>(SUBMENU.size());
        for(var item:SUBMENU){boolean keep=switch(item.id()){case "leaderboard"->CoreGui.playerListEnabled;case "emotes"->CoreGui.emotes;case "backpack"->CoreGui.backpack;default->true;};if(keep)out.add(item);}
        return out;
    }
    static int pillX(){return SIDE+BUTTON+8;}
    private static boolean chatCell(){return CoreGui.chatEnabled;}
    static int pillWidth(){return END_PAD*2+CELL*(chatCell()?2:1);}
    public static int insetLeft(){return pillX()+pillWidth();}
    private static int subCanvas(){return items().size()*ROW;}
    private static int subHeight(){int room=UiDraw.height()-SUB_BUFFER,canvas=subCanvas();if(room>=canvas)return canvas;int fit=room/ROW*ROW;return fit+SUB_PEEK<=room?fit+SUB_PEEK:fit-SUB_PEEK;}
    private static int healthWidth(){int w=UiDraw.width();return w<=320?50:w<=393?80:HEALTH_W;}
    private static int healthHeight(){return UiDraw.width()<=320?16:HEALTH_H;}
    private static boolean in(int x,int y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
    private static boolean healthVisible(){var p=Minecraft.getInstance().player;return CoreGui.health&&p!=null&&p.getHealth()<p.getMaxHealth();}
    private static int cellX(int i){return pillX()+END_PAD+i*CELL;}
    private static boolean hit(int x,int y,int cell){return in(x,y,cell+(CELL-HIT)/2,TOP+(BUTTON-HIT)/2,HIT,HIT);}
    public static String target(int x,int y){
        if(!CoreGui.topbarEnabled)return null;
        String dialog=ModernAvatarSwitcher.dialogTarget(x,y);if(dialog!=null)return dialog;
        if(in(x,y,SIDE,TOP,BUTTON,BUTTON))return "menu";
        if(hit(x,y,cellX(0)))return "nine";
        if(chatCell()&&hit(x,y,cellX(1)))return "chat";
        if(submenu&&in(x,y,SIDE,SUB_Y,SUB_W,subHeight())){var list=items();int i=(y-SUB_Y+subScroll)/ROW;return i<list.size()?"sub:"+list.get(i).id():"sub:";}
        return ModernWindows.target(x,y);
    }
    public static String menuTarget(int x,int y){String t=target(x,y);return t==null||t.startsWith("cap:")?null:t;}
    public static boolean over(int x,int y){
        if(!CoreGui.topbarEnabled)return false;
        if(target(x,y)!=null)return true;
        return in(x,y,pillX(),TOP,pillWidth(),BUTTON);
    }
    public static boolean scrolled(int x,int y,double dy){
        if(ModernAvatarSwitcher.dialogOpen())return true;
        if(!submenu||dy==0||!in(x,y,SIDE,SUB_Y,SUB_W,subHeight()))return ModernWindows.scrolled(x,y,dy);
        subScroll=Math.clamp(subScroll+(dy>0?-ROW/2:ROW/2),0,Math.max(0,subCanvas()-subHeight()));return true;
    }
    public static boolean fire(String t){
        var mc=Minecraft.getInstance();var menu=mc.screen instanceof ModernMenu open?open:null;
        switch(t){
            case "menu"->{closeSubmenu();if(menu!=null)menu.dismiss();else mc.setScreen(new ModernMenu());return true;}
            case "nine"->{toggleSubmenu();return true;}
            case "chat"->{closeSubmenu();if(menu!=null)menu.dismiss();if(CoreGui.legacyChat()){var env=com.roblocraft.luau.client.ClientHost.env();if(menu==null||!com.roblocraft.luau.env.LegacyChat.clientActive(env))com.roblocraft.luau.env.LegacyChat.toggle(env);}else if(menu==null||!CoreGui.chat)CoreGui.toggleChat();return true;}
            case "sub:"->{return true;}
            default->{}
        }
        if(ModernWindows.fire(t))return true;
        if(!t.startsWith("sub:"))return false;
        closeSubmenu();
        switch(t.substring(4)){
            case "shop"->{badge=false;if(UiConfig.shopBadgeViews<BADGE_VIEWS){UiConfig.shopBadgeViews=BADGE_VIEWS;UiConfig.save();}ModernWindows.toggleShop();}
            case "selfie_view"->SelfView.toggle();
            case "avatar_switcher"->ModernWindows.toggleSwitcher();
            case "music"->ModernWindows.toggleMusic();
            case "captures"->ModernWindows.toggleCaptures();
            case "trust_and_safety"->{if(menu!=null)menu.togglePage(ModernMenu.Tab.REPORT);else mc.setScreen(new ModernMenu(ModernMenu.Tab.REPORT));}
            case "leaderboard"->{if(menu!=null&&!CoreGui.players)menu.dismiss();CoreGui.players=!CoreGui.players;}
            case "emotes"->mc.setScreen(new EmoteWheelScreen());
            case "backpack"->mc.setScreen(new BackpackScreen());
            case "respawn"->{if(menu!=null)menu.toggleRespawn();else ModernMenu.openRespawn();}
            default->{}
        }
        return true;
    }
    private static String hovered(){
        var mc=Minecraft.getInstance();if(mc.screen!=null&&!(mc.screen instanceof ModernMenu)||mc.mouseHandler.isMouseGrabbed())return null;
        int x=CoreGui.uiX(mc.mouseHandler.xpos()),y=CoreGui.uiY(mc.mouseHandler.ypos());return mc.screen==null?target(x,y):menuTarget(x,y);
    }
    private static double openT(){
        if(UiConfig.reduceMotion)return submenu?1:0;
        double t=ModernDraw.spring((System.nanoTime()-submenuAt)/1e9);return submenu?t:1-t;
    }
    public static void render(GuiGraphics g,boolean menuOpen){
        var mc=Minecraft.getInstance();String hover=hovered();boolean down=ModernDraw.mouseDown;
        int surface=ModernDraw.surface(ModernDraw.SURFACE,SURFACE_ALPHA);float lx=SIDE+BUTTON/2f,cy=TOP+BUTTON/2f;
        ModernDraw.circle(g,lx,cy,BUTTON/2f,surface);
        if("menu".equals(hover))ModernDraw.circle(g,lx,cy,BUTTON/2f,state(down&&"menu".equals(pressed)));
        ModernDraw.scaledGlyph(g,"tilt",lx,cy,GLYPH,menuOpen?1.25f:1,1,ModernDraw.EMPHASIS);
        ModernDraw.roundRect(g,pillX(),TOP,pillWidth(),BUTTON,BUTTON/2f,surface);
        double open=openT();
        highlight(g,cellX(0),"nine",hover,down,submenu);
        ModernDraw.scaledGlyph(g,"three-bars-horizontal",cellX(0)+CELL/2f,cy,GLYPH,(float)(1-open),1,ModernDraw.EMPHASIS);
        ModernDraw.scaledGlyph(g,"x",cellX(0)+CELL/2f,cy,GLYPH,(float)open,1,ModernDraw.EMPHASIS);
        if(chatCell()){
            boolean on=CoreGui.legacyChat()?com.roblocraft.luau.env.LegacyChat.clientActive(com.roblocraft.luau.client.ClientHost.env()):CoreGui.chat;
            highlight(g,cellX(1),"chat",hover,down,false);
            if(on)ModernDraw.filled(g,"speech-bubble-align-center",cellX(1)+(CELL-GLYPH)/2f,cy-GLYPH/2f,GLYPH,1,ModernDraw.EMPHASIS);
            else ModernDraw.glyph(g,"speech-bubble-align-center",cellX(1)+(CELL-GLYPH)/2f,cy-GLYPH/2f,GLYPH,1,ModernDraw.EMPHASIS);
            badge(g,cellX(1));
        }
        healthBar(g);
        if(menuOpen)ModernWindows.renderAbove(g,hover,down);
        else{ModernWindows.render(g,hover,down);ModernWindows.captures(g,hover,down);}
        submenu(g,hover,down,open);
    }
    private static int state(boolean press){return press?ModernDraw.STATE_16:ModernDraw.STATE_08;}
    private static void highlight(GuiGraphics g,int x,String id,String hover,boolean down,boolean selected){
        float cx=x+CELL/2f,cy=TOP+CELL/2f;
        if(selected)ModernDraw.circle(g,cx,cy,HIT/2f,ModernDraw.STATE_08);
        if(id.equals(hover))ModernDraw.circle(g,cx,cy,HIT/2f,state(down&&id.equals(pressed)));
    }
    private static void badge(GuiGraphics g,int cellX){
        int n=ModernChat.unread();if(n<=0)return;
        String text=n>99?"99+":Integer.toString(n);int w=Math.max(16,ModernDraw.width(text,15,ModernDraw.MEDIUM)+9),h=16,x=cellX+24,y=TOP+8;
        ModernDraw.roundRect(g,x,y,w,h,h/2f,ModernDraw.ACTION);
        ModernDraw.label(g,text,x,y,w,h,15,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.CENTER,YAlign.CENTER);
    }
    private static void healthBar(GuiGraphics g){
        var p=Minecraft.getInstance().player;if(!healthVisible())return;
        int w=healthWidth(),h=healthHeight(),x=UiDraw.width()-HEALTH_SIDE-w,y=TOP+(BUTTON-h)/2;float max=p.getMaxHealth();double pct=max>0?Math.clamp(p.getHealth()/max,0,1):0;
        ModernDraw.nine(g,"ui/TopBar/HealthBarBaseTV",x,y,w,h,8,8,8,7,1,0xFFFFFF);
        int fill=(int)Math.round(w*pct);if(fill>0)ModernDraw.nine(g,"ui/TopBar/HealthBarTV",x,y,fill,h,8,8,8,7,1,UiMath.healthColor(pct));
    }
    private static void submenu(GuiGraphics g,String hover,boolean down,double open){
        if(open<=.01)return;
        var list=items();int x=SIDE,y=SUB_Y,view=subHeight(),h=Math.round(view*(float)open),canvas=subCanvas();float a=(float)open;
        subScroll=Math.clamp(subScroll,0,Math.max(0,canvas-view));
        ModernDraw.roundRect(g,x,y,SUB_W,h,SUB_RADIUS,ModernDraw.fade(ModernDraw.surface(ModernDraw.SURFACE,SURFACE_ALPHA),a));
        ModernDraw.clip(g,x,y,x+SUB_W,y+h);
        for(int i=0;i<list.size();i++){
            var item=list.get(i);int ry=y+i*ROW-subScroll;String id="sub:"+item.id();
            if(ry+ROW<=y||ry>=y+h)continue;
            if(id.equals(hover)&&submenu)ModernDraw.roundRect(g,x,ry,SUB_W,ROW,SUB_RADIUS,ModernDraw.fade(state(down&&id.equals(pressed)),a));
            int tint=item.id().equals("avatar_switcher")?ModernDraw.CONTENT:ModernDraw.EMPHASIS;
            float ix=x+8+(ICON_HOST-GLYPH)/2f,iy=ry+(ROW-GLYPH)/2f;
            if(active(item.id()))ModernDraw.filled(g,item.glyph(),ix,iy,GLYPH,a,tint);else ModernDraw.glyph(g,item.glyph(),ix,iy,GLYPH,a,tint);
            ModernDraw.label(g,item.label(),x+LABEL_X,ry,SUB_W-LABEL_X-8,ROW,20,ModernDraw.BOLD,ModernDraw.fade(ModernDraw.EMPHASIS,a),XAlign.LEFT,YAlign.CENTER);
            if(item.id().equals("shop")&&badge){int bx=x+SUB_W-8-NEW_W,by=ry+(ROW-NEW_H)/2;ModernDraw.roundRect(g,bx,by,NEW_W,NEW_H,4,ModernDraw.fade(ModernDraw.ACTION,a));ModernDraw.label(g,"New",bx,by,NEW_W,NEW_H,15,ModernDraw.MEDIUM,ModernDraw.fade(ModernDraw.EMPHASIS,a),XAlign.CENTER,YAlign.CENTER);}
        }
        ModernDraw.unclip(g);
        if(canvas>view&&hover!=null&&hover.startsWith("sub:")){float track=view-TRACK_PAD*2,hy=y+TRACK_PAD+track*subScroll/canvas,hh=track*view/canvas;ModernDraw.roundRect(g,x+SUB_W-TRACK_W+HANDLE_X,hy,HANDLE_W,hh,HANDLE_W/2f,ModernDraw.fade(ModernDraw.STATE_16,a));}
    }
    private static boolean active(String id){return switch(id){case "shop"->ModernWindows.shopOpen();case "selfie_view"->SelfView.open();case "avatar_switcher"->ModernAvatarSwitcher.open();case "music"->ModernWindows.musicOpen();case "captures"->ModernWindows.capturesOpen();case "leaderboard"->CoreGui.players;case "trust_and_safety"->Minecraft.getInstance().screen instanceof ModernMenu open&&open.onPage(ModernMenu.Tab.REPORT);default->false;};}
    public static void progress(GuiGraphics g){
        if(!ModernAssets.downloading()&&!(ModernAssets.ready()&&System.nanoTime()-ModernAssets.finishedAt()<1_500_000_000L))return;
        int w=UiDraw.width(),h=UiDraw.height(),bw=280,bh=44,x=(w-bw)/2,y=h-65-16-bh;
        ModernDraw.roundRect(g,x,y,bw,bh,8,ModernDraw.UI_CONTRAST);
        String text=ModernAssets.downloading()?ModernAssets.stage():"Roblox UI assets ready";
        ModernDraw.label(g,text,x+12,y+6,bw-24,16,15,ModernDraw.MEDIUM,0xFFFFFFFF,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.roundRect(g,x+12,y+28,bw-24,6,3,0x33FFFFFF);
        double p=ModernAssets.downloading()?ModernAssets.progress():1;
        ModernDraw.roundRect(g,x+12,y+28,(float)Math.max(6,(bw-24)*p),6,3,0xFF335FFF);
    }
}
