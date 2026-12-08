package com.roblocraft.client.roblox;

import com.google.gson.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * What the inspect menu lists: the items a user wears (avatar.roblox.com, public) and an item's details (economy.roblox.com, public). Both are fetched off-thread through the avatar transport
 * (so a fixture serves them under test), cached on disk next to the avatar cache and exposed as snapshots that fill in as requests complete.
 */
public final class InspectData {
    public static final int EMOTE=61;
    /** One worn item; {@code type} is the Roblox AssetType id and {@code name} fills in later when the avatar response carried none. */
    public static final class Item {
        public final long id;public final int type;public volatile String name;
        Item(long id,int type,String name){this.id=id;this.type=type;this.name=name;}
    }
    public record Details(String name,String description,String creator,boolean verified,int type,boolean limited) {}
    public static final class Wearing {
        public volatile List<Item> items=List.of();
        public volatile boolean done;
        public volatile String error="";
        volatile long loaded;
    }
    private static final long TTL=6*60*60*1000L,DETAILS_TTL=24*60*60*1000L;
    private static final Map<Long,Wearing> WEARING=new ConcurrentHashMap<>();
    private static final Map<Long,Details> DETAILS=new ConcurrentHashMap<>();
    private static final Set<Long> LOADING=ConcurrentHashMap.newKeySet(),FAILED=ConcurrentHashMap.newKeySet();
    private static final ExecutorService EXECUTOR=Executors.newFixedThreadPool(2,r->{var t=new Thread(r,"Roblocraft-inspect");t.setDaemon(true);return t;});

    /** The worn items of a user: refreshed when older than six hours, the previous snapshot stays until the new one lands. */
    public static Wearing wearing(long userId){
        var wearing=WEARING.computeIfAbsent(userId,id->new Wearing());
        if(userId>0&&(wearing.loaded==0||System.currentTimeMillis()-wearing.loaded>TTL)&&LOADING.add(-userId))EXECUTOR.execute(()->{try{loadWearing(userId,wearing);}finally{LOADING.remove(-userId);}});
        return wearing;
    }
    /** Item details once fetched, else null (a request is queued). */
    public static Details details(long assetId){
        var details=DETAILS.get(assetId);if(details!=null||FAILED.contains(assetId))return details;
        if(LOADING.add(assetId))EXECUTOR.execute(()->{try{loadDetails(assetId);}finally{LOADING.remove(assetId);}});
        return null;
    }
    private static final Map<Long,String> FAVORITES=new ConcurrentHashMap<>();
    /** How many users favorited an item (catalog.roblox.com, public), null until fetched. */
    public static String favorites(long assetId){
        var count=FAVORITES.get(assetId);if(count!=null||FAILED.contains(-assetId-1))return count;
        if(LOADING.add(-assetId-1))EXECUTOR.execute(()->{try{FAVORITES.put(assetId,String.format(Locale.ROOT,"%,d",Long.parseLong(new String(UsernameClient.transport().request(URI.create("https://catalog.roblox.com/v1/favorites/assets/"+assetId+"/count"),"GET",null,""),StandardCharsets.UTF_8).trim())));}catch(java.io.IOException|RuntimeException e){FAILED.add(-assetId-1);}finally{LOADING.remove(-assetId-1);}});
        return null;
    }
    private static Path root(){return UsernameClient.cacheRoot().resolve("inspect");}
    private static JsonObject read(Path file,long ttl){
        try{if(Files.isRegularFile(file)&&System.currentTimeMillis()-Files.getLastModifiedTime(file).toMillis()<ttl&&Files.size(file)<1_000_000)return JsonParser.parseString(Files.readString(file)).getAsJsonObject();}catch(java.io.IOException|RuntimeException e){}
        return null;
    }
    private static void write(Path file,JsonObject json){try{Files.createDirectories(file.getParent());Files.writeString(file,json.toString());}catch(java.io.IOException e){}}
    private static JsonObject get(String url) throws java.io.IOException{
        try{return JsonParser.parseString(new String(UsernameClient.transport().request(URI.create(url),"GET",null,""),StandardCharsets.UTF_8)).getAsJsonObject();}
        catch(RuntimeException e){throw new java.io.IOException("Invalid Roblox JSON");}
    }
    private static void loadWearing(long userId,Wearing wearing){
        try{
            Path file=root().resolve("wearing-"+userId+".json");var json=read(file,TTL);
            if(json==null){json=get("https://avatar.roblox.com/v1/users/"+userId+"/avatar");write(file,json);}
            List<Item> items=new ArrayList<>();
            if(json.has("assets"))for(var element:json.getAsJsonArray("assets")){var o=element.getAsJsonObject();items.add(new Item(o.get("id").getAsLong(),o.has("assetType")?o.getAsJsonObject("assetType").get("id").getAsInt():0,o.has("name")&&!o.get("name").isJsonNull()?o.get("name").getAsString():""));}
            if(json.has("emotes"))for(var element:json.getAsJsonArray("emotes")){var o=element.getAsJsonObject();items.add(new Item(o.get("assetId").getAsLong(),EMOTE,o.has("assetName")?o.get("assetName").getAsString():""));}
            if(items.size()>256)items=items.subList(0,256);
            wearing.items=List.copyOf(items);wearing.error="";wearing.loaded=System.currentTimeMillis();wearing.done=true;
            for(var item:items)if(item.name.isEmpty()){var details=details(item.id);if(details!=null)item.name=details.name();}
        }catch(java.io.IOException e){wearing.error=e.getMessage()==null?"Error":e.getMessage();wearing.done=true;wearing.loaded=System.currentTimeMillis()-TTL+60_000;}
    }
    private static void loadDetails(long assetId){
        try{
            Path file=root().resolve("item-"+assetId+".json");var json=read(file,DETAILS_TTL);
            if(json==null){json=get("https://economy.roblox.com/v2/assets/"+assetId+"/details");write(file,json);}
            var creator=json.has("Creator")&&json.get("Creator").isJsonObject()?json.getAsJsonObject("Creator"):new JsonObject();
            var details=new Details(text(json,"Name"),text(json,"Description"),text(creator,"Name"),creator.has("HasVerifiedBadge")&&creator.get("HasVerifiedBadge").getAsBoolean(),json.has("AssetTypeId")?json.get("AssetTypeId").getAsInt():0,flag(json,"IsLimited")||flag(json,"IsLimitedUnique"));
            DETAILS.put(assetId,details);
            for(var wearing:WEARING.values())for(var item:wearing.items)if(item.id==assetId&&item.name.isEmpty())item.name=details.name();
        }catch(java.io.IOException|RuntimeException e){FAILED.add(assetId);}
    }
    private static boolean flag(JsonObject o,String key){return o.has(key)&&!o.get(key).isJsonNull()&&o.get(key).getAsBoolean();}
    private static String text(JsonObject o,String key){return o.has(key)&&!o.get(key).isJsonNull()?o.get(key).getAsString():"";}
}
