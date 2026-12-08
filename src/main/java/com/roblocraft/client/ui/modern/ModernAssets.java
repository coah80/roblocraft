package com.roblocraft.client.ui.modern;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.SourceSansGlyphProvider;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.*;
import java.util.zip.*;

public final class ModernAssets {
    private ModernAssets(){}
    public record Icon(ResourceLocation sheet,int x,int y,int w,int h,int sheetW,int sheetH,int scale){}
    private record Rect(String set,int x,int y,int w,int h){}
    private static final Path ROOT=FabricLoader.getInstance().getGameDir().resolve("roblocraft-cache").resolve("content").toAbsolutePath().normalize();
    private static final String CDN="https://setup.rbxcdn.com/";
    static final String STUDIO_VERSION="version-7062aec9dbe74b14";
    static final String[] TOPBAR={"chatOff","chatOn","emotesOff","emotesOn","inventoryOff","inventoryOn","leaderboardOff","leaderboardOn","moreOff","moreOn","close","coloredlogo","iconBase"};
    static final String[] TOPBAR_PLAIN={"HealthBarBaseTV","HealthBarTV","HurtOverlayAsset","WhiteOverlayAsset","Round"};
    static final String[] CURSORS={"ArrowCursor","ArrowFarCursor","IBeamCursor"};
    static final String[] SLIDER={"Less","More","Left","Right"};
    public static final String DROPDOWN="ui/Settings/DropDown/DropDown";
    static final String[] DEVCONSOLE={"Arrow","Clear","Close","Error","Filter-filled","Filter-stroke","Info","Maximize","Minimize","Search","Sort","Warning"};
    public static final String[] ICONS={"icons/logo/block","icons/menu/9dot","icons/menu/chat_off","icons/menu/chat_on","icons/controls/emoteOff","icons/controls/emoteOn","icons/menu/inventoryOff","icons/menu/inventoryOn","icons/controls/leaderboardOff","icons/controls/leaderboardOn","icons/controls/selfieOff","icons/controls/selfie","icons/menu/friends","icons/menu/friendsOn","icons/common/settings","icons/common/settingsOn","icons/actions/respawn","icons/actions/leave","icons/menu/safety_off","icons/menu/safety_on","icons/common/hamburgermenu","icons/navigation/close","icons/controls/cameraOff","icons/controls/cameraOn","icons/status/player/developer","icons/status/premium_small","icons/status/unavailable_small","icons/common/search_small","icons/actions/block","icons/navigation/pushRight","icons/common/notificationOn","icons/common/notificationOff","icons/controls/microphoneMute","icons/actions/friends/friendAdd","icons/menu/more_off","icons/menu/more_on"};
    static final String[] FONT_FILES={"BuilderSans-Regular.otf","BuilderSans-Medium.otf","BuilderSans-Bold.otf","Montserrat-Medium.ttf","Montserrat-Regular.ttf","Montserrat-Bold.ttf","Montserrat-Black.ttf","SourceSansPro-Regular.ttf","SourceSansPro-Bold.ttf","SourceSansPro-Semibold.ttf","SourceSansPro-Light.ttf"};
    public static final String KEY_HINTS="foundation/img_set_1x_4",FOUNDATION_SHADOW="foundation/img_set_1x_5",MUSIC_SHEET="foundation/cloud_img_set_1x_8";
    public static final long MUSIC_SHEET_ASSET=82176573671731L;
    private static final Map<String,Integer> SHRINK=new ConcurrentHashMap<>();
    private static final Set<String> CLOUD=ConcurrentHashMap.newKeySet();
    private static final Map<String,ResourceLocation> TEXTURES=new ConcurrentHashMap<>();
    private static final Map<String,int[]> SIZES=new ConcurrentHashMap<>();
    private static final Map<String,Rect> RECTS=new ConcurrentHashMap<>();
    private static final Set<String> PENDING=ConcurrentHashMap.newKeySet();
    private static volatile boolean started,ready,failed,fontsReady;
    private static volatile String stage="";
    private static volatile double progress;
    private static volatile long startedAt,finishedAt;
    private static final Pattern BLOCK=Pattern.compile("make_assets_(\\dx)\\(\\)");
    private static final Pattern ENTRY=Pattern.compile("\\[\"([^\"]+)\"\\] = \\{ ImageRectOffset = Vector2\\.new\\((\\d+), (\\d+)\\), ImageRectSize = Vector2\\.new\\((\\d+), (\\d+)\\), ImageSet = \"(img_set_\\dx_\\d+)\"");

