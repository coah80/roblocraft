package com.roblocraft.client.loading;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import net.minecraft.world.level.Level;
import java.util.List;

/**
 * The 2016 Roblox loading screen (LoadingScript.lua) drawn over every vanilla screen on the way into a world.
 * 1:1 from the script: the (45,45,45) frame tiled with darkLoadingTexture in 512 px tiles, the InfoFrame at (100, bottom-150) with the
 * place name (bottom of an 80 px label, scaled to fit) and "By creator" under it, both black-stroked; the 120 px GraphicsFrame at
 * (right-225, bottom-165) with the turning loadingCircle and the "Loading..." label inside it; the 32 px CloseButton at (right-37, 5) that
 * fades in after 5 s; the UiMessageFrame at (25% width, bottom-120) and the red ErrorFrame across the top.
 * On top of it, in the same language: a hero tile for the place thumbnail (the chunk grid lives in it while a world is being generated),
 * the stage line and a progress bar under the tile, the player's own headshot top-left, rotating tips in the UiMessageFrame, a vignette and
 * a soft Roblox-blue glow behind the tile. Everything is laid out in UI units like the rest of the mod's Roblox UI.
 */
public final class LoadingScreens {
    public static final int BACKGROUND=0xFF2D2D2D,ERROR=0xFFFD4448,TILE=0xFF393B3D,ACCENT=UiDraw.ACCENT;
    static final String[] TIPS={
        "Press Esc to open the Roblox menu, where you can change your avatar and settings.",
        "Press the ~ key to open your backpack and equip a gear.",
        "Hold the Tab key to see who is in your game.",
        "Press Shift to toggle Shift Lock once it is enabled in Settings.",
        "Use I and O, or the mouse wheel, to zoom the camera.",
        "Press . to open the emote wheel and dance.",
        "Click a player to chat, view or wave at them.",
        "Press / to chat with everyone in the game."};
    private static final int BUTTON_W=288,BUTTON_H=78;
    private static String lastStage="";
    private LoadingScreens(){}

    public static boolean enabled(){return UiConfig.robloxUi;}
    public static void initialize(){HudRenderCallback.EVENT.register((g,d)->overlay(g));}
    /** The frame fading away over the game once the world is visible, drawn over the HUD. */
    private static void overlay(GuiGraphics g){
        var mc=Minecraft.getInstance();
        if(loading(mc.screen))return;
        boolean importing=com.roblocraft.client.place.PlaceProgress.active();
        if(!enabled()){if(importing)com.roblocraft.client.place.PlaceProgress.vanillaOverlay(g);return;}
        if(importing){
            int pct=com.roblocraft.client.place.PlaceProgress.percent();
            LoadingSession.frame(pct);
            UiDraw.begin(g);frame(g,1,com.roblocraft.client.place.PlaceProgress.text(),pct,null,false,true,true,-1,-1);UiDraw.end(g);
            return;
        }
        float alpha=LoadingSession.fadeAlpha();if(alpha<=0)return;
        LoadingSession.frame(-1);
        UiDraw.begin(g);frame(g,alpha,lastStage,-1,null,false,true,true,-1,-1);UiDraw.end(g);
    }
    public static boolean loading(Screen screen){return screen instanceof LevelLoadingScreen||screen instanceof ReceivingLevelScreen||screen instanceof ConnectScreen||screen instanceof ProgressScreen||screen instanceof GenericMessageScreen||screen instanceof DisconnectedScreen;}

    /** Mouse position of a screen in UI units. */
    public static double ux(double x){return x*Minecraft.getInstance().getWindow().getGuiScale()/UiConfig.scale();}
    public static double uy(double y){return y*Minecraft.getInstance().getWindow().getGuiScale()/UiConfig.scale();}

