package com.roblocraft.client.avatar;

import com.google.gson.*;
import com.roblocraft.Roblocraft;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.io.IOException;

public final class AvatarConfig {

    public static boolean faithfulNight=true;
    public static boolean blendedLighting=true;
    public static String robloxUsername="";
    /** The local player's rig choice: false is the classic R6 rig, true is R15. */
    public static boolean r15;
    private static final Path PATH=FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json");
    public static void load() {
        try {
            if(Files.exists(PATH)) {
                JsonObject o=JsonParser.parseString(Files.readString(PATH)).getAsJsonObject();
                if(o.has("faithfulNight")) faithfulNight=o.get("faithfulNight").getAsBoolean();
                if(o.has("blendedLighting")) blendedLighting=o.get("blendedLighting").getAsBoolean();
                if(o.has("robloxUsername")) robloxUsername=o.get("robloxUsername").getAsString();
                if(o.has("avatarRig")) r15="R15".equals(o.get("avatarRig").getAsString());
            } else save();
        } catch(IOException|RuntimeException e) {Roblocraft.LOGGER.warn("Could not read avatar config",e);}
    }
    public static AvatarDefinition definition() {return AvatarDefinition.CLASSIC;}
    public static void rig(boolean r15){AvatarConfig.r15=r15;save();}
    public static void saveSettings() {save();}
    public static void username(String name) {robloxUsername=name;save();}
    private static void save() {
        try {
            JsonObject o=Files.exists(PATH)?JsonParser.parseString(Files.readString(PATH)).getAsJsonObject():new JsonObject();
            o.remove("avatar");o.addProperty("faithfulNight",faithfulNight);o.addProperty("blendedLighting",blendedLighting);
            o.addProperty("robloxUsername",robloxUsername);o.addProperty("avatarRig",r15?"R15":"R6");
            Files.createDirectories(PATH.getParent());Files.writeString(PATH,new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");
        } catch(IOException|RuntimeException e) {Roblocraft.LOGGER.warn("Could not save avatar config",e);}
    }
}
