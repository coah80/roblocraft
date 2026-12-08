package com.roblocraft.client.ui;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.modern.ModernAssets;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ComplexScripts {
    public static final int GLYPH_BASE=0xF0000,SLOT=4096;
    static final String[] FILES={"NotoSansDevanagariUI-Regular.ttf","NotoSansBengaliUI-Regular.ttf","NotoNaskhArabicUI-Regular.ttf","NotoSansSinhalaUI-Regular.ttf","NotoSansMyanmarUI-Regular.ttf","NotoSansKhmerUI-Regular.ttf","NotoSansThaiUI-Regular.ttf"};
    private static final Font[] FONTS=new Font[FILES.length];
    private static final boolean[] FAILED=new boolean[FILES.length];
    private static final FontRenderContext CONTEXT=new FontRenderContext(null,false,false);
    private static final Map<String,String> CACHE=new LinkedHashMap<>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>512;}};
    private ComplexScripts(){}

    static int slot(int cp){
        if(cp>=0x0900&&cp<=0x097F||cp>=0xA8E0&&cp<=0xA8FF)return 0;
        if(cp>=0x0980&&cp<=0x09FF)return 1;
        if(cp>=0x0600&&cp<=0x06FF||cp>=0x0750&&cp<=0x077F||cp>=0x08A0&&cp<=0x08FF)return 2;
        if(cp>=0x0D80&&cp<=0x0DFF)return 3;
        if(cp>=0x1000&&cp<=0x109F)return 4;
        if(cp>=0x1780&&cp<=0x17FF||cp>=0x19E0&&cp<=0x19FF)return 5;
        if(cp>=0x0E00&&cp<=0x0E7F)return 6;
        return -1;
    }

    private static boolean joiner(int cp){return cp==0x200C||cp==0x200D||cp>=0x0300&&cp<=0x036F;}

    static boolean rtl(int slot){return slot==2;}

    public static String shape(String text){
        if(text==null||text.isEmpty())return text;
        boolean any=false;
        for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c>=0x0600&&c<0x1800||c>=0xA8E0&&c<=0xA8FF){any=true;break;}}
        if(!any)return text;
        synchronized(CACHE){String hit=CACHE.get(text);if(hit!=null)return hit;}
        int[] cps=text.codePoints().toArray();
        StringBuilder out=new StringBuilder(text.length());
        for(int i=0;i<cps.length;){
            int slot=slot(cps[i]);
            if(slot<0){out.appendCodePoint(cps[i++]);continue;}
            int end=i+1;
            while(end<cps.length){
                int s=slot(cps[end]);
                if(s==slot||joiner(cps[end])){end++;continue;}
                if(cps[end]==' '&&rtl(slot)&&end+1<cps.length&&slot(cps[end+1])==slot){end++;continue;}
                break;
            }
            String run=new String(cps,i,end-i);
            String shaped=run(slot,run);
            out.append(shaped==null?run:shaped);
            i=end;
        }
        String result=out.toString();
        synchronized(CACHE){CACHE.put(text,result);}
        return result;
    }

    private static String run(int slot,String run){
        Font font=font(slot);
        if(font==null)return null;
        char[] chars=run.toCharArray();
        GlyphVector vector;
        synchronized(ComplexScripts.class){vector=font.layoutGlyphVector(CONTEXT,chars,0,chars.length,rtl(slot)?Font.LAYOUT_RIGHT_TO_LEFT:Font.LAYOUT_LEFT_TO_RIGHT);}
        int count=vector.getNumGlyphs();
        StringBuilder out=new StringBuilder(count*2);
        for(int g=0;g<count;g++){
            int code=vector.getGlyphCode(g);
            if(code<=0||code>=SLOT)continue;
            out.appendCodePoint(GLYPH_BASE+slot*SLOT+code);
        }
        return out.isEmpty()?null:out.toString();
    }

    private static synchronized Font font(int slot){
        if(FONTS[slot]!=null||FAILED[slot])return FONTS[slot];
        byte[] bytes=ModernAssets.fontBytes(FILES[slot]);
        if(bytes==null)return null;
        try{FONTS[slot]=Font.createFont(Font.TRUETYPE_FONT,new ByteArrayInputStream(bytes)).deriveFont(1000f);}
        catch(Exception e){FAILED[slot]=true;Roblocraft.LOGGER.warn("Could not load {} for shaping",FILES[slot],e);}
        return FONTS[slot];
    }

    static int glyphSlot(int codePoint){return codePoint>=GLYPH_BASE&&codePoint<GLYPH_BASE+FILES.length*SLOT?(codePoint-GLYPH_BASE)/SLOT:-1;}
    static int glyphIndex(int codePoint){return (codePoint-GLYPH_BASE)%SLOT;}
}