    /** A loading stage: the stage line, its progress (-1 when the stage has none), the chunk grid while a world generates, and whether the X cancels. */
    public static void screen(GuiGraphics g,String stage,int progress,StoringChunkProgressListener chunks,boolean cancel,double mx,double my){
        if(com.roblocraft.client.place.PlaceProgress.active()){stage=com.roblocraft.client.place.PlaceProgress.text();progress=com.roblocraft.client.place.PlaceProgress.percent();}
        LoadingSession.frame(progress);lastStage=stage;
        UiDraw.begin(g);frame(g,1,stage,progress,chunks,cancel,true,true,mx,my);UiDraw.end(g);
    }
    /** The 2016 ErrorFrame over the frozen loading frame, with the vanilla buttons restyled as 2016 menu buttons. */
    public static void error(GuiGraphics g,String title,String reason,List<Button> buttons,double mx,double my){
        LoadingSession.frame(-1);
        UiDraw.begin(g);frame(g,1,"",-1,null,false,false,false,mx,my);
        int w=UiDraw.width(),x=w/4,fw=w/2;
        int height=Math.max(80,errorHeight(reason,fw));
        g.fill(x,0,x+fw,height,ERROR);g.flush();
        UiDraw.wrapped(g,title,x+20,14,fw-40,30,24,-1,true,XAlign.CENTER,YAlign.CENTER);
        UiDraw.wrapped(g,reason,x+20,50,fw-40,height-62,18,-1,true,XAlign.CENTER,YAlign.TOP);
        for(int i=0;i<buttons.size();i++){int[] r=errorButton(i,height);boolean hover=mx>=r[0]&&my>=r[1]&&mx<r[0]+BUTTON_W&&my<r[1]+BUTTON_H;
            UiDraw.nine(g,"settings/menubarassets/menubutton"+(hover?"selected":""),r[0],r[1],BUTTON_W,BUTTON_H,54,54,8,6,8,10);
            UiDraw.wrapped(g,buttons.get(i).getMessage().getString(),r[0]+10,r[1]-4,BUTTON_W-20,BUTTON_H-8,24,-1,true,XAlign.CENTER,YAlign.CENTER);}
        UiDraw.end(g);
    }
    private static int errorHeight(String reason,int fw){return 50+wrappedHeight(reason,fw-40,18)+14;}
    private static int wrappedHeight(String s,int w,int size){return Math.max(1,UiDraw.split(s,size,true,w).size())*size;}
    /** Rectangle of the {@code index}th error button: 288 x 78 (the 2016 styled Leave button), stacked under the ErrorFrame. */
    public static int[] errorButton(int index,int frameHeight){return new int[]{UiDraw.width()/2-BUTTON_W/2,frameHeight+40+index*(BUTTON_H+12)};}
    public static int errorButtonAt(double x,double y,String reason,int count){
        int fw=UiDraw.width()/2,height=Math.max(80,errorHeight(reason,fw));
        for(int i=0;i<count;i++){int[] r=errorButton(i,height);if(x>=r[0]&&y>=r[1]&&x<r[0]+BUTTON_W&&y<r[1]+BUTTON_H)return i;}
        return -1;
    }
    /** True when the point is on the CloseButton and it has finished fading in. */
    public static boolean cancelAt(double x,double y){return LoadingSession.cancelActive()&&x>=UiDraw.width()-37&&x<UiDraw.width()-5&&y>=5&&y<37;}

    /** Vanilla stage messages in the loading screen's voice. */
    public static String voice(Component status){
        String key=status!=null&&status.getContents() instanceof TranslatableContents t?t.getKey():"";
        return switch(key){
            case "selectWorld.data_read"->"Reading world data";case "selectWorld.resource_load"->"Loading resources";case "menu.loadingLevel"->"Starting the world";
            case "menu.savingLevel"->"Saving world";case "menu.working"->"Working";case "connect.connecting"->"Connecting to server";case "connect.authorizing"->"Authorizing";
            case "connect.encrypting"->"Encrypting";case "connect.joining"->"Joining server";case "connect.negotiating"->"Negotiating";case "connect.transferring"->"Transferring";
            case "multiplayer.downloadingTerrain"->"Loading terrain";default->status==null?"":status.getString();};
    }
    /** The stage line of a ReceivingLevelScreen: the destination of a portal, else plain terrain loading. */
    public static String terrainStage(ReceivingLevelScreen.Reason reason){
        var mc=Minecraft.getInstance();
        if(reason!=ReceivingLevelScreen.Reason.OTHER&&mc.level!=null){var dimension=mc.level.dimension();
            return "Teleporting to "+(dimension==Level.NETHER?"the Nether":dimension==Level.END?"the End":dimension==Level.OVERWORLD?"the Overworld":dimension.location().getPath().replace('_',' '));}
        return "Loading terrain";
    }

