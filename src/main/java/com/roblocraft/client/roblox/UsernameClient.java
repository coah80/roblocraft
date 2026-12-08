package com.roblocraft.client.roblox;

import com.google.gson.*;
import com.roblocraft.client.avatar.*;
import com.roblocraft.roblox.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public final class UsernameClient {
    private static final ThreadPoolExecutor EXECUTOR=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(64),r->{var t=new Thread(r,"Roblocraft-avatar-fetch");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private static final ReentrantReadWriteLock CACHE_LOCK=new ReentrantReadWriteLock();
    private record Choice(String username,long userId,boolean r15,long outfit) {Choice(String username,long userId,boolean r15){this(username,userId,r15,0);}}
    private static final Map<UUID,Choice> CHOICES=new HashMap<>();
    private static final Map<UUID,Integer> GENERATIONS=new HashMap<>();
    private static final Map<UUID,AvatarResources> AVATARS=new HashMap<>();
    private static final Map<UUID,String> TIERS=new HashMap<>();
    private static final Map<String,CompletableFuture<AvatarPipeline.Identity>> RESOLVES=new ConcurrentHashMap<>();
    private static final Map<Long,CompletableFuture<BuiltAvatar>> FETCHES=new ConcurrentHashMap<>();
    private static final Map<Long,Long> FETCH_TIMES=new ConcurrentHashMap<>();
    private static final Object SECRET_LOCK=new Object();
    private static volatile int secretVersion;
    private static volatile String secret="",status="Default avatar";
    private static volatile AvatarHttp http=new AvatarHttp();
    private static AvatarCache cache;
    private static final UUID PREVIEW=UUID.fromString("00000000-0000-0000-0000-000000000016");
    private static String previewName="",keyStatus="";
    private static boolean previewRig;
    private static boolean testingKey;
    /** The 3D preview avatar: the loaded one when it matches the chosen rig, else the classic body of that rig. */
    public static AvatarDefinition preview(){var loaded=AVATARS.get(PREVIEW);return loaded!=null&&loaded.definition.isR15()==AvatarConfig.r15?loaded.definition:classic(AvatarConfig.r15);}
    public static String previewIdentity(){var c=CHOICES.get(PREVIEW);String rig=AvatarConfig.r15?"R15":"R6";return c==null||c.userId()==0?"Classic "+rig+" / BASIC":c.username()+" / "+c.userId()+" / "+TIERS.getOrDefault(PREVIEW,"BASIC")+" / "+rig;}
    private static AvatarResources classicR15;
    /** Default-looking avatar of a rig, available before (or without) any Roblox lookup. */
    public static AvatarDefinition classic(boolean r15){
        if(!r15)return AvatarDefinition.CLASSIC;
        if(classicR15==null)try{classicR15=new AvatarResources(AvatarPipeline.classicR15());}catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        return classicR15.definition;
    }
    /** Which rig a player renders with: the local setting, or the choice that player synced. */
    public static boolean rig(UUID player){
        if(player.equals(PREVIEW))return AvatarConfig.r15;
        if(local(player))return localRig();
        var choice=CHOICES.get(player);return choice!=null&&choice.r15();
    }
    public static void setRig(boolean r15){if(AvatarConfig.r15==r15&&(wornOutfit==0||wornR15==r15))return;wornR15=nextR15=r15;AvatarConfig.rig(r15);changed();}
    private static long wornOutfit,nextOutfit;
    private static boolean wornR15,nextR15;
    public static long wornOutfit(){return wornOutfit;}
    private static boolean placeWorld(){var env=com.roblocraft.luau.client.ClientHost.env();return env!=null&&env.placeWorld;}
    private static boolean localRig(){return wornOutfit>0&&!placeWorld()?wornR15:AvatarConfig.r15;}
    private static boolean sentRig(){return placeWorld()&&nextOutfit>0?nextR15:localRig();}
    private static long drawnOutfit(){return placeWorld()?0:wornOutfit;}
    public static void wearOutfit(long outfit,boolean r15){
        nextOutfit=outfit;nextR15=r15;var mc=Minecraft.getInstance();if(mc.player==null)return;
        if(!ClientPlayNetworking.canSend(UsernamePayload.TYPE)){wornOutfit=outfit;wornR15=r15;changed();return;}
        var local=CHOICES.get(mc.player.getUUID());if(local!=null)send(mc,local);
    }
    private static void send(Minecraft mc,Choice local){
        boolean rig=sentRig();float height=rig&&!localRig()?com.roblocraft.client.avatar.R15Rig.DEFAULT.height:height();String value=local.username()+":"+local.userId()+":"+(rig?1:0)+":"+height+":"+nextOutfit;long now=System.nanoTime();
        if(!value.equals(sent)&&(lastSent==0||local.username().equals(sent.split(":",2)[0])||now-lastSent>=10_000_000_000L)){ClientPlayNetworking.send(new UsernamePayload(mc.player.getUUID(),local.username(),local.userId(),rig?1:0,height,nextOutfit));lastSent=now;sent=value;}
    }
    /** Pipeline wired to the live transport, cache and key, for lazily loading animation assets off the render thread. */
    public static AvatarPipeline pipeline(){return new AvatarPipeline(http,cache,fixtureMode?"":secret);}
    public static Executor animationExecutor(){return ANIMATION_EXECUTOR;}
    /** The shared Roblox transport (a loopback fixture under test), for asset thumbnails. */
    public static AvatarHttp transport(){return http;}
    /** Disk cache root of the current transport (a temporary one under test), for caches that must not mix fixture data into the real one. */
    public static Path cacheRoot(){return cache.root;}
    private static final ThreadPoolExecutor ANIMATION_EXECUTOR=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>(1024),r->{var t=new Thread(r,"Roblocraft-animation-fetch");t.setDaemon(true);return t;});
    private static long fetchKey(long userId,boolean r15){return userId<<1|(r15?1:0);}
    private static float height(){var loaded=AVATARS.get(Minecraft.getInstance().player.getUUID());return localRig()?(loaded!=null&&loaded.definition.isR15()?loaded.definition.layout().height:com.roblocraft.client.avatar.R15Rig.DEFAULT.height):0;}
    public static String keyStatus(){return keyStatus;}
    public static boolean testingKey(){return testingKey;}
    public static void testKey(){
        if(testingKey)return;
        if(secret.isEmpty()){keyStatus="Enter an API key";return;}
        testingKey=true;keyStatus="Testing...";String snapshot=secret;
        execute(()->{String result=http.testKey(snapshot);Minecraft.getInstance().execute(()->{testingKey=false;keyStatus=result;});});
    }
    private static int serial,session;
    private static long changedAt,lastSent,keyChangedAt;
    private static boolean pending,ready,fixtureMode,keyPending;
    private static String sent="";
    public static String status(){return status;}
    public static String key(){return secret;}
    public static boolean keyed(){return !fixtureMode&&!secret.isEmpty();}
    /** Tier (BASIC, PARTIAL, FULL) of the avatar a player is drawn with, "" while none is loaded. */
    public static String tier(UUID player){return TIERS.getOrDefault(player,"");}
    public static AvatarDefinition definition(UUID player){var resources=AVATARS.get(player);return resources==null?null:resources.definition;}
    /** Resolved Roblox user id of a player, 0 while unknown (no username, or not looked up yet). */
    public static long userId(UUID player){var choice=CHOICES.get(player);return choice==null?0:choice.userId();}
    public static String displayName(UUID id,String fallback){var choice=CHOICES.get(id);return choice!=null&&choice.userId()>0&&!choice.username().isEmpty()?choice.username():fallback;}
    public static void setUsername(String value) {
        value=value.trim();if(value.length()>20)return;if(!value.equalsIgnoreCase(AvatarConfig.robloxUsername))wornOutfit=nextOutfit=0;AvatarConfig.username(value);changed();
    }
    public static void changed(){changedAt=System.nanoTime();pending=true;status=AvatarConfig.robloxUsername.isEmpty()?"Default avatar":UsernameState.valid(AvatarConfig.robloxUsername)?"Resolving":"Error Invalid username";}
    public static void setKey(String value) {
        value=value.trim();if(value.length()>4096)return;secret=value;keyStatus="";++secretVersion;keyChangedAt=System.nanoTime();keyPending=true;status="Resolving";
        CHOICES.keySet().forEach(id->GENERATIONS.put(id,++serial));
    }
    private static void saveKey() {
        String snapshot=secret;int version=secretVersion;
        execute(()->{synchronized(SECRET_LOCK){if(version!=secretVersion)return;try {Path path=FabricLoader.getInstance().getConfigDir().resolve("roblocraft-secrets.json");var o=new JsonObject();o.addProperty("openCloudApiKey",snapshot);Files.createDirectories(path.getParent());Path temp=Files.createTempFile(path.getParent(),"roblocraft-secrets-",".tmp");try{Files.writeString(temp,new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}}catch(IOException e){status="Error Could not save API key";}}});
        clearCache();
    }
    public static void clearCache() {
        int oldSession=session;CHOICES.keySet().forEach(id->GENERATIONS.put(id,++serial));status="Resolving";
        execute(()->{CACHE_LOCK.writeLock().lock();try{cache.clear();FETCHES.clear();FETCH_TIMES.clear();RESOLVES.clear();Minecraft.getInstance().execute(()->{if(session!=oldSession)return;for(var choice:List.copyOf(CHOICES.entrySet()))request(choice.getKey(),choice.getValue().username());if(CHOICES.isEmpty())status="Avatar cache cleared";});}catch(IOException e){status="Error Could not clear avatar cache";}finally{CACHE_LOCK.writeLock().unlock();}});
    }
    public static void initialize() {
        cache=new AvatarCache(Minecraft.getInstance().gameDirectory.toPath());
        execute(()->{Path path=FabricLoader.getInstance().getConfigDir().resolve("roblocraft-secrets.json");try {if(Files.isRegularFile(path)&&Files.size(path)<16384){var o=JsonParser.parseString(Files.readString(path)).getAsJsonObject();if(o.has("openCloudApiKey"))secret=o.get("openCloudApiKey").getAsString();}}catch(IOException|RuntimeException e){status="Error Could not read API key file";}Minecraft.getInstance().execute(()->{ready=true;changed();});});
        ClientPlayNetworking.registerGlobalReceiver(UsernamePayload.TYPE,(payload,context)->receive(payload));
        RelayClient.initialize();
        // A dropped connection (server stopped) fires DISCONNECT on the network thread; the avatar textures and meshes belong to the render thread, which may be drawing them right now.
        // The cleanup is queued for the client thread, and a JOIN that comes first runs it itself so it can never wipe the next connection's data.
        ClientPlayConnectionEvents.JOIN.register((h,s,c)->{disconnected();sent="";lastSent=0;wornOutfit=nextOutfit=0;changed();});
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{disconnectPending=true;c.execute(UsernameClient::disconnected);});
        ClientTickEvents.END_CLIENT_TICK.register(UsernameClient::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{AVATARS.values().forEach(AvatarResources::close);AVATARS.clear();EXECUTOR.shutdownNow();});
    }
    public static void fixture(AvatarHttp transport,Path directory) {fixtureMode=true;http=transport;cache=new AvatarCache(directory);FETCHES.clear();FETCH_TIMES.clear();RESOLVES.clear();}
    public static void manualLive(Path directory) {fixture(new AvatarHttp(),directory);}
    public static void receive(UsernamePayload payload) {
        if(!UsernameState.valid(payload.username()))return;
        if(local(payload.player())&&!payload.username().equalsIgnoreCase(AvatarConfig.robloxUsername))return;
        boolean mine=local(payload.player());
        if(mine&&payload.outfit()!=wornOutfit){wornOutfit=payload.outfit();if(wornOutfit==nextOutfit)wornR15=nextR15;}
        var old=CHOICES.get(payload.player());boolean r15=mine?localRig():payload.rig()==1;var next=new Choice(payload.username(),old!=null&&old.username().equalsIgnoreCase(payload.username())?old.userId():0,r15,placeWorld()?0:payload.outfit());CHOICES.put(payload.player(),next);
        if(old==null||!old.username().equalsIgnoreCase(next.username())||old.r15()!=next.r15()||old.outfit()!=next.outfit())request(payload.player(),next.username());
    }
    private static void tick(Minecraft mc) {
        if(ready&&keyPending&&System.nanoTime()-keyChangedAt>750_000_000L){keyPending=false;saveKey();}
        if(!ready)return;
        if(mc.screen instanceof RoblocraftSettingsScreen && (!previewName.equals(AvatarConfig.robloxUsername)||previewRig!=AvatarConfig.r15) && System.nanoTime()-changedAt>350_000_000L){previewName=AvatarConfig.robloxUsername;previewRig=AvatarConfig.r15;var old=AVATARS.remove(PREVIEW);if(old!=null)old.close();CHOICES.put(PREVIEW,new Choice(previewName,0,previewRig));request(PREVIEW,previewName);}
        if(mc.player==null||mc.level==null)return;
        if(pending&&System.nanoTime()-changedAt>350_000_000L) {pending=false;String name=AvatarConfig.robloxUsername;if(UsernameState.valid(name)){CHOICES.put(mc.player.getUUID(),new Choice(name,0,localRig(),drawnOutfit()));request(mc.player.getUUID(),name);}}
        Choice local=CHOICES.get(mc.player.getUUID());
        if(local!=null&&ClientPlayNetworking.canSend(UsernamePayload.TYPE))send(mc,local);
        Set<UUID> visible=new HashSet<>();for(var p:mc.level.players())visible.add(p.getUUID());visible.add(mc.player.getUUID());visible.add(PREVIEW);
        if(!visible.containsAll(AVATARS.keySet()))for(var e:mc.level.entitiesForRendering())if(e instanceof com.roblocraft.parts.PhysicsPartEntity part&&part.avatarOwner()!=null)visible.add(part.avatarOwner());
        AVATARS.entrySet().removeIf(entry->{if(entry.getKey().equals(PREVIEW)||visible.contains(entry.getKey()))return false;entry.getValue().close();GENERATIONS.remove(entry.getKey());return true;});
        for(var p:mc.level.players()){var choice=CHOICES.get(p.getUUID());if(choice!=null&&!choice.username().isEmpty()&&!GENERATIONS.containsKey(p.getUUID()))request(p.getUUID(),choice.username());}
    }
    public static void request(UUID player,String name) {
        int generation=++serial,connection=session;GENERATIONS.put(player,generation);
        boolean r15=rig(player);
        var chosen=CHOICES.get(player);long outfit=chosen==null?0:chosen.outfit();
        if(name.isEmpty()){var old=AVATARS.remove(player);if(old!=null)old.close();CHOICES.put(player,new Choice("",0,r15));return;}
        if(!UsernameState.valid(name))return;
        if(Boolean.getBoolean("roblocraft.autotest")&&!"robloxuser".equals(System.getProperty("roblocraft.autotest.scenario"))&&!"r15capture".equals(System.getProperty("roblocraft.autotest.scenario"))&&!"avatarsweep".equals(System.getProperty("roblocraft.autotest.scenario"))&&!"ctxcapture".equals(System.getProperty("roblocraft.autotest.scenario"))&&!"lightcapture".equals(System.getProperty("roblocraft.autotest.scenario")))return;
        CompletableFuture<AvatarPipeline.Identity> identity=RESOLVES.computeIfAbsent(name.toLowerCase(Locale.ROOT),n->future(()->new AvatarPipeline(http,cache,fixtureMode?"":secret).resolve(name)));
        identity.whenComplete((user,error)->{
            if(error!=null){RESOLVES.remove(name.toLowerCase(Locale.ROOT),identity);failure(player,generation,connection,error);return;}
            Minecraft.getInstance().execute(()->{if(current(player,generation,connection)){CHOICES.put(player,new Choice(user.name(),user.id(),r15,outfit));}});
            long fetchKey=outfit>0?-fetchKey(outfit,r15):fetchKey(user.id(),r15);
            if(System.currentTimeMillis()-FETCH_TIMES.getOrDefault(fetchKey,0L)>AvatarCache.TTL)FETCHES.remove(fetchKey);
            var fetched=FETCHES.computeIfAbsent(fetchKey,k->future(()->{CACHE_LOCK.readLock().lock();try {var pipeline=new AvatarPipeline(http,cache,fixtureMode?"":secret);var built=outfit>0?pipeline.loadOutfit(user.id(),outfit,r15):pipeline.load(user.id(),r15);FETCH_TIMES.put(k,System.currentTimeMillis());return built;}finally{CACHE_LOCK.readLock().unlock();}}));
            fetched.whenComplete((built,problem)->{
                if(problem!=null){FETCHES.remove(fetchKey,fetched);Minecraft.getInstance().execute(()->{if(session==connection&&outfit==0)RelayClient.failed(user.id(),r15);});failure(player,generation,connection,problem);return;}
                Minecraft.getInstance().execute(()->{FETCHES.remove(fetchKey,fetched);if(!current(player,generation,connection))return;try{
                    // the server may hold a richer build of this user (made with a key this client lacks); show that one, and share ours when it is the richer
                    var shown=outfit>0?built:RelayClient.local(user.id(),r15,built,!fixtureMode&&!secret.isEmpty(),!player.equals(PREVIEW));
                    var resources=new AvatarResources(shown);TIERS.put(player,shown.tier());var old=AVATARS.put(player,resources);if(old!=null)old.close();if(local(player))status=shown.status()+(shown!=built?" (shared by server)":"");}catch(RuntimeException e){if(local(player))status="Error Could not upload avatar";}});
            });
        });
    }
    /** Roblox users (and rigs) of the players this client currently draws, as the avatar relay needs to know whose bundles are worth downloading. */
    public static Set<RelayClient.Key> visibleKeys(){
        Set<RelayClient.Key> keys=new HashSet<>();var mc=Minecraft.getInstance();if(mc.level==null)return keys;
        for(var p:mc.level.players()){var choice=CHOICES.get(p.getUUID());if(choice!=null&&choice.userId()>0&&choice.outfit()==0)keys.add(new RelayClient.Key(choice.userId(),choice.r15()));}
        com.roblocraft.luau.client.DescriptionAvatars.relayKeys(keys);
        return keys;
    }
    /** A richer bundle for a user arrived from the server: every player drawn as that user and rig switches to it. */
    static void relayed(long userId,boolean r15,BuiltAvatar built){
        for(var entry:List.copyOf(CHOICES.entrySet())){
            UUID id=entry.getKey();var choice=entry.getValue();
            if(id.equals(PREVIEW)||choice.outfit()>0||choice.userId()!=userId||choice.r15()!=r15||!AVATARS.containsKey(id)&&!GENERATIONS.containsKey(id))continue;
            try{var resources=new AvatarResources(built);TIERS.put(id,built.tier());var old=AVATARS.put(id,resources);if(old!=null)old.close();if(local(id))status=built.status()+" (shared by server)";}catch(RuntimeException e){if(local(id))status="Error Could not upload avatar";}
        }
    }
    private static boolean disconnectPending;
    private static void disconnected(){if(!disconnectPending)return;disconnectPending=false;session++;previewName="";TIERS.clear();AVATARS.values().forEach(AvatarResources::close);AVATARS.clear();CHOICES.clear();GENERATIONS.clear();}
    private static boolean current(UUID player,int generation,int connection){return session==connection&&Objects.equals(GENERATIONS.get(player),generation);}
    private static boolean local(UUID player){return player.equals(PREVIEW)||Minecraft.getInstance().player!=null&&Minecraft.getInstance().player.getUUID().equals(player);}
    private static void failure(UUID player,int generation,int connection,Throwable error){Minecraft.getInstance().execute(()->{if(!current(player,generation,connection))return;Throwable cause=error instanceof CompletionException?error.getCause():error;String reason=cause instanceof IOException?cause.getMessage():"Invalid avatar response";if("User not found".equals(reason)){var old=AVATARS.remove(player);if(old!=null)old.close();CHOICES.computeIfPresent(player,(id,choice)->new Choice(choice.username(),0,choice.r15(),choice.outfit()));}if(local(player))status="User not found".equals(reason)?reason:"Error "+reason;});}
    private static <T> CompletableFuture<T> future(Callable<T> action){var result=new CompletableFuture<T>();try{EXECUTOR.execute(()->{try{result.complete(action.call());}catch(Exception e){result.completeExceptionally(e);}});}catch(RejectedExecutionException e){result.completeExceptionally(new IOException("Avatar queue is full"));}return result;}
    private static void execute(Runnable action){try{EXECUTOR.execute(action);}catch(RejectedExecutionException e){status="Error Avatar queue is full";}}
}
