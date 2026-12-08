package com.roblocraft.client.ui.modern;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.RobloxFonts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.providers.FreeTypeUtil;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.freetype.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.*;

public final class BuilderIcons {
    private BuilderIcons(){}
    public record Glyph(ResourceLocation texture,int width,int height,int left,int top,float advance,int pixels){}
    private record Mapping(String name,boolean filled){}
    private static final class Face{final FT_Face face;final Map<String,Integer> names;final ByteBuffer memory;Face(FT_Face face,Map<String,Integer> names,ByteBuffer memory){this.face=face;this.names=names;this.memory=memory;}}
    private static final Map<String,Mapping> MIGRATION=new HashMap<>();
    private static final Map<String,Glyph> GLYPHS=new HashMap<>();
    private static final Set<String> FAILED=new HashSet<>();
    private static Face regular,filled;
    private static boolean loaded,available;
    private static final Set<String> HINTED=Set.of("grid","three-bars-horizontal");
    private static final Pattern ENTRY=Pattern.compile("\\[\"([^\"]+)\"\\]\\s*=\\s*\\{\\s*name\\s*=\\s*\"([^\"]+)\",\\s*variant\\s*=\\s*\"(\\w+)\"",Pattern.DOTALL);
    public static final double ASCENDER=1664/2048.0;