    public static Path root(){return ROOT;}
    public static boolean ready(){return ready;}
    public static boolean fontsReady(){return fontsReady;}
    public static boolean downloading(){return started&&!ready&&!failed;}
    public static String stage(){return stage;}
    public static double progress(){return progress;}
    public static long finishedAt(){return finishedAt;}
    public static Path fontFile(String file){return ROOT.resolve("fonts").resolve(file);}
    public static Path cursorFile(String name){Path p=ROOT.resolve("textures").resolve("Cursors").resolve("KeyboardMouse").resolve(name+".png");return Files.isRegularFile(p)?p:null;}
    public static boolean fontsCached(){for(String f:FONT_FILES)if(!Files.isRegularFile(fontFile(f)))return false;return Files.isRegularFile(fontFile("families/Oswald.json"));}
    private static boolean iconFilesCached(){Path i=ROOT.resolve("icons");return Files.isRegularFile(i.resolve("Migration.lua"))&&Files.isRegularFile(i.resolve("BuilderIcons-Regular.ttf"))&&Files.isRegularFile(i.resolve("BuilderIcons-Filled.ttf"))&&cached("textures/"+KEY_HINTS+".png")&&cached("textures/"+FOUNDATION_SHADOW+".png");}
    private static Path iconVersion(){return ROOT.resolve("icons").resolve("studio-version.txt");}
    private static boolean iconVersionCurrent(){try{return Files.isRegularFile(iconVersion())&&Files.readString(iconVersion()).trim().equals(STUDIO_VERSION);}catch(IOException e){return false;}}
    public static boolean iconFontCached(){return iconFilesCached()&&iconVersionCurrent();}

