package com.roblocraft.client.ui;

import com.mojang.blaze3d.font.GlyphInfo;
import com.roblocraft.mixin.client.FontAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import java.util.Arrays;
import java.util.function.Consumer;

public final class RobloxTextRun {
    private static float[] reals=new float[64],hinteds=new float[64],offsets=new float[64];
    private static boolean[] anchors=new boolean[64];
    private static GlyphInfo[] glyphs=new GlyphInfo[64];
    private static Style[] styles=new Style[64];
    private static int count,cursor;
    private static boolean active;
    private RobloxTextRun(){}

    public static void begin(Font font,String text){walk(font,sink->StringDecomposer.iterateFormatted(text,Style.EMPTY,sink));}
    public static void begin(Font font,FormattedCharSequence text){walk(font,text::accept);}

    private static void walk(Font font,Consumer<FormattedCharSink> walk){
        count=0;cursor=0;active=false;
        var access=(FontAccess)font;
        float density=RobloxFonts.density();
        boolean[] any={false},shaped={false};
        walk.accept((index,style,codePoint)->{
            if(count==reals.length){
                int n=count*2;
                reals=Arrays.copyOf(reals,n);hinteds=Arrays.copyOf(hinteds,n);offsets=Arrays.copyOf(offsets,n);anchors=Arrays.copyOf(anchors,n);glyphs=Arrays.copyOf(glyphs,n);styles=Arrays.copyOf(styles,n);
            }
            GlyphInfo info=access.robloxFontSet(style.getFont()).getGlyphInfo(codePoint,access.robloxFishy());
            glyphs[count]=info;styles[count]=style;
            float hinted=info.getAdvance(style.isBold()),real=hinted;
            boolean anchor=true;
            if(info instanceof SourceSansGlyphProvider.Shaped)shaped[0]=true;
            if(info instanceof SourceSansGlyphProvider.Sized sized&&!(info instanceof GlyphInfo.SpaceGlyphInfo)&&!Character.isWhitespace(codePoint)){
                real=sized.advanceAt(density)+(style.isBold()?info.getBoldOffset():0);
                anchor=false;
                any[0]=true;
            }
            reals[count]=real;hinteds[count]=hinted;anchors[count]=anchor;
            count++;
            return true;
        });
        if(shaped[0]){
            float pen=0,drawn=0;
            for(int i=0;i<count;i++){
                offsets[i]=pen-drawn;
                drawn+=hinteds[i];
                pen+=step(glyphs[i],i+1<count&&styles[i].equals(styles[i+1])?glyphs[i+1]:null,hinteds[i],density);
            }
            active=true;
            return;
        }
        if(!any[0])return;
        int start=0;
        while(start<count){
            if(anchors[start]){offsets[start]=0;start++;continue;}
            int end=start;float sumReal=0,sumHinted=0;
            while(end<count&&!anchors[end]){sumReal+=reals[end];sumHinted+=hinteds[end];end++;}
            float factor=sumReal>0&&sumHinted>0?sumHinted/sumReal:1;
            float real=0,hinted=0;
            for(int i=start;i<end;i++){offsets[i]=real*factor-hinted;real+=reals[i];hinted+=hinteds[i];}
            start=end;
        }
        active=true;
    }

    private static float step(GlyphInfo glyph,GlyphInfo next,float advance,float density){
        return glyph instanceof SourceSansGlyphProvider.Shaped shaped?shaped.stepTo(next instanceof SourceSansGlyphProvider.Shaped following?following:null,density):advance;
    }

    public static float width(Font font,FormattedCharSequence text){return width(font,text,RobloxFonts.density());}

    public static float layoutWidth(Font font,FormattedCharSequence text){return width(font,text,1);}

    private static float width(Font font,FormattedCharSequence text,float density){
        var access=(FontAccess)font;
        float[] pen={0};
        Object[] previous={null,null};
        text.accept((index,style,codePoint)->{
            GlyphInfo info=access.robloxFontSet(style.getFont()).getGlyphInfo(codePoint,access.robloxFishy());
            if(previous[0] instanceof GlyphInfo last)pen[0]+=step(last,style.equals(previous[1])?info:null,last.getAdvance(((Style)previous[1]).isBold()),density);
            previous[0]=info;previous[1]=style;
            return true;
        });
        if(previous[0] instanceof GlyphInfo last)pen[0]+=step(last,null,last.getAdvance(((Style)previous[1]).isBold()),density);
        return pen[0];
    }

    public static void next(){cursor++;}
    public static float offset(){
        if(!active||cursor<1||cursor>count)return 0;
        return offsets[cursor-1];
    }
}
