package com.roblocraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.loading.LoadingScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Manual capture run for the Roblox loading screen at 1280x720, 1920x1080 and 3840x2160: creating a world (the sizes cycle while it generates),
 * the fade-out into the game, three dimension changes, saving and reopening the world, joining a local dedicated server on 127.0.0.1:25599
 * (start one first), and a refused connection for the error frame. No checks, only evidence shots in run/screenshots/loading-*.png.
 * Launch with: ./gradlew runClient -Pautotest -PautotestScenario=loadcapture -PdevUsername=coah
 */
final class LoadingCaptureProbe {
    private static final int[][] SIZES={{1280,720},{1920,1080},{3840,2160}};
    private static final String WORLD="RoblocraftLoad",NAME="coah's Place",SERVER="127.0.0.1:25599";
    private enum Phase{CREATE,ENTERED,DIMENSION,REOPEN,SERVER,CANCEL,FAIL,DONE}
    /** -Droblocraft.loadcapture.size=N starts the creation shots at that size and stops after entering the world; 3 shoots only the failed connection. */
    private static final int START=Integer.getInteger("roblocraft.loadcapture.size",0);
    private static Phase phase=Phase.CREATE;
    private static int ticks,phaseTicks,sub,size,pending,episodeTicks,lastLoadingTick=-100,failTicks;
    private static boolean busy,cycle,sawLoading,cancelled;
    private static String label="create",stage="";

