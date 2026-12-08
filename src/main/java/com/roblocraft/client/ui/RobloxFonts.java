package com.roblocraft.client.ui;

import com.roblocraft.Roblocraft;
import com.roblocraft.mixin.client.FontManagerAccess;
import com.roblocraft.mixin.client.FontSetAccess;
import com.roblocraft.mixin.client.MinecraftAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.Locale;

public final class RobloxFonts {
    private static float baked=Float.NaN;
    private static int epoch;
    public static int epoch(){return epoch;}
    private RobloxFonts(){}
    public static float density(){
        float scale=UiConfig.scale();
        return Float.isFinite(scale)&&scale>0?Math.clamp(scale,.25f,8f):1;
    }
    public static void sync(GuiGraphics g){
        float density=density();
        if(density==baked)return;
        if(g!=null)g.flush();
        rebuild(density);
    }
    public static void invalidate(){baked=Float.NaN;}
    public static int atlases(){
        var manager=((MinecraftAccess)Minecraft.getInstance()).robloxFontManager();
        if(manager==null)return 0;
        int count=0;
        for(var entry:((FontManagerAccess)manager).robloxFontSets().entrySet())if(entry.getKey().getNamespace().equals("roblocraft"))count+=((FontSetAccess)entry.getValue()).robloxTextures().size();
        return count;
    }
    private static void rebuild(float density){
        var mc=Minecraft.getInstance();
        var manager=((MinecraftAccess)mc).robloxFontManager();
        if(manager==null)return;
        long start=System.nanoTime();
        int sets=0,atlases=0;
        for(var entry:((FontManagerAccess)manager).robloxFontSets().entrySet()){
            if(!entry.getKey().getNamespace().equals("roblocraft"))continue;
            atlases+=((FontSetAccess)entry.getValue()).robloxTextures().size();
            ((FontSetAccess)entry.getValue()).robloxResetTextures();
            sets++;
        }
        float previous=baked;
        baked=density;
        epoch++;
        Roblocraft.LOGGER.info("[RoblocraftFonts] density {} -> {} sets={} atlasesReleased={} ({} KB) rebuild={}ms",previous,density,sets,atlases,atlases*64,String.format(Locale.ROOT,"%.2f",(System.nanoTime()-start)/1e6));
    }
}
