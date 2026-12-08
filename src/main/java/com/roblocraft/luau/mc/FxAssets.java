package com.roblocraft.luau.mc;

import com.google.gson.JsonParser;
import com.roblocraft.roblox.*;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.luau.env.FxRuntime;
import java.io.*;
import java.net.URI;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.ZipInputStream;
import net.fabricmc.loader.api.FabricLoader;

public final class FxAssets {
    public record AnimationData(RigClip clip,List<FxRuntime.Cue> cues,long bytes) {}
    public static final ThreadPoolExecutor EXECUTOR=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new java.util.concurrent.LinkedBlockingQueue<>(),r->{Thread t=new Thread(r,"Luau FX assets");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    final AvatarCache cache;
    final AvatarHttp http=new AvatarHttp();
    private final Object soundArchiveLock=new Object();
    AvatarPipeline pipeline;
    final Map<String,CompletableFuture<byte[]>> sounds=new LinkedHashMap<>();
    final Map<String,CompletableFuture<AnimationData>> animations=new LinkedHashMap<>();
    final java.util.concurrent.atomic.AtomicLong audioBytes=new java.util.concurrent.atomic.AtomicLong();
    final java.util.concurrent.atomic.AtomicLong animationBytes=new java.util.concurrent.atomic.AtomicLong();

    public FxAssets(Path directory){cache=new AvatarCache(directory);}
    AvatarPipeline pipeline(){
        if(pipeline!=null)return pipeline;
        String key="";
        try{Path p=FabricLoader.getInstance().getConfigDir().resolve("roblocraft-secrets.json");if(Files.isRegularFile(p)&&Files.size(p)<16384){var j=JsonParser.parseString(Files.readString(p)).getAsJsonObject();if(j.has("openCloudApiKey"))key=j.get("openCloudApiKey").getAsString();}}catch(Exception ignored){}
        return pipeline=new AvatarPipeline(http,cache,key);
    }
    public static long id(String content){
        return ContentIds.id(content);
    }
    private static volatile String clientVersion;
    private static volatile String studioVersion;
    public static String clientVersion(AvatarHttp http)throws IOException{
        String known=clientVersion;if(known!=null)return known;
        String version=JsonParser.parseString(new String(http.request(URI.create("https://clientsettingscdn.roblox.com/v2/client-version/WindowsPlayer"),"GET",null,""),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().get("clientVersionUpload").getAsString();
        if(!version.matches("version-[a-f0-9]{1,64}"))throw new IOException("Invalid Roblox version");
        clientVersion=version;return version;
    }
    public static String studioVersion(AvatarHttp http)throws IOException{
        String known=studioVersion;if(known!=null)return known;
        String version=JsonParser.parseString(new String(http.request(URI.create("https://clientsettingscdn.roblox.com/v2/client-version/WindowsStudio64"),"GET",null,""),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().get("clientVersionUpload").getAsString();
        if(!version.matches("version-[a-f0-9]{1,64}"))throw new IOException("Invalid Roblox version");
        studioVersion=version;return version;
    }
    public static byte[] deploymentArchive(AvatarHttp http,AvatarCache cache,String name)throws IOException{
        return deploymentArchive(http,cache,clientVersion(http),name);
    }
    public static byte[] deploymentArchive(AvatarHttp http,AvatarCache cache,String version,String name)throws IOException{
        if(name==null||!name.matches("[a-z0-9-]{1,40}\\.zip"))throw new IOException("Invalid deployment archive");
        if(version==null||!version.matches("version-[a-f0-9]{1,64}"))throw new IOException("Invalid Roblox version");
        Path archive=cache.root.resolve("builtin-archives").resolve(version+"-"+name);
        if(Files.isRegularFile(archive)&&Files.size(archive)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(archive);
        byte[] zip=http.request(URI.create("https://setup.rbxcdn.com/"+version+"-"+name),"GET",null,"");
        if(zip.length==0||zip.length>AvatarHttp.MAX_BYTES)throw new IOException("Invalid deployment archive");
        cache.write(archive,zip);
        return zip;
    }
    public static byte[] deploymentArchiveLarge(AvatarHttp http,AvatarCache cache,String version,String name,long limit)throws IOException{
        if(name==null||!name.matches("[a-z0-9-]{1,40}\\.zip"))throw new IOException("Invalid deployment archive");
        if(version==null||!version.matches("version-[a-f0-9]{1,64}"))throw new IOException("Invalid Roblox version");
        Path archive=cache.root.resolve("builtin-archives").resolve(version+"-"+name);
        if(Files.isRegularFile(archive)&&Files.size(archive)<=limit)return Files.readAllBytes(archive);
        var conn=(java.net.HttpURLConnection)URI.create("https://setup.rbxcdn.com/"+version+"-"+name).toURL().openConnection();
        conn.setConnectTimeout(10000);conn.setReadTimeout(120000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent","Roblocraft/1.0.0");
        int code=conn.getResponseCode();
        if(code!=200)throw new IOException("Deployment archive HTTP "+code);
        if(conn.getContentLengthLong()>limit)throw new IOException("Deployment archive too large");
        try(var in=conn.getInputStream();var out=new java.io.ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];long total=0;
            for(int n;(n=in.read(buffer))!=-1;){total+=n;if(total>limit)throw new IOException("Deployment archive too large");out.write(buffer,0,n);}
            byte[] zip=out.toByteArray();
            if(zip.length==0)throw new IOException("Invalid deployment archive");
            cache.write(archive,zip);
            return zip;
        }
    }
    final Map<String,CompletableFuture<byte[]>> meshes=new LinkedHashMap<>();
    public synchronized CompletableFuture<byte[]> mesh(String value){
        String content=ContentPaths.normalize(value);
        long legacyMesh=com.roblocraft.roblox.LegacyContent.id(content);long asset=LEGACY_MESHES.getOrDefault(content,legacyMesh>0?legacyMesh:id(content));if(asset<=0)return CompletableFuture.failedFuture(new IOException("Invalid mesh id"));
        var old=meshes.get(content);if(old!=null)return old;
        if(meshes.size()>=8){String key=meshes.entrySet().stream().filter(e->e.getValue().isDone()).map(Map.Entry::getKey).findFirst().orElse(null);if(key==null)return CompletableFuture.failedFuture(new IOException("Mesh asset queue is full"));meshes.remove(key);}
        var future=CompletableFuture.supplyAsync(()->{try{byte[] bytes=pipeline().model(asset);RbxMesh.parse(bytes);return bytes;}catch(IOException x){throw new CompletionException(x);}},EXECUTOR);
        meshes.put(content,future);
        future.whenComplete((data,error)->{if(error!=null)synchronized(this){meshes.remove(content,future);}});
        return future;
    }
    public synchronized CompletableFuture<byte[]> sound(String value){
        final String content=soundPath(value);
        var old=sounds.get(content);if(old!=null)return old;
        if(sounds.size()>=256||audioBytes.get()>48L*1024*1024){String key=sounds.entrySet().stream().filter(x->x.getValue().isDone()).map(Map.Entry::getKey).findFirst().orElse(null);if(key==null)return CompletableFuture.failedFuture(new IOException("Sound asset queue is full"));var removed=sounds.remove(key);if(!removed.isCompletedExceptionally())audioBytes.addAndGet(-removed.getNow(null).length);}
        var f=CompletableFuture.supplyAsync(()->{try{byte[] data=audio(content);if(audioBytes.addAndGet(data.length)>64L*1024*1024){audioBytes.addAndGet(-data.length);throw new IOException("Sound asset memory limit reached");}return data;}catch(IOException x){throw new CompletionException(x);}},EXECUTOR);sounds.put(content,f);f.whenComplete((d,err)->{if(err!=null)sounds.remove(content,f);});return f;
    }
    public synchronized CompletableFuture<AnimationData> animation(String content){
        var old=animations.get(content);if(old!=null)return old;
        if(animations.size()>=256){String key=animations.entrySet().stream().filter(x->x.getValue().isDone()).map(Map.Entry::getKey).findFirst().orElse(null);if(key==null)return CompletableFuture.failedFuture(new IOException("Animation asset queue is full"));var removed=animations.remove(key);if(!removed.isCompletedExceptionally())animationBytes.addAndGet(-removed.getNow(null).bytes());}
        var f=CompletableFuture.supplyAsync(()->{try{
            long id=id(content);if(id<=0)throw new IOException("Invalid animation id");RigClip clip=pipeline().animation(id);List<FxRuntime.Cue> cues=new ArrayList<>();
            for(int depth=0;depth<8;depth++){
                var nodes=RbxModel.all(RbxModel.parse(pipeline().model(id)));boolean wrapper=false;
                for(var n:nodes){if(n.className.equals("Animation")){long next=id(Objects.toString(n.properties.get("AnimationId"),""));if(next>0){id=next;wrapper=true;break;}}}
                if(wrapper)continue;
                for(var n:nodes){
                    if(n.className.equals("Keyframe")){double time=number(n.properties.get("Time"),0);cues.add(new FxRuntime.Cue(time,n.name(),"",false));for(var m:RbxModel.all(List.of(n)))if(m.className.equals("KeyframeMarker"))cues.add(new FxRuntime.Cue(time,m.name(),Objects.toString(m.properties.get("Value"),""),true));}
                    if(n.className.equals("MarkerCurve")&&n.properties.get("ValuesAndTimes") instanceof String blob){
                        ByteBuffer b=ByteBuffer.wrap(blob.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)).order(ByteOrder.LITTLE_ENDIAN);if(b.remaining()<8||b.getInt()!=2)throw new IOException("Invalid MarkerCurve");int count=b.getInt();if(count<0||count>4096)throw new IOException("Animation cue limit reached");List<String> names=new ArrayList<>();for(int i=0;i<count;i++){var name=new ByteArrayOutputStream();byte next;while((next=b.get())!=0)name.write(next);names.add(name.toString(java.nio.charset.StandardCharsets.UTF_8));}if(b.getInt()!=1||b.getInt()!=count)throw new IOException("Invalid MarkerCurve timing");for(int i=0;i<count;i++)cues.add(new FxRuntime.Cue(b.getInt()/2400.0,names.get(i),"",true));
                    }
                    if(cues.size()>4096)throw new IOException("Animation cue limit reached");
                }
                break;
            }
            cues.sort(Comparator.comparingDouble(FxRuntime.Cue::time));long bytes=clipBytes(clip)+cues.size()*96L;if(animationBytes.addAndGet(bytes)>128L*1024*1024){animationBytes.addAndGet(-bytes);throw new IOException("Animation asset memory limit reached");}return new AnimationData(clip,List.copyOf(cues),bytes);
        }catch(IOException x){throw new CompletionException(x);}},EXECUTOR);animations.put(content,f);f.whenComplete((d,err)->{if(err!=null)animations.remove(content,f);});return f;
    }
    static double number(Object o,double def){return o instanceof Number n?n.doubleValue():def;}
    static long curveBytes(RigClip.Curve c){return c==null?0:128L+c.ticks().length*4L+c.mode().length+(c.value().length+c.left().length+c.right().length)*4L;}
    static long clipBytes(RigClip clip){var r=clip.raw();long bytes=1024;for(var j:r.keyJoints())bytes+=256L+(j.times().length+j.pos().length+j.rot().length+j.weight().length)*4L+j.style().length+j.direction().length;for(var f:r.keyFaces())bytes+=256L+(f.times().length+f.values().length)*4L+f.style().length+f.direction().length;for(var j:r.curveJoints()){bytes+=256;for(var c:j.position())bytes+=curveBytes(c);for(var c:j.euler())bytes+=curveBytes(c);bytes+=curveBytes(j.quat());}for(var f:r.curveFaces())bytes+=curveBytes(f.curve());return bytes;}
    private static final Map<String,Long> LEGACY_SOUNDS=Map.ofEntries(
        Map.entry("bass",12221944L),Map.entry("swordslash",12222216L),Map.entry("swordlunge",12222208L),Map.entry("unsheath",12222225L),
        Map.entry("swoosh",12222200L),Map.entry("splat",12222152L),Map.entry("snap",12222140L),Map.entry("button",12221967L),
        Map.entry("clickfast",12221976L),Map.entry("collide",12221984L),Map.entry("electronicpingshort",12221990L),Map.entry("flashbulb",12221996L),
        Map.entry("bfsl-minifigfoots1",12221952L),Map.entry("bfsl-minifigfoots2",12221962L),Map.entry("uuhhh",12222242L),Map.entry("victory",12222253L),
        Map.entry("kerplunk",12222054L),Map.entry("kid saying ouch",12222058L),Map.entry("rubber band sling shot",12222103L),Map.entry("rubber band",12222106L),
        Map.entry("short spring sound",12222124L),Map.entry("rocket shot",12222084L),Map.entry("rocket whoosh 01",12222095L),Map.entry("paintball",11900833L),
        Map.entry("launching rocket",12222065L),Map.entry("shoulder fired rocket",12222132L),Map.entry("glassbreak",12222005L),
        Map.entry("halloweenthunder",12222030L),Map.entry("halloweenlightning",12222019L),Map.entry("halloweenghost",12229501L));
    private static String soundPath(String content){
        String path=content.trim().replace('\\','/');
        if(path.regionMatches(true,0,"rbxasset:",0,9))return "rbxasset://"+path.substring(9).replaceAll("/+","/").replaceFirst("^/","").toLowerCase(Locale.ROOT);
        return content;
    }
    byte[] audio(String content)throws IOException{
        long id=id(content);if(id>0)return pipeline().model(id);
        content=soundPath(content);
        if(!content.startsWith("rbxasset://sounds/"))throw new IOException("Invalid SoundId");
        String filename=content.substring("rbxasset://sounds/".length());
        if(!filename.matches("[a-z0-9_(). -]{1,100}")||filename.contains(".."))throw new IOException("Invalid builtin sound");
        String stem=filename.replaceFirst("\\.[^.]+$","");
        Long legacy=LEGACY_SOUNDS.get(stem);
        if(legacy!=null)return pipeline().model(legacy);
        String current=stem+switch(stem){case "action_falling","oof","ouch","volume_slider"->".ogg";default->".mp3";};
        Path cached=cache.root.resolve("builtin-sounds").resolve(current);
        if(Files.isRegularFile(cached)&&Files.size(cached)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(cached);
        synchronized(soundArchiveLock){
            if(Files.isRegularFile(cached)&&Files.size(cached)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(cached);
            byte[] zip=deploymentArchive(http,cache,"content-sounds.zip");
            try(var in=new ZipInputStream(new ByteArrayInputStream(zip))){for(var entry=in.getNextEntry();entry!=null;entry=in.getNextEntry()){String name=entry.getName().replace('\\','/').toLowerCase(Locale.ROOT);if(name.endsWith("/"+current)||name.equals(current)){byte[] data=AvatarHttp.bounded(in);cache.write(cached,data);return data;}}}
        }
        long legacySound=com.roblocraft.roblox.LegacyContent.id(content);
        if(legacySound>0)return pipeline().model(legacySound);
        throw new IOException("Builtin sound unavailable");
    }
    public static double duration(byte[] data)throws IOException{
        if(data.length>32&&data[0]=='O'&&data[1]=='g'&&data[2]=='g'&&data[3]=='S'){
            int rate=0;long granule=0;
            for(int i=0;i+16<data.length;i++){
                if(data[i]==1&&data[i+1]=='v'&&data[i+2]=='o'&&data[i+3]=='r'&&data[i+4]=='b'&&data[i+5]=='i'&&data[i+6]=='s')rate=ByteBuffer.wrap(data,i+12,4).order(ByteOrder.LITTLE_ENDIAN).getInt();
                if(i+27<data.length&&data[i]=='O'&&data[i+1]=='g'&&data[i+2]=='g'&&data[i+3]=='S'){long g=ByteBuffer.wrap(data,i+6,8).order(ByteOrder.LITTLE_ENDIAN).getLong();if(g>granule)granule=g;}
            }
            if(rate>0&&granule>0)return (double)granule/rate;throw new IOException("Invalid OGG duration");
        }
        try(var sound=new fr.delthas.javamp3.Sound(new ByteArrayInputStream(data))){long bytes=0;byte[] buf=new byte[8192];for(int n;(n=sound.read(buf))>=0;){bytes+=n;if(bytes>64L*1024*1024)throw new IOException("Decoded sound exceeds 64 MB");}return (double)bytes/(sound.getSamplingFrequency()*(sound.isStereo()?4:2));}
    }
    public synchronized byte[] builtinTexture(String path)throws IOException{
        path=path.replace('\\','/').toLowerCase(Locale.ROOT);
        if(!path.matches("[A-Za-z0-9_./-]{1,200}")||path.contains("..")||path.startsWith("/"))throw new IOException("Invalid builtin texture");
        Path cached=cache.root.resolve("builtin-textures").resolve(path);
        if(Files.isRegularFile(cached)&&Files.size(cached)<=AvatarHttp.MAX_BYTES)return Files.readAllBytes(cached);
        Long legacy=LEGACY_TEXTURES.get(path);
        if(legacy!=null){byte[] bytes=pipeline().model(legacy);cache.write(cached,bytes);return bytes;}
        boolean sky=path.startsWith("sky/")&&!path.endsWith(".tex");String entryPath=sky?path.substring(4):path;
        String archive=sky?"content-sky.zip":path.startsWith("sky/")||path.startsWith("plastic/")||path.startsWith("water/")?"content-textures3.zip":"content-textures2.zip";
        byte[] zip=deploymentArchive(http,cache,archive);
        try(var in=new ZipInputStream(new ByteArrayInputStream(zip))){for(var entry=in.getNextEntry();entry!=null;entry=in.getNextEntry()){String name=entry.getName().replace('\\','/').toLowerCase(Locale.ROOT);if(name.equals(entryPath)||name.endsWith("/"+entryPath)){byte[] bytes=AvatarHttp.bounded(in);cache.write(cached,bytes);return bytes;}}}
        long engineId=com.roblocraft.roblox.LegacyContent.id("rbxasset://textures/"+path);
        if(engineId>0){byte[] bytes=pipeline().model(engineId);cache.write(cached,bytes);return bytes;}
        throw new IOException("Builtin texture unavailable");
    }
    private static final Map<String,Long> LEGACY_TEXTURES=Map.ofEntries(
        Map.entry("rocketlaunchertex.png",12224070L),Map.entry("slingshottexture.png",12224131L),
        Map.entry("swordtexture.png",12224218L),Map.entry("bombtex.png",12222348L),Map.entry("troweltexture.png",12229499L),
        Map.entry("rocket.png",17598704L),Map.entry("slingshot.png",12224122L),Map.entry("superball.png",12224172L),
        Map.entry("sword128.png",12224215L),Map.entry("bomb.png",12222334L),Map.entry("wall.png",12224320L),
        Map.entry("arrowcursor.png",12222273L),Map.entry("arrowfarcursor.png",12222299L),Map.entry("guncursor.png",12223447L),
        Map.entry("gunwaitcursor.png",12223457L),Map.entry("grabrotatecursor.png",12223431L),Map.entry("grabcursor.png",12223420L),
        Map.entry("clonecursor.png",12222598L),Map.entry("cloneovercursor.png",12222610L),Map.entry("clonedowncursor.png",12222606L),
        Map.entry("dragcursor.png",12222794L),Map.entry("hammercursor.png",12223877L),Map.entry("hammerovercursor.png",12223888L),
        Map.entry("hammerdowncursor.png",12223885L),Map.entry("face.png",12222850L),Map.entry("explosion.png",12222842L));
    private static final Map<String,Long> LEGACY_MESHES=Map.of(
        "rbxasset://fonts/rocketlauncher.mesh",12221651L,"rbxasset://fonts/slingshot.mesh",12221682L,
        "rbxasset://fonts/sword.mesh",12221720L,"rbxasset://fonts/timebomb.mesh",12221733L,
        "rbxasset://fonts/trowel.mesh",12221793L);
}
