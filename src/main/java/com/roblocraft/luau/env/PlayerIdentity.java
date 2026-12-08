package com.roblocraft.luau.env;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

final class PlayerIdentity {
    static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    static final java.util.concurrent.Semaphore REQUESTS=new java.util.concurrent.Semaphore(64);
    final Player player;
    long linked=-1;
    CompletableFuture<JsonObject> groups,account,friendList;
    final HashMap<Long,CompletableFuture<Boolean>> friends=new HashMap<>();
    long groupsAt,accountAt,friendListAt;
    int waiters;
    PlayerIdentity(Player p){player=p;}
    int memorySize(){return 512+friends.size()*160;}
    synchronized long refresh(){long id=player.host==null?0:player.host.userId();long now=System.currentTimeMillis();if(linked!=id){linked=id;friends.clear();friendList=null;groups=id>0?get("https://groups.roblox.com/v2/users/"+id+"/groups/roles"):null;account=id>0?get("https://users.roblox.com/v1/users/"+id):null;groupsAt=accountAt=now;}else{if(groups!=null&&groups.isCompletedExceptionally()&&now-groupsAt>=30000){groups=id>0?get("https://groups.roblox.com/v2/users/"+id+"/groups/roles"):null;groupsAt=now;}if(account!=null&&account.isCompletedExceptionally()&&now-accountAt>=30000){account=id>0?get("https://users.roblox.com/v1/users/"+id):null;accountAt=now;}friends.values().removeIf(f->f.isCompletedExceptionally());}return id;}
    static CompletableFuture<JsonObject> get(String url){
        if(!REQUESTS.tryAcquire())return CompletableFuture.failedFuture(new IllegalStateException("Too many pending Roblox requests"));
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build(),HttpResponse.BodyHandlers.ofString())
            .thenApply(r->{if(r.statusCode()!=200)throw new IllegalStateException("Roblox HTTP "+r.statusCode());return JsonParser.parseString(r.body()).getAsJsonObject();}).whenComplete((r,t)->REQUESTS.release());
    }
    static CompletableFuture<JsonObject> post(String url, String body) {
        if (!REQUESTS.tryAcquire()) return CompletableFuture.failedFuture(new IllegalStateException("Too many pending Roblox requests"));
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
            .thenApply(r -> { if (r.statusCode() != 200) throw new IllegalStateException("Roblox HTTP " + r.statusCode()); return JsonParser.parseString(r.body()).getAsJsonObject(); }).whenComplete((r, t) -> REQUESTS.release());
    }
    int age(){refresh();if(account==null||!account.isDone()||account.isCompletedExceptionally())return 0;try{return (int)Math.max(0,Duration.between(Instant.parse(account.join().get("created").getAsString()),Instant.now()).toDays());}catch(RuntimeException e){return 0;}}
    int group(Args a,String method){long group=(long)a.number(1);refresh();if(groups==null)return a.push(method.equals("GetRoleInGroup")?"Guest":method.equals("IsInGroup")?false:0.0);return await(a,groups.thenApply(json->{JsonArray data=json.getAsJsonArray("data");if(data!=null)for(JsonElement row:data){var o=row.getAsJsonObject();if(o.getAsJsonObject("group").get("id").getAsLong()==group){var role=o.getAsJsonObject("role");return method.equals("GetRoleInGroup")?new String(role.get("name").getAsString().getBytes(java.nio.charset.StandardCharsets.UTF_8),java.nio.charset.StandardCharsets.ISO_8859_1):method.equals("IsInGroup")?true:role.get("rank").getAsDouble();}}return method.equals("GetRoleInGroup")?"Guest":method.equals("IsInGroup")?false:0.0;}));}
    synchronized CompletableFuture<Boolean> friendList(long id,long other){
        if(id!=linked)return get("https://friends.roblox.com/v1/users/"+id+"/friends").thenApply(json->{for(var row:json.getAsJsonArray("data"))if(row.getAsJsonObject().get("id").getAsLong()==other)return true;return false;});
        if(friendList==null||(friendList.isCompletedExceptionally()&&System.currentTimeMillis()-friendListAt>=30000)){friendList=get("https://friends.roblox.com/v1/users/"+id+"/friends");friendListAt=System.currentTimeMillis();}
        return friendList.thenApply(json->{var data=json.getAsJsonArray("data");if(data==null)return false;for(var row:data)if(row.getAsJsonObject().get("id").getAsLong()==other)return true;return false;});
    }
    int friend(Args a){
        long other=(long)a.number(1);long id=refresh();if(id<=0)return a.push(false);
        if(!friends.containsKey(other)){
            if(friends.size()>=128)throw a.fail("Too many friend status requests");
            var status=get("https://friends.roblox.com/v1/users/"+id+"/friends/statuses?userIds="+other).thenApply(json->{var data=json.getAsJsonArray("data");if(data==null)return false;for(var row:data)if(row.getAsJsonObject().get("status").getAsString().equals("Friends"))return true;return false;});
            friends.put(other,status.exceptionallyCompose(error->friendList(id,other)));
        }
        return await(a,friends.get(other));
    }
    int pending(){return waiters;}
    int await(Args a,CompletableFuture<?> future){
        if(future.isDone()){try{return a.push(future.join());}catch(RuntimeException ex){throw a.fail("Unable to retrieve Roblox player information");}}
        if(a.L.lua_isyieldable()==0)throw a.fail("attempt to yield across metamethod/C-call boundary");if(waiters>=64)throw a.fail("Too many pending Roblox player requests");waiters++;
        future.whenComplete((value,error)->player.env.post(()->{waiters--;if(player.env.closed)return;if(error!=null)player.env.scheduler.resumeError(a.L,"Unable to retrieve Roblox player information");else player.env.scheduler.resumeWith(a.L,new Object[]{value});}));
        return a.L.lua_yield(0);
    }
}
