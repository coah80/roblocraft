package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.ui.RobloxMenu;
import com.roblocraft.client.ui.BubbleChat;
import com.roblocraft.client.ui.RobloxNotifications;
import com.roblocraft.client.ui.UiStyle;
import net.minecraft.world.entity.EntityType;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

final class FontCaptureProbe {
    private record Config(String name,int width,int height,int guiScale,double uiScale,boolean fullscreen){
        Config(String name,int width,int height,int guiScale,double uiScale){this(name,width,height,guiScale,uiScale,false);}
    }
    private static final boolean REAL=Boolean.getBoolean("roblocraft.autotest.realDensity");
    private static final Config[] PINNED={
        new Config("ui0.5-as-gui2",1920,1080,2,.5),
        new Config("ui0.75-as-gui3",1920,1080,3,.75),
        new Config("ui1-as-gui4",1920,1080,4,1),
        new Config("ui1.5",1920,1080,2,1.5),
        new Config("ui2-as-4k-gui8",1920,1080,4,2),
        new Config("ui3-max",1920,1080,4,3),
        new Config("small-ui0.25-as-gui1",854,480,1,.25),
    };
    private static final Config[] REAL_CONFIGS={
        new Config("real-gui2",1920,1080,2,1,true),
        new Config("real-gui3",1920,1080,3,1,true),
        new Config("real-gui4",1920,1080,4,1,true),
        new Config("real-auto",1920,1080,0,1,true),
        new Config("real-auto-ui2",1920,1080,0,2,true),
        new Config("real-window-gui2",1280,720,2,1),
    };
    private static final Config[] CONFIGS=REAL?REAL_CONFIGS:PINNED;
    private static final String[] SHOTS={"settings","hud","toast","menu","sample","mcstyle"};
    private static final String PANGRAM="The quick brown fox jumps over the lazy dog 0123456789";
    private static int ticks,step,pending,attempts;
    private static double savedScale=Double.NaN;

    static void tick(Minecraft mc){
        ticks++;if(ticks==1)mc.getToasts().clear();mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;
        if(Double.isNaN(savedScale))savedScale=UiConfig.uiScale;
        int config=step/SHOTS.length,shot=step%SHOTS.length;
        if(config>=CONFIGS.length){if(pending==0&&ticks>10){UiConfig.uiScale=savedScale;style(true);if(mc.getWindow().isFullscreen())mc.getWindow().toggleFullScreen();Roblocraft.LOGGER.info("[FontCapture] complete");mc.stop();}return;}
        Config c=CONFIGS[config];
        long window=mc.getWindow().getWindow();
        if(ticks==1){
            attempts=0;mc.setScreen(null);UiConfig.uiScale=c.uiScale;style(true);
            if(step==0)spawnNamed(mc);
            if(mc.getWindow().isFullscreen()!=c.fullscreen){mc.getWindow().toggleFullScreen();mc.options.fullscreen().set(c.fullscreen);}
            if(!c.fullscreen){GLFW.glfwSetWindowPos(window,0,0);GLFW.glfwSetWindowSize(window,c.width,c.height);}
            mc.resizeDisplay();
            mc.options.guiScale().set(c.guiScale);mc.resizeDisplay();
        }
        if(ticks>1&&ticks<20&&attempts<5&&!c.fullscreen&&(mc.getWindow().getWidth()!=c.width||mc.getWindow().getHeight()!=c.height)){
            attempts++;GLFW.glfwSetWindowPos(window,0,0);GLFW.glfwSetWindowSize(window,c.width,c.height);mc.resizeDisplay();ticks=2;
        }
        if(ticks==20){
            switch(shot){
                case 0->mc.setScreen(new RoblocraftSettingsScreen(null));
                case 1->{mc.setScreen(null);CoreGui.players=true;CoreGui.chat=true;CoreGui.MESSAGES.clear();CoreGui.add("coah","Hello, Roblox! Hg "+PANGRAM);CoreGui.add("builderman","Welcome to Roblocraft, the fonts should be crisp now.");CoreGui.add("coah","Testing 1 2 3 - Source Sans at every scale");BubbleChat.add(mc.player.getUUID(),"Bubble chat: crisp at every scale");RobloxCamera.INSTANCE.setView(140,18,18);}
                case 2->{mc.setScreen(null);RobloxNotifications.post("Font crispness check",PANGRAM,30);}
                case 3->mc.setScreen(new RobloxMenu());
                case 4->mc.setScreen(new Sample());
                default->{style(false);mc.setScreen(new RoblocraftSettingsScreen(null));}
            }
        }
        int at=shot==0||shot==5?120:shot==2?170:60;
        if(ticks==at)shot(mc,"fontcap-"+c.name+"-"+SHOTS[shot]);
        if(ticks==at+5){if(shot==5){style(true);mc.setScreen(null);}step++;ticks=shot==SHOTS.length-1?0:19;if(ticks==0)mc.setScreen(null);}
    }

