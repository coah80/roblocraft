package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import java.nio.file.*;
import java.util.*;

public final class FontAutotest {
    private static int ticks,phase=-1,measured=-1;
    private static double savedScale,numericValue;
    private static final int[] SIZES={12,14,18,24},CAPS={7,8,10,13};
    private static final List<String> rows=new ArrayList<>();
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("font", name, ok, value); }
    private static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,"font-"+name+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] font screenshot={} {}",name,m.getString()));}
    private static void inventory(Minecraft mc,boolean f3x){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);p.getInventory().clearContent();p.getInventory().setItem(0,new ItemStack(f3x?com.roblocraft.f3x.F3xServer.ITEM:Items.DIRT,f3x?1:64));p.getInventory().setItem(1,new ItemStack(Items.APPLE,5));p.setHealth(p.getMaxHealth());p.teleportTo(.5,-60,.5);});}
    public static void tick(Minecraft mc){
        ticks++;mc.getToasts().clear();mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;
        if(ticks==1){savedScale=UiConfig.uiScale;UiConfig.uiScale=1;GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);inventory(mc,false);rows.add("size,yAlign,xAlign,bold,scale,beforeCap,beforeBaseline,afterCap,afterBaseline,expectedCap,expectedBaseline,beforeCapOffset,beforeBaselineOffset,afterCapOffset,afterBaselineOffset");}
        if(ticks>=20&&ticks<80&&ticks%5==0){phase=(ticks-20)/5;UiConfig.uiScale=phase>=6?1.5:1;mc.setScreen(new Probe());}
        if(ticks==82){mc.setScreen(null);UiConfig.uiScale=1;CoreGui.players=true;CoreGui.chat=true;CoreGui.MESSAGES.clear();CoreGui.add("coah","Hello, Roblox! Hg 0123456789");BubbleChat.clear();BubbleChat.add(mc.player.getUUID(),"Hello, Roblox!");com.roblocraft.client.camera.RobloxCamera.INSTANCE.setView(140,18,18);}
        if(ticks==88)shot(mc,"topbar");
        if(ticks==89)shot(mc,"hotbar-counts");
        if(ticks==91)shot(mc,"player-list");
        if(ticks==92)shot(mc,"chat");
        if(ticks==93)shot(mc,"bubble");
        if(ticks==90)mc.setScreen(new BackpackScreen());
        if(ticks==95)shot(mc,"inventory-search");
        if(ticks==97)mc.setScreen(new RobloxChatScreen('/'));
        if(ticks==100)shot(mc,"chat-bar");
        if(ticks==102)mc.setScreen(new RobloxMenu());
        if(ticks==117)shot(mc,"esc-menu");
        if(ticks==118)((RobloxMenu)mc.screen).resetConfirm=true;
        if(ticks==121)shot(mc,"reset-dialog");
        if(ticks==122){((RobloxMenu)mc.screen).resetConfirm=false;((RobloxMenu)mc.screen).leaveConfirm=true;}
        if(ticks==125)shot(mc,"leave-dialog");
        if(ticks==126){mc.setScreen(null);inventory(mc,true);F3xClient.tool=0;F3xClient.mode=0;F3xClient.PARTS.clear();F3xClient.BLOCKS.clear();F3xClient.BLOCKS.add(new net.minecraft.core.BlockPos(0,-61,0));}
        if(ticks==132)shot(mc,"f3x-move");
        if(ticks==134)mc.setScreen(new F3xNumberScreen("Increment",1,v->numericValue=v));
        if(ticks==138)shot(mc,"f3x-field");
        if(ticks==139){check("field_selection_replaces",mc.screen.charTyped('2',0),mc.screen);mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);check("field_submits_value",numericValue==2,numericValue);}
        if(ticks==140)mc.setScreen(new F3xNoticeScreen("Export is unavailable in Minecraft."));
        if(ticks==144)shot(mc,"notification");
        if(ticks==146){UiConfig.uiScale=1.5;mc.setScreen(new F3xNumberScreen("Increment",1,v->numericValue=v));}
        if(ticks==150)shot(mc,"f3x-field-1.5");
        if(ticks==151){double scale=UiConfig.scale()/mc.getWindow().getGuiScale();mc.screen.mouseClicked((UiDraw.width()/2-42)*scale,(UiDraw.height()/2+25)*scale,0);check("scaled_field_click",mc.screen==null&&numericValue==1,numericValue);}
        if(ticks==153)mc.setScreen(new F3xColorScreen(0xff8800));
        if(ticks==157)shot(mc,"color-picker");
        if(ticks==158){double scale=UiConfig.scale()/mc.getWindow().getGuiScale();mc.screen.mouseClicked((UiDraw.width()/2+55)*scale,(UiDraw.height()/2+103)*scale,0);check("scaled_color_cancel",mc.screen==null,mc.screen);}
        if(ticks==160)mc.setScreen(new F3xNoticeScreen("Export is unavailable in Minecraft."));
        if(ticks==164){double scale=UiConfig.scale()/mc.getWindow().getGuiScale();mc.screen.mouseClicked(UiDraw.width()/2*scale,(UiDraw.height()/2+33)*scale,0);check("scaled_notice_click",mc.screen==null,mc.screen);}
        if(ticks==170)mc.setScreen(new RobloxMenu());
        if(ticks==183)shot(mc,"esc-menu-1.5");
        if(ticks==186){mc.setScreen(null);try{Files.write(mc.gameDirectory.toPath().resolve("logs/font-measurements.csv"),rows);}catch(Exception e){throw new RuntimeException(e);}AutotestResults.finish("font");UiConfig.uiScale=savedScale;}
        if(ticks==190)mc.stop();
    }
    private static final class Probe extends Screen {
        Probe(){super(Component.literal("Font layout probe"));}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            UiDraw.begin(g);UiDraw.fill(g,0,0,UiDraw.width(),UiDraw.height(),0xff000000);
            boolean bold=phase%6>=3;XAlign xa=XAlign.values()[phase%3];
            UiDraw.text(g,"size 12 / 14 / 18 / 24, old then fixed, "+xa+", bold="+bold+", scale="+UiConfig.scale(),20,5,800,30,14,-1,false,XAlign.LEFT,YAlign.CENTER);
            for(int r=0;r<4;r++)for(var ya:YAlign.values()){
                int size=SIZES[r],x=40+ya.ordinal()*250,y=70+r*90;
                UiDraw.fill(g,x-1,y-1,x+91,y+49,0xff222222);UiDraw.fill(g,x+119,y-1,x+211,y+49,0xff222222);
                UiDraw.fill(g,x,y,x+90,y+48,0xff000000);UiDraw.fill(g,x+120,y,x+210,y+48,0xff000000);
                Component old=Component.literal("H").withStyle(Style.EMPTY.withFont(ResourceLocation.fromNamespaceAndPath("roblocraft","sourcesans_"+(bold?"bold":"regular"))));
                int oldWidth=Math.round(minecraft.font.width(old)*size/14f);
                float ox=x+(xa==XAlign.LEFT?0:xa==XAlign.CENTER?45-oldWidth/2:90-oldWidth);
                float oy=y+(ya==YAlign.TOP?0:ya==YAlign.CENTER?24-size/2:48-size);
                g.pose().pushPose();g.pose().translate(ox,oy,0);g.pose().scale(size/14f,size/14f,1);g.drawString(minecraft.font,old,0,0,-1,true);g.pose().popPose();
                UiDraw.text(g,"H",x+120,y,90,48,size,-1,bold,xa,ya);
            }
            UiDraw.end(g);
            if(measured!=phase){measured=phase;measure(minecraft,bold,xa);shot(minecraft,"probe-"+phase);}
        }
    }
    private static int[] ink(NativeImage image,int x,int y,int w,int h,float scale){
        int minY=Integer.MAX_VALUE,maxY=-1,minX=Integer.MAX_VALUE,maxX=-1;
        for(int py=Math.max(0,(int)(y*scale)-24);py<Math.min(image.getHeight(),(int)((y+h)*scale)+5);py++)for(int px=Math.max(0,(int)(x*scale)-2);px<Math.min(image.getWidth(),(int)((x+w)*scale)+3);px++){
            int color=image.getPixelRGBA(px,py);int r=color&255,g=color>>>8&255,b=color>>>16&255;
            if(r>=160&&g>=160&&b>=160){minY=Math.min(minY,py);maxY=Math.max(maxY,py);minX=Math.min(minX,px);maxX=Math.max(maxX,px);}
        }
        return new int[]{minY,maxY+1,minX,maxX+1};
    }
    private static void measure(Minecraft mc,boolean bold,XAlign xa){
        float scale=UiConfig.scale();
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            for(int r=0;r<4;r++)for(var ya:YAlign.values()){
                int size=SIZES[r],x=40+ya.ordinal()*250,y=70+r*90;
                int[] before=ink(image,x,y,90,48,scale),after=ink(image,x+120,y,90,48,scale);
                int lineTop=y+(ya==YAlign.TOP?0:ya==YAlign.CENTER?24-size/2:48-size);
                int asc=r==0?10:r==1?12:r==2?15:20;
                int expectedBase=Math.round((lineTop+asc)*scale),expectedCap=Math.round((lineTop+asc-CAPS[r])*scale);
                int tolerance=(int)Math.ceil(scale);String name=size+"_"+ya+"_"+xa+"_"+(bold?"bold":"regular")+"_"+scale;
                int advance=r==0?7:r==1?8:r==2?10:13;int bearing=(!bold&&r==2)||r==3?1:0;
                int expectedX=Math.round((x+120+(xa==XAlign.LEFT?0:xa==XAlign.CENTER?45-advance/2:90-advance)+bearing)*scale);
                boolean ok=after[1]>0&&Math.abs(after[2]-expectedX)<=tolerance&&Math.abs(after[0]-expectedCap)<=tolerance&&Math.abs(after[1]-expectedBase)<=tolerance;
                check(name,ok,"beforeCap="+before[0]+" beforeBaseline="+before[1]+" afterCap="+after[0]+" afterBaseline="+after[1]+" expectedCap="+expectedCap+" expectedBaseline="+expectedBase+" afterX="+after[2]+" expectedX="+expectedX);
                rows.add(size+","+ya+","+xa+","+bold+","+scale+","+before[0]+","+before[1]+","+after[0]+","+after[1]+","+expectedCap+","+expectedBase+","+(before[0]-expectedCap)+","+(before[1]-expectedBase)+","+(after[0]-expectedCap)+","+(after[1]-expectedBase));
            }
        }
    }
}
