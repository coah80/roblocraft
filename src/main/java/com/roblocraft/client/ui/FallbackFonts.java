package com.roblocraft.client.ui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.modern.ModernAssets;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.Locale;

public final class FallbackFonts {
    public static final long CJK_ASSET=123924484074402L;
    public static final String CJK_FILE="NotoSansCJK-Fallback.otf";
    private static final String[] CHAIN={"Arimo-Regular.ttf","TwemojiMozilla.ttf","RobloxEmoji.ttf","NotoSansThaiUI-Regular.ttf","NotoSansSinhalaUI-Regular.ttf","NotoSansMyanmarUI-Regular.ttf","NotoSansKhmerUI-Regular.ttf","NotoSansGeorgian-Regular.ttf","NotoSansDevanagariUI-Regular.ttf","NotoSansBengaliUI-Regular.ttf","NotoNaskhArabicUI-Regular.ttf",CJK_FILE};
    private static final String BOLD_ARIMO="Arimo-Bold.ttf";
    private static final String PREFIX="fallback_";
    private FallbackFonts(){}

    private static ResourceLocation location(String file){return ResourceLocation.fromNamespaceAndPath("roblocraft",PREFIX+file.toLowerCase(Locale.ROOT));}

    static String fileOf(String path){
        if(!path.startsWith(PREFIX))return null;
        String name=path.substring(PREFIX.length());
        if(name.equalsIgnoreCase(BOLD_ARIMO))return BOLD_ARIMO;
        for(String file:CHAIN)if(file.equalsIgnoreCase(name))return file;
        return null;
    }

    static boolean color(ResourceLocation location){
        String file=fileOf(location.getPath());
        return "TwemojiMozilla.ttf".equals(file)||"RobloxEmoji.ttf".equals(file);
    }

    private static final GlyphInfo.SpaceGlyphInfo ZERO=()->0f;
    private static final int[] EMOJI_BMP={0x231A,0x231B,0x23E9,0x23EA,0x23EB,0x23EC,0x23F0,0x23F3,0x25FD,0x25FE,0x2614,0x2615,0x2648,0x2649,0x264A,0x264B,0x264C,0x264D,0x264E,0x264F,0x2650,0x2651,0x2652,0x2653,0x267F,0x2693,0x26A1,0x26AA,0x26AB,0x26BD,0x26BE,0x26C4,0x26C5,0x26CE,0x26D4,0x26EA,0x26F2,0x26F3,0x26F5,0x26FA,0x26FD,0x2705,0x270A,0x270B,0x2728,0x274C,0x274E,0x2753,0x2754,0x2755,0x2757,0x2795,0x2796,0x2797,0x27B0,0x27BF,0x2B1B,0x2B1C,0x2B50,0x2B55};

    static boolean invisible(int codePoint){
        return codePoint>=0xFE00&&codePoint<=0xFE0F||codePoint>=0xE0100&&codePoint<=0xE01EF||codePoint>=0x200B&&codePoint<=0x200D||codePoint==0x2060||codePoint>=0x1F3FB&&codePoint<=0x1F3FF||codePoint>=0xE0020&&codePoint<=0xE007F;
    }

    static boolean emojiPresentation(int codePoint){
        if(codePoint>=0x1F000)return codePoint<0x1FB00&&!(codePoint>=0x1F100&&codePoint<=0x1F1E5);
        return java.util.Arrays.binarySearch(EMOJI_BMP,codePoint)>=0;
    }

    public static GlyphProvider stack(GlyphProvider primary,ResourceManager resources,float em,boolean bold){return new Stack(primary,resources,em,bold);}

    public static boolean bold(String path){return path.contains("_bold")||path.contains("_black")||path.contains("_extrabold");}

    private static final class Stack implements GlyphProvider{
        private final GlyphProvider primary;
        private final ResourceManager resources;
        private final float em;
        private final ResourceLocation[] chain=new ResourceLocation[CHAIN.length];
        private final GlyphProvider[] opened=new GlyphProvider[CHAIN.length];
        private final boolean[] failed=new boolean[CHAIN.length];

        Stack(GlyphProvider primary,ResourceManager resources,float em,boolean bold){
            this.primary=primary;this.resources=resources;this.em=em;
            for(int i=0;i<CHAIN.length;i++)chain[i]=location(i==0&&bold?BOLD_ARIMO:CHAIN[i]);
        }

        @Override public GlyphInfo getGlyph(int codePoint){
            GlyphInfo glyph=primary.getGlyph(codePoint);
            if(glyph!=null)return glyph;
            if(invisible(codePoint))return ZERO;
            if(codePoint>=EmojiSequences.GLYPH_BASE)return sequence(EmojiSequences.FILE,codePoint-EmojiSequences.GLYPH_BASE);
            int shaped=ComplexScripts.glyphSlot(codePoint);
            if(shaped>=0)return sequence(ComplexScripts.FILES[shaped],ComplexScripts.glyphIndex(codePoint));
            boolean emoji=emojiPresentation(codePoint);
            glyph=search(codePoint,emoji);
            return glyph!=null||emoji?glyph:search(codePoint,true);
        }

        private GlyphInfo search(int codePoint,boolean emoji){
            GlyphInfo glyph;
            for(int i=0;i<chain.length;i++){
                if(failed[i]||!emoji&&color(chain[i]))continue;
                if(!SourceSansGlyphProvider.covers(chain[i],codePoint)){
                    if(CJK_FILE.equals(CHAIN[i])&&!Character.isISOControl(codePoint))ModernAssets.cloudFont(CJK_FILE,CJK_ASSET);
                    continue;
                }
                GlyphProvider provider=open(i);
                if(provider==null)continue;
                glyph=provider.getGlyph(codePoint);
                if(glyph!=null)return glyph;
            }
            return null;
        }

        private float size(int i){
            float own=primary instanceof SourceSansGlyphProvider provider?provider.lineHeight():0,other=SourceSansGlyphProvider.lineHeight(chain[i]);
            return own>0&&other>0?em*own/other:em;
        }

        private GlyphInfo sequence(String file,int index){
            for(int i=0;i<chain.length;i++){
                if(!file.equals(CHAIN[i])||failed[i])continue;
                return open(i) instanceof SourceSansGlyphProvider provider?provider.glyphAt(index):null;
            }
            return null;
        }

        private GlyphProvider open(int i){
            if(opened[i]!=null)return opened[i];
            try{opened[i]=SourceSansGlyphProvider.load(resources,chain[i],size(i),"");}
            catch(IOException|RuntimeException e){failed[i]=true;Roblocraft.LOGGER.warn("Could not open fallback font {}",chain[i],e);}
            return opened[i];
        }

        @Override public IntSet getSupportedGlyphs(){return primary.getSupportedGlyphs();}

        @Override public void close(){
            primary.close();
            for(int i=0;i<opened.length;i++)if(opened[i]!=null){opened[i].close();opened[i]=null;}
        }
    }
}
