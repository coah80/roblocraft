package com.roblocraft.client.ui;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.client.roblox.UsernameClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * {@code rbxthumb://} pictures: the emotes wheel and the inspect menu load {@code type=Asset} and {@code type=AvatarHeadShot} thumbnails, which are the images of thumbnails.roblox.com.
 * Queued ids are fetched together off-thread (one call per kind and size), cached on disk for a day and registered as dynamic textures; until a picture arrives callers just get null.
 */
public final class Thumbnails {
    private enum Kind{ASSET("asset-","thumbnail_"),HEADSHOT("user-","headshot_"),CIRCLE("circle-","headcircle_"),AVATAR("avatar-","avatar_"),OUTFIT("outfit-","outfit_"),GROUP("group-","groupicon_");final String cache,texture;Kind(String cache,String texture){this.cache=cache;this.texture=texture;}}
    private record Key(Kind kind,long id,int size){}
    private static final Map<Key,ResourceLocation> READY=new ConcurrentHashMap<>();
    private static final Map<Key,Long> FAILED=new ConcurrentHashMap<>();
    private static final Set<Key> QUEUED=ConcurrentHashMap.newKeySet();
    private static final BlockingQueue<Key> PENDING=new LinkedBlockingQueue<>();
    private static final long TTL=24*60*60*1000L,RETRY=60_000;
    private static final int ATTEMPTS=6,BATCH=40;
    private static final ExecutorService EXECUTOR=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Roblocraft-thumbnails");t.setDaemon(true);return t;});
    static{EXECUTOR.execute(Thumbnails::run);}
    /** rbxthumb type=Asset, square {@code size} px. */
    public static ResourceLocation asset(long id,int size){return get(new Key(Kind.ASSET,id,size));}
    /** rbxthumb type=AvatarHeadShot, square {@code size} px. */
    public static ResourceLocation headshot(long userId,int size){return get(new Key(Kind.HEADSHOT,userId,size));}
    public static ResourceLocation circleHeadshot(long userId,int size){return get(new Key(Kind.CIRCLE,userId,size));}
    public static ResourceLocation avatar(long userId,int size){return get(new Key(Kind.AVATAR,userId,size));}
    public static ResourceLocation outfit(long outfitId,int size){return get(new Key(Kind.OUTFIT,outfitId,size));}
    public static ResourceLocation group(long groupId,int size){return get(new Key(Kind.GROUP,groupId,size<=150?150:420));}
    private static ResourceLocation get(Key key){
        if(key.id<=0)return null;var ready=READY.get(key);if(ready!=null)return ready;
        Long failed=FAILED.get(key);if(failed!=null&&System.currentTimeMillis()-failed<RETRY)return null;
        if(QUEUED.add(key))PENDING.add(key);return null;
    }
    /** True once a request failed for good (so callers can stop showing a loading pulse). */
    public static boolean failed(boolean user,long id,int size){var failed=FAILED.get(new Key(user?Kind.HEADSHOT:Kind.ASSET,id,size));return failed!=null&&System.currentTimeMillis()-failed<RETRY;}
    private static Path cache(Key key){return UsernameClient.cacheRoot().resolve("thumbnails").resolve(key.kind.cache+key.id+"-"+key.size+".png");}
    private static void run(){
        while(true)try{
            var first=PENDING.take();List<Key> batch=new ArrayList<>(List.of(first));
            Thread.sleep(40);for(Key next;batch.size()<BATCH&&(next=PENDING.poll())!=null;)batch.add(next);
            Map<Kind,Map<Integer,List<Key>>> groups=new EnumMap<>(Kind.class);for(var key:batch)groups.computeIfAbsent(key.kind,u->new HashMap<>()).computeIfAbsent(key.size,s->new ArrayList<>()).add(key);
            for(var kind:groups.values())for(var group:kind.values())load(group);
        }catch(InterruptedException e){return;}catch(RuntimeException e){}
    }
    private static void load(List<Key> keys){
        Map<Key,byte[]> pngs=new HashMap<>();List<Key> missing=new ArrayList<>();
        for(var key:keys)try{
            Path file=cache(key);if(Files.isRegularFile(file)&&System.currentTimeMillis()-Files.getLastModifiedTime(file).toMillis()<TTL&&Files.size(file)<4_000_000)pngs.put(key,Files.readAllBytes(file));else missing.add(key);
        }catch(java.io.IOException e){missing.add(key);}
        try{
            var http=UsernameClient.transport();
            for(int attempt=0;attempt<ATTEMPTS&&!missing.isEmpty();attempt++){
                if(attempt>0)Thread.sleep(1500);
                var first=missing.getFirst();StringBuilder ids=new StringBuilder();for(var key:missing)ids.append(ids.isEmpty()?"":",").append(key.id);
                String dims=first.size+"x"+first.size;
                String url=switch(first.kind){
                    case HEADSHOT->"https://thumbnails.roblox.com/v1/users/avatar-headshot?userIds="+ids+"&size="+dims+"&format=Png&isCircular=false";
                    case CIRCLE->"https://thumbnails.roblox.com/v1/users/avatar-headshot?userIds="+ids+"&size="+dims+"&format=Png&isCircular=true";
                    case AVATAR->"https://thumbnails.roblox.com/v1/users/avatar?userIds="+ids+"&size="+dims+"&format=Png&isCircular=false";
                    case OUTFIT->"https://thumbnails.roblox.com/v1/users/outfits?userOutfitIds="+ids+"&size="+dims+"&format=Png&isCircular=false";
                    case GROUP->"https://thumbnails.roblox.com/v1/groups/icons?groupIds="+ids+"&size="+dims+"&format=Png&isCircular=false";
                    case ASSET->"https://thumbnails.roblox.com/v1/assets?assetIds="+ids+"&returnPolicy=PlaceHolder&size="+dims+"&format=Png&isCircular=false";
                };
                var data=JsonParser.parseString(new String(http.request(URI.create(url),"GET",null,""),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("data");
                for(var element:data){
                    var entry=element.getAsJsonObject();if(!"Completed".equals(entry.get("state").getAsString())||!entry.has("imageUrl")||entry.get("imageUrl").isJsonNull())continue;
                    long id=entry.get("targetId").getAsLong();Key key=null;for(var k:missing)if(k.id==id)key=k;if(key==null)continue;
                    byte[] png=http.request(URI.create(entry.get("imageUrl").getAsString()),"GET",null,"");
                    Path file=cache(key);Files.createDirectories(file.getParent());Files.write(file,png);pngs.put(key,png);missing.remove(key);
                }
            }
        }catch(Exception e){}
        for(var key:missing){FAILED.put(key,System.currentTimeMillis());QUEUED.remove(key);}
        for(var entry:pngs.entrySet()){
            var key=entry.getKey();
            try{
                var image=NativeImage.read(entry.getValue());var location=ResourceLocation.fromNamespaceAndPath("roblocraft",key.kind.texture+key.id+"_"+key.size);
                Minecraft.getInstance().execute(()->{var texture=new DynamicTexture(image);texture.setFilter(true,false);Minecraft.getInstance().getTextureManager().register(location,texture);READY.put(key,location);});
            }catch(Exception e){FAILED.put(key,System.currentTimeMillis());QUEUED.remove(key);}
        }
    }
}