    /** Hero tile side: a quarter of the screen height, within the sizes the 64 px world icons still read well at. */
    private static int tileSize(int h){return Math.clamp(Math.round(h*.24f),176,288);}
    /** {@code hero} false (errors) leaves out the tile, stage, glow and spinner: the 2016 frame with only the InfoFrame. */
    private static void frame(GuiGraphics g,float alpha,String stage,int progress,StoringChunkProgressListener chunks,boolean cancel,boolean tips,boolean hero,double mx,double my){
        var mc=Minecraft.getInstance();int w=UiDraw.width(),h=UiDraw.height();
        g.fill(0,0,w,h,color(BACKGROUND,alpha));g.flush();
        for(int x=0;x<w;x+=512)for(int y=0;y<h;y+=512)UiDraw.image(g,"loading/darkloadingtexture",x,y,512,512,512,512,alpha);
        g.fillGradient(0,0,w,h*3/10,color(0x55000000,alpha),0);g.fillGradient(0,h*11/20,w,h,0,color(0x99000000,alpha));
        int cx=w/2,cy=Math.round(h*.4f),tile=tileSize(h),tx=cx-tile/2,ty=cy-tile/2;
        if(hero){for(int i=0;i<28;i++){int r=Math.round(tile*(2.2f-i*.06f));circle(g,cx,cy,r,color(0x02000000|ACCENT&0xFFFFFF,alpha));}
        for(int i=6;i>=1;i--)rounded(g,tx-i*2,ty-i*2+i,tile+i*4,tile+i*4,8+i*2,color(0x14000000,alpha));
        rounded(g,tx,ty,tile,tile,8,color(TILE,alpha));g.flush();
        var thumbnail=LoadingSession.thumbnail();
        if(thumbnail!=null){int tw=LoadingSession.thumbnailWidth(),th=LoadingSession.thumbnailHeight();float u0=0,v0=0,u1=1,v1=1;if(tw>th){u0=(tw-th)/2f/tw;u1=1-u0;}else if(th>tw){v0=(th-tw)/2f/th;v1=1-v0;}roundedImage(g,thumbnail,tx,ty,tile,tile,8,u0,v0,u1,v1,alpha);}
        else if(chunks!=null)grid(g,chunks,tx,ty,tile,alpha);
        else UiDraw.image(g,"loading/robloxlogo",cx-tile*7/20,cy-tile*7/20,tile*7/10,tile*7/10,256,256,alpha*.9f);
        rounded(g,tx,ty,tile,tile,8,color(0x1AFFFFFF,alpha),1);g.flush();
        if(!stage.isEmpty())text(g,stage,cx-300,ty+tile+22,600,30,24,color(0xFFFFFFFF,alpha),true,XAlign.CENTER,YAlign.CENTER);
        if(progress>=0){int by=ty+tile+64,pct=Math.clamp(progress,0,100);rounded(g,tx,by,tile,6,3,color(0x40FFFFFF,alpha));if(pct>0)rounded(g,tx,by,Math.max(6,tile*pct/100),6,3,color(ACCENT,alpha));g.flush();
            text(g,pct+"%",cx-50,by+12,100,20,16,color(0xFFB8B8B8,alpha),false,XAlign.CENTER,YAlign.CENTER);}}
        // InfoFrame: PlaceLabel (TextScaled inside 80 px, capped at the largest bundled size) and CreatorLabel, both SourceSans with a black stroke.
        int ix=100,iy=h-150,iw=Math.round(w*.4f);String name=LoadingSession.name(),creator=LoadingSession.creator();
        int size=48;while(size>18&&UiDraw.width(name,size,false)>iw)size--;
        stroked(g,name,ix,iy,iw,80,size,alpha,XAlign.LEFT,YAlign.BOTTOM);
        if(!creator.isEmpty())stroked(g,"By "+creator,ix,iy+80,iw,30,24,alpha,XAlign.LEFT,YAlign.TOP);
        // GraphicsFrame: the circle turns 360 degrees every 2 s with the Loading label inside it.
        int gx=w-225,gy=h-165;
        if(hero){g.pose().pushPose();g.pose().translate(gx+60,gy+60,0);g.pose().mulPose(Axis.ZP.rotationDegrees(LoadingSession.angle));quad(g,UiDraw.texture("loading/loadingcircle"),-60,-60,60,60,0,0,1,1,alpha);g.pose().popPose();
        text(g,"Loading"+LoadingSession.dots,gx+28,gy,64,120,18,color(0xFFFFFFFF,alpha),false,XAlign.LEFT,YAlign.CENTER);}
        // UiMessageFrame carries the tips.
        float t=LoadingSession.tipSeconds(),tipAlpha=Math.clamp(Math.min(t/.35f,(6-t)/.35f),0,1)*alpha;
        if(tips&&tipAlpha*255>3)UiDraw.wrapped(g,TIPS[LoadingSession.tip],w/4,h-120,w/2,80,18,color(0xFFFFFFFF,tipAlpha),true,XAlign.CENTER,YAlign.CENTER);
        chip(g,alpha);
        if(cancel){float ca=LoadingSession.cancelAlpha()*alpha;boolean hover=LoadingSession.cancelActive()&&mx>=w-37&&mx<w-5&&my>=5&&my<37;if(ca>0)UiDraw.image(g,"loading/cancelbutton",w-37,5,32,32,100,100,hover?ca:ca*.85f);}
    }
    /** The player's own Roblox headshot and name, top-left. */
    private static void chip(GuiGraphics g,float alpha){
        var mc=Minecraft.getInstance();var id=mc.getUser().getProfileId();String name=UsernameClient.displayName(id,mc.getUser().getName());long userId=UsernameClient.userId(id);
        var headshot=userId>0?Thumbnails.headshot(userId,48):null;
        int x=24,y=20,s=36;
        rounded(g,x,y,s,s,s/2,color(TILE,alpha));g.flush();
        if(headshot!=null)roundedImage(g,headshot,x,y,s,s,s/2,0,0,1,1,alpha);
        else text(g,name.isEmpty()?"?":name.substring(0,1).toUpperCase(),x,y,s,s,18,color(0xFFFFFFFF,alpha),true,XAlign.CENTER,YAlign.CENTER);
        rounded(g,x,y,s,s,s/2,color(0x1AFFFFFF,alpha),1);g.flush();
        text(g,name,x+s+10,y,400,s,18,color(0xFFFFFFFF,alpha),false,XAlign.LEFT,YAlign.CENTER);
    }
    /** The chunk progress grid, in loading-screen colours: untouched chunks stay tile grey and fill towards Roblox blue as they complete. */
    private static void grid(GuiGraphics g,StoringChunkProgressListener chunks,int x,int y,int tile,float alpha){
        int d=chunks.getDiameter();if(d<=0)return;int cell=Math.max(1,(tile-24)/d),gap=cell>=6?1:0,span=d*cell-gap,ox=x+(tile-span)/2,oy=y+(tile-span)/2,max=net.minecraft.world.level.chunk.status.ChunkStatus.FULL.getIndex();
        for(int cxi=0;cxi<d;cxi++)for(int czi=0;czi<d;czi++){var status=chunks.getStatus(cxi,czi);if(status==null)continue;float f=max==0?1:(float)status.getIndex()/max;int c=lerp(0xFF4A4D50,ACCENT,f);
            g.fill(ox+cxi*cell,oy+czi*cell,ox+cxi*cell+cell-gap,oy+czi*cell+cell-gap,color(c,alpha));}
        g.flush();
    }
    private static int lerp(int a,int b,float f){int r=Math.round((a>>16&255)+((b>>16&255)-(a>>16&255))*f),gr=Math.round((a>>8&255)+((b>>8&255)-(a>>8&255))*f),bl=Math.round((a&255)+((b&255)-(a&255))*f);return 0xFF000000|r<<16|gr<<8|bl;}
    static int color(int color,float alpha){int a=Math.round((color>>>24)*alpha);return a<<24|color&0xFFFFFF;}
    private static void text(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,XAlign xa,YAlign ya){if(color>>>24>3)UiDraw.text(g,s,x,y,w,h,size,color,bold,xa,ya);}
    private static void stroked(GuiGraphics g,String s,int x,int y,int w,int h,int size,float alpha,XAlign xa,YAlign ya){if(alpha*255>3)UiDraw.stroked(g,s,x,y,w,h,size,color(0xFFFFFFFF,alpha),color(0xFF000000,alpha),false,xa,ya);}