    public static synchronized void ensure(){
        if(started)return;started=true;startedAt=System.nanoTime();
        Thread t=new Thread(ModernAssets::run,"Roblocraft modern UI assets");t.setDaemon(true);t.start();
    }
    private static void run(){
        try{
            Files.createDirectories(ROOT);
            List<String> missing=new ArrayList<>();
            for(String n:TOPBAR){if(!cached("textures/ui/TopBar/"+n+"@3x.png")&&!cached("textures/ui/TopBar/"+n+".png"))missing.add("textures2");}
            for(String n:TOPBAR_PLAIN)if(!cached("textures/ui/TopBar/"+n+".png"))missing.add("textures2");
            for(String n:CURSORS)if(!cached("textures/Cursors/KeyboardMouse/"+n+".png"))missing.add("textures2");
            if(!cached("textures/blackBkg_round.png"))missing.add("textures2");
            for(String n:SLIDER)if(!cached("textures/ui/Settings/Slider/"+n+".png"))missing.add("textures2");
            if(!cached("textures/"+DROPDOWN+".png"))missing.add("textures2");
            for(String n:DEVCONSOLE)if(!cached("textures/DevConsole/"+n+".png"))missing.add("textures2");
            if(!fontsCached())missing.add("fonts");
            if(!iconFontCached())missing.add("icons");
            boolean textures2=missing.contains("textures2"),fonts=missing.contains("fonts"),icons=missing.contains("icons");
            int steps=(textures2?1:0)+(fonts?1:0)+(icons?1:0),done=0;
            if(textures2){stage="Downloading Roblox UI textures";download("version","content-textures2",done,steps,e->wantTexture(e));done++;}
            if(fonts){stage="Downloading Builder Sans";studio("content-fonts",done,steps,e->{String b=base(e);if(b.endsWith(".ttf")||b.endsWith(".otf"))return "fonts/"+b;if(e.contains("families/")&&b.endsWith(".json"))return "fonts/families/"+b;return null;},ModernAssets::fontsCached);done++;}
            if(icons){stage="Downloading Roblox icons";studio("extracontent-luapackages",done,steps,e->e.endsWith("BuilderIcons/BuilderIcons/Migration.lua")?"icons/Migration.lua":e.endsWith("BuilderIcons/Font/BuilderIcons-Regular.ttf")?"icons/BuilderIcons-Regular.ttf":e.endsWith("BuilderIcons/Font/BuilderIcons-Filled.ttf")?"icons/BuilderIcons-Filled.ttf":e.endsWith("FoundationImages/SpriteSheets/img_set_1x_4.png")?"textures/"+KEY_HINTS+".png":e.endsWith("FoundationImages/SpriteSheets/img_set_1x_5.png")?"textures/"+FOUNDATION_SHADOW+".png":null,ModernAssets::iconFilesCached);Files.writeString(iconVersion(),STUDIO_VERSION);done++;}
            stage="";progress=1;
            ChatFonts.preload();
            Minecraft.getInstance().execute(ModernAssets::register);
        }catch(Exception e){failed=true;stage="Roblox UI assets unavailable";Roblocraft.LOGGER.warn("Modern UI assets could not be downloaded",e);Minecraft.getInstance().execute(ModernAssets::register);}
    }
    private static String base(String entry){int i=entry.lastIndexOf('/');return i<0?entry:entry.substring(i+1);}
    private static boolean cached(String rel){return Files.isRegularFile(ROOT.resolve(rel));}
    private static String wantTexture(String e){
        String n=e.replace('\\','/');
        for(String t:TOPBAR)if(n.equals("ui/TopBar/"+t+"@3x.png")||n.equals("ui/TopBar/"+t+".png"))return "textures/"+n;
        for(String t:TOPBAR_PLAIN)if(n.equals("ui/TopBar/"+t+".png"))return "textures/"+n;
        for(String t:CURSORS)if(n.equals("Cursors/KeyboardMouse/"+t+".png"))return "textures/"+n;
        if(n.equals("blackBkg_round.png"))return "textures/"+n;
        for(String t:SLIDER)if(n.equals("ui/Settings/Slider/"+t+".png"))return "textures/"+n;
        if(n.equals(DROPDOWN+".png"))return "textures/"+n;
        for(String t:DEVCONSOLE)if(n.equals("DevConsole/"+t+".png"))return "textures/"+n;
        return null;
    }
    private interface Picker{String target(String entry);}
    private static void studio(String pkg,int step,int steps,Picker picker,java.util.function.BooleanSupplier complete) throws IOException,InterruptedException{
        IOException last=null;
        for(String version:new String[]{STUDIO_VERSION,null}){
            try{fetch(version==null?resolve("versionQTStudio"):version,pkg,step,steps,picker);}catch(IOException e){last=e;continue;}
            if(complete.getAsBoolean())return;
        }
        if(last!=null)throw last;
    }
    private static String resolve(String endpoint) throws IOException,InterruptedException{
        HttpClient http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        String version=http.send(HttpRequest.newBuilder(URI.create(CDN+endpoint)).GET().build(),HttpResponse.BodyHandlers.ofString()).body().trim();
        if(!version.matches("version-[a-f0-9]+"))throw new IOException("Invalid Roblox version "+version);
        return version;
    }
    private static void download(String versionEndpoint,String pkg,int step,int steps,Picker picker) throws IOException,InterruptedException{fetch(resolve(versionEndpoint),pkg,step,steps,picker);}
    private static void fetch(String version,String pkg,int step,int steps,Picker picker) throws IOException,InterruptedException{
        HttpClient http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
        Path temp=Files.createTempFile(ROOT,"pkg-",".zip");
        try{
            var response=http.send(HttpRequest.newBuilder(URI.create(CDN+version+"-"+pkg+".zip")).GET().build(),HttpResponse.BodyHandlers.ofInputStream());
            if(response.statusCode()!=200)throw new IOException("HTTP "+response.statusCode()+" for "+pkg);
            long total=response.headers().firstValueAsLong("content-length").orElse(-1),read=0;
            try(InputStream in=response.body();OutputStream out=Files.newOutputStream(temp)){byte[] buf=new byte[65536];for(int n;(n=in.read(buf))>0;){out.write(buf,0,n);read+=n;if(read>256L*1024*1024)throw new IOException("Package too large");progress=(step+(total>0?Math.min(1,read/(double)total)*.9:0))/steps;}}
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(Files.newInputStream(temp)))){
                for(ZipEntry entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry()){
                    if(entry.isDirectory())continue;String target=picker.target(entry.getName().replace('\\','/'));if(target==null)continue;
                    Path out=ROOT.resolve(target);Files.createDirectories(out.getParent());Path tmp=Files.createTempFile(out.getParent(),"dl-",".tmp");
                    try(OutputStream o=Files.newOutputStream(tmp)){zip.transferTo(o);}
                    Files.move(tmp,out,StandardCopyOption.REPLACE_EXISTING);
                }
            }
            progress=(step+1.0)/steps;
        }finally{Files.deleteIfExists(temp);}
    }
    private static void parseIcons() throws IOException{
        Path data=ROOT.resolve("icons").resolve("GetDeprecatedIconImageSetData.lua");if(!Files.isRegularFile(data))return;
        String scale="1x";
        try(BufferedReader reader=Files.newBufferedReader(data)){
            for(String line;(line=reader.readLine())!=null;){
                Matcher b=BLOCK.matcher(line);if(b.find()){scale=b.group(1);continue;}
                Matcher m=ENTRY.matcher(line);if(m.find())RECTS.put(scale+"/"+m.group(1),new Rect(m.group(6),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)),Integer.parseInt(m.group(4)),Integer.parseInt(m.group(5))));
            }
        }
    }
    private static void register(){
        try{if(RECTS.isEmpty())parseIcons();}catch(IOException ignored){}
        BuilderIcons.reset();ready=true;finishedAt=System.nanoTime();
        if(fontsCached()){fontsReady=true;SourceSansGlyphProvider.builderSansArrived();com.roblocraft.client.ui.GuiText.fontsChanged();}
    }
    public static void cloudFont(String file,long asset){
        if(asset<=0||Files.isRegularFile(fontFile(file))||!CLOUD.add(file))return;
        Thread t=new Thread(()->fetchCloud(fontFile(file),asset,ModernAssets::cloudFontArrived),"Roblocraft chat font");t.setDaemon(true);t.start();
    }
    public static void cloudTexture(String key,long asset){
        if(TEXTURES.containsKey(key)||!ready)return;
        Path file=ROOT.resolve("textures").resolve(key+".png");
        if(Files.isRegularFile(file)){load(key,file);return;}
        if(!CLOUD.add(key))return;
        Thread t=new Thread(()->fetchCloud(file,asset,()->{}),"Roblocraft cloud texture");t.setDaemon(true);t.start();
    }
    public static void cloudTexture(String key,long asset,int shrink){SHRINK.put(key,shrink);cloudTexture(key,asset);}
    private static void fetchCloud(Path out,long asset,Runnable arrived){
        try{
            HttpClient http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
            var response=http.send(HttpRequest.newBuilder(URI.create("https://assetdelivery.roblox.com/v1/asset/?id="+asset)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200)throw new IOException("HTTP "+response.statusCode());
            byte[] body=response.body();
            if(body.length>2&&(body[0]&255)==0x1F&&(body[1]&255)==0x8B)try(var in=new GZIPInputStream(new ByteArrayInputStream(body))){body=in.readNBytes(64*1024*1024);}
            Files.createDirectories(out.getParent());Path tmp=Files.createTempFile(out.getParent(),"dl-",".tmp");
            Files.write(tmp,body);Files.move(tmp,out,StandardCopyOption.REPLACE_EXISTING);
            Minecraft.getInstance().execute(arrived);
        }catch(IOException|InterruptedException|RuntimeException e){Roblocraft.LOGGER.warn("Roblox asset {} could not be downloaded",asset,e);}
    }
    private static void cloudFontArrived(){SourceSansGlyphProvider.builderSansArrived();com.roblocraft.client.ui.RobloxFonts.invalidate();com.roblocraft.client.ui.GuiText.fontsChanged();ModernChat.fontsChanged();}
    private static ResourceLocation load(String key,Path file){
        if(file==null||!Files.isRegularFile(file))return null;
        if(!PENDING.add(key))return null;
        try(InputStream in=Files.newInputStream(file)){
            NativeImage image=shrunk(NativeImage.read(in),SHRINK.getOrDefault(key,1));
            var texture=new DynamicTexture(image);texture.setFilter(true,false);
            ResourceLocation id=ResourceLocation.fromNamespaceAndPath("roblocraft","modern/"+key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]","_"));
            Minecraft.getInstance().getTextureManager().register(id,texture);
            SIZES.put(key,new int[]{image.getWidth(),image.getHeight()});TEXTURES.put(key,id);return id;
        }catch(IOException e){Roblocraft.LOGGER.warn("Could not load modern UI texture {}",file,e);return null;}
    }
    private static NativeImage shrunk(NativeImage source,int by){
        if(by<=1)return source;
        int w=source.getWidth()/by,h=source.getHeight()/by,n=by*by;NativeImage out=new NativeImage(w,h,false);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            long a=0,c2=0,c1=0,c0=0;
            for(int j=0;j<by;j++)for(int i=0;i<by;i++){int p=source.getPixelRGBA(x*by+i,y*by+j),pa=p>>>24;a+=pa;c2+=(p>>16&255)*pa;c1+=(p>>8&255)*pa;c0+=(p&255)*pa;}
            out.setPixelRGBA(x,y,a==0?0:(int)(a/n)<<24|(int)(c2/a)<<16|(int)(c1/a)<<8|(int)(c0/a));
        }
        source.close();return out;
    }
    public static ResourceLocation texture(String key){
        var t=TEXTURES.get(key);if(t!=null)return t;if(!ready)return null;
        return load(key,ROOT.resolve("textures").resolve(key+".png"));
    }
    public static int[] size(String key){return SIZES.getOrDefault(key,new int[]{1,1});}
    public static ResourceLocation topbar(String name){
        ResourceLocation t=texture("ui/TopBar/"+name+"@3x");if(t!=null)return t;
        return texture("ui/TopBar/"+name);
    }
    public static Icon icon(String name){
        if(!ready)return null;
        Rect r=RECTS.get("3x/"+name);int scale=3;if(r==null){r=RECTS.get("1x/"+name);scale=1;}if(r==null)return null;
        String key="icons/"+r.set();ResourceLocation sheet=TEXTURES.get(key);if(sheet==null)sheet=load(key,ROOT.resolve("icons").resolve(r.set()+".png"));if(sheet==null)return null;
        int[] size=size(key);return new Icon(sheet,r.x(),r.y(),r.w(),r.h(),size[0],size[1],scale);
    }
    public static byte[] fontBytes(String file){
        Path p=fontFile(file);try{return Files.isRegularFile(p)?Files.readAllBytes(p):null;}catch(IOException e){return null;}
    }
}