    public static boolean available(){load();return available;}
    public static void reset(){GLYPHS.clear();FAILED.clear();}
    private static synchronized void load(){
        if(loaded)return;loaded=true;
        Path root=ModernAssets.root().resolve("icons");
        try{
            Path migration=root.resolve("Migration.lua");
            if(Files.isRegularFile(migration)){Matcher m=ENTRY.matcher(Files.readString(migration));while(m.find())MIGRATION.put(m.group(1),new Mapping(m.group(2),m.group(3).equals("Filled")));}
            regular=open(root.resolve("BuilderIcons-Regular.ttf"));filled=open(root.resolve("BuilderIcons-Filled.ttf"));
            available=regular!=null&&filled!=null&&!MIGRATION.isEmpty();
        }catch(Exception e){Roblocraft.LOGGER.warn("Builder Icons unavailable",e);available=false;}
    }
    private static Face open(Path file) throws java.io.IOException{
        if(!Files.isRegularFile(file))return null;
        byte[] bytes=Files.readAllBytes(file);Map<String,Integer> names=postNames(bytes);if(names.isEmpty())return null;
        ByteBuffer memory=MemoryUtil.memAlloc(bytes.length);memory.put(bytes).flip();
        synchronized(FreeTypeUtil.LIBRARY_LOCK){
            try(MemoryStack stack=MemoryStack.stackPush()){
                PointerBuffer pointer=stack.mallocPointer(1);
                FreeTypeUtil.assertError(FreeType.FT_New_Memory_Face(FreeTypeUtil.getLibrary(),memory,0L,pointer),"Initializing icon font");
                return new Face(FT_Face.create(pointer.get()),names,memory);
            }
        }
    }
    private static Map<String,Integer> postNames(byte[] bytes){
        Map<String,Integer> out=new HashMap<>();ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        int tables=b.getShort(4)&0xFFFF;
        for(int i=0;i<tables;i++){int at=12+16*i;if(at+16>bytes.length)break;String tag=new String(bytes,at,4,StandardCharsets.ISO_8859_1);if(!tag.equals("post"))continue;
            int off=b.getInt(at+8);if(b.getInt(off)!=0x20000)return out;int count=b.getShort(off+32)&0xFFFF;int[] index=new int[count];int p=off+34;
            for(int g=0;g<count;g++){index[g]=b.getShort(p)&0xFFFF;p+=2;}
            List<String> strings=new ArrayList<>();int end=off+b.getInt(at+12);
            while(p<end&&p<bytes.length){int len=bytes[p]&0xFF;if(p+1+len>bytes.length)break;strings.add(new String(bytes,p+1,len,StandardCharsets.ISO_8859_1));p+=1+len;}
            for(int g=0;g<count;g++){int n=index[g]-258;if(n>=0&&n<strings.size())out.putIfAbsent(strings.get(n),g);}
        }
        return out;
    }
    public static boolean has(String uibloxName){load();return available&&MIGRATION.containsKey(uibloxName);}
    private static Glyph glyph(Mapping m,int size,float density){
        int pixels=Math.max(1,Math.round((size+1)*density));String key=m.name()+(m.filled()?"#f#":"#r#")+pixels;
        Glyph cached=GLYPHS.get(key);if(cached!=null)return cached;if(FAILED.contains(key))return null;
        Face face=m.filled()?filled:regular;Integer index=face.names.get(m.name());if(index==null){FAILED.add(key);return null;}
        try{
            synchronized(FreeTypeUtil.LIBRARY_LOCK){
                FreeType.FT_Set_Pixel_Sizes(face.face,pixels,pixels);
                FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face.face,index,FreeType.FT_LOAD_RENDER|(HINTED.contains(m.name())?FreeType.FT_LOAD_DEFAULT:FreeType.FT_LOAD_NO_HINTING)),"Rendering icon");
                FT_GlyphSlot slot=Objects.requireNonNull(face.face.glyph());FT_Bitmap bitmap=slot.bitmap();int w=bitmap.width(),h=bitmap.rows();
                float advance=FreeTypeUtil.x(slot.advance());
                if(w==0||h==0){Glyph empty=new Glyph(null,0,0,0,0,advance,pixels);GLYPHS.put(key,empty);return empty;}
                int pitch=bitmap.pitch();ByteBuffer source=Objects.requireNonNull(bitmap.buffer(Math.abs(pitch)*h));
                NativeImage image=new NativeImage(NativeImage.Format.RGBA,w,h,false);
                for(int y=0;y<h;y++){int row=pitch>=0?y*pitch:(h-1-y)*-pitch;for(int x=0;x<w;x++){int a=source.get(row+x)&0xFF;image.setPixelRGBA(x,y,(a<<24)|0xFFFFFF);}}
                var texture=new DynamicTexture(image);texture.setFilter(true,false);
                ResourceLocation id=ResourceLocation.fromNamespaceAndPath("roblocraft","buildericons/"+key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]","_"));
                Minecraft.getInstance().getTextureManager().register(id,texture);
                Glyph g=new Glyph(id,w,h,slot.bitmap_left(),slot.bitmap_top(),advance,pixels);GLYPHS.put(key,g);return g;
            }
        }catch(Exception e){Roblocraft.LOGGER.warn("Could not render Builder Icon {}",m.name(),e);FAILED.add(key);return null;}
    }
    public static boolean draw(GuiGraphics g,String uibloxName,float x,float y,float size,float alpha,int tint){
        if(!has(uibloxName))return false;
        return place(g,glyph(MIGRATION.get(uibloxName),Math.round(size),RobloxFonts.density()),x,y,size,alpha,tint);
    }
    public static boolean named(GuiGraphics g,String name,boolean filledFace,float x,float y,float size,float alpha,int tint){
        load();if(!available)return false;
        return place(g,glyph(new Mapping(name,filledFace),Math.round(size),RobloxFonts.density()),x,y,size,alpha,tint);
    }
    private static boolean place(GuiGraphics g,Glyph glyph,float x,float y,float size,float alpha,int tint){
        if(glyph==null)return false;
        if(glyph.texture()==null)return true;
        int em=Math.round(size)+1;float scale=em/(float)glyph.pixels(),baseline=y+Math.round(ASCENDER*em);
        float gx=Math.round((x+glyph.left()*scale)/scale)*scale,gy=Math.round((baseline-glyph.top()*scale)/scale)*scale;
        ModernDraw.image(g,glyph.texture(),gx,gy,glyph.width()*scale,glyph.height()*scale,0,0,glyph.width(),glyph.height(),glyph.width(),glyph.height(),alpha,tint);
        return true;
    }
}
