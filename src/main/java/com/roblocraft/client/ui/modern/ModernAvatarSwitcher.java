package com.roblocraft.client.ui.modern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.ui.Thumbnails;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.ui.ResetPayload;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ModernAvatarSwitcher {
    private ModernAvatarSwitcher(){}
    public record Outfit(long id,String name,boolean r15){}
    private record Layout(boolean full,boolean vertical,float px,float py,float pw,float ph,float lw,float gx,float gy,float gw,float gh,float vx,float vy,float vw,float vh,float bx,float by,float bw){}
    private static final int WINDOW_W=844,WINDOW_H=754,HEADER=48,CLOSE=24,CLOSE_AT=12,TITLE_X=48,BUTTON_H=32,CELL=102,GAP=12,THUMB_SRC=150,CROP_X=25,CROP_W=100,NAME_GAP=8,MIN_DRAG=25,STEP=100,PICT_W=320,PICT_H=180,SHRINK=3,DIALOG_W=320,DIALOG_PAD=16,DIALOG_TOP=20,CARD_PAD=16,CARD_ICON=32,SHIMMER=8;
    private static final float ROW_EXTRA=40.25f,SIDE_RATIO=.67f,LAYOUT_SPLIT=1.2f,BODY_LINE=18*1.111f;
    private static final int DISABLED=0x0FD0D9FB,HOVER_LAYER=0x10FFFFFF,PRESS_LAYER=0x18FFFFFF,DIALOG_BG=0xFF191A1F,BACKDROP=0xBF0A0A0E;
    private static final String SELECT="foundation/switcher_select",PRESET="foundation/switcher_preset",EMPTY="foundation/switcher_empty";
    private static final long SELECT_ASSET=105161717715713L,PRESET_ASSET=106409086139457L,EMPTY_ASSET=139542773429953L;
    private static final String TYPES="Hat,HairAccessory,FaceAccessory,NeckAccessory,ShoulderAccessory,FrontAccessory,BackAccessory,WaistAccessory,Shirt,Pants,TShirt,Face,Head,Torso,LeftArm,RightArm,LeftLeg,RightLeg,DynamicHead,EyebrowAccessory,EyelashAccessory,JacketAccessory,SweaterAccessory,ShortsAccessory,ShirtAccessory,PantsAccessory,TShirtAccessory,DressSkirtAccessory,LeftShoeAccessory,RightShoeAccessory,ClimbAnimation,DeathAnimation,FallAnimation,IdleAnimation,JumpAnimation,RunAnimation,SwimAnimation,WalkAnimation,EmoteAnimation,MoodAnimation";
    private static final String DIALOG_TITLE="Respawn to switch avatar",DIALOG_TEXT="Or save it for the next time you respawn. Your avatar will update across Roblox.",DIALOG_LATER="This experience doesn’t allow respawning now. You’ll see your updated avatar after you respawn, leave, or join another experience.";
    private static final String SUPPORT_HEAD="This experience may use preset avatars",SUPPORT_TEXT="You can still switch your avatar, but it may not show up correctly in this experience.",CARD_TEXT="You’ll see this avatar after your next respawn, or when you join an experience. You can switch to a different avatar anytime.";
    private static final List<Outfit> OUTFITS=new CopyOnWriteArrayList<>();
    private static volatile int expected,generation;
    private static volatile long loadedFor;
    private static boolean open,placed,dialog,pressing,dragged;
    private static double wx,wy,pressX,pressY,startX,startY;
    private static String pressedId;
    private static Outfit selected,pending;
    private static float scrollFrom,scrollTo;
    private static long scrollAt;

    public static boolean open(){return open;}
    public static boolean dialogOpen(){return dialog;}
    public static void toggle(){open=!open;if(!open)closed();else if(OUTFITS.isEmpty()&&expected==0)loadedFor=0;}
    private static void close(){open=false;closed();}
    private static void closed(){pressing=false;dragged=false;dialog=false;}
    public static void reset(){open=false;placed=false;dialog=false;pressing=false;dragged=false;selected=null;pending=null;scrollFrom=scrollTo=0;forget();}
    private static void forget(){generation++;loadedFor=0;expected=0;OUTFITS.clear();selected=null;pending=null;}
    private static long user(){var p=Minecraft.getInstance().player;return p==null?0:UsernameClient.userId(p.getUUID());}
    private static int mouseX(){return CoreGui.uiX(Minecraft.getInstance().mouseHandler.xpos());}
    private static int mouseY(){return CoreGui.uiY(Minecraft.getInstance().mouseHandler.ypos());}

    private static Layout layout(){
        int W=UiDraw.width(),H=UiDraw.height(),inset=CoreGui.inset();boolean full=W<WINDOW_W||H-inset<WINDOW_H;
        if(!placed){wx=16;wy=inset+8;}
        double cx=Math.clamp(wx,0,Math.max(0,W-WINDOW_W)),cy=Math.clamp(wy,inset,Math.max(inset,H-WINDOW_H));
        float px=full?16:(float)cx,py=full?inset+12:(float)cy,pw=full?W-32:WINDOW_W,ph=full?H-inset-32:WINDOW_H;
        if(pw/ph<LAYOUT_SPLIT){
            float half=(ph-HEADER-1)/2,vh=half-24-44;
            return new Layout(full,true,px,py,pw,ph,pw,px+20,py+HEADER+1+half+22,pw-40,ph-HEADER-1-half-22,px+20,py+HEADER+13,pw-40,vh,px+pw-120,py+HEADER+13+half-24-BUTTON_H,100);
        }
        float lw=pw*SIDE_RATIO,x0=px+lw,rw=pw-lw;
        return new Layout(full,false,px,py,pw,ph,lw,px+20,py+HEADER+10,lw-40,ph-HEADER-10,x0+20,py+12,rw-40,ph-76,x0+20,py+ph-44,rw-40);
    }
    private static int columns(Layout l){return Math.max(1,(int)Math.floor((l.gw+GAP)/CELL));}
    private static float tileW(Layout l){int cols=columns(l);return (l.gw-GAP*(cols-1))/cols;}
    private static float rowH(Layout l){return tileW(l)*1.5f+ROW_EXTRA;}
    private static int tiles(){return OUTFITS.size()+expected;}
    private static boolean empty(){return tiles()==0&&(user()<=0||loadedFor==user());}
    private static float canvas(Layout l){int cols=columns(l),rows=(tiles()+cols-1)/cols;return rows*rowH(l);}
    private static List<FormattedCharSequence> cardLines(Layout l){return ModernDraw.wrap(CARD_TEXT,18,ModernDraw.REGULAR,(int)l.gw-CARD_PAD*2);}
    private static float cardH(Layout l){int lines=cardLines(l).size();return CARD_PAD+CARD_ICON+12+18+20*(lines-1)+CARD_PAD;}
    private static float gridTop(Layout l){return pending==null?l.gy:l.gy+cardH(l)+16;}
    private static float maxScroll(Layout l){return Math.max(0,canvas(l)-(l.gy+l.gh-gridTop(l)));}
    private static float scrollNow(){
        if(com.roblocraft.client.ui.UiConfig.reduceMotion||scrollAt==0)return scrollTo;
        double u=28*(System.nanoTime()-scrollAt)/1e9,k=1-(1+u)*Math.exp(-u);
        return (float)(scrollFrom+(scrollTo-scrollFrom)*k);
    }

    static String target(int x,int y){
        if(!open)return null;
        Layout l=layout();if(!MenuPage.in(x,y,l.px,l.py,l.pw,l.ph))return null;
        if(MenuPage.in(x,y,l.px+CLOSE_AT,l.py+CLOSE_AT,CLOSE,CLOSE))return "sw:close";
        if(MenuPage.in(x,y,l.bx,l.by,l.bw,BUTTON_H))return selected!=null?"sw:continue":"sw:";
        if(empty())return "sw:";
        if(pending!=null&&MenuPage.in(x,y,l.gx+l.gw-CARD_PAD-CLOSE,l.gy+CARD_PAD+(CARD_ICON-CLOSE)/2f,CLOSE,CLOSE))return "sw:cardclose";
        float top=gridTop(l),bottom=l.gy+l.gh;
        if(y>=top&&y<bottom){
            int cols=columns(l);float tw=tileW(l),th=tw*1.5f,row=rowH(l),s=scrollNow();
            for(int i=0;i<OUTFITS.size();i++){float ix=l.gx+(i%cols)*(tw+GAP),iy=top+(i/cols)*row-s;if(MenuPage.in(x,y,ix,iy,tw,th))return "sw:o"+i;}
        }
        return "sw:";
    }
    private static int dialogH(){
        boolean choice=canRespawn();
        return DIALOG_TOP+titleH()+DIALOG_PAD+textH(choice)+DIALOG_PAD+(choice?88:40)+DIALOG_TOP;
    }
    private static boolean canRespawn(){return !com.roblocraft.luau.client.ClientHost.resetDisabled()&&ModernMenu.canRespawn();}
    private static int titleH(){return 25+24*(ModernDraw.wrap(DIALOG_TITLE,25,ModernDraw.BOLD,236).size()-1);}
    private static int textH(boolean choice){return 18+20*(ModernDraw.wrap(choice?DIALOG_TEXT:DIALOG_LATER,18,ModernDraw.REGULAR,DIALOG_W-DIALOG_PAD*2).size()-1);}
    private static float dialogX(){return (UiDraw.width()-DIALOG_W)/2f;}
    private static float dialogY(){return (UiDraw.height()-dialogH())/2f;}
    static String dialogTarget(int x,int y){
        if(!dialog)return null;
        boolean choice=canRespawn();float dx=dialogX(),dy=dialogY();int h=dialogH();
        if(Math.hypot(x-(dx+288),y-(dy+32))<=20)return "dlg:close";
        float ay=dy+DIALOG_TOP+titleH()+DIALOG_PAD+textH(choice)+DIALOG_PAD;
        if(MenuPage.in(x,y,dx+DIALOG_PAD,ay,DIALOG_W-DIALOG_PAD*2,40))return choice?"dlg:respawn":"dlg:ok";
        if(choice&&MenuPage.in(x,y,dx+DIALOG_PAD,ay+48,DIALOG_W-DIALOG_PAD*2,40))return "dlg:save";
        return MenuPage.in(x,y,dx,dy,DIALOG_W,h)?"dlg:":"dlg:back";
    }
    private static int plain(String id,String hover,boolean down){return !id.equals(hover)?0:down&&id.equals(pressedId)?ModernDraw.STATE_12:ModernDraw.STATE_08;}
    private static int primary(String id,String hover,boolean down){return !id.equals(hover)?0:down&&id.equals(pressedId)?PRESS_LAYER:HOVER_LAYER;}
    static void pressed(String t){
        pressedId=t;
        if(t==null){pressing=false;return;}
        dragged=false;
        if(!t.startsWith("sw:"))return;
        pressing=true;pressX=mouseX();pressY=mouseY();startX=wx;startY=wy;
    }
    static boolean fire(String t){
        if(t.startsWith("dlg:")){
            switch(t){
                case "dlg:close","dlg:back"->dialog=false;
                case "dlg:respawn"->{dialog=false;wear();close();respawn();}
                case "dlg:save","dlg:ok"->{dialog=false;wear();pending=selected;}
                default->{}
            }
            return true;
        }
        if(dragged)return true;
        if(t.equals("sw:close"))close();
        else if(t.equals("sw:continue")){if(selected!=null)dialog=true;}
        else if(t.equals("sw:cardclose"))pending=null;
        else if(t.startsWith("sw:o")){int i=Integer.parseInt(t.substring(4));if(i<OUTFITS.size())selected=OUTFITS.get(i);}
        return true;
    }
    private static void wear(){if(selected!=null)UsernameClient.wearOutfit(selected.id(),selected.r15());}
    private static void respawn(){
        var mc=Minecraft.getInstance();
        if(com.roblocraft.luau.client.ClientHost.resetAction()!=null)return;
        if(ClientPlayNetworking.canSend(ResetPayload.TYPE))ClientPlayNetworking.send(new ResetPayload());
        else if(mc.player!=null)mc.player.connection.sendCommand("kill");
    }
    static boolean scrolled(int x,int y,double dy){
        Layout l=layout();if(dy==0||empty())return true;
        if(y<gridTop(l)||y>=l.gy+l.gh||x<l.gx||x>=l.gx+l.gw)return true;
        float now=scrollNow();scrollFrom=now;scrollTo=Math.clamp(scrollTo+(dy>0?-STEP:STEP),0,maxScroll(l));scrollAt=System.nanoTime();return true;
    }

    public static void render(GuiGraphics g,String hover,boolean down){
        if(!open)return;
        long id=user();
        if(loadedFor!=id){if(id>0)load(id);else forget();}
        if(pending!=null&&UsernameClient.wornOutfit()==pending.id())pending=null;
        drag();
        Layout l=layout();
        ModernDraw.roundRect(g,l.px,l.py,l.pw,l.ph,8,ModernDraw.surface(ModernDraw.SURFACE,ModernTopBar.SURFACE_ALPHA));
        header(g,l,hover,down);
        if(empty()){emptyState(g,l);return;}
        if(l.vertical){ModernDraw.fill(g,l.px,l.py+HEADER,l.px+l.pw,l.py+HEADER+1,ModernDraw.STATE_12);ModernDraw.fill(g,l.px,l.py+l.ph,l.px+l.pw,l.py+l.ph+1,ModernDraw.STATE_12);}
        else ModernDraw.fill(g,l.px+l.lw,l.py,l.px+l.lw+1,l.py+l.ph,ModernDraw.STATE_12);
        preview(g,l);
        button(g,l,hover,down);
        if(pending!=null)card(g,l,hover,down);
        grid(g,l,hover,down);
    }
    private static void drag(){
        if(!pressing)return;
        if(!ModernDraw.mouseDown){pressing=false;return;}
        int W=UiDraw.width(),H=UiDraw.height(),inset=CoreGui.inset();if(W<WINDOW_W||H-inset<WINDOW_H)return;
        double dx=mouseX()-pressX,dy=mouseY()-pressY;
        if(!dragged&&Math.hypot(dx,dy)>MIN_DRAG)dragged=true;
        if(dragged){wx=Math.clamp(startX+dx,0,W-WINDOW_W);wy=Math.clamp(startY+dy,inset,H-WINDOW_H);placed=true;}
    }
    private static void header(GuiGraphics g,Layout l,String hover,boolean down){
        float cx=l.px+CLOSE_AT,cy=l.py+CLOSE_AT;
        ModernDraw.roundRect(g,cx,cy,CLOSE,CLOSE,4,plain("sw:close",hover,down));
        closeSprite(g,cx,cy);
        ModernDraw.label(g,"Switch avatar",l.px+TITLE_X,l.py,Math.max(0,l.lw-TITLE_X),HEADER,20,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
    }
    private static void closeSprite(GuiGraphics g,float x,float y){ModernDraw.nineRect(g,ModernAssets.FOUNDATION_SHADOW,360,38,36,36,x,y,CLOSE,CLOSE,0,0,0,0,1,0xFFFFFF);}
    private static void pictogram(GuiGraphics g,String key,long asset,float cx,float y){
        ModernAssets.cloudTexture(key,asset,SHRINK);
        ModernDraw.texture(g,key,cx-PICT_W/2f,y,PICT_W,PICT_H,1,0xFFFFFF);
    }
    private static void preview(GuiGraphics g,Layout l){
        float cx=l.vx+l.vw/2;
        if(selected==null){
            float top=l.vy+(l.vh-PICT_H-18)/2;
            pictogram(g,SELECT,SELECT_ASSET,cx,top);
            ModernDraw.label(g,"Select an avatar",l.vx,top+PICT_H,l.vw,18,18,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.CENTER,YAlign.TOP);
            return;
        }
        var lines=ModernDraw.wrap(SUPPORT_TEXT,15,ModernDraw.REGULAR,(int)l.vw);
        int textH=17+18*(lines.size()-1);float top=l.vy+(l.vh-PICT_H-26-textH)/2;
        pictogram(g,PRESET,PRESET_ASSET,cx,top);
        ModernDraw.label(g,SUPPORT_HEAD,l.vx,top+PICT_H,l.vw,18,18,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.CENTER,YAlign.TOP);
        float ty=ModernDraw.snap(top+PICT_H+27);
        for(var line:lines){ModernDraw.label(g,line,l.vx,ty,l.vw,15,15,ModernDraw.CONTENT,XAlign.CENTER,YAlign.TOP);ty+=18;}
    }
    private static void button(GuiGraphics g,Layout l,String hover,boolean down){
        boolean on=selected!=null;
        ModernDraw.roundRect(g,l.bx,l.by,l.bw,BUTTON_H,8,on?ModernDraw.ACTION:DISABLED);
        ModernDraw.roundRect(g,l.bx,l.by,l.bw,BUTTON_H,8,primary("sw:continue",hover,down));
        ModernDraw.label(g,"Continue",l.bx,l.by,l.bw,BUTTON_H,15,ModernDraw.MEDIUM,on?ModernDraw.EMPHASIS:ModernDraw.fade(ModernDraw.EMPHASIS,.5),XAlign.CENTER,YAlign.CENTER);
    }
    private static void grid(GuiGraphics g,Layout l,String hover,boolean down){
        float top=gridTop(l),bottom=l.gy+l.gh;int cols=columns(l),count=tiles();float tw=tileW(l),th=tw*1.5f,row=rowH(l);
        scrollTo=Math.clamp(scrollTo,0,maxScroll(l));float s=scrollNow();
        ModernDraw.clip(g,l.gx-2,top-2,l.gx+l.gw+2,bottom);
        for(int i=0;i<count;i++){
            float ix=l.gx+(i%cols)*(tw+GAP),iy=top+(i/cols)*row-s;
            if(iy+row<top-2||iy>=bottom)continue;
            if(i<OUTFITS.size())tile(g,OUTFITS.get(i),i,ix,iy,tw,th,hover,down);
            else{ModernDraw.roundRect(g,ix,iy,tw,th,8,ModernDraw.STATE_08);ModernDraw.roundRect(g,ix,iy+th+NAME_GAP,tw*.75f,14,4,ModernDraw.STATE_08);}
        }
        ModernDraw.unclip(g);
    }
    private static void tile(GuiGraphics g,Outfit o,int i,float x,float y,float w,float h,String hover,boolean down){
        float x0=ModernDraw.snap(x),y0=ModernDraw.snap(y),w0=ModernDraw.snap(x+w)-x0,h0=ModernDraw.snap(y+h)-y0;
        ModernDraw.roundRect(g,x0,y0,w0,h0,8,ModernDraw.STATE_08);
        var thumb=Thumbnails.outfit(o.id(),THUMB_SRC);
        if(thumb!=null)ModernDraw.image(g,thumb,x0,y0,w0,h0,CROP_X,0,CROP_W,THUMB_SRC,THUMB_SRC,THUMB_SRC,1,0xFFFFFF);
        ModernDraw.roundRect(g,x0,y0,w0,h0,8,plain("sw:o"+i,hover,down));
        if(selected!=null&&selected.id()==o.id())ModernDraw.roundStroke(g,x0-1,y0-1,w0+2,h0+2,9,1,ModernDraw.EMPHASIS);
        float ty=ModernDraw.snap(y+h+NAME_GAP+1);int shown=0;
        for(var line:ModernDraw.wrap(o.name(),15,ModernDraw.BOLD,(int)w)){if(shown++==2)break;ModernDraw.label(g,line,x,ty,w,15,15,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.TOP);ty+=18;}
    }
    private static void card(GuiGraphics g,Layout l,String hover,boolean down){
        float x=l.gx,y=l.gy,w=l.gw,h=cardH(l);
        ModernDraw.roundRect(g,x,y,w,h,8,ModernDraw.STATE_04);
        ModernDraw.roundStroke(g,x,y,w,h,8,1,ModernDraw.STATE_12);
        float rowY=y+CARD_PAD,tx=x+CARD_PAD+CARD_ICON+8,cx=x+w-CARD_PAD-CLOSE,cy=rowY+(CARD_ICON-CLOSE)/2f;
        ModernDraw.icon(g,"icons/actions/info",x+CARD_PAD,rowY,CARD_ICON,1,0xFFFFFF);
        ModernDraw.label(g,"Avatar switched to \""+pending.name()+"\"",tx,rowY,cx-8-tx,CARD_ICON,18,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.roundRect(g,cx,cy,CLOSE,CLOSE,4,plain("sw:cardclose",hover,down));
        closeSprite(g,cx,cy);
        float ty=rowY+CARD_ICON+12;int shown=0;
        for(var line:cardLines(l))ModernDraw.label(g,line,x+CARD_PAD,ty+(int)(shown++*BODY_LINE),w-CARD_PAD*2,18,18,ModernDraw.CONTENT,XAlign.LEFT,YAlign.TOP);
    }
    private static void emptyState(GuiGraphics g,Layout l){
        float top=l.py+HEADER,h=l.ph-HEADER,block=PICT_H+20+8+18,y=top+(h-block)/2,cx=l.px+l.pw/2;
        pictogram(g,EMPTY,EMPTY_ASSET,cx,y);
        ModernDraw.label(g,"No avatars available",l.px,y+PICT_H,l.pw,20,20,ModernDraw.BOLD,ModernDraw.CONTENT,XAlign.CENTER,YAlign.TOP);
        ModernDraw.label(g,"You may add more avatars in Customize tab.",l.px,y+PICT_H+28,l.pw,18,18,ModernDraw.REGULAR,ModernDraw.CONTENT,XAlign.CENTER,YAlign.TOP);
    }

    public static void overlay(GuiGraphics g){
        if(!dialog)return;
        var mc=Minecraft.getInstance();boolean live=mc.screen==null||mc.screen instanceof ModernMenu;
        String hover=live&&!mc.mouseHandler.isMouseGrabbed()?dialogTarget(mouseX(),mouseY()):null;
        boolean down=ModernDraw.mouseDown;
        boolean choice=canRespawn();float x=dialogX(),y=dialogY();int h=dialogH(),inner=DIALOG_W-DIALOG_PAD*2;
        ModernDraw.fill(g,0f,0f,UiDraw.width(),UiDraw.height(),BACKDROP);
        ModernDraw.nineRect(g,ModernAssets.FOUNDATION_SHADOW,0,478,33,33,x-16,y-15.5f,DIALOG_W+32,h+31,16,16,16,16,2,.15f,0x000000);
        ModernDraw.roundStroke(g,x-1,y-1,DIALOG_W+2,h+2,17,1,ModernDraw.STATE_12);
        ModernDraw.roundRect(g,x,y,DIALOG_W,h,16,DIALOG_BG);
        float ty=y+DIALOG_TOP;
        for(var line:ModernDraw.wrap(DIALOG_TITLE,25,ModernDraw.BOLD,236)){ModernDraw.label(g,line,x+DIALOG_PAD,ty,236,25,25,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.TOP);ty+=24;}
        ModernDraw.circle(g,x+288,y+32,20,plain("dlg:close",hover,down));
        ModernDraw.glyph(g,"x",x+276,y+20,24,1,ModernDraw.EMPHASIS);
        float by=y+DIALOG_TOP+titleH()+DIALOG_PAD;int shown=0;
        for(var line:ModernDraw.wrap(choice?DIALOG_TEXT:DIALOG_LATER,18,ModernDraw.REGULAR,inner))ModernDraw.label(g,line,x+DIALOG_PAD,by+(int)(shown++*BODY_LINE),inner,18,18,ModernDraw.CONTENT,XAlign.LEFT,YAlign.TOP);
        float ay=y+DIALOG_TOP+titleH()+DIALOG_PAD+textH(choice)+DIALOG_PAD;
        dialogButton(g,choice?"Respawn":"OK",choice?"dlg:respawn":"dlg:ok",x+DIALOG_PAD,ay,inner,true,hover,down);
        if(choice)dialogButton(g,"Save for next respawn","dlg:save",x+DIALOG_PAD,ay+48,inner,false,hover,down);
    }
    private static void dialogButton(GuiGraphics g,String text,String id,float x,float y,int w,boolean emphasis,String hover,boolean down){
        ModernDraw.roundRect(g,x,y,w,40,8,emphasis?ModernDraw.ACTION:ModernDraw.STATE_12);
        ModernDraw.roundRect(g,x,y,w,40,8,emphasis?primary(id,hover,down):plain(id,hover,down));
        ModernDraw.label(g,text,x,y,w,40,18,ModernDraw.MEDIUM,ModernDraw.EMPHASIS,XAlign.CENTER,YAlign.CENTER);
    }

    private static void load(long user){
        int run=++generation;loadedFor=user;OUTFITS.clear();expected=SHIMMER;selected=null;pending=null;scrollFrom=scrollTo=0;
        Thread t=new Thread(()->{
            try{fetch(user,run);}
            catch(IOException|RuntimeException e){Roblocraft.LOGGER.warn("Could not load the outfits of user {}: {}",user,e.toString());}
            finally{if(run==generation)expected=0;}
        },"Roblocraft outfits");
        t.setDaemon(true);t.start();
    }
    private static JsonObject get(AvatarHttp http,String url) throws IOException{return JsonParser.parseString(new String(http.request(URI.create(url),"GET",null,""),StandardCharsets.UTF_8)).getAsJsonObject();}
    private static void fetch(long user,int run) throws IOException{
        var http=UsernameClient.transport();
        List<JsonObject> list=new ArrayList<>();String token="";
        do{
            var page=get(http,"https://avatar.roblox.com/v2/avatar/users/"+user+"/outfits?page=1&itemsPerPage=100&isEditable=true"+(token.isEmpty()?"":"&paginationToken="+URLEncoder.encode(token,StandardCharsets.UTF_8)));
            for(var item:page.getAsJsonArray("data"))list.add(item.getAsJsonObject());
            token=page.has("paginationToken")&&!page.get("paginationToken").isJsonNull()?page.get("paginationToken").getAsString():"";
        }while(!token.isEmpty()&&list.size()<1000&&run==generation);
        if(run!=generation)return;
        expected=list.size();
        Set<Long> owned=owned(http,user);Map<Long,Boolean> checked=new HashMap<>();
        for(var entry:list){
            if(run!=generation)return;
            long id=entry.get("id").getAsLong();
            try{
                var details=get(http,"https://avatar.roblox.com/v3/outfits/"+id+"/details");
                if(run!=generation)return;
                if(owns(http,user,details,owned,checked))OUTFITS.add(new Outfit(id,entry.get("name").getAsString(),!"R6".equals(details.has("playerAvatarType")?details.get("playerAvatarType").getAsString():"R15")));
            }catch(IOException|RuntimeException e){Roblocraft.LOGGER.warn("Could not read outfit {}: {}",id,e.toString());}
            expected=Math.max(0,expected-1);
        }
    }
    private static Set<Long> owned(AvatarHttp http,long user){
        try{
            var view=get(http,"https://inventory.roblox.com/v1/users/"+user+"/can-view-inventory");
            if(!view.has("canView")||!view.get("canView").getAsBoolean())return null;
            Set<Long> out=new HashSet<>();String cursor="";
            do{
                var page=get(http,"https://inventory.roblox.com/v2/users/"+user+"/inventory?assetTypes="+TYPES+"&limit=100&sortOrder=Asc&cursor="+URLEncoder.encode(cursor,StandardCharsets.UTF_8));
                for(var item:page.getAsJsonArray("data"))out.add(item.getAsJsonObject().get("assetId").getAsLong());
                cursor=page.has("nextPageCursor")&&!page.get("nextPageCursor").isJsonNull()?page.get("nextPageCursor").getAsString():"";
            }while(!cursor.isEmpty());
            return out;
        }catch(IOException|RuntimeException e){Roblocraft.LOGGER.warn("Could not read the inventory of user {}: {}",user,e.toString());return null;}
    }
    private static boolean owns(AvatarHttp http,long user,JsonObject details,Set<Long> owned,Map<Long,Boolean> checked){
        if(owned==null||!details.has("assets"))return true;
        for(var item:details.getAsJsonArray("assets")){
            long asset=item.getAsJsonObject().get("id").getAsLong();
            if(owned.contains(asset))continue;
            Boolean known=checked.get(asset);
            if(known==null){
                try{known=new String(http.request(URI.create("https://inventory.roblox.com/v1/users/"+user+"/items/0/"+asset+"/is-owned"),"GET",null,""),StandardCharsets.UTF_8).trim().equals("true");}
                catch(IOException e){known=true;}
                checked.put(asset,known);
            }
            if(!known)return false;
        }
        return true;
    }
}
