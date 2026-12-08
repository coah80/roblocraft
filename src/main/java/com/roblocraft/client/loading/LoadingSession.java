package com.roblocraft.client.loading;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.roblox.UsernameClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What the Roblox loading screen shows and how long it has been up. One session spans every vanilla screen on the way into a world
 * (reading data, starting the server, the chunk grid, receiving terrain) so the spinner, the dots and the cancel fade keep their timing
 * across them; a session restarts after the screen has been away for a moment (a dimension change, the next world).
 * Timings are LoadingScript.lua's: the circle turns once per 2 s, dots step every 0.2 s, the cancel button fades in from 5 s at 1.7/s,
 * and the whole frame fades out at 1.8/s once the player can see the world.
 */
public final class LoadingSession {
    public enum Kind{NONE,WORLD,SERVER}
    private static final ResourceLocation THUMBNAIL=ResourceLocation.fromNamespaceAndPath("roblocraft","loading_thumbnail");
    private static final long GAP=1_500_000_000L;
    static Kind kind=Kind.NONE;
    static String levelId="";
    static boolean fresh;
    static ServerData server;
    static long started,lastRender,lastDots,fadeStart,tipStart;
    static String dots="...";
    static int lastProgress=-1,tip;
    static float angle;
    private static ResourceLocation thumbnail;
    private static boolean thumbnailTried;
    private LoadingSession(){}

    /** WorldOpenFlows is about to open (or create) the level folder {@code id}. */
    public static void world(String id,boolean created){kind=Kind.WORLD;levelId=id;fresh=created;server=null;forget();}
    /** ConnectScreen is about to connect to {@code data}. */
    public static void server(ServerData data){kind=Kind.SERVER;server=data;levelId="";fresh=false;forget();}
    private static void forget(){thumbnail=null;thumbnailTried=false;lastRender=0;}

    /** Called once per rendered frame of any loading screen: restarts the clocks after a gap and advances the spinner and the dots. */
    static void frame(int progress){
        long now=System.nanoTime();
        if(now-lastRender>GAP){started=now;lastDots=now;tipStart=now;dots="...";angle=0;lastProgress=-1;fadeStart=0;tip=(int)((now/1_000_000_000L)%LoadingScreens.TIPS.length);}
        else angle=(angle+(now-lastRender)/1e9f*180f)%360f;
        lastRender=now;
        if(progress<0){if(now-lastDots>=200_000_000L){lastDots=now;step();}}
        else if(progress!=lastProgress){lastProgress=progress;step();}
        if(now-tipStart>=6_000_000_000L){tipStart=now;tip=(tip+1)%LoadingScreens.TIPS.length;}
    }
    private static void step(){dots=dots.length()>=3?"":dots+".";}
    static float seconds(){return (System.nanoTime()-started)/1e9f;}
    static float tipSeconds(){return (System.nanoTime()-tipStart)/1e9f;}
    /** ImageTransparency of the 2016 CloseButton, inverted: 0 until 5 s, then up at 1.7/s. */
    static float cancelAlpha(){return Math.clamp((seconds()-5)*1.7f,0,1);}
    public static boolean cancelActive(){return lastRender!=0&&cancelAlpha()>=1;}
    public static boolean showing(){return System.nanoTime()-lastRender<=GAP;}

    /** The world is visible: fade the frame away over the game. */
    public static void beginFade(){if(fadeStart==0&&showing())fadeStart=System.nanoTime();}
    /** Remaining opacity of the fading frame, 0 when there is nothing to draw. */
    public static float fadeAlpha(){if(fadeStart==0)return 0;float a=1-(System.nanoTime()-fadeStart)/1e9f*1.8f;if(a<=0){fadeStart=0;lastRender=0;return 0;}return a;}
    static void fadeFrame(){lastRender=System.nanoTime();}

    static String name(){
        var mc=Minecraft.getInstance();
        if(kind==Kind.SERVER&&server!=null)return server.name==null||server.name.isBlank()?server.ip:server.name;
        var local=mc.getSingleplayerServer();
        if(local!=null)return local.getWorldData().getLevelName();
        return levelId;
    }
    static String creator(){
        var mc=Minecraft.getInstance();
        if(kind==Kind.SERVER&&server!=null)return server.ip==null||server.ip.isBlank()?"Roblocraft server":server.ip;
        return UsernameClient.displayName(mc.getUser().getProfileId(),mc.getUser().getName());
    }
    public static boolean freshWorld(){return kind==Kind.WORLD&&fresh;}
    /** The place thumbnail: the world's icon.png or the server's favicon, registered once per session; null while there is none. */
    static ResourceLocation thumbnail(){
        if(thumbnail!=null||thumbnailTried)return thumbnail;
        thumbnailTried=true;
        try{
            byte[] png=null;
            if(kind==Kind.SERVER&&server!=null)png=server.getIconBytes();
            else if(kind==Kind.WORLD&&!levelId.isEmpty()){Path icon=Minecraft.getInstance().getLevelSource().getLevelPath(levelId).resolve("icon.png");if(Files.isRegularFile(icon))png=Files.readAllBytes(icon);}
            if(png==null)return null;
            var texture=new DynamicTexture(NativeImage.read(png));texture.setFilter(true,false);
            Minecraft.getInstance().getTextureManager().register(THUMBNAIL,texture);thumbnail=THUMBNAIL;
        }catch(Exception e){Roblocraft.LOGGER.warn("Could not read the place thumbnail",e);}
        return thumbnail;
    }
    static int thumbnailWidth(){var texture=Minecraft.getInstance().getTextureManager().getTexture(THUMBNAIL);return texture instanceof DynamicTexture dynamic&&dynamic.getPixels()!=null?dynamic.getPixels().getWidth():0;}
    static int thumbnailHeight(){var texture=Minecraft.getInstance().getTextureManager().getTexture(THUMBNAIL);return texture instanceof DynamicTexture dynamic&&dynamic.getPixels()!=null?dynamic.getPixels().getHeight():0;}
}
