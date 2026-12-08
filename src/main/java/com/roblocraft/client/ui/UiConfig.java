package com.roblocraft.client.ui;

import com.google.gson.*;
import com.roblocraft.Roblocraft;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.nio.file.*;

public final class UiConfig {
    public enum Style{MINECRAFT,ROBLOX_2016,ROBLOX_2026;
        public String key(){return this==MINECRAFT?"minecraft":this==ROBLOX_2026?"roblox2026":"roblox";}
        public static Style parse(String key){return key==null?ROBLOX_2016:switch(key){case "minecraft"->MINECRAFT;case "roblox2026","2026"->ROBLOX_2026;default->ROBLOX_2016;};}
    }
    public static double uiScale=1,backgroundTransparency=1;
    public static int framerateCap=0,shopBadgeViews=0;
    public static boolean mobOof=true,shiftLockEnabled=false,followCamera=false,graphicsAutomatic=true,softParticles=false,avatarContextMenu=true,trackpadCamera=true,robloxUi=true,runLocalScripts=true,reduceMotion=false,peopleNames=true;
    public static Style uiStyle=Style.ROBLOX_2016;
    private static JsonObject worldStyles=new JsonObject();
    public static int graphicsQuality=5,cameraMode=0,movementMode=0;
    private static Path path(){return FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json");}
    private static JsonObject read() throws java.io.IOException{return Files.exists(path())?JsonParser.parseString(Files.readString(path())).getAsJsonObject():new JsonObject();}
    static int currentQuality(){var mc=net.minecraft.client.Minecraft.getInstance();if(mc==null||mc.options==null)return 5;return Math.clamp(Math.round((mc.options.renderDistance().get()-2)/2f),1,10);}
    public static void setStyle(Style style){uiStyle=style;robloxUi=style!=Style.MINECRAFT;}
    public static Style worldStyle(String world){return world!=null&&worldStyles.has(world)?Style.parse(worldStyles.get(world).getAsString()):null;}
    public static void setWorldStyle(String world,Style style){if(world==null)return;worldStyles.addProperty(world,style.key());save();}
    public static void load(){try{var o=read();if(o.has("uiScale")){double value=o.get("uiScale").getAsDouble();uiScale=Double.isFinite(value)?Math.clamp(value,.5,3):1;}if(o.has("mobOof"))mobOof=o.get("mobOof").getAsBoolean();if(o.has("shiftLockEnabled"))shiftLockEnabled=o.get("shiftLockEnabled").getAsBoolean();if(o.has("cameraMode"))cameraMode=Math.clamp(o.get("cameraMode").getAsInt(),0,2);else if(o.has("followCamera"))cameraMode=o.get("followCamera").getAsBoolean()?1:0;followCamera=cameraMode==1;if(o.has("movementMode"))movementMode=Math.clamp(o.get("movementMode").getAsInt(),0,1);if(o.has("graphicsAutomatic"))graphicsAutomatic=o.get("graphicsAutomatic").getAsBoolean();if(o.has("graphicsQuality"))graphicsQuality=Math.clamp(o.get("graphicsQuality").getAsInt(),1,10);else graphicsQuality=currentQuality();if(o.has("softParticles"))softParticles=o.get("softParticles").getAsBoolean();if(o.has("avatarContextMenu"))avatarContextMenu=o.get("avatarContextMenu").getAsBoolean();if(o.has("trackpadCamera"))trackpadCamera=o.get("trackpadCamera").getAsBoolean();if(o.has("runLocalScripts"))runLocalScripts=o.get("runLocalScripts").getAsBoolean();if(o.has("backgroundTransparency"))backgroundTransparency=Math.clamp(o.get("backgroundTransparency").getAsDouble(),0,1);if(o.has("reduceMotion"))reduceMotion=o.get("reduceMotion").getAsBoolean();if(o.has("peopleNames"))peopleNames=o.get("peopleNames").getAsBoolean();if(o.has("framerateCap"))framerateCap=Math.max(0,o.get("framerateCap").getAsInt());if(o.has("shopBadgeViews"))shopBadgeViews=Math.max(0,o.get("shopBadgeViews").getAsInt());if(o.has("uiStyle"))setStyle(Style.parse(o.get("uiStyle").getAsString()));if(o.has("worldStyles")&&o.get("worldStyles").isJsonObject())worldStyles=o.getAsJsonObject("worldStyles");if(Boolean.getBoolean("roblocraft.autotest")&&!Boolean.getBoolean("roblocraft.autotest.modern"))setStyle(Style.ROBLOX_2016);save();}catch(Exception e){Roblocraft.LOGGER.warn("Could not load UI configuration",e);}}
    public static void save(){try{var o=read();o.addProperty("uiScale",uiScale);o.addProperty("mobOof",mobOof);o.addProperty("shiftLockEnabled",shiftLockEnabled);o.addProperty("followCamera",followCamera);o.addProperty("cameraMode",cameraMode);o.addProperty("movementMode",movementMode);o.addProperty("graphicsAutomatic",graphicsAutomatic);o.addProperty("graphicsQuality",graphicsQuality);o.addProperty("softParticles",softParticles);o.addProperty("avatarContextMenu",avatarContextMenu);o.addProperty("trackpadCamera",trackpadCamera);o.addProperty("runLocalScripts",runLocalScripts);o.addProperty("backgroundTransparency",backgroundTransparency);o.addProperty("reduceMotion",reduceMotion);o.addProperty("peopleNames",peopleNames);o.addProperty("framerateCap",framerateCap);o.addProperty("shopBadgeViews",shopBadgeViews);o.addProperty("uiStyle",(UiStyle.sessionWorld()!=null?UiStyle.sessionBase():uiStyle).key());o.add("worldStyles",worldStyles);Files.writeString(path(),new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");}catch(Exception e){Roblocraft.LOGGER.warn("Could not save UI configuration",e);}}
    public static final double REFERENCE_GUI_SCALE=4;
    private static final boolean FIXED_GEOMETRY=Boolean.getBoolean("roblocraft.autotest")&&!Boolean.getBoolean("roblocraft.autotest.realDensity");
    public static float scale(){return (float)(FIXED_GEOMETRY?uiScale:uiScale*Minecraft.getInstance().getWindow().getGuiScale()/REFERENCE_GUI_SCALE);}
}
