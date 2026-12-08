package com.roblocraft.client.ui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EmptyGlyph;
import net.minecraft.client.gui.font.providers.FreeTypeUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.freetype.FT_Bitmap;
import org.lwjgl.util.freetype.FT_Face;
import org.lwjgl.util.freetype.FT_GlyphSlot;
import org.lwjgl.util.freetype.FreeType;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class SourceSansGlyphProvider implements GlyphProvider {
    private static final int METRIC_FLAGS=FreeType.FT_LOAD_NO_BITMAP|FreeType.FT_LOAD_BITMAP_METRICS_ONLY|FreeType.FT_LOAD_FORCE_AUTOHINT;
    private static final int RENDER_FLAGS=FreeType.FT_LOAD_RENDER|FreeType.FT_LOAD_FORCE_AUTOHINT;
    private static final int LOAD_TARGET_LIGHT=(FreeType.FT_RENDER_MODE_LIGHT&15)<<16;
    private static final int LIGHT_METRIC_FLAGS=FreeType.FT_LOAD_NO_BITMAP|FreeType.FT_LOAD_BITMAP_METRICS_ONLY|LOAD_TARGET_LIGHT;
    private static final int LIGHT_RENDER_FLAGS=FreeType.FT_LOAD_RENDER|LOAD_TARGET_LIGHT;
    public static final int MAX_PIXELS=250;
    private static final Map<ResourceLocation,ByteBuffer> MEMORY=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,Boolean> FALLBACK=new ConcurrentHashMap<>();
    private static final Map<ResourceLocation,GposKern> KERNING=new ConcurrentHashMap<>();
    public static final char FF_LIGATURE=0xFB00,FT_LIGATURE=0xE0F7,FFT_LIGATURE=0xE0F8;
    private static final java.util.List<SourceSansGlyphProvider> OPEN=new java.util.concurrent.CopyOnWriteArrayList<>();
    private FT_Face face;
    private final ResourceLocation location;
    final int metricPixels;
    private final float em;
    private final IntSet skip=new IntArraySet();

    private static String runtimeFile(ResourceLocation location){
        String path=location.getPath();
        String fallback=FallbackFonts.fileOf(path);
        if(fallback!=null)return fallback;
        if(path.startsWith("placefont_"))return PlaceFonts.fileOf(path);
        if(path.startsWith("montserrat_"))return com.roblocraft.client.ui.modern.ChatFonts.fileOf(path);
        if(path.startsWith("sourcepro_"))return "SourceSansPro-"+(path.contains("_bold")?"Bold":path.contains("_semibold")?"Semibold":path.contains("_light")?"Light":"Regular")+".ttf";
        if(!path.startsWith("buildersans_"))return null;
        return "BuilderSans-"+(path.contains("_bold")?"Bold":path.contains("_medium")?"Medium":"Regular")+".otf";
    }
    private static ByteBuffer read(ResourceManager resources,ResourceLocation location) throws IOException{
        String file=runtimeFile(location);
        if(file!=null){
            byte[] bytes=com.roblocraft.client.ui.modern.ModernAssets.fontBytes(file);
            if(bytes!=null){ByteBuffer buffer=MemoryUtil.memAlloc(bytes.length);buffer.put(bytes).flip();FALLBACK.put(location,false);rememberKerning(location,bytes);return buffer;}
            FALLBACK.put(location,true);
            location=ResourceLocation.fromNamespaceAndPath("roblocraft","sourcesans_"+(file.contains("Light")?"light":file.contains("Bold")?"bold":file.contains("Regular")?"regular":"semibold")+".ttf");
        }
        ByteBuffer read;
        try(var in=resources.open(location.withPrefix("font/"))){read=TextureUtil.readResource(in);}
        read.flip();
        return read;
    }
    private static FT_Face face(ByteBuffer memory){
        synchronized(FreeTypeUtil.LIBRARY_LOCK){
            try(MemoryStack stack=MemoryStack.stackPush()){
                PointerBuffer pointer=stack.mallocPointer(1);
                FreeTypeUtil.assertError(FreeType.FT_New_Memory_Face(FreeTypeUtil.getLibrary(),memory,0L,pointer),"Initializing font face");
                FT_Face face=FT_Face.create(pointer.get());
                FreeTypeUtil.assertError(FreeType.FT_Select_Charmap(face,FreeType.FT_ENCODING_UNICODE),"Find unicode charmap");
                return face;
            }
        }
    }
    private static void rememberKerning(ResourceLocation location,byte[] bytes){
        GposKern kerning=GposKern.read(bytes);
        if(kerning!=null)KERNING.put(location,kerning);
    }
    private static final Map<ResourceLocation,FT_Face> COVERAGE=new ConcurrentHashMap<>();
    private static final java.util.Set<BakedGlyph> COLORED=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    public static boolean colored(BakedGlyph glyph){return glyph!=null&&COLORED.contains(glyph);}
    static boolean covers(ResourceLocation location,int codePoint){return charIndex(location,codePoint)!=0;}
    private static FT_Face coverage(ResourceLocation location){
        FT_Face face=COVERAGE.get(location);
        if(face!=null)return face;
        String file=runtimeFile(location);
        byte[] bytes=file==null?null:com.roblocraft.client.ui.modern.ModernAssets.fontBytes(file);
        if(bytes==null)return null;
        ByteBuffer memory=MEMORY.computeIfAbsent(location,l->{ByteBuffer buffer=MemoryUtil.memAlloc(bytes.length);buffer.put(bytes).flip();FALLBACK.put(l,false);rememberKerning(l,bytes);return buffer;});
        return COVERAGE.computeIfAbsent(location,l->face(memory));
    }
    static int charIndex(ResourceLocation location,int codePoint){
        FT_Face face=coverage(location);
        if(face==null)return 0;
        synchronized(FreeTypeUtil.LIBRARY_LOCK){return FreeType.FT_Get_Char_Index(face,codePoint);}
    }
    static float lineHeight(ResourceLocation location){
        if(coverage(location)==null)return 0;
        ByteBuffer memory=MEMORY.get(location);
        return memory==null?0:hhea(memory);
    }
    float lineHeight(){
        ByteBuffer memory=MEMORY.get(location);
        return memory==null?0:hhea(memory);
    }
    private static float hhea(ByteBuffer memory){
        ByteBuffer font=memory.duplicate().order(java.nio.ByteOrder.BIG_ENDIAN);
        int tables=font.getShort(4)&0xFFFF,head=-1,hhea=-1;
        for(int i=0;i<tables;i++){
            int rec=12+i*16,tag=font.getInt(rec);
            if(tag==0x68656164)head=font.getInt(rec+8);
            else if(tag==0x68686561)hhea=font.getInt(rec+8);
        }
        if(head<0||hhea<0)return 0;
        int upem=font.getShort(head+18)&0xFFFF;
        return upem==0?0:(font.getShort(hhea+4)-font.getShort(hhea+6)+font.getShort(hhea+8))/(float)upem;
    }
    GlyphInfo glyphAt(int index){
        FT_Face face=open();
        if(index<=0||index>=face.num_glyphs())return null;
        return exact()?exact(face,index):null;
    }
    private boolean exact(){return runtimeFile(location)!=null&&Boolean.FALSE.equals(FALLBACK.get(location));}
    public static GlyphProvider load(ResourceManager resources,ResourceLocation location,float size,String skip) throws IOException{
        ByteBuffer memory=MEMORY.get(location);
        if(memory==null){
            ByteBuffer read=read(resources,location);
            memory=MEMORY.computeIfAbsent(location,l->read);
            if(memory!=read)MemoryUtil.memFree(read);
        }
        var provider=new SourceSansGlyphProvider(face(memory),location,size,skip);
        OPEN.add(provider);
        return provider;
    }
    public static void builderSansArrived(){
        boolean changed=false;
        for(var location:new java.util.ArrayList<>(MEMORY.keySet())){
            String file=runtimeFile(location);
            if(file==null||!Boolean.TRUE.equals(FALLBACK.get(location)))continue;
            byte[] bytes=com.roblocraft.client.ui.modern.ModernAssets.fontBytes(file);if(bytes==null)continue;
            ByteBuffer buffer=MemoryUtil.memAlloc(bytes.length);buffer.put(bytes).flip();
            MEMORY.put(location,buffer);FALLBACK.put(location,false);rememberKerning(location,bytes);
            for(var provider:OPEN)if(provider.location.equals(location)&&provider.face!=null){
                FT_Face next=face(buffer);
                synchronized(FreeTypeUtil.LIBRARY_LOCK){FT_Face old=provider.face;provider.face=next;FreeType.FT_Set_Pixel_Sizes(next,provider.metricPixels,provider.metricPixels);FreeTypeUtil.checkError(FreeType.FT_Done_Face(old),"Deleting face");}
                changed=true;
            }
        }
        if(changed)RobloxFonts.invalidate();
    }

    private SourceSansGlyphProvider(FT_Face face,ResourceLocation location,float size,String skip){
        this.face=face;this.location=location;this.em=size;
        metricPixels=Math.max(1,Math.round(size));
        skip.codePoints().forEach(this.skip::add);
        FreeType.FT_Set_Pixel_Sizes(face,metricPixels,metricPixels);
    }

    private FT_Face open(){
        if(face==null)throw new IllegalStateException("Provider already closed");
        return face;
    }

    @Override public GlyphInfo getGlyph(int codePoint){
        if(skip.contains(codePoint))return null;
        FT_Face face=open();
        int index=FreeType.FT_Get_Char_Index(face,codePoint);
        if(index==0&&exact())index=codePoint==FF_LIGATURE?FreeType.FT_Get_Name_Index(face,"f_f"):codePoint==FT_LIGATURE?FreeType.FT_Get_Name_Index(face,"f_t"):codePoint==FFT_LIGATURE?FreeType.FT_Get_Name_Index(face,"f_f_t"):0;
        if(index==0)return null;
        if(exact())return exact(face,index);
        FreeType.FT_Set_Pixel_Sizes(face,metricPixels,metricPixels);
        FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face,index,METRIC_FLAGS),"Loading glyph");
        FT_GlyphSlot slot=Objects.requireNonNull(face.glyph(),"Glyph not initialized");
        float advance=FreeTypeUtil.x(slot.advance());
        FT_Bitmap bitmap=slot.bitmap();
        if(bitmap.width()>0&&bitmap.rows()>0)return new Glyph(advance,index);
        return new Space(advance,index);
    }

    public interface Sized extends GlyphInfo{
        float advanceAt(float density);
    }

    public interface Shaped extends GlyphInfo{
        float stepTo(Shaped next,float density);
    }

    private GlyphInfo exact(FT_Face face,int index){
        FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face,index,FreeType.FT_LOAD_NO_SCALE),"Loading glyph");
        FT_GlyphSlot slot=Objects.requireNonNull(face.glyph(),"Glyph not initialized");
        boolean color=FallbackFonts.color(location);
        return new ExactGlyph(index,slot.metrics().horiAdvance(),color||slot.outline().n_points()>0,face.units_per_EM(),color);
    }

    private final class ExactGlyph implements Shaped{
        private final int index,upem;
        private final long units;
        private final boolean ink,color;
        private float cachedDensity=Float.NaN,cached;
        ExactGlyph(int index,long units,boolean ink,int upem,boolean color){this.index=index;this.units=units;this.ink=ink;this.upem=upem;this.color=color;}
        private float step(int kern,float density){
            double scale=em*density*64d/upem;
            return (float)(Math.floor((Math.floor(units*scale+.5)+kern*scale)/64+.5)/density);
        }
        @Override public float getAdvance(){
            float density=RobloxFonts.density();
            if(density!=cachedDensity){cached=step(0,density);cachedDensity=density;}
            return cached;
        }
        @Override public float stepTo(Shaped next,float density){
            GposKern kerning=KERNING.get(location);
            int kern=kerning!=null&&next instanceof ExactGlyph other&&other.provider()==provider()?kerning.kern(index,other.index):0;
            return step(kern,density);
        }
        private SourceSansGlyphProvider provider(){return SourceSansGlyphProvider.this;}
        @Override public BakedGlyph bake(Function<SheetGlyphInfo,BakedGlyph> stitcher){
            if(!ink)return EmptyGlyph.INSTANCE;
            float density=Math.min(RobloxFonts.density(),MAX_PIXELS/em);
            FT_Face face=open();
            FreeTypeUtil.assertError(FreeType.FT_Set_Char_Size(face,0,Math.round(em*density*64),72,72),"Sizing glyph");
            int hinting=location.getPath().startsWith("montserrat_")||location.getPath().startsWith("placefont_montserrat")?FreeType.FT_LOAD_FORCE_AUTOHINT:FreeType.FT_LOAD_DEFAULT;
            FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face,index,FreeType.FT_LOAD_RENDER|FreeType.FT_LOAD_NO_BITMAP|hinting|(color?FreeType.FT_LOAD_COLOR:0)),"Rendering glyph");
            return rendered(stitcher,face,density);
        }
    }

    private BakedGlyph rendered(Function<SheetGlyphInfo,BakedGlyph> stitcher,FT_Face face,float density){
        FT_GlyphSlot slot=Objects.requireNonNull(face.glyph(),"Glyph not initialized");
        FT_Bitmap bitmap=slot.bitmap();
        int w=bitmap.width(),h=bitmap.rows();
        if(w==0||h==0)return EmptyGlyph.INSTANCE;
        int pitch=bitmap.pitch();
        if(bitmap.pixel_mode()==FreeType.FT_PIXEL_MODE_BGRA){
            ByteBuffer source=Objects.requireNonNull(bitmap.buffer(Math.abs(pitch)*h),"Glyph has no bitmap");
            NativeImage image=new NativeImage(NativeImage.Format.RGBA,w,h,false);
            for(int y=0;y<h;y++){
                int row=pitch>=0?y*pitch:(h-1-y)*-pitch;
                for(int x=0;x<w;x++){
                    int at=row+x*4,b=source.get(at)&255,g=source.get(at+1)&255,r=source.get(at+2)&255,a=source.get(at+3)&255;
                    if(a>0&&a<255){r=Math.min(255,r*255/a);g=Math.min(255,g*255/a);b=Math.min(255,b*255/a);}
                    image.setPixelRGBA(x,y,a<<24|b<<16|g<<8|r);
                }
            }
            BakedGlyph baked=stitcher.apply(new Sheet(image,w,h,density,slot.bitmap_left(),slot.bitmap_top(),true,false,true));
            synchronized(COLORED){COLORED.add(baked);}
            return baked;
        }
        if(bitmap.pixel_mode()!=FreeType.FT_PIXEL_MODE_GRAY)throw new IllegalStateException("Rendered glyph was not 8-bit grayscale");
        ByteBuffer source=Objects.requireNonNull(bitmap.buffer(Math.abs(pitch)*h),"Glyph has no bitmap");
        NativeImage image=new NativeImage(NativeImage.Format.LUMINANCE,w,h,false);
        for(int y=0;y<h;y++){
            int row=pitch>=0?y*pitch:(h-1-y)*-pitch;
            for(int x=0;x<w;x++)image.setPixelLuminance(x,y,source.get(row+x));
        }
        return stitcher.apply(new Sheet(image,w,h,density,slot.bitmap_left(),slot.bitmap_top(),true,true,false));
    }

    private int pixelsFor(float density){return Math.min(MAX_PIXELS,Math.max(1,Math.round(metricPixels*density)));}

    private float effective(float density){
        int pixels=pixelsFor(density);
        return pixels==MAX_PIXELS?pixels/(float)metricPixels:density;
    }

    private float measure(int index,float density){
        int pixels=pixelsFor(density);
        FT_Face face=open();
        FreeType.FT_Set_Pixel_Sizes(face,pixels,pixels);
        boolean low=pixels<metricPixels;
        FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face,index,low?LIGHT_METRIC_FLAGS:METRIC_FLAGS),"Measuring glyph");
        FT_GlyphSlot slot=Objects.requireNonNull(face.glyph(),"Glyph not initialized");
        float advance=low?slot.linearHoriAdvance()/65536f:FreeTypeUtil.x(slot.advance());
        return advance/effective(density);
    }

    private final class Space implements GlyphInfo.SpaceGlyphInfo,Sized{
        private final float advance;
        private final int index;
        private float cachedDensity=Float.NaN,cached;
        Space(float advance,int index){this.advance=advance;this.index=index;}
        @Override public float getAdvance(){return advance;}
        @Override public float advanceAt(float density){
            int pixels=pixelsFor(density);
            if(pixels==metricPixels)return advance;
            if(density!=cachedDensity){cached=measure(index,density);cachedDensity=density;}
            return cached;
        }
    }

    @Override public void close(){
        OPEN.remove(this);
        if(face!=null){
            synchronized(FreeTypeUtil.LIBRARY_LOCK){FreeTypeUtil.checkError(FreeType.FT_Done_Face(face),"Deleting face");}
            face=null;
        }
    }

    @Override public IntSet getSupportedGlyphs(){
        FT_Face face=open();
        IntSet set=new IntOpenHashSet();
        try(MemoryStack stack=MemoryStack.stackPush()){
            IntBuffer index=stack.mallocInt(1);
            for(long c=FreeType.FT_Get_First_Char(face,index);index.get(0)!=0;c=FreeType.FT_Get_Next_Char(face,c,index))set.add((int)c);
        }
        set.removeAll(skip);
        return set;
    }

    private final class Glyph implements Sized{
        private final float advance;
        private final int index;
        private float cachedDensity=Float.NaN,cached;
        Glyph(float advance,int index){this.advance=advance;this.index=index;}
        @Override public float getAdvance(){return advance;}
        @Override public float advanceAt(float density){
            int pixels=pixelsFor(density);
            if(pixels==metricPixels)return advance;
            if(density!=cachedDensity){cached=measure(index,density);cachedDensity=density;}
            return cached;
        }
        @Override public BakedGlyph bake(Function<SheetGlyphInfo,BakedGlyph> stitcher){
            float density=effective(RobloxFonts.density());
            int pixels=pixelsFor(density);
            FT_Face face=open();
            boolean low=pixels<metricPixels;
            FreeType.FT_Set_Pixel_Sizes(face,pixels,pixels);
            FreeTypeUtil.assertError(FreeType.FT_Load_Glyph(face,index,low?LIGHT_RENDER_FLAGS:RENDER_FLAGS),"Rendering glyph");
            FT_GlyphSlot slot=Objects.requireNonNull(face.glyph(),"Glyph not initialized");
            FT_Bitmap bitmap=slot.bitmap();
            int w=bitmap.width(),h=bitmap.rows();
            if(w==0||h==0)return EmptyGlyph.INSTANCE;
            if(bitmap.pixel_mode()!=FreeType.FT_PIXEL_MODE_GRAY)throw new IllegalStateException("Rendered glyph was not 8-bit grayscale");
            int pitch=bitmap.pitch();
            ByteBuffer source=Objects.requireNonNull(bitmap.buffer(Math.abs(pitch)*h),"Glyph has no bitmap");
            NativeImage image=new NativeImage(NativeImage.Format.LUMINANCE,w,h,false);
            for(int y=0;y<h;y++){
                int row=pitch>=0?y*pitch:(h-1-y)*-pitch;
                for(int x=0;x<w;x++)image.setPixelLuminance(x,y,source.get(row+x));
            }
            return stitcher.apply(new Sheet(image,w,h,density,slot.bitmap_left(),slot.bitmap_top(),!low,false,false));
        }
    }

    public record Sheet(NativeImage image,int width,int height,float density,int left,int top,boolean snapX,boolean exact,boolean colored) implements SheetGlyphInfo{
        @Override public int getPixelWidth(){return width;}
        @Override public int getPixelHeight(){return height;}
        @Override public float getOversample(){return density;}
        @Override public float getBearingLeft(){return left/density;}
        @Override public float getBearingTop(){return top/density;}
        @Override public boolean isColored(){return colored;}
        @Override public void upload(int x,int y){image.upload(0,x,y,0,0,width,height,true,false,false,true);}
    }
}
