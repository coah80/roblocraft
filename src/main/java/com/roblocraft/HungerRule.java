package com.roblocraft;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import java.nio.file.Files;
import java.nio.file.Path;

public final class HungerRule {
    public static final boolean DEFAULT=true;
    public static final float REGEN_EXHAUSTION=1.2f;
    private static volatile boolean value=DEFAULT;
    private static volatile boolean remote=DEFAULT;
    private HungerRule(){}
    public static boolean get(){return value;}
    public static boolean enabled(Player player){return player.level().isClientSide?remote:value;}
    public static boolean remote(){return remote;}
    public static void applyRemote(boolean hunger){remote=hunger;}
    private static Path path(){return FabricLoader.getInstance().getConfigDir().resolve("roblocraft-server.json");}
    private static JsonObject read() throws java.io.IOException{return Files.exists(path())?JsonParser.parseString(Files.readString(path())).getAsJsonObject():new JsonObject();}
    public static void load(){
        try{
            var o=read();
            value=!o.has("hunger")||o.get("hunger").getAsBoolean();
            save();
        }catch(Exception e){value=DEFAULT;Roblocraft.LOGGER.warn("Could not load the hunger rule",e);}
    }
    private static void save(){
        try{
            var o=read();
            o.addProperty("hunger",value);
            Files.createDirectories(path().getParent());
            Files.writeString(path(),new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");
        }catch(Exception e){Roblocraft.LOGGER.warn("Could not save the hunger rule",e);}
    }
    public static void set(MinecraftServer server,boolean hunger){
        value=hunger;
        save();
        for(ServerPlayer player:server.getPlayerList().getPlayers()){
            if(!hunger&&RobloxServer.enabled(player)){player.getFoodData().setFoodLevel(20);player.getFoodData().setSaturation(20);}
            send(player);
        }
    }
    public static void send(ServerPlayer player){if(ServerPlayNetworking.canSend(player,HungerRulePayload.TYPE))ServerPlayNetworking.send(player,new HungerRulePayload(value));}
}
