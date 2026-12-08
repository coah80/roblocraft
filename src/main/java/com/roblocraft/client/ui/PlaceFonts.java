package com.roblocraft.client.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphProvider;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.modern.ModernAssets;
import com.roblocraft.luau.env.types.RbxFont;
import com.roblocraft.mixin.client.FontManagerAccess;
import com.roblocraft.mixin.client.MinecraftAccess;
import com.roblocraft.ui.TextLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PlaceFonts {
    private PlaceFonts(){}
    private static final int MAX_SETS=256;
    private static final String FAMILY_ROOT="rbxasset://fonts/families/",FACE_ROOT="rbxasset://fonts/";
    private static final Pattern FAMILY_NAME=Pattern.compile("[A-Za-z0-9_-]+\\.json"),FACE_NAME=Pattern.compile("[A-Za-z0-9_.-]+"),ASSET=Pattern.compile("^(?:rbxassetid://|.*[?&]id=)(\\d+)");
    private static final Map<String,List<Face>> FAMILIES=new ConcurrentHashMap<>();
    private static final Map<String,Face> FACES=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,GlyphProvider> OPEN=new HashMap<>();

    private static final class Face{
        final String slug,tag,file;
        final long asset;
        final int weight;
        final boolean italic;
        int upem,ascent,descent;
        boolean bad;
        Face(String file,long asset,int weight,boolean italic){
            this.file=file;this.asset=asset;this.weight=weight;this.italic=italic;
            slug=file.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","_");
            tag="@"+slug;
        }
    }

    private static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("roblocraft",path);}
    private static long assetId(String url){Matcher m=ASSET.matcher(url);return m.find()?Long.parseLong(m.group(1)):0;}

    private static String familyFile(String family){
        if(family.startsWith(FAMILY_ROOT)){
            String name=family.substring(FAMILY_ROOT.length());
            if(!FAMILY_NAME.matcher(name).matches())return null;
            return "families/"+(name.startsWith("Gotham")?"Montserrat.json":name.equals("Arial.json")?"Arimo.json":name);
        }
        long id=assetId(family);
        return id>0?"families/id-"+id+".json":null;
    }

    private static List<Face> family(String family){
        List<Face> known=FAMILIES.get(family);
        if(known!=null)return known;
        List<Face> faces=List.of();
        String file=familyFile(family);
        if(file!=null){
            byte[] json=ModernAssets.fontBytes(file);
            if(json!=null)faces=parse(json);
            else if(assetId(family)>0)ModernAssets.cloudFont(file,assetId(family));
        }
        FAMILIES.put(family,faces);
        return faces;
    }

    private static List<Face> parse(byte[] json){
        List<Face> out=new ArrayList<>();
        try{
            String text=new String(json,StandardCharsets.UTF_8);
            if(text.startsWith("﻿"))text=text.substring(1);
            for(var entry:JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("faces")){
                JsonObject o=entry.getAsJsonObject();
                String at=o.get("assetId").getAsString();
                long asset=assetId(at);
                String file=asset>0?"cloud-"+asset+".ttf":at.startsWith(FACE_ROOT)?at.substring(FACE_ROOT.length()):"";
                if(!FACE_NAME.matcher(file).matches())continue;
                Face face=FACES.computeIfAbsent(new Face(file,asset,0,false).slug,k->new Face(file,asset,o.get("weight").getAsInt(),"italic".equalsIgnoreCase(o.get("style").getAsString())));
                out.add(face);
            }
        }catch(RuntimeException e){Roblocraft.LOGGER.warn("Could not read a Roblox font family",e);}
        return List.copyOf(out);
    }

    private static Face face(RbxFont f){
        if(f==null||f.family==null)return null;
        int weight=f.weight==null?400:f.weight.value;
        boolean italic=f.style!=null&&f.style.value==1;
        Face best=null;
        int bestScore=Integer.MAX_VALUE;
        for(Face c:family(f.family)){
            int score=(c.italic==italic?0:100000)+Math.abs(c.weight-weight);
            if(score<bestScore){best=c;bestScore=score;}
        }
        return best;
    }

    public static String tag(RbxFont f){Face face=face(f);return face==null?null:face.tag;}
    public static boolean realItalic(RbxFont f){Face face=face(f);return face!=null&&face.italic;}
    public static boolean isTag(String weight){return weight.startsWith("@");}
    public static void reset(){FAMILIES.values().removeIf(List::isEmpty);}

    public static String fileOf(String path){
        String slug=path.substring("placefont_".length());
        if(slug.endsWith(".ttf"))slug=slug.substring(0,slug.length()-4);
        Face face=FACES.get(slug);
        return face==null?"":face.file;
    }

    private static boolean load(Face face){
        if(face.upem>0)return true;
        if(face.bad)return false;
        byte[] bytes=ModernAssets.fontBytes(face.file);
        if(bytes==null){
            if(face.asset>0)ModernAssets.cloudFont(face.file,face.asset);
            return false;
        }
        int[] m=metrics(bytes);
        if(m==null||m[0]<=0||m[1]-m[2]<=0){
            face.bad=true;
            Roblocraft.LOGGER.warn("Roblox font {} has no usable metrics",face.file);
            return false;
        }
        face.upem=m[0];face.ascent=m[1];face.descent=m[2];
        return true;
    }

    private static int[] metrics(byte[] bytes){
        try{
            ByteBuffer b=ByteBuffer.wrap(bytes);
            int tables=b.getShort(4)&0xFFFF,upem=0,ascent=0,descent=0;
            for(int i=0;i<tables;i++){
                int at=12+i*16,offset=b.getInt(at+8);
                String name=new String(bytes,at,4,StandardCharsets.ISO_8859_1);
                if(name.equals("head"))upem=b.getShort(offset+18)&0xFFFF;
                if(name.equals("hhea")){ascent=b.getShort(offset+4);descent=b.getShort(offset+6)-Math.max(0,(int)b.getShort(offset+8));}
            }
            return new int[]{upem,ascent,descent};
        }catch(RuntimeException e){return null;}
    }

    public static ResourceLocation location(String tag,int size){
        int at=Math.clamp(size,1,200);
        String slug=tag.substring(1);
        Face face=FACES.get(slug);
        if(face!=null&&load(face)){
            ResourceLocation font=id("placefont_"+slug+"_"+at);
            if(ensure(font,face,at))return font;
        }
        return UiDraw.sourceFont(Math.min(at,100),"regular");
    }

    public static int baselineShift(String tag,int px){
        Face face=FACES.get(tag.substring(1));
        if(face==null||face.upem<=0)return 0;
        return Math.round((float)face.ascent*(px+1)/(face.ascent-face.descent))-TextLayout.ascender(px);
    }

    public static String ligatures(String text,String tag){
        if(text.indexOf('f')<0)return text;
        boolean montserrat=tag.startsWith("@montserrat"),builder=tag.startsWith("@buildersans");
        if(!montserrat&&!builder)return text;
        StringBuilder out=new StringBuilder(text.length());
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i),n=i+1<text.length()?text.charAt(i+1):0;
            if(c=='f'&&n=='f'&&builder){out.append('ﬀ');i++;}
            else if(c=='f'&&n=='i'){out.append('ﬁ');i++;}
            else if(c=='f'&&n=='l'){out.append('ﬂ');i++;}
            else out.append(c);
        }
        return out.toString();
    }

    private static Map<ResourceLocation,FontSet> sets(){return ((FontManagerAccess)((MinecraftAccess)Minecraft.getInstance()).robloxFontManager()).robloxFontSets();}

    private static boolean ensure(ResourceLocation font,Face face,int size){
        var sets=sets();
        if(sets.containsKey(font))return true;
        var old=OPEN.remove(font);
        if(old!=null)old.close();
        if(OPEN.size()>=MAX_SETS)return false;
        var mc=Minecraft.getInstance();
        try{
            float em=(size+1)*face.upem/(float)(face.ascent-face.descent);
            GlyphProvider provider=FallbackFonts.stack(SourceSansGlyphProvider.load(mc.getResourceManager(),id("placefont_"+face.slug+".ttf"),em,""),mc.getResourceManager(),em,face.weight>=600);
            FontSet set=new FontSet(mc.getTextureManager(),font);
            set.reload(List.of(new GlyphProvider.Conditional(provider,FontOption.Filter.ALWAYS_PASS)),Set.of());
            sets.put(font,set);
            OPEN.put(font,provider);
            return true;
        }catch(IOException|RuntimeException e){
            Roblocraft.LOGGER.warn("Could not open Roblox font {}",font,e);
            return false;
        }
    }

    public static boolean stale(){
        if(OPEN.isEmpty()||sets().containsKey(OPEN.keySet().iterator().next()))return false;
        OPEN.values().forEach(GlyphProvider::close);
        OPEN.clear();
        return true;
    }
}
