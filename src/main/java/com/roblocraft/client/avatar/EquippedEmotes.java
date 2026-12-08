package com.roblocraft.client.avatar;

import com.google.gson.JsonParser;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.roblox.R15Data;
import net.minecraft.client.player.AbstractClientPlayer;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class EquippedEmotes {
    private EquippedEmotes(){}
    private static final Map<Long,List<R15Data.Emote>> FETCHED=new ConcurrentHashMap<>();
    private static final Set<Long> PENDING=ConcurrentHashMap.newKeySet();
    public static List<R15Data.Emote> of(AbstractClientPlayer player){
        var definition=AvatarClient.definition(player);
        if(definition!=null&&definition.layout()!=null&&definition.r15()!=null&&!definition.r15().emotes().isEmpty())return definition.r15().emotes();
        long user=UsernameClient.userId(player.getUUID());
        if(user<=0)return List.of();
        var known=FETCHED.get(user);if(known!=null)return known;
        if(PENDING.add(user))UsernameClient.animationExecutor().execute(()->fetch(user));
        return List.of();
    }
    private static void fetch(long user){
        try{
            var body=UsernameClient.transport().request(URI.create("https://avatar.roblox.com/v1/users/"+user+"/avatar"),"GET",null,"");
            var json=JsonParser.parseString(new String(body,StandardCharsets.UTF_8)).getAsJsonObject();
            List<R15Data.Emote> out=new ArrayList<>();
            if(json.has("emotes"))for(var item:json.getAsJsonArray("emotes")){var o=item.getAsJsonObject();out.add(new R15Data.Emote(o.get("position").getAsInt(),o.get("assetId").getAsLong(),o.get("assetName").getAsString()));}
            FETCHED.put(user,List.copyOf(out));
        }catch(IOException|RuntimeException e){Roblocraft.LOGGER.warn("Could not read equipped emotes of user {}",user,e);FETCHED.put(user,List.of());}
        finally{PENDING.remove(user);}
    }
}