    static void tick(Minecraft mc){
        ticks++;mc.options.pauseOnLostFocus=false;
        var screen=mc.screen;
        if(LoadingScreens.loading(screen)&&!(screen instanceof DisconnectedScreen)){capture(mc,screen);return;}
        if(busy)return;
        phaseTicks++;
        switch(phase){
            case CREATE->{
                if(!(screen instanceof TitleScreen)||mc.getOverlay()!=null){phaseTicks=0;return;}
                if(phaseTicks==1)resize(mc,Math.min(START,SIZES.length-1));
                if(phaseTicks==10){
                    if(START>=SIZES.length){phase=Phase.FAIL;phaseTicks=0;sub=0;return;}
                    cycle=true;label="create";
                    var rules=new GameRules();rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(10,null);
                    busy=true;
                    try{mc.createWorldOpenFlows().createFreshLevel(WORLD,new LevelSettings(NAME,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(20160101L,true,false),
                        registry->registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),new TitleScreen());}
                    finally{busy=false;}
                    phase=Phase.ENTERED;phaseTicks=0;cycle=false;
                }
            }
            case ENTERED->{
                if(mc.player==null||mc.level!=null&&screen!=null)return;
                if(phaseTicks==1||phaseTicks==3||phaseTicks==6||phaseTicks==10)shot(mc,"fade-"+phaseTicks);
                if(phaseTicks==60){icon(mc);phase=START>0?Phase.DONE:Phase.DIMENSION;phaseTicks=0;sub=0;}
            }
            case DIMENSION->{
                if(sub>=SIZES.length){phase=Phase.REOPEN;phaseTicks=0;sub=0;return;}
                if(phaseTicks==1){resize(mc,sub);label="dimension";sawLoading=false;}
                if(phaseTicks==15){var id=mc.player.getUUID();boolean nether=sub%2==0;var server=mc.getSingleplayerServer();
                    server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)p.teleportTo(server.getLevel(nether?Level.NETHER:Level.OVERWORLD),.5,nether?100:120,.5,0,0);});}
                if(phaseTicks>15&&sawLoading&&screen==null&&ticks-lastLoadingTick>40){sub++;phaseTicks=0;}
                if(phaseTicks>600){Roblocraft.LOGGER.warn("[LoadingCapture] dimension change {} timed out",sub);sub++;phaseTicks=0;}
            }
            case REOPEN->{
                if(sub>=SIZES.length){phase=Phase.SERVER;phaseTicks=0;sub=0;return;}
                if(phaseTicks==1){resize(mc,sub);label="reopen";sawLoading=false;}
                if(phaseTicks==15){busy=true;try{leave(mc);mc.createWorldOpenFlows().openWorld(WORLD,()->mc.setScreen(new TitleScreen()));}finally{busy=false;}}
                if(phaseTicks>15&&sawLoading&&screen==null&&mc.level!=null&&ticks-lastLoadingTick>40){sub++;phaseTicks=0;}
            }
            case SERVER->{
                if(sub>=SIZES.length){phase=Phase.CANCEL;phaseTicks=0;sub=0;return;}
                if(phaseTicks==1){resize(mc,sub);label="server";sawLoading=false;}
                if(phaseTicks==15){
                    if(mc.level!=null){busy=true;try{leave(mc);mc.setScreen(new TitleScreen());}finally{busy=false;}}
                    var data=new ServerData("Roblocraft server",SERVER,ServerData.Type.OTHER);data.setIconBytes(serverIcon(mc));data.motd=Component.literal("A Roblocraft server");
                    ConnectScreen.startConnecting(new TitleScreen(),mc,ServerAddress.parseString(SERVER),data,false,null);
                }
                if(phaseTicks>15&&sawLoading&&screen==null&&mc.level!=null&&mc.player!=null&&ticks-lastLoadingTick>40){sub++;phaseTicks=0;}
                if(phaseTicks>1200){Roblocraft.LOGGER.warn("[LoadingCapture] server join {} timed out",sub);sub++;phaseTicks=0;}
            }
            case CANCEL->{
                // An unroutable address keeps the ConnectScreen up: the X fades in after 5 s, then a click on it must abort back to the parent screen.
                if(phaseTicks==1){resize(mc,0);label="cancel";if(mc.level!=null){busy=true;try{leave(mc);mc.setScreen(new TitleScreen());}finally{busy=false;}}
                    var data=new ServerData("Roblocraft server","10.255.255.1:25565",ServerData.Type.OTHER);ConnectScreen.startConnecting(new TitleScreen(),mc,ServerAddress.parseString("10.255.255.1:25565"),data,false,null);}
                if(phaseTicks>1&&cancelled){Roblocraft.LOGGER.info("[LoadingCapture] cancel returned to {}",screen==null?null:screen.getClass().getSimpleName());phase=Phase.FAIL;phaseTicks=0;}
                if(phaseTicks>600){Roblocraft.LOGGER.warn("[LoadingCapture] cancel timed out");phase=Phase.FAIL;phaseTicks=0;}
            }
            case FAIL->{
                if(phaseTicks==1){label="failed";if(mc.level!=null){busy=true;try{leave(mc);mc.setScreen(new TitleScreen());}finally{busy=false;}}
                    var data=new ServerData("Roblocraft server","127.0.0.1:1",ServerData.Type.OTHER);ConnectScreen.startConnecting(new TitleScreen(),mc,ServerAddress.parseString("127.0.0.1:1"),data,false,null);}
                if(screen instanceof DisconnectedScreen){
                    failTicks++;
                    if(failTicks%45==1)resize(mc,sub);
                    if(failTicks%45==14){shot(mc,"failed-"+SIZES[sub][0]+"x"+SIZES[sub][1]);sub++;if(sub>=SIZES.length){phase=Phase.DONE;phaseTicks=0;}}
                }
                if(phaseTicks>900){phase=Phase.DONE;phaseTicks=0;}
            }
            case DONE->{if(pending==0&&phaseTicks>10){Roblocraft.LOGGER.info("[LoadingCapture] complete");mc.stop();}}
        }
    }

    /** Runs on every tick that a loading screen is up, nested inside blocking loads too: resizes on a cycle during creation, and shoots each stage. */
    private static void capture(Minecraft mc,Screen screen){
        sawLoading=true;
        if(ticks-lastLoadingTick>20){episodeTicks=0;stage="";}
        lastLoadingTick=ticks;episodeTicks++;
        String name=stageName(screen);if(name.equals("loadingMinecraft"))return;if(!name.equals(stage)){stage=name;Roblocraft.LOGGER.info("[LoadingCapture] stage={} label={} size={}x{}",stage,label,SIZES[size][0],SIZES[size][1]);}
        if(cycle&&episodeTicks%60==1)resize(mc,(episodeTicks/60)%SIZES.length);
        if(episodeTicks%60==3||episodeTicks%60==16||episodeTicks%60==40)shot(mc,label+"-"+stage+"-"+SIZES[size][0]+"x"+SIZES[size][1]+"-"+episodeTicks);
        if(phase==Phase.CANCEL&&screen instanceof ConnectScreen&&episodeTicks==150){
            double scale=com.roblocraft.client.ui.UiConfig.scale()/mc.getWindow().getGuiScale();
            double x=(com.roblocraft.client.ui.UiDraw.width()-21)*scale,y=21*scale;
            boolean active=com.roblocraft.client.loading.LoadingSession.cancelActive();
            Roblocraft.LOGGER.info("[LoadingCapture] cancel button active={} clicking {} {}",active,x,y);
            screen.mouseClicked(x,y,0);cancelled=true;
        }
    }
    private static String stageName(Screen screen){
        if(screen instanceof LevelLoadingScreen)return "chunks";
        if(screen instanceof ReceivingLevelScreen)return "terrain";
        if(screen instanceof ConnectScreen)return "connect";
        if(screen instanceof ProgressScreen)return "progress";
        if(screen instanceof GenericMessageScreen){String key=screen.getTitle().getContents() instanceof TranslatableContents t?t.getKey():"";return key.substring(key.indexOf('.')+1).replace('_','-');}
        return "other";
    }
    private static void resize(Minecraft mc,int index){
        size=index;long window=mc.getWindow().getWindow();
        GLFW.glfwSetWindowPos(window,0,0);GLFW.glfwSetWindowSize(window,SIZES[index][0],SIZES[index][1]);mc.resizeDisplay();
        if(mc.getWindow().getWidth()!=SIZES[index][0]){GLFW.glfwSetWindowSize(window,SIZES[index][0],SIZES[index][1]);mc.resizeDisplay();}
    }
    private static void leave(Minecraft mc){if(mc.level!=null)mc.level.disconnect();if(mc.hasSingleplayerServer())mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));else mc.disconnect();}
    /** Gives the world an icon.png the way a visited world has one, so reopening shows the thumbnail path. */
    private static void icon(Minecraft mc){
        try{Path file=mc.getLevelSource().getLevelPath(WORLD).resolve("icon.png");if(Files.exists(file))return;
            try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());var small=new NativeImage(64,64,false)){
                int w=image.getWidth(),h=image.getHeight(),side=Math.min(w,h),ox=(w-side)/2,oy=(h-side)/2;
                for(int y=0;y<64;y++)for(int x=0;x<64;x++)small.setPixelRGBA(x,y,image.getPixelRGBA(ox+x*side/64,oy+y*side/64)|0xFF000000);
                small.writeToFile(file);}
            Roblocraft.LOGGER.info("[LoadingCapture] wrote {}",file);
        }catch(Exception e){Roblocraft.LOGGER.warn("[LoadingCapture] could not write the world icon",e);}
    }
    private static byte[] serverIcon(Minecraft mc){try{Path file=mc.gameDirectory.toPath().resolve("../run-server/server-icon.png").normalize();return Files.isRegularFile(file)?Files.readAllBytes(file):null;}catch(Exception e){return null;}}
    private static void shot(Minecraft mc,String name){
        pending++;
        Screenshot.grab(mc.gameDirectory,"loading-"+name+".png",mc.getMainRenderTarget(),message->mc.execute(()->{pending--;Roblocraft.LOGGER.info("[LoadingCapture] screenshot={} {} window={}x{}",name,message.getString(),mc.getWindow().getWidth(),mc.getWindow().getHeight());}));
    }
}
