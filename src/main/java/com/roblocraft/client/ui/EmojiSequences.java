package com.roblocraft.client.ui;

import com.roblocraft.client.ui.modern.ModernAssets;
import net.minecraft.resources.ResourceLocation;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EmojiSequences {
    public static final int GLYPH_BASE=0x100000;
    static final String FILE="TwemojiMozilla.ttf";
    private static Map<Integer,List<int[]>> ligatures;
    private static boolean loaded;
    private static final Map<String,String> CACHE=new LinkedHashMap<>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>512;}};
    private EmojiSequences(){}

    static ResourceLocation location(){return ResourceLocation.fromNamespaceAndPath("roblocraft","fallback_twemojimozilla.ttf");}

    public static String apply(String text){
        if(text==null||text.isEmpty())return text;
        boolean any=false;
        for(int i=0;i<text.length();i++)if(text.charAt(i)>=0x2000){any=true;break;}
        if(!any)return text;
        synchronized(CACHE){String hit=CACHE.get(text);if(hit!=null)return hit;}
        var table=table();
        if(table==null)return text;
        String out=substitute(text,table);
        synchronized(CACHE){CACHE.put(text,out);}
        return out;
    }

    private static String substitute(String text,Map<Integer,List<int[]>> table){
        int[] cps=text.codePoints().toArray();
        int[] glyphs=new int[cps.length];
        ResourceLocation font=location();
        for(int i=0;i<cps.length;i++)glyphs[i]=cps[i]<0x80&&cps[i]!='#'&&cps[i]!='*'&&(cps[i]<'0'||cps[i]>'9')?0:SourceSansGlyphProvider.charIndex(font,cps[i]);
        StringBuilder out=new StringBuilder(text.length());
        for(int i=0;i<cps.length;){
            int glyph=glyphs[i];
            if(glyph!=0){
                int[] match=match(table,glyphs,i);
                if(match!=null){out.appendCodePoint(GLYPH_BASE+match[0]);i+=match.length;continue;}
                if(i+1<cps.length&&cps[i+1]==0xFE0F&&!FallbackFonts.emojiPresentation(cps[i])&&cps[i]>=0x80){out.appendCodePoint(GLYPH_BASE+glyph);i+=2;continue;}
            }
            out.appendCodePoint(cps[i]);
            i++;
        }
        return out.toString();
    }

    private static int[] match(Map<Integer,List<int[]>> table,int[] glyphs,int at){
        var candidates=table.get(glyphs[at]);
        if(candidates==null)return null;
        for(int[] lig:candidates){
            if(at+lig.length>glyphs.length)continue;
            boolean ok=true;
            for(int k=1;k<lig.length&&ok;k++)ok=glyphs[at+k]==lig[k];
            if(ok)return lig;
        }
        return null;
    }

    private static synchronized Map<Integer,List<int[]>> table(){
        if(loaded)return ligatures;
        byte[] bytes=ModernAssets.fontBytes(FILE);
        if(bytes==null)return null;
        loaded=true;
        try{ligatures=read(ByteBuffer.wrap(bytes));}
        catch(RuntimeException e){com.roblocraft.Roblocraft.LOGGER.warn("Could not read emoji sequences from {}",FILE,e);ligatures=Map.of();}
        return ligatures;
    }

    static Map<Integer,List<int[]>> read(ByteBuffer b){
        int tables=b.getShort(4)&0xFFFF,gsub=-1;
        for(int i=0;i<tables;i++){
            int rec=12+i*16;
            String tag=new String(new byte[]{b.get(rec),b.get(rec+1),b.get(rec+2),b.get(rec+3)},StandardCharsets.US_ASCII);
            if(tag.equals("GSUB"))gsub=b.getInt(rec+8);
        }
        Map<Integer,List<int[]>> out=new HashMap<>();
        if(gsub<0)return out;
        int lookupList=gsub+(b.getShort(gsub+8)&0xFFFF);
        int lookups=b.getShort(lookupList)&0xFFFF;
        for(int l=0;l<lookups;l++){
            int lookup=lookupList+(b.getShort(lookupList+2+l*2)&0xFFFF);
            int type=b.getShort(lookup)&0xFFFF,subs=b.getShort(lookup+4)&0xFFFF;
            for(int s=0;s<subs;s++){
                int sub=lookup+(b.getShort(lookup+6+s*2)&0xFFFF),subType=type;
                if(type==7){subType=b.getShort(sub+2)&0xFFFF;sub=sub+b.getInt(sub+4);}
                if(subType==4)ligatureSubst(b,sub,out);
            }
        }
        for(var list:out.values())list.sort(Comparator.comparingInt((int[] a)->-a.length));
        return out;
    }

    private static void ligatureSubst(ByteBuffer b,int sub,Map<Integer,List<int[]>> out){
        if((b.getShort(sub)&0xFFFF)!=1)return;
        int[] covered=coverage(b,sub+(b.getShort(sub+2)&0xFFFF));
        int sets=b.getShort(sub+4)&0xFFFF;
        for(int i=0;i<sets&&i<covered.length;i++){
            int set=sub+(b.getShort(sub+6+i*2)&0xFFFF);
            int count=b.getShort(set)&0xFFFF;
            for(int k=0;k<count;k++){
                int lig=set+(b.getShort(set+2+k*2)&0xFFFF);
                int glyph=b.getShort(lig)&0xFFFF,components=b.getShort(lig+2)&0xFFFF;
                int[] seq=new int[Math.max(1,components)];
                seq[0]=glyph;
                for(int c=1;c<components;c++)seq[c]=b.getShort(lig+4+(c-1)*2)&0xFFFF;
                out.computeIfAbsent(covered[i],x->new ArrayList<>()).add(seq);
            }
        }
    }

    private static int[] coverage(ByteBuffer b,int at){
        int format=b.getShort(at)&0xFFFF;
        if(format==1){
            int n=b.getShort(at+2)&0xFFFF;int[] out=new int[n];
            for(int i=0;i<n;i++)out[i]=b.getShort(at+4+i*2)&0xFFFF;
            return out;
        }
        int ranges=b.getShort(at+2)&0xFFFF;List<Integer> out=new ArrayList<>();
        for(int r=0;r<ranges;r++){
            int rec=at+4+r*6,start=b.getShort(rec)&0xFFFF,end=b.getShort(rec+2)&0xFFFF;
            for(int g=start;g<=end;g++)out.add(g);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    public static synchronized void reset(){loaded=false;ligatures=null;synchronized(CACHE){CACHE.clear();}}
}
