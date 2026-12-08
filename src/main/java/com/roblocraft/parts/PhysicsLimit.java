package com.roblocraft.parts;

import com.google.gson.*;
import com.roblocraft.Roblocraft;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.nio.file.*;

public final class PhysicsLimit {
    public static final int DEFAULT=5000,MIN=50,MAX=5000;
    private static final int FORMER_DEFAULT=800;
    private static final String BASELINE="physicsLimitDefault";
    private static volatile int value=DEFAULT;
    private PhysicsLimit(){}
    public static int get(){return value;}
    public static int clamp(long limit){return (int)Math.clamp(limit,MIN,MAX);}
    private static Path path(){return FabricLoader.getInstance().getConfigDir().resolve("roblocraft-server.json");}
    private static JsonObject read() throws java.io.IOException{return Files.exists(path())?JsonParser.parseString(Files.readString(path())).getAsJsonObject():new JsonObject();}
    public static void load(){
        try{
            var o=read();
            value=o.has("physicsLimit")?clamp(o.get("physicsLimit").getAsLong()):DEFAULT;
            if(!o.has(BASELINE)&&value==FORMER_DEFAULT)value=DEFAULT;
            save();
        }catch(Exception e){value=DEFAULT;Roblocraft.LOGGER.warn("Could not load the physics part limit",e);}
    }
    private static void save(){
        try{
            var o=read();
            o.addProperty("physicsLimit",value);
            o.addProperty(BASELINE,DEFAULT);
            Files.createDirectories(path().getParent());
            Files.writeString(path(),new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");
        }catch(Exception e){Roblocraft.LOGGER.warn("Could not save the physics part limit",e);}
    }
    public static void applyRemote(int limit){value=clamp(limit);}
    public static void set(MinecraftServer server,int limit){
        value=clamp(limit);
        save();
        PhysicsParts.forEachManager(PhysicsPartManager::enforceLimit);
        for(ServerPlayer player:server.getPlayerList().getPlayers())send(player);
    }
    public static void send(ServerPlayer player){if(ServerPlayNetworking.canSend(player,PhysicsLimitPayload.TYPE))ServerPlayNetworking.send(player,new PhysicsLimitPayload(value));}
}
