package com.roblocraft.client.ui.modern;

import com.mojang.blaze3d.font.GlyphProvider;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.SourceSansGlyphProvider;
import com.roblocraft.mixin.client.FontManagerAccess;
import com.roblocraft.mixin.client.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import java.util.*;

public final class ChatFonts {
    private ChatFonts(){}
    private static final String[] WEIGHTS={"Thin","ExtraLight","Light","Regular","Medium","SemiBold","Bold","ExtraBold","Black"};
    private static final long[] UPRIGHT={11598116985L,11598119328L,11598118107L,0,0,11598119872L,0,11598118540L,0};
    private static final long[] ITALIC={11598120684L,11598116110L,11598116400L,11598117311L,11598115824L,11598117539L,11598117769L,11598118921L,11598119154L};
    private static final int MAX_SETS=96;
    private static final Map<ResourceLocation,GlyphProvider> OPEN=new HashMap<>();
    private static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("roblocraft",path);}
    private static int index(int weight){return Math.clamp((weight+50)/100-1,0,WEIGHTS.length-1);}
    private static String italicName(int i){return i==3?"Italic":WEIGHTS[i]+"Italic";}
    private static String file(String face){return "Montserrat-"+face+".ttf";}
    public static String fileOf(String path){
        String face=path.replace("montserrat_","").replace(".ttf","");
        for(int i=0;i<WEIGHTS.length;i++){
            if(WEIGHTS[i].equalsIgnoreCase(face))return file(WEIGHTS[i]);
            if(italicName(i).equalsIgnoreCase(face))return file(italicName(i));
        }
        return file("Medium");
    }
    public static void preload(){ModernAssets.cloudFont(file("SemiBold"),UPRIGHT[5]);}
    public static ResourceLocation location(int size,int weight,boolean italic){
        int at=Math.clamp(size,1,100),i=index(weight);String face=italic?italicName(i):WEIGHTS[i];
        if(face.equals("Medium")&&at>=9&&at<=60)return id("montserrat_medium_"+at);
        ResourceLocation font=id("montserrat_"+face.toLowerCase(Locale.ROOT)+"_"+at);
        ModernAssets.cloudFont(file(face),italic?ITALIC[i]:UPRIGHT[i]);
        return ensure(font,face,at)?font:id("montserrat_medium_"+Math.clamp(at,9,60));
    }
    private static Map<ResourceLocation,FontSet> sets(){return ((FontManagerAccess)((MinecraftAccess)Minecraft.getInstance()).robloxFontManager()).robloxFontSets();}
    private static boolean ensure(ResourceLocation font,String face,int size){
        var sets=sets();if(sets.containsKey(font))return true;
        var old=OPEN.remove(font);if(old!=null)old.close();
        if(OPEN.size()>=MAX_SETS)return false;
        var mc=Minecraft.getInstance();
        try{
            float em=(size+1)*1000f/1219;
            GlyphProvider provider=com.roblocraft.client.ui.FallbackFonts.stack(SourceSansGlyphProvider.load(mc.getResourceManager(),id("montserrat_"+face.toLowerCase(Locale.ROOT)+".ttf"),em,""),mc.getResourceManager(),em,face.contains("Bold")||face.contains("Black"));
            FontSet set=new FontSet(mc.getTextureManager(),font);
            set.reload(List.of(new GlyphProvider.Conditional(provider,FontOption.Filter.ALWAYS_PASS)),Set.of());
            sets.put(font,set);OPEN.put(font,provider);
            return true;
        }catch(IOException|RuntimeException e){Roblocraft.LOGGER.warn("Could not open chat font {}",font,e);return false;}
    }
    public static boolean stale(){
        if(OPEN.isEmpty()||sets().containsKey(OPEN.keySet().iterator().next()))return false;
        OPEN.values().forEach(GlyphProvider::close);OPEN.clear();
        return true;
    }
}
