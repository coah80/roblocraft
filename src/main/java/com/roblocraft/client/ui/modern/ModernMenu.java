package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import com.roblocraft.ui.ClearPhysicsPayload;
import com.roblocraft.ui.ResetPayload;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public final class ModernMenu extends RobloxScreen {
    public enum Tab{PEOPLE("People","two-people"),SETTINGS("Settings","gear"),GALLERY("Gallery","image"),REPORT("Report","flag"),HELP("Help","circle-question");
        final String title,glyph;Tab(String title,String glyph){this.title=title;this.glyph=glyph;}}
    public enum Confirm{NONE,RESPAWN,LEAVE,CLEAR}
    static final int HUB_W=800,PAD_SIDE=20,TAB_W=160,TAB_GLYPH=24,TAB_GAP=10,TAB_TEXT=19,RADIUS=10,CLIP_Y=60,VIEW_Y=72,VIEW_INSET=20,BUTTONS_Y=6,BIG_H=48,BIG_GAP=8,HINT=40,HINT_Y=4,HINT_SPRITE=36,HINT_V=38,HINT_L=378,HINT_R=416,HINT_ESC=340,HINT_SHEET=512,BIG_TEXT=18,CONFIRM_Y=77,CONFIRM_H=200,CONFIRM_TEXT=30,CONFIRM_W=200,CONFIRM_B_H=48,CONFIRM_B_Y=277,CONFIRM_X=210,CONFIRM_X2=430,CONFIRM_B_TEXT=20,MIN_PAGE=150,MAX_PAGE=600,CHROME=134,BAR=120;
    private static final float BIG_W=784/3f,TAB_TEXT_Y=20.5f;
    private static final double SURFACE_ALPHA=.7,DARKEN=.5,BUFFER=.05;
    private static final int THUMB_BODY=0x80FFFFFF,THUMB_CAP=0x40FFFFFF;
    private static final long FADE=200_000_000L,REPEAT=200_000_000L;
    private final EnumMap<Tab,MenuPage> pages=new EnumMap<>(Tab.class);
    private final EnumMap<Tab,Integer> scrolls=new EnumMap<>(Tab.class);
    private Tab tab;
    private Confirm confirm=Confirm.NONE;
    private int confirmSelected;
    private boolean ring;
    private final long opened=System.nanoTime();
    private long closing;
    private double lastAlpha;
    private String pressTarget,topPress;
    private boolean outsidePress;
    private final Set<Integer> down=new HashSet<>();
    public ModernMenu(){this(Tab.PEOPLE);}
    public ModernMenu(Tab tab){super("Roblox menu");this.tab=tab;}
    public ModernMenu(Confirm confirm){this(Tab.PEOPLE);this.confirm=confirm;}
    public static ModernMenu keyboard(){var menu=new ModernMenu();menu.ring=true;return menu;}
    public static void openRespawn(){
        var mc=Minecraft.getInstance();String action=com.roblocraft.luau.client.ClientHost.resetAction();
        if("callback".equals(action)||"disabled".equals(action))return;
        if(canRespawn())mc.setScreen(new ModernMenu(Confirm.RESPAWN));else CoreGui.system("Respawn is unavailable on this server.");
    }
    static boolean canRespawn(){var mc=Minecraft.getInstance();return ClientPlayNetworking.canSend(ResetPayload.TYPE)||mc.player!=null&&mc.player.hasPermissions(2);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(confirming()){leaveConfirm();return;}if(closing==0)closing=System.nanoTime();}
    void dismiss(){leaveConfirm();ring=false;if(closing==0)closing=System.nanoTime();}
    boolean onPage(Tab t){return !confirming()&&tab==t;}
    void togglePage(Tab t){ring=false;if(onPage(t)){dismiss();return;}leaveConfirm();switchTab(t);}
    void toggleRespawn(){ring=false;if(confirm==Confirm.RESPAWN)dismiss();else fire("respawn");}
    @Override public void removed(){for(var page:pages.values())page.closed();ModernWindows.menuClosed();}
    private boolean confirming(){return confirm!=Confirm.NONE;}
    private void leaveConfirm(){confirm=Confirm.NONE;confirmSelected=0;}
    void confirm(Confirm value){confirm=value;confirmSelected=0;}
    private MenuPage page(){return pages.computeIfAbsent(tab,t->switch(t){case PEOPLE->new MenuPeoplePage(this);case SETTINGS->new MenuSettingsPage(this);case GALLERY->new MenuGalleryPage(this);case REPORT->new MenuReportPage(this);case HELP->new MenuHelpPage(this);});}
    private static int pageHeight(){int h=UiDraw.height();return Math.clamp((int)Math.round(h-(BUFFER*h*2+BAR)),MIN_PAGE,MAX_PAGE);}
    private static int containerW(){return HUB_W+PAD_SIDE*2;}
    private static int containerH(){return pageHeight()+CHROME;}
    private static float containerX(){return UiDraw.width()/2f-containerW()/2f;}
    private static float containerY(){return UiDraw.height()/2f+10-containerH()/2f;}
    private static boolean inContainer(int x,int y){return MenuPage.in(x,y,containerX(),containerY(),containerW(),containerH());}
    private static float left(){return containerX()+PAD_SIDE;}
    private static float viewTop(){return containerY()+VIEW_Y;}
    private static int viewH(){return pageHeight()-VIEW_INSET;}
    float visibleTop(){return page().canvas()>viewH()?viewTop():containerY()+CLIP_Y;}
    float visibleBottom(){return page().canvas()>viewH()?viewTop()+viewH():containerY()+CLIP_Y+pageHeight();}
    boolean inView(int x,int y){return x>=left()&&x<left()+HUB_W&&y>=visibleTop()&&y<visibleBottom();}
    private static float tabX(Tab t){return left()+t.ordinal()*TAB_W;}
    private static float bottomY(){return containerY()+CLIP_Y+pageHeight()+BUTTONS_Y;}
    private int scroll(){return Math.clamp(scrolls.getOrDefault(tab,0),0,Math.max(0,page().canvas()-viewH()));}
    void scroll(int value){scrolls.put(tab,Math.clamp(value,0,Math.max(0,page().canvas()-viewH())));}
    void reveal(int top,int bottom){int s=scroll(),view=viewH();if(top<s)scroll(top);else if(bottom>s+view)scroll(bottom-view);}
    private double alpha(){if(UiConfig.reduceMotion)return closing!=0?0:1;long now=System.nanoTime();if(closing!=0)return lastAlpha*(1-Math.min(1,(now-closing)/(double)FADE));return Math.min(1,(now-opened)/(double)FADE);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);
        double a=alpha();if(closing==0)lastAlpha=a;
        if(closing!=0&&a<=0){minecraft.setScreen(null);UiDraw.end(g);return;}
        int lx=(int)px(mx),ly=(int)py(my);String hover=targetAt(lx,ly);boolean pressed=ModernDraw.mouseDown;
        UiDraw.fill(g,0,0,UiDraw.width(),UiDraw.height(),ModernDraw.alpha(0,DARKEN*a));
        ModernDraw.opacity((float)a);
        ModernDraw.roundRect(g,containerX(),containerY(),containerW(),containerH(),RADIUS,ModernDraw.surface(0,SURFACE_ALPHA));
        if(confirming())confirmPage(g,hover,pressed);
        else{
            hub(g,hover);
            var page=page();float top=viewTop();int view=viewH(),canvas=page.canvas(),s=scroll();
            ModernDraw.clip(g,left(),visibleTop(),left()+HUB_W,visibleBottom());
            page.render(g,left(),top-s,lx,ly,hover,pressed);
            ModernDraw.unclip(g);
            if(canvas>view){float thumb=Math.max(20f,view*(float)view/canvas),ty=ModernDraw.snap(top+(view-thumb)*s/Math.max(1,canvas-view)),tb=ModernDraw.snap(top+(view-thumb)*s/Math.max(1,canvas-view)+thumb),bx=left()+HUB_W-1;ModernDraw.fill(g,bx,ty,bx+1,ty+1,THUMB_CAP);ModernDraw.fill(g,bx,ty+1,bx+1,tb-1,THUMB_BODY);ModernDraw.fill(g,bx,tb-1,bx+1,tb,THUMB_CAP);}
            bottom(g,hover,pressed);
            page.overlay(g,lx,ly,hover);
        }
        g.flush();ModernDraw.opacity(1);
        if(CoreGui.topbarEnabled)ModernTopBar.render(g,true);
        ModernAvatarSwitcher.overlay(g);
        UiDraw.end(g);
    }
    private void hub(GuiGraphics g,String hover){
        float y=containerY();
        for(Tab t:Tab.values()){
            float tx=tabX(t);boolean selected=t==tab;float alpha=selected?1f:("tab:"+t.name()).equals(hover)?.75f:.5f;
            int tw=ModernDraw.width(t.title,TAB_TEXT,ModernDraw.MEDIUM);float gx=tx+(TAB_W-(TAB_GLYPH+TAB_GAP+tw))/2f;
            ModernDraw.glyph(g,t.glyph,gx,y+18,TAB_GLYPH,alpha,0xFFFFFF);
            ModernDraw.label(g,t.title,gx+TAB_GLYPH+TAB_GAP,y+TAB_TEXT_Y,tw,TAB_TEXT,TAB_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,alpha),XAlign.LEFT,YAlign.CENTER);
            if(selected)ModernDraw.fill(g,tx+3,y+58,tx+161,y+60,0xFFFFFFFF);
        }
        ModernDraw.fill(g,left(),y+59,left()+HUB_W,y+60,ModernDraw.DIVIDER);
    }
    private void bottom(GuiGraphics g,String hover,boolean pressed){
        big(g,"leave","Leave",HINT_L,0,hover,pressed);
        big(g,"respawn","Respawn",HINT_R,1,hover,pressed);
        big(g,"resume","Resume",HINT_ESC,2,hover,pressed);
    }
    private void big(GuiGraphics g,String id,String text,int u,int index,String hover,boolean pressed){
        float x=left()+index*(BIG_W+BIG_GAP),y=bottomY();boolean primary=index==2;int tint=primary?ModernDraw.ACTION_TEXT:ModernDraw.EMPHASIS;
        ModernDraw.roundRect(g,x,y,BIG_W,BIG_H,8,primary?ModernDraw.fade(ModernDraw.ACTION,.4):ModernDraw.STATE_12);
        if(id.equals(hover))ModernDraw.roundRect(g,x,y,BIG_W,BIG_H,8,pressed?ModernDraw.STATE_16:ModernDraw.STATE_08);
        int tw=ModernDraw.width(text,BIG_TEXT,ModernDraw.BOLD);float gx=x+(BIG_W-(HINT+BIG_GAP+tw))/2f;
        var sheet=ModernAssets.texture(ModernAssets.KEY_HINTS);
        if(sheet!=null)ModernDraw.image(g,sheet,ModernDraw.snap(gx),ModernDraw.snap(y+HINT_Y),HINT,HINT,u,HINT_V,HINT_SPRITE,HINT_SPRITE,HINT_SHEET,HINT_SHEET,1,tint);
        ModernDraw.label(g,text,gx+HINT+BIG_GAP,y+BIG_H/2f,tw,0,BIG_TEXT,ModernDraw.BOLD,tint,XAlign.CENTER,YAlign.CENTER);
        if(primary&&ring)ring(g,x,y,BIG_W,BIG_H,6,3);
    }
    private static void ring(GuiGraphics g,float x,float y,float w,float h,float outset,float thick){ModernDraw.roundStroke(g,x-outset,y-outset,w+outset*2,h+outset*2,14,thick,0xFFFFFFFF);}
    private String[] confirmText(){return switch(confirm){case RESPAWN->new String[]{"Are you sure you want to respawn your character?","Respawn"};case LEAVE->new String[]{"Are you sure you want to leave the game?","Leave"};default->new String[]{"Are you sure you want to clear all physics items?","Clear"};};}
    private void confirmPage(GuiGraphics g,String hover,boolean pressed){
        var text=confirmText();float cx=containerX(),cy=containerY(),by=cy+CONFIRM_B_Y;
        ModernDraw.wrapped(g,text[0],left(),cy+CONFIRM_Y,HUB_W,CONFIRM_H,CONFIRM_TEXT,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.CENTER,YAlign.CENTER,3);
        float yes=cx+CONFIRM_X,no=cx+CONFIRM_X2;
        ModernDraw.roundRect(g,yes,by,CONFIRM_W,CONFIRM_B_H,8,ModernDraw.fade(ModernDraw.ACTION,.4));
        if("yes".equals(hover))ModernDraw.roundRect(g,yes,by,CONFIRM_W,CONFIRM_B_H,8,pressed?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.label(g,text[1],yes,by,CONFIRM_W,CONFIRM_B_H,CONFIRM_B_TEXT,ModernDraw.MEDIUM,ModernDraw.ACTION_TEXT,XAlign.CENTER,YAlign.CENTER);
        ModernDraw.roundStroke(g,no,by,CONFIRM_W,CONFIRM_B_H,8,1,ModernDraw.CONTENT);
        if("no".equals(hover))ModernDraw.roundRect(g,no,by,CONFIRM_W,CONFIRM_B_H,8,pressed?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.label(g,"Don't "+text[1],no,by,CONFIRM_W,CONFIRM_B_H,CONFIRM_B_TEXT,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.CENTER,YAlign.CENTER);
        ring(g,confirmSelected==0?yes:no,by,CONFIRM_W,CONFIRM_B_H,7.5f,2);
    }
    private String targetAt(int x,int y){
        if(closing!=0||ModernTopBar.menuTarget(x,y)!=null)return null;
        if(confirming()){float by=containerY()+CONFIRM_B_Y;if(MenuPage.in(x,y,containerX()+CONFIRM_X,by,CONFIRM_W,CONFIRM_B_H))return "yes";if(MenuPage.in(x,y,containerX()+CONFIRM_X2,by,CONFIRM_W,CONFIRM_B_H))return "no";return null;}
        var page=page();String over=page.overlayTarget(x,y);if(over!=null)return over;
        float hy=containerY();for(Tab t:Tab.values())if(MenuPage.in(x,y,tabX(t),hy,TAB_W,60))return "tab:"+t.name();
        float by=bottomY();for(int i=0;i<3;i++)if(MenuPage.in(x,y,left()+i*(BIG_W+BIG_GAP),by,BIG_W,BIG_H))return i==0?"leave":i==1?"respawn":"resume";
        return inView(x,y)?page.target(left(),viewTop()-scroll(),x,y):null;
    }
    private void fire(String t){
        if(t.startsWith("tab:")){switchTab(Tab.valueOf(t.substring(4)));return;}
        switch(t){
            case "yes"->confirmYes();
            case "no"->leaveConfirm();
            case "respawn"->{String action=com.roblocraft.luau.client.ClientHost.resetAction();if("callback".equals(action)||"disabled".equals(action))onClose();else if(canRespawn())confirm(Confirm.RESPAWN);else{CoreGui.system("Respawn is unavailable on this server.");onClose();}}
            case "leave"->confirm(Confirm.LEAVE);
            case "resume"->onClose();
            default->page().fire(t);
        }
    }
    void requestClear(){if(ClientPlayNetworking.canSend(ClearPhysicsPayload.TYPE)&&(minecraft.hasSingleplayerServer()||minecraft.player!=null&&minecraft.player.hasPermissions(2)))confirm(Confirm.CLEAR);else{CoreGui.system("Clearing physics is unavailable on this server.");onClose();}}
    private void confirmYes(){
        switch(confirm){
            case RESPAWN->{if(ClientPlayNetworking.canSend(ResetPayload.TYPE))ClientPlayNetworking.send(new ResetPayload());else if(minecraft.player!=null)minecraft.player.connection.sendCommand("kill");leaveConfirm();onClose();}
            case CLEAR->{ClientPlayNetworking.send(new ClearPhysicsPayload());leaveConfirm();onClose();}
            case LEAVE->leave();
            default->{}
        }
    }
    private void leave(){boolean single=minecraft.hasSingleplayerServer();minecraft.level.disconnect();if(single)minecraft.disconnect(new GenericMessageScreen(net.minecraft.network.chat.Component.translatable("menu.savingLevel")));else minecraft.disconnect();var title=new TitleScreen();minecraft.setScreen(single?title:new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(title));}
    private void switchTab(Tab t){if(t==tab)return;page().clicked();tab=t;}
    @Override public boolean mouseClicked(double mx,double my,int button){
        int x=(int)px(mx),y=(int)py(my);if(button!=0||closing!=0)return true;
        outsidePress=false;
        String top=CoreGui.topbarEnabled?ModernTopBar.menuTarget(x,y):null;
        if(ModernTopBar.submenuOpen()&&(top==null||!top.startsWith("sub:")&&!top.equals("nine")))ModernTopBar.closeSubmenu();
        if(top!=null){topPress=top;ModernTopBar.pressed(top);return true;}
        if(!confirming())page().clicked();
        pressTarget=targetAt(x,y);
        outsidePress=pressTarget==null&&!inContainer(x,y);
        if(pressTarget!=null&&!confirming()&&page().press(pressTarget,left(),viewTop()-scroll(),x,y))pressTarget=null;
        return true;
    }
    @Override public boolean mouseReleased(double mx,double my,int button){
        int x=(int)px(mx),y=(int)py(my);
        if(topPress!=null){String top=topPress;topPress=null;ModernTopBar.pressed(null);if(button==0&&closing==0&&top.equals(ModernTopBar.menuTarget(x,y))){ring=false;ModernTopBar.fire(top);}return true;}
        String t=pressTarget;pressTarget=null;
        if(!confirming())page().release();
        if(button==0&&closing==0&&t!=null&&t.equals(targetAt(x,y)))fire(t);
        if(button==0&&closing==0&&outsidePress&&!inContainer(x,y))dismiss();
        outsidePress=false;
        return true;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){if(!confirming())page().drag(left(),(int)px(mx));return true;}
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(CoreGui.topbarEnabled&&ModernTopBar.scrolled((int)px(mx),(int)py(my),dy))return true;
        if(confirming()||dy==0)return false;
        if(page().scrolled((int)px(mx),(int)py(my),dy))return true;
        scroll(scroll()-(int)Math.round(dy*40));return true;
    }
    @Override public void tick(){if(!confirming())page().tick();}
    @Override public boolean charTyped(char c,int mods){return !confirming()&&page().chars(c);}
    @Override public boolean keyPressed(int key,int scan,int mods){
        boolean repeat=!down.add(key);
        if(!confirming()&&page().key(key,mods))return true;
        if(key==GLFW.GLFW_KEY_ESCAPE){if(!repeat){if(confirming())leaveConfirm();else onClose();}return true;}
        if(repeat)return true;
        if(key==GLFW.GLFW_KEY_F9){DeveloperConsole.open();return true;}
        if(confirming()){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)fire(confirmSelected==0?"yes":"no");
            else if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)confirmSelected=1-confirmSelected;
            return true;
        }
        if((key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)&&ring)onClose();
        else if(key==GLFW.GLFW_KEY_R)fire("respawn");
        else if(key==GLFW.GLFW_KEY_L)fire("leave");
        else if(key==GLFW.GLFW_KEY_TAB){Tab[] all=Tab.values();switchTab(all[Math.floorMod(tab.ordinal()+((mods&GLFW.GLFW_MOD_SHIFT)!=0?-1:1),all.length)]);}
        else if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN)scroll(scroll()+(key==GLFW.GLFW_KEY_PAGE_UP?-100:100));
        return true;
    }
    @Override public boolean keyReleased(int key,int scan,int mods){down.remove(key);return true;}
    static boolean paste(int key,int mods){return pasteChord(key,mods);}
    static String pasted(){return clipboard();}
    static long repeatNanos(){return REPEAT;}
}