    /** Rounded rectangle from rows, batched into the gui buffer (call {@link GuiGraphics#flush} before drawing text or images over it). */
    static void rounded(GuiGraphics g,int x,int y,int w,int h,int r,int color){
        r=Math.min(r,Math.min(w,h)/2);
        for(int i=0;i<r;i++){int inset=inset(r,i);g.fill(x+inset,y+i,x+w-inset,y+i+1,color);g.fill(x+inset,y+h-1-i,x+w-inset,y+h-i,color);}
        g.fill(x,y+r,x+w,y+h-r,color);
    }
    /** Rounded outline {@code stroke} px wide. */
    static void rounded(GuiGraphics g,int x,int y,int w,int h,int r,int color,int stroke){
        r=Math.min(r,Math.min(w,h)/2);
        for(int i=0;i<r;i++){int inset=inset(r,i),next=i+1<r?inset(r,i+1):0,run=Math.max(stroke,inset-next);
            g.fill(x+inset,y+i,x+inset+run,y+i+1,color);g.fill(x+w-inset-run,y+i,x+w-inset,y+i+1,color);
            g.fill(x+inset,y+h-1-i,x+inset+run,y+h-i,color);g.fill(x+w-inset-run,y+h-1-i,x+w-inset,y+h-i,color);
            if(i==0){g.fill(x+inset,y,x+w-inset,y+stroke,color);g.fill(x+inset,y+h-stroke,x+w-inset,y+h,color);}}
        g.fill(x,y+r,x+stroke,y+h-r,color);g.fill(x+w-stroke,y+r,x+w,y+h-r,color);
    }
    private static int inset(int r,int i){double d=r-i-.5;return r-(int)Math.round(Math.sqrt(Math.max(0,r*r-d*d)));}
    private static void circle(GuiGraphics g,int cx,int cy,int r,int color){rounded(g,cx-r,cy-r,r*2,r*2,r,color);}
    /** A texture clipped to a rounded rectangle: the corner rows are drawn as strips with their own UVs. */
    static void roundedImage(GuiGraphics g,ResourceLocation texture,int x,int y,int w,int h,int r,float u0,float v0,float u1,float v1,float alpha){
        r=Math.min(r,Math.min(w,h)/2);
        for(int i=0;i<r;i++){int inset=inset(r,i);float du=(u1-u0)/w,dv=(v1-v0)/h;
            quad(g,texture,x+inset,y+i,x+w-inset,y+i+1,u0+inset*du,v0+i*dv,u1-inset*du,v0+(i+1)*dv,alpha);
            quad(g,texture,x+inset,y+h-1-i,x+w-inset,y+h-i,u0+inset*du,v1-(i+1)*dv,u1-inset*du,v1-i*dv,alpha);}
        quad(g,texture,x,y+r,x+w,y+h-r,u0,v0+r*(v1-v0)/h,u1,v1-r*(v1-v0)/h,alpha);
    }
    /** One textured quad through the current pose, with fractional UVs. */
    static void quad(GuiGraphics g,ResourceLocation texture,float x0,float y0,float x1,float y1,float u0,float v0,float u1,float v1,float alpha){
        g.flush();RenderSystem.setShaderTexture(0,texture);RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.enableBlend();RenderSystem.disableDepthTest();
        var m=g.pose().last().pose();int a=Math.round(alpha*255);
        var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        b.addVertex(m,x0,y0,0).setUv(u0,v0).setColor(255,255,255,a);b.addVertex(m,x0,y1,0).setUv(u0,v1).setColor(255,255,255,a);
        b.addVertex(m,x1,y1,0).setUv(u1,v1).setColor(255,255,255,a);b.addVertex(m,x1,y0,0).setUv(u1,v0).setColor(255,255,255,a);
        BufferUploader.drawWithShader(b.buildOrThrow());RenderSystem.enableDepthTest();RenderSystem.disableBlend();
    }
}