    private static void style(boolean roblox){
        double current=UiConfig.uiScale;
        UiConfig.uiScale=Double.isNaN(savedScale)?current:savedScale;
        UiStyle.set(roblox);
        UiConfig.uiScale=current;
    }

    private static void spawnNamed(Minecraft mc){
        var server=mc.getSingleplayerServer();if(server==null)return;
        server.execute(()->{
            var players=server.getPlayerList().getPlayers();if(players.isEmpty())return;
            var player=players.get(0);var level=player.serverLevel();
            var pig=EntityType.PIG.create(level);if(pig==null)return;
            var pos=player.position();
            pig.moveTo(pos.x+1.5,pos.y,pos.z+1.5,0,0);
            pig.setCustomName(Component.literal("builderman"));pig.setCustomNameVisible(true);pig.setNoAi(true);pig.setInvulnerable(true);
            level.addFreshEntity(pig);
        });
    }

    private static void shot(Minecraft mc,String name){
        pending++;
        Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),message->mc.execute(()->{
            var w=mc.getWindow();
            pending--;Roblocraft.LOGGER.info("[FontCapture] screenshot={} {} framebuffer={}x{} window={}x{} gui={}x{} fullscreen={} guiScaleOption={} guiScale={} uiScale={} density={} pinned={}",name,message.getString(),w.getWidth(),w.getHeight(),w.getScreenWidth(),w.getScreenHeight(),w.getGuiScaledWidth(),w.getGuiScaledHeight(),w.isFullscreen(),mc.options.guiScale().get(),w.getGuiScale(),UiConfig.uiScale,UiConfig.scale(),!REAL);
        }));
    }

    private static final class Sample extends Screen{
        private static final int[] SIZES={9,12,14,18,24,36,48};
        Sample(){super(Component.literal("Font sample"));}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void renderBackground(GuiGraphics g,int x,int y,float partial){}
        @Override public void render(GuiGraphics g,int mx,int my,float partial){
            g.fill(0,0,width,height,0xFF000000);
            g.drawString(font,"Minecraft default font: "+PANGRAM,4,4,0xFFFFFFFF,false);
            g.drawString(font,Component.literal("Alt font: abcdefghijklmnopqrstuvwxyz").withStyle(Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"))),4,16,0xFFFFFFFF,false);
            g.drawString(font,Component.literal("Illager alt: abcdefghijklmnopqrstuvwxyz").withStyle(Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("illageralt"))),4,28,0xFFFFFFFF,false);
            g.drawString(font,Component.literal("Uniform font: "+PANGRAM).withStyle(Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("uniform"))),4,40,0xFFFFFFFF,false);
            UiDraw.begin(g);
            int y=Math.round((float)(56*minecraft.getWindow().getGuiScale()/UiConfig.scale())),w=UiDraw.width()-20;
            for(int size:SIZES){
                UiDraw.flatText(g,"Source Sans "+size+" Hg "+PANGRAM,10,y,w,size,size,0xFFFFFFFF,false,XAlign.LEFT,YAlign.TOP);y+=size+4;
                UiDraw.flatText(g,"Source Sans Bold "+size+" Hg "+PANGRAM,10,y,w,size,size,0xFFFFFFFF,true,XAlign.LEFT,YAlign.TOP);y+=size+8;
            }
            UiDraw.flatText(g,"Odd offset 14: "+PANGRAM,11,y+1,w,14,14,0xFFFFFFFF,false,XAlign.LEFT,YAlign.TOP);y+=22;
            UiDraw.fill(g,0,y-3,w+20,y+19,0xFFFFFFFF);UiDraw.flatText(g,"Black on white 14: "+PANGRAM,10,y,w,14,14,0xFF000000,false,XAlign.LEFT,YAlign.TOP);
            UiDraw.end(g);
        }
    }
}
