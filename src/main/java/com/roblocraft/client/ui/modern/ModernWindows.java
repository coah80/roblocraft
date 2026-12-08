package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class ModernWindows {
    private ModernWindows(){}
    private static final int SHOP_W=844,SHOP_H=754,SHOP_BOTTOM=113,SHOP_TITLE=48,MUSIC_X=16,MUSIC_Y=66,MUSIC_W=300,MUSIC_H=62,CAP_W=44,CAP_H=136,CAP_SIDE=66,CTA=48,TOOLTIP_H=27;
    private static final int MUSIC_BG=0x191A1F;
    private static final float[] MUSIC_BARS={.4f,.3f,.75f,.55f};
    private static boolean shop,music,captures;
    private static final java.util.List<String> ORDER=new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.Set<String> ABOVE=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static void reset(){shop=music=captures=false;ORDER.clear();ABOVE.clear();ModernAvatarSwitcher.reset();}
    static void menuClosed(){ABOVE.clear();}
    private static boolean menuOpen(){return Minecraft.getInstance().screen instanceof ModernMenu;}
    public static boolean shopOpen(){return shop;}
    public static boolean musicOpen(){return music;}
    public static boolean capturesOpen(){return captures;}
    public static void toggleShop(){shop=!shop;}
    public static void toggleMusic(){music=!music;}
    public static void toggleCaptures(){captures=!captures;}
    public static void toggleSwitcher(){ModernAvatarSwitcher.toggle();}
    private static void sync(String id,boolean open){if(open==ORDER.contains(id))return;if(open){ORDER.add(id);if(menuOpen())ABOVE.add(id);}else{ORDER.remove(id);ABOVE.remove(id);}}
    private static String[] order(){sync("shop",shop);sync("music",music);sync("switcher",ModernAvatarSwitcher.open());sync("selfie",SelfView.open());return ORDER.toArray(new String[0]);}
    private static String shopTarget(int x,int y){int sx=shopX(),sy=shopY();if(in(x,y,sx+20,sy+2,40,40))return "shop:close";if(in(x,y,sx,sy,SHOP_W,shopH()))return "shop:";return null;}
    private static String windowTarget(String id,int x,int y){return switch(id){case "shop"->shopTarget(x,y);case "music"->in(x,y,MUSIC_X,MUSIC_Y,MUSIC_W,MUSIC_H)?"music:":null;case "switcher"->ModernAvatarSwitcher.target(x,y);default->null;};}
    private static boolean inSelfie(int x,int y){double[] b=SelfView.bounds();return x>=b[0]&&y>=b[1]&&x<b[0]+b[2]&&y<b[1]+b[3];}
    public static boolean covered(int x,int y){
        if(ModernAvatarSwitcher.dialogOpen())return true;
        String[] ids=order();
        for(int i=ids.length-1;i>=0;i--){if(ids[i].equals("selfie"))return false;if(windowTarget(ids[i],x,y)!=null)return true;}
        return false;
    }
    private static boolean in(int x,int y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
    private static int shopH(){return Math.min(SHOP_H,UiDraw.height()-ModernTopBar.SUB_Y-SHOP_BOTTOM);}
    private static int shopX(){return (UiDraw.width()-SHOP_W)/2;}
    private static int shopY(){return UiDraw.height()-SHOP_BOTTOM-shopH();}
    private static int capX(){return UiDraw.width()-CAP_SIDE-CAP_W;}
    private static int capY(){return UiDraw.height()/2-CAP_H/2;}
    static String target(int x,int y){
        if(captures){int cx=capX()-2,cy=capY();if(in(x,y,cx,cy+8,CTA,CTA))return "cap:video";if(in(x,y,cx,cy+56,CTA,CTA))return "cap:shot";if(in(x,y,capX(),cy,CAP_W,CAP_H))return "cap:";}
        String[] ids=order();boolean menu=menuOpen();
        for(int i=ids.length-1;i>=0;i--){
            if(menu&&!ABOVE.contains(ids[i]))continue;
            if(ids[i].equals("selfie")){if(inSelfie(x,y))return null;continue;}
            String t=windowTarget(ids[i],x,y);if(t!=null)return t;
        }
        return null;
    }
    static boolean fire(String t){
        if(t.startsWith("sw:")||t.startsWith("dlg:"))return ModernAvatarSwitcher.fire(t);
        switch(t){
            case "shop:close"->shop=false;
            case "shop:","music:","cap:"->{}
            case "cap:shot"->screenshot();
            case "cap:video"->RobloxNotifications.post("Captures","Video capture isn't available here",3);
            default->{return false;}
        }
        return true;
    }
    public static void screenshot(){
        var mc=Minecraft.getInstance();
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,mc.getMainRenderTarget(),m->mc.execute(()->RobloxNotifications.message("Screenshot saved",2)));
    }
    static boolean scrolled(int x,int y,double dy){String t=target(x,y);return t!=null&&t.startsWith("sw:")&&ModernAvatarSwitcher.scrolled(x,y,dy);}
    private static void draw(GuiGraphics g,String id,String hover,boolean down){
        switch(id){
            case "shop"->shop(g,hover,down);
            case "music"->music(g);
            case "switcher"->ModernAvatarSwitcher.render(g,hover,down);
            case "selfie"->SelfView.render(g);
            default->{}
        }
    }
    public static void render(GuiGraphics g,String hover,boolean down){
        boolean menu=menuOpen();
        for(String id:order())if(!menu||!ABOVE.contains(id))draw(g,id,hover,down);
        if(!ORDER.contains("selfie"))SelfView.render(g);
    }
    static void renderAbove(GuiGraphics g,String hover,boolean down){for(String id:order())if(ABOVE.contains(id))draw(g,id,hover,down);}
    public static void captures(GuiGraphics g,String hover,boolean down){if(captures)pill(g,hover,down);}
    private static void shop(GuiGraphics g,String hover,boolean down){
        int x=shopX(),y=shopY(),h=shopH();
        ModernDraw.roundRect(g,x,y,SHOP_W,h,8,ModernDraw.surface(ModernDraw.SURFACE,ModernTopBar.SURFACE_ALPHA));
        ModernDraw.roundRect(g,x,y,SHOP_W,SHOP_TITLE,8,0xFF000000|ModernDraw.SURFACE);
        ModernDraw.fill(g,x,y+SHOP_TITLE-8,x+SHOP_W,y+SHOP_TITLE,0xFF000000|ModernDraw.SURFACE);
        if("shop:close".equals(hover))ModernDraw.roundRect(g,x+20,y+2,40,40,8,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.glyph(g,"x",x+28,y+10,24,1,ModernDraw.EMPHASIS);
        ModernDraw.label(g,"Shop",x+68,y+1,200,40,25,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.glyph(g,"three-dots-horizontal",x+744,y+9,24,1,ModernDraw.EMPHASIS);
        ModernDraw.glyph(g,"magnifying-glass",x+792,y+9,24,1,ModernDraw.EMPHASIS);
    }
    private static void music(GuiGraphics g){
        ModernDraw.roundRect(g,MUSIC_X,MUSIC_Y,MUSIC_W,MUSIC_H,8,ModernDraw.surface(MUSIC_BG,ModernTopBar.SURFACE_ALPHA));
        ModernAssets.cloudTexture(ModernAssets.MUSIC_SHEET,ModernAssets.MUSIC_SHEET_ASSET);
        ModernDraw.nineRect(g,ModernAssets.MUSIC_SHEET,233,378,36,36,MUSIC_X+8,MUSIC_Y+14,36,36,0,0,0,0,1,0xFFFFFF);
        float barW=18/5.2f-2,bx=MUSIC_X+17+(18-(barW*4+6))/2;
        for(float bar:MUSIC_BARS){float bh=18*bar;ModernDraw.roundRect(g,bx,MUSIC_Y+23+(18-bh)/2,barW,bh,barW/2,ModernDraw.EMPHASIS);bx+=barW+2;}
        ModernDraw.label(g,"No audio is playing",MUSIC_X+56,MUSIC_Y,MUSIC_W-64,MUSIC_H+2,18,ModernDraw.REGULAR,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
    }
    private static void pill(GuiGraphics g,String hover,boolean down){
        int x=capX(),y=capY();
        ModernDraw.roundRect(g,x,y,CAP_W,CAP_H,CAP_W/2f,ModernDraw.surface(ModernDraw.SURFACE,ModernTopBar.SURFACE_ALPHA));
        cta(g,"frame-video-camera","cap:video","Record Video",x,y+8,hover,down);
        cta(g,"frame-camera-center","cap:shot","Capture Screenshot",x,y+56,hover,down);
        float gx=x+22,gy=y+116;g.flush();g.pose().pushPose();g.pose().translate(gx,gy,0);g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(90));g.pose().translate(-gx,-gy,0);
        ModernDraw.glyph(g,"six-dots-two-column-grid",x+12,y+106,20,1,ModernDraw.MUTED);
        g.pose().popPose();
    }
    private static void cta(GuiGraphics g,String glyph,String id,String tip,int x,int y,String hover,boolean down){
        float cx=x+CAP_W/2f,cy=y+CTA/2f;
        if(id.equals(hover))ModernDraw.circle(g,cx,cy,CAP_W/2f,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.glyph(g,glyph,x+10,y+12,24,1,ModernDraw.EMPHASIS);
        if(!id.equals(hover))return;
        int w=ModernDraw.width(tip,15,ModernDraw.REGULAR)+12,tx=x-16-w,ty=y+(CTA-TOOLTIP_H)/2;
        ModernDraw.nineRect(g,ModernAssets.FOUNDATION_SHADOW,0,478,33,33,tx-8,ty-6,w+16,TOOLTIP_H+16,16,16,16,16,.2f,0x000000);
        ModernDraw.diamond(g,tx+w,y+CTA/2f,5.66f,0xFFFFFFFF);
        ModernDraw.roundRect(g,tx,ty,w,TOOLTIP_H,4,0xFFFFFFFF);
        ModernDraw.label(g,tip,tx+6,ty+4,w-12,17,15,ModernDraw.REGULAR,0xFF121215,XAlign.CENTER,YAlign.CENTER);
    }
}
