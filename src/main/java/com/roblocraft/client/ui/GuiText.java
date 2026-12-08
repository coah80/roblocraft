package com.roblocraft.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.GuiFonts;
import com.roblocraft.luau.env.types.RbxFont;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.ui.TextLayout;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

public final class GuiText {
    public record Run(String text, RbxFont font, int px, double r, double g, double b, double a, boolean underline, boolean strike, int strokePx, double sr, double sg, double sb, double sa, boolean mark, double mr, double mg, double mb, double ma) {}
    public record Line(List<Run> runs, List<net.minecraft.util.FormattedCharSequence> seqs, double width, int px, double height) {}
    public record Shaped(List<Line> lines, double w, double h, boolean fits, String content) {}

    static final class Cache {
        long key;
        Shaped shaped;
    }

    static final Map<GuiClasses.GuiInstance,Cache> SHAPED=new WeakHashMap<>();
    static final Map<String,Double> WIDTHS=new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Double> e){
            return size()>8192;
        }
    };
    static final Map<String,Baked> BAKED=new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Baked> e){
            if(size()<=512)return false;
            release(e.getValue());
            return true;
        }
    };
    static long bakedBytes;
    static int fontEpoch;
    static final Map<String,Font> AWT=new HashMap<>();

    static final class Baked {
        DynamicTexture texture;
        ResourceLocation loc;
        int w;
        int h;
        int ascent;
    }

    static void release(Baked b){
        if(b.texture!=null){
            Minecraft.getInstance().getTextureManager().release(b.loc);
            b.texture=null;
        }
    }

    private static final int MAX_SCALED=4096,FIT_PX=100,REAL_CHECKS=6;
    private static final float SLANT=.2126f;

    static int bakeLimit(String weight){return PlaceFonts.isTag(weight)?200:100;}

    private static boolean fits(List<Line> lines,double k,double boxW,double boxH){
        double height=0,width=0;
        for(Line l:lines){
            height+=l.height;
            width=Math.max(width,l.width);
        }
        return width*k<=boxW+0.5&&height*k<=boxH+0.5;
    }

    private static int fitPx(List<Run> runs,double boxW,double boxH,int lo,int hi,double lineHeight,boolean split,GuiClasses.GuiInstance g){
        int best=lo,a=lo,b=hi;
        while(a<=b){
            int mid=(a+b)>>>1;
            double k=mid/(double)FIT_PX;
            if(fits(layoutRuns(runs,boxW/k,FIT_PX,lineHeight,true,split,g),k,boxW,boxH)){best=mid;a=mid+1;}
            else b=mid-1;
        }
        for(int i=0;i<REAL_CHECKS&&best>lo;i++){
            if(fits(layoutRuns(runs,boxW,best,lineHeight,true,split,g),1,boxW,boxH))break;
            best--;
        }
        return best;
    }

    static double[] boxOf(GuiClasses.GuiInstance g){
        double bw=Math.max(0,g.absW-g.padL-g.padR);
        double bh=Math.max(0,g.absH-g.padT-g.padB);
        String auto=g.text("AutomaticSize");
        if((auto.equals("X")||auto.equals("XY"))&&g.autoCapW>0)bw=Math.max(bw,g.autoCapW-g.padL-g.padR);
        if((auto.equals("Y")||auto.equals("XY"))&&g.autoCapH>0)bh=Math.max(bh,g.autoCapH-g.padT-g.padB);
        return new double[]{bw,bh};
    }

    public static void shape(GuiClasses.GuiInstance g){
        RbxFont base=baseFont(g);
        int px=basePx(g,base);
        double[] box=boxOf(g);
        double bw=box[0];
        double bh=box[1];
        long probe=keyOf(g,g.textPx>0?g.textPx:px,bw,bh);
        Cache hit=SHAPED.get(g);
        if(hit!=null&&hit.key==probe&&hit.shaped!=null)return;
        String raw=(String)g.value("Text");
        raw=raw==null?"":utf8(raw);
        boolean rich=Boolean.TRUE.equals(g.value("RichText"));
        List<Run> base_runs=rich?parseRich(raw,g,base,px):List.of(plainRun(raw,g,base,px));
        String content=contentOf(base_runs);
        boolean wrapped=Boolean.TRUE.equals(g.value("TextWrapped"));
        double lineHeight=Math.max(0.05,((Double)g.value("LineHeight")));
        int maxGraphemes=((Double)g.value("MaxVisibleGraphemes")).intValue();
        String truncate=g.text("TextTruncate");
        boolean scaled=Boolean.TRUE.equals(g.value("TextScaled"));
        double boxW=bw;
        double boxH=bh;
        int usePx=px;
        List<Line> lines;
        double scaledEmpty=-1;
        if(scaled){
            int minPx=1,maxPx=100;
            GuiClasses.GuiInstance tc=GuiMods.childOf(g,"UITextSizeConstraint");
            if(tc!=null){
                maxPx=Math.clamp((int)tc.number("MaxTextSize"),1,100);
                minPx=Math.clamp((int)tc.number("MinTextSize"),1,maxPx);
            }
            double us=Math.max(0.05,g.uiScale);
            int lo=Math.max(1,(int)Math.round(minPx*us));
            int hi=rich&&tc==null?Math.clamp((long)Math.floor(boxH/lineHeight),lo,MAX_SCALED):Math.max(lo,(int)Math.round(maxPx*us));
            usePx=fitPx(base_runs,boxW,boxH,lo,hi,lineHeight,rich,g);
            lines=layoutRuns(base_runs,boxW,usePx,lineHeight,true,rich,g);
            if(content.isEmpty())scaledEmpty=Math.min(boxH,maxPx*us);
        } else lines=layoutRuns(base_runs,boxW,px,lineHeight,wrapped,true,g);
        double fullW=0;
        double fullH=0;
        for(Line l:lines){
            fullW=Math.max(fullW,l.width);
            fullH+=l.height;
        }
        if(scaledEmpty>=0)fullH=scaledEmpty;
        List<Line> shown=lines;
        if(maxGraphemes>=0)shown=cutGraphemes(shown,maxGraphemes);
        if(truncate.equals("AtEnd")||truncate.equals("SplitWord"))shown=truncateLines(shown,boxW,boxH,truncate.equals("SplitWord"));
        double shownH=0;
        for(Line l:shown)shownH+=l.height;
        boolean fits=shownH<=boxH+0.5&&shown.stream().allMatch(l->l.width<=boxW+0.5);
        Shaped shaped=new Shaped(shown,fullW,fullH,fits,content);
        long key=keyOf(g,usePx,boxW,boxH);
        g.textPx=usePx;
        Cache c=SHAPED.get(g);
        if(c==null){
            c=new Cache();
            SHAPED.put(g,c);
        }
        c.key=key;
        c.shaped=shaped;
        boolean changed=false;
        if(g.textW!=fullW){
            g.textW=fullW;
            changed=true;
        }
        if(g.textH!=fullH){
            g.textH=fullH;
            changed=true;
        }
        if(changed)g.changed("TextBounds",false);
        if(g.textFits!=fits){
            g.textFits=fits;
            g.changed("TextFits",false);
        }
        if(!g.contentText.equals(content)){
            g.contentText=content;
            g.changed("ContentText",false);
        }
    }

    public static Shaped shaped(GuiClasses.GuiInstance g){
        if(PlaceFonts.stale())fontsChanged();
        Cache c=SHAPED.get(g);
        RbxFont base=baseFont(g);
        int px=g.textPx>0?g.textPx:basePx(g,base);
        double[] box=boxOf(g);
        long key=keyOf(g,px,box[0],box[1]);
        if(c!=null&&c.key==key&&c.shaped!=null)return c.shaped;
        shape(g);
        c=SHAPED.get(g);
        return c==null||c.shaped==null?new Shaped(List.of(),0,0,true,""):c.shaped;
    }

    static long keyOf(GuiClasses.GuiInstance g,int px,double w,double h){
        return ((long)g.revision<<32)^((long)px<<20)^((long)(w*4)<<10)^(long)(h*4)^((long)fontEpoch<<56)^(UiStyle.modern()?1L<<55:0);
    }

    public static void fontsChanged(){
        fontEpoch++;
        PlaceFonts.reset();
        synchronized(WIDTHS){WIDTHS.clear();}
    }

    static RbxFont baseFont(GuiClasses.GuiInstance g){
        Object v=g.value("FontFace");
        if(v instanceof RbxFont f)return f;
        return GuiFonts.enumFont("Legacy");
    }

    static int basePx(GuiClasses.GuiInstance g,RbxFont base){
        int px=Math.max(1,(int)Math.round(((Double)g.value("TextSize"))*Math.max(0.05,g.uiScale)));
        if(base.family.endsWith("LegacyArial.json"))px=px*3/2;
        return Math.min(200,px);
    }

    static String shippedWeight(RbxFont f){
        String w=GuiFonts.shippedWeight(f);
        if(w!=null)return w;
        return PlaceFonts.tag(f);
    }

    static boolean isItalic(RbxFont f){
        return f!=null&&f.style!=null&&f.style.value==1;
    }

    static boolean isBold(RbxFont f){
        return f!=null&&f.weight!=null&&f.weight.value>=700;
    }

    static String systemFont(RbxFont f){
        if(f==null)return null;
        if(f.family.endsWith("Arial.json"))return "Arial";
        if(f.family.endsWith("RobotoMono.json"))return "Monospaced";
        return null;
    }

    static double mcWidth(String text,String weight,int px,boolean bold){
        int bake=bakeLimit(weight);
        if(px>bake)return mcWidth(text,weight,bake,bold)*px/bake;
        boolean exact=UiStyle.modern()||PlaceFonts.isTag(weight);
        String key=(exact?"x":"m")+"|"+weight+"|"+px+"|"+(bold?1:0)+"|"+text;
        Double hit;
        synchronized(WIDTHS){hit=WIDTHS.get(key);}
        if(hit!=null)return hit;
        var font=Minecraft.getInstance().font;
        var seq=comp(text,weight,px,bold).getVisualOrderText();
        double w=exact?RobloxTextRun.layoutWidth(font,seq):font.width(seq);
        synchronized(WIDTHS){WIDTHS.put(key,w);}
        return w;
    }

    static Component comp(String text,String weight,int px,boolean bold){
        if(PlaceFonts.isTag(weight))return Component.literal(ComplexScripts.shape(EmojiSequences.apply(PlaceFonts.ligatures(text,weight)))).withStyle(Style.EMPTY.withFont(PlaceFonts.location(weight,px)));
        ResourceLocation rl=UiDraw.sourceFont(Math.clamp(px,1,100),weight);
        return Component.literal(ComplexScripts.shape(EmojiSequences.apply(UiDraw.sourceLigatures(text)))).withStyle(Style.EMPTY.withFont(rl).withBold(bold&&!UiStyle.modern()));
    }

    static Font awtFont(RbxFont f,int px,float density){
        String name=systemFont(f);
        if(name==null)return null;
        String key=name+"|"+(isBold(f)?1:0)+"|"+(isItalic(f)?1:0)+"|"+px+"|"+density;
        synchronized(AWT){
            Font hit=AWT.get(key);
            if(hit!=null)return hit;
            int style=(isBold(f)?Font.BOLD:Font.PLAIN)|(isItalic(f)?Font.ITALIC:0);
            Font font=new Font(name,style,Math.max(1,Math.round(px*density)));
            AWT.put(key,font);
            return font;
        }
    }

    static double awtWidth(String text,RbxFont f,int px){
        Font font=awtFont(f,px,RobloxFonts.density());
        if(font==null)return -1;
        String key="a|"+font.getFamily()+"|"+font.getStyle()+"|"+font.getSize()+"|"+text;
        Double hit;
        synchronized(WIDTHS){hit=WIDTHS.get(key);}
        if(hit!=null)return hit;
        BufferedImage scratch=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
        Graphics2D gg=scratch.createGraphics();
        gg.setFont(font);
        FontMetrics fm=gg.getFontMetrics();
        double w=fm.stringWidth(text)/RobloxFonts.density();
        gg.dispose();
        synchronized(WIDTHS){WIDTHS.put(key,w);}
        return w;
    }

    public static double runWidth(Run r){
        String ship=shippedWeight(r.font);
        if(ship!=null)return mcWidth(r.text,ship,r.px,isBold(r.font));
        String sys=systemFont(r.font);
        if(sys!=null){
            double w=awtWidth(r.text,r.font,r.px);
            if(w>=0)return w;
        }
        return mcWidth(r.text,"regular",r.px,false);
    }

    public static double runAscent(Run r){
        String ship=shippedWeight(r.font);
        if(ship!=null&&PlaceFonts.isTag(ship))return TextLayout.ascender(r.px)+PlaceFonts.baselineShift(ship,r.px);
        if(ship!=null||systemFont(r.font)==null)return TextLayout.ascender(r.px);
        Font font=awtFont(r.font,r.px,RobloxFonts.density());
        if(font==null)return TextLayout.ascender(r.px);
        BufferedImage scratch=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
        Graphics2D gg=scratch.createGraphics();
        gg.setFont(font);
        double a=gg.getFontMetrics().getAscent()/RobloxFonts.density();
        gg.dispose();
        return a;
    }

    static Run plainRun(String text,GuiClasses.GuiInstance g,RbxFont base,int px){
        return baseRun(text,g,base,px);
    }

    static Run baseRun(String text,GuiClasses.GuiInstance g,RbxFont base,int px){
        RbxColor3 col=(RbxColor3)g.value("TextColor3");
        double a=1-((Double)g.value("TextTransparency"));
        RbxColor3 sc=(RbxColor3)g.value("TextStrokeColor3");
        double sa=1-((Double)g.value("TextStrokeTransparency"));
        int strokePx=1;
        GuiClasses.GuiInstance st=GuiMods.childOf(g,"UIStroke");
        if(st!=null&&st.bool("Enabled")&&st.text("ApplyStrokeMode").equals("Contextual")){
            strokePx=Math.max(0,(int)Math.round(st.number("Thickness")*g.uiScale));
            sc=(RbxColor3)st.value("Color");
            sa=1-st.number("Transparency");
        }
        return new Run(text,base,px,col.r,col.g,col.b,a,false,false,strokePx,sc.r,sc.g,sc.b,sa,false,0,0,0,0);
    }

    static String contentOf(List<Run> runs){
        StringBuilder sb=new StringBuilder();
        for(Run r:runs)sb.append(r.text);
        return sb.toString();
    }

    static List<Line> layoutRuns(List<Run> runs,double boxW,int px,double lineHeight,boolean wrapped,boolean split,GuiClasses.GuiInstance g){
        List<Run> scaled=new ArrayList<>(runs.size());
        for(Run r:runs)scaled.add(withPx(r,px));
        List<Line> lines=new ArrayList<>();
        List<List<Run>> paragraphs=splitParagraphs(scaled);
        for(List<Run> para:paragraphs){
            if(wrapped)lines.addAll(wrapPara(para,boxW,px,lineHeight,split));
            else lines.add(makeLine(para,px,lineHeight));
        }
        if(lines.isEmpty())lines.add(makeLine(List.of(),px,lineHeight));
        return lines;
    }

    static Run withPx(Run r,int px){
        if(r.px==px)return r;
        return new Run(r.text,r.font,px,r.r,r.g,r.b,r.a,r.underline,r.strike,r.strokePx,r.sr,r.sg,r.sb,r.sa,r.mark,r.mr,r.mg,r.mb,r.ma);
    }

    static List<List<Run>> splitParagraphs(List<Run> runs){
        List<List<Run>> out=new ArrayList<>();
        List<Run> cur=new ArrayList<>();
        for(Run r:runs){
            String[] parts=r.text.split("\n",-1);
            for(int i=0;i<parts.length;i++){
                if(i>0){
                    out.add(cur);
                    cur=new ArrayList<>();
                }
                if(!parts[i].isEmpty()||parts.length==1)cur.add(withText(r,parts[i]));
            }
        }
        out.add(cur);
        return out;
    }

    static Run withText(Run r,String text){
        return new Run(text,r.font,r.px,r.r,r.g,r.b,r.a,r.underline,r.strike,r.strokePx,r.sr,r.sg,r.sb,r.sa,r.mark,r.mr,r.mg,r.mb,r.ma);
    }

    static Line makeLine(List<Run> runs,int px,double lineHeight){
        double w=0;
        int maxPx=1;
        for(Run r:runs){
            w+=runWidth(r);
            maxPx=Math.max(maxPx,r.px);
        }
        return new Line(List.copyOf(runs),seqsFor(runs),w,maxPx,maxPx*lineHeight);
    }

    static List<net.minecraft.util.FormattedCharSequence> seqsFor(List<Run> runs){
        List<net.minecraft.util.FormattedCharSequence> out=new ArrayList<>(runs.size());
        for(Run r:runs){
            String ship=shippedWeight(r.font);
            if(ship==null&&systemFont(r.font)!=null)out.add(null);
            else {
                if(ship==null)ship="regular";
                out.add(comp(r.text,ship,r.px,isBold(r.font)).getVisualOrderText());
            }
        }
        return out;
    }

    static List<Line> wrapPara(List<Run> para,double boxW,int px,double lineHeight,boolean split){
        List<Word> words=new ArrayList<>();
        for(Run r:para){
            String[] parts=r.text.split(" ",-1);
            for(int i=0;i<parts.length;i++){
                if(!parts[i].isEmpty())words.add(new Word(r,parts[i]));
                if(i<parts.length-1)words.add(Word.SPACE);
            }
        }
        List<Line> lines=new ArrayList<>();
        List<Run>[] curBox=new List[]{new ArrayList<>()};
        StringBuilder curText=new StringBuilder();
        Run[] curRun=new Run[1];
        double[] curW=new double[1];
        Runnable flush=()->{
            if(curRun[0]!=null&&curText.length()>0)curBox[0].add(withText(curRun[0],curText.toString()));
            curText.setLength(0);
            curRun[0]=null;
        };
        for(Word wd:words){
            if(wd==Word.SPACE){
                double sw=runWidth(withText(curRun[0]!=null?curRun[0]:para.get(0)," "));
                if(curW[0]+sw<=boxW+0.5||curW[0]==0){
                    if(curRun[0]==null)curRun[0]=para.get(0);
                    curText.append(' ');
                    curW[0]+=sw;
                } else {
                    flush.run();
                    lines.add(makeLine(curBox[0],px,lineHeight));
                    curBox[0]=new ArrayList<>();
                    curW[0]=0;
                    curRun[0]=null;
                }
                continue;
            }
            double ww=runWidth(withText(wd.run,wd.text));
            if(curW[0]+ww<=boxW+0.5||(curW[0]==0&&!split)){
                if(curRun[0]!=wd.run){
                    flush.run();
                    curRun[0]=wd.run;
                }
                curText.append(wd.text);
                curW[0]+=ww;
            } else if(ww>boxW&&split){
                flush.run();
                if(!curBox[0].isEmpty()){
                    lines.add(makeLine(curBox[0],px,lineHeight));
                    curBox[0]=new ArrayList<>();
                }
                curW[0]=0;
                curRun[0]=null;
                String rest=wd.text;
                while(!rest.isEmpty()){
                    int cut=1;
                    while(cut<rest.length()&&runWidth(withText(wd.run,rest.substring(0,cut+1)))<=boxW+0.5)cut++;
                    String part=rest.substring(0,cut);
                    if(curRun[0]!=wd.run){
                        flush.run();
                        curRun[0]=wd.run;
                    }
                    curText.append(part);
                    curW[0]+=runWidth(withText(wd.run,part));
                    rest=rest.substring(cut);
                    if(!rest.isEmpty()){
                        flush.run();
                        lines.add(makeLine(curBox[0],px,lineHeight));
                        curBox[0]=new ArrayList<>();
                        curW[0]=0;
                        curRun[0]=null;
                    }
                }
            } else {
                flush.run();
                lines.add(makeLine(curBox[0],px,lineHeight));
                curBox[0]=new ArrayList<>();
                curRun[0]=wd.run;
                curText.append(wd.text);
                curW[0]=ww;
            }
        }
        flush.run();
        lines.add(makeLine(curBox[0],px,lineHeight));
        return lines;
    }

    static final class Word {
        final Run run;
        final String text;
        static final Word SPACE=new Word(null,"");
        Word(Run run,String text){
            this.run=run;
            this.text=text;
        }
    }

    static List<Line> cutGraphemes(List<Line> lines,int max){
        if(max<0)return lines;
        List<Line> out=new ArrayList<>();
        int left=max;
        for(Line l:lines){
            if(left<=0)break;
            List<Run> runs=new ArrayList<>();
            double w=0;
            for(Run r:l.runs){
                if(left<=0)break;
                int[] cps=r.text.codePoints().toArray();
                int take=Math.min(left,cps.length);
                String part=new String(cps,0,take);
                left-=take;
                Run cut=withText(r,part);
                runs.add(cut);
                w+=runWidth(cut);
            }
            out.add(new Line(runs,seqsFor(runs),w,l.px,l.height));
        }
        if(out.isEmpty())out.add(new Line(List.of(),List.of(),0,lines.isEmpty()?1:lines.get(0).px,lines.isEmpty()?1:lines.get(0).height));
        return out;
    }

    static List<Line> truncateLines(List<Line> lines,double boxW,double boxH,boolean splitWord){
        List<Line> out=new ArrayList<>();
        double used=0;
        for(int i=0;i<lines.size();i++){
            Line l=lines.get(i);
            if(used+l.height>boxH+0.5){
                if(out.isEmpty())out.add(ellipsize(l,boxW,splitWord));
                else out.set(out.size()-1,ellipsize(out.get(out.size()-1),boxW,splitWord));
                break;
            }
            if(l.width>boxW+0.5){
                out.add(ellipsize(l,boxW,splitWord));
                break;
            }
            out.add(l);
            used+=l.height;
        }
        if(out.isEmpty()&&!lines.isEmpty())out.add(ellipsize(lines.get(0),boxW,splitWord));
        return out;
    }

    static Line ellipsize(Line l,double boxW,boolean splitWord){
        if(l.runs.isEmpty())return l;
        String dots="\u2026";
        double dotsW=runWidth(withText(l.runs.get(0),dots));
        if(dotsW>boxW+0.5)return new Line(List.of(),List.of(),0,l.px,l.height);
        if(!splitWord)return ellipsizeWords(l,boxW,dots,dotsW);
        List<Run> runs=new ArrayList<>();
        double w=0;
        for(int i=0;i<l.runs.size();i++){
            Run r=l.runs.get(i);
            boolean last=i==l.runs.size()-1;
            double rest=0;
            for(int j=i+1;j<l.runs.size();j++)rest+=runWidth(l.runs.get(j));
            double budget=boxW-w-rest-(last?dotsW:0);
            double rw=runWidth(r);
            if(rw<=budget+0.5){
                runs.add(r);
                w+=rw;
                continue;
            }
            String keep=r.text;
            while(!keep.isEmpty()&&runWidth(withText(r,keep))>budget+0.5)keep=keep.substring(0,keep.length()-1);
            if(last)keep=keep+dots;
            if(!keep.isEmpty()){
                Run cut=withText(r,keep);
                runs.add(cut);
                w+=runWidth(cut);
            } else if(last){
                Run cut=withText(r,dots);
                runs.add(cut);
                w+=runWidth(cut);
            }
            break;
        }
        return new Line(runs,seqsFor(runs),w,l.px,l.height);
    }

    static Line ellipsizeWords(Line l,double boxW,String dots,double dotsW){
        List<Run> runs=new ArrayList<>();
        double committed=0;
        Run curRun=null;
        StringBuilder curText=new StringBuilder();
        boolean done=false;
        for(int i=0;i<l.runs.size()&&!done;i++){
            Run r=l.runs.get(i);
            String[] words=r.text.split(" ",-1);
            for(int k=0;k<words.length&&!done;k++){
                String word=words[k];
                boolean finalWord=i==l.runs.size()-1&&k==words.length-1;
                double pend=finalWord?dotsW:0;
                if(curRun!=null&&curRun!=r){
                    Run cut=withText(curRun,curText.toString());
                    runs.add(cut);
                    committed+=runWidth(cut);
                    curText.setLength(0);
                    curRun=null;
                }
                String base=curRun==r?curText.toString():"";
                if(word.isEmpty()){
                    double trial=runWidth(withText(r,base+" "));
                    if(committed+trial+pend<=boxW+0.5){
                        if(curRun!=r)curRun=r;
                        curText.append(' ');
                    }
                    continue;
                }
                double trial=runWidth(withText(r,base+word));
                if(committed+trial+pend<=boxW+0.5){
                    if(curRun!=r)curRun=r;
                    curText.append(word);
                    if(k<words.length-1){
                        double withSpace=runWidth(withText(r,curText+" "));
                        if(committed+withSpace+pend<=boxW+0.5)curText.append(' ');
                    }
                } else if(committed==0&&curText.length()==0){
                    String keep=word;
                    while(!keep.isEmpty()&&runWidth(withText(r,keep))+dotsW>boxW+0.5)keep=keep.substring(0,keep.length()-1);
                    runs.add(withText(r,keep+dots));
                    committed+=runWidth(withText(r,keep+dots));
                    done=true;
                } else done=true;
            }
        }
        if(curRun!=null&&curText.length()>0){
            Run cut=withText(curRun,curText.toString());
            runs.add(cut);
            committed+=runWidth(cut);
        }
        if(done&&!runs.isEmpty()){
            Run last=runs.get(runs.size()-1);
            double rest=committed-runWidth(last);
            if(!last.text.endsWith(dots)){
                String keep=last.text;
                while(!keep.isEmpty()&&rest+runWidth(withText(last,keep+dots))>boxW+0.5)keep=keep.substring(0,keep.length()-1);
                runs.set(runs.size()-1,withText(last,keep+dots));
                committed=rest+runWidth(withText(last,keep+dots));
            }
        }
        return new Line(runs,seqsFor(runs),committed,l.px,l.height);
    }

    static List<Run> parseRich(String raw,GuiClasses.GuiInstance g,RbxFont base,int px){
        List<Run> out=new ArrayList<>();
        Deque<Tag> stack=new ArrayDeque<>();
        Run cur=baseRun("",g,base,px);
        StringBuilder text=new StringBuilder();
        int i=0;
        while(i<raw.length()){
            char c=raw.charAt(i);
            if(c=='<'&&i+1<raw.length()){
                int end=raw.indexOf('>',i+1);
                if(end<0){
                    text.append(c);
                    i++;
                    continue;
                }
                String tag=raw.substring(i+1,end);
                if(tag.startsWith("!--")){
                    int close=raw.indexOf("-->",i+4);
                    if(close<0){
                        text.append(raw.substring(i));
                        break;
                    }
                    i=close+3;
                    continue;
                }
                if(tag.equals("br")||tag.equals("br/")){
                    flushRich(out,stack,cur,text,g,px);
                    out.add(new Run("\n",cur.font,cur.px,cur.r,cur.g,cur.b,cur.a,cur.underline,cur.strike,cur.strokePx,cur.sr,cur.sg,cur.sb,cur.sa,cur.mark,cur.mr,cur.mg,cur.mb,cur.ma));
                    i=end+1;
                    continue;
                }
                if(tag.startsWith("/")){
                    String name=tag.substring(1).trim().toLowerCase();
                    flushRich(out,stack,cur,text,g,px);
                    for(Iterator<Tag> it=stack.descendingIterator();it.hasNext();){
                        Tag t=it.next();
                        if(t.name.equals(name)){
                            it.remove();
                            break;
                        }
                    }
                    cur=applyTags(baseRun("",g,base,px),stack,g,px);
                    i=end+1;
                    continue;
                }
                Parsed parsed=parseTag(tag);
                if(parsed==null){
                    text.append(raw.substring(i,end+1));
                    i=end+1;
                    continue;
                }
                if(parsed.selfClose&&parsed.name.equals("br")){
                    flushRich(out,stack,cur,text,g,px);
                    out.add(new Run("\n",cur.font,cur.px,cur.r,cur.g,cur.b,cur.a,cur.underline,cur.strike,cur.strokePx,cur.sr,cur.sg,cur.sb,cur.sa,cur.mark,cur.mr,cur.mg,cur.mb,cur.ma));
                    i=end+1;
                    continue;
                }
                if(!KNOWN.contains(parsed.name)){
                    text.append(raw.substring(i,end+1));
                    i=end+1;
                    continue;
                }
                flushRich(out,stack,cur,text,g,px);
                stack.addLast(new Tag(parsed.name,parsed.attrs));
                cur=applyTags(baseRun("",g,base,px),stack,g,px);
                i=end+1;
                continue;
            }
            if(c=='&'){
                int semi=raw.indexOf(';',i+1);
                String entity=semi>0?raw.substring(i,semi+1):null;
                String decoded=decode(entity);
                if(decoded!=null){
                    text.append(decoded);
                    i=semi+1;
                    continue;
                }
            }
            text.append(c);
            i++;
        }
        flushRich(out,stack,cur,text,g,px);
        if(out.isEmpty())out.add(baseRun("",g,base,px));
        return out;
    }

    static void flushRich(List<Run> out,Deque<Tag> stack,Run cur,StringBuilder text,GuiClasses.GuiInstance g,int px){
        if(text.length()==0)return;
        String s=text.toString();
        boolean upper=false;
        boolean small=false;
        for(Tag t:stack){
            if(t.name.equals("uppercase")||t.name.equals("uc"))upper=true;
            if(t.name.equals("smallcaps")||t.name.equals("sc"))small=true;
        }
        if(upper||small)s=s.toUpperCase(Locale.ROOT);
        out.add(withText(cur,s));
        text.setLength(0);
    }

    static final Set<String> KNOWN=Set.of("b","i","u","s","br","font","stroke","uppercase","uc","smallcaps","sc","mark");

    static final class Tag {
        final String name;
        final Map<String,String> attrs;
        Tag(String name,Map<String,String> attrs){
            this.name=name;
            this.attrs=attrs;
        }
    }

    static final class Parsed {
        final String name;
        final Map<String,String> attrs;
        final boolean selfClose;
        Parsed(String name,Map<String,String> attrs,boolean selfClose){
            this.name=name;
            this.attrs=attrs;
            this.selfClose=selfClose;
        }
    }

    static Parsed parseTag(String tag){
        boolean selfClose=tag.endsWith("/");
        if(selfClose)tag=tag.substring(0,tag.length()-1).trim();
        int sp=tag.indexOf(' ');
        String name=(sp<0?tag:tag.substring(0,sp)).toLowerCase();
        Map<String,String> attrs=new HashMap<>();
        if(sp>=0){
            String rest=tag.substring(sp+1);
            int i=0;
            while(i<rest.length()){
                while(i<rest.length()&&Character.isWhitespace(rest.charAt(i)))i++;
                if(i>=rest.length())break;
                int eq=rest.indexOf('=',i);
                if(eq<0)break;
                String key=rest.substring(i,eq).trim().toLowerCase();
                i=eq+1;
                while(i<rest.length()&&Character.isWhitespace(rest.charAt(i)))i++;
                if(i>=rest.length())break;
                char q=rest.charAt(i);
                String val;
                if(q=='"'||q=='\''){
                    int close=rest.indexOf(q,i+1);
                    if(close<0)return null;
                    val=rest.substring(i+1,close);
                    i=close+1;
                } else {
                    int end=i;
                    while(end<rest.length()&&!Character.isWhitespace(rest.charAt(end)))end++;
                    val=rest.substring(i,end);
                    i=end;
                }
                attrs.put(key,val);
            }
        }
        return new Parsed(name,attrs,selfClose);
    }

    public static String decode(String entity){
        if(entity==null)return null;
        return switch(entity){
            case "&lt;" -> "<";
            case "&gt;" -> ">";
            case "&quot;" -> "\"";
            case "&apos;" -> "'";
            case "&amp;" -> "&";
            default -> null;
        };
    }

    static Run applyTags(Run base,Deque<Tag> stack,GuiClasses.GuiInstance g,int px){
        RbxFont font=base.font;
        int size=px;
        double r=base.r;
        double gg=base.g;
        double b=base.b;
        double a=base.a;
        boolean u=false;
        boolean s=false;
        boolean boldTag=false;
        boolean italicTag=false;
        int strokePx=base.strokePx;
        double sr=base.sr;
        double sg=base.sg;
        double sb=base.sb;
        double sa=base.sa;
        boolean mark=false;
        double mr=0;
        double mg=0;
        double mb=0;
        double ma=0;
        boolean upper=false;
        boolean smallcaps=false;
        for(Tag t:stack){
            switch(t.name){
                case "b" -> boldTag=true;
                case "i" -> italicTag=true;
                case "u" -> u=true;
                case "s" -> s=true;
                case "uppercase", "uc" -> upper=true;
                case "smallcaps", "sc" -> smallcaps=true;
                case "font" -> {
                    Map<String,String> at=t.attrs;
                    if(at.containsKey("color")){
                        double[] c=parseColor(at.get("color"));
                        if(c!=null){
                            r=c[0];
                            gg=c[1];
                            b=c[2];
                        }
                    }
                    if(at.containsKey("size")){
                        try{
                            size=Math.max(1,Integer.parseInt(at.get("size")));
                        } catch(NumberFormatException ignored){
                        }
                    }
                    if(at.containsKey("family"))font=new RbxFont(at.get("family"),font.weight==null?400:font.weight.value,font.style==null?0:font.style.value);
                    if(at.containsKey("face")){
                        RbxFont named=GuiFonts.enumFont(at.get("face"));
                        if(named!=null)font=named;
                    }
                    if(at.containsKey("weight")){
                        try{
                            font=new RbxFont(font.family,Integer.parseInt(at.get("weight")),font.style==null?0:font.style.value);
                        } catch(NumberFormatException ignored){
                        }
                    }
                    if(at.containsKey("style")&&at.get("style").equalsIgnoreCase("italic"))font=new RbxFont(font.family,font.weight==null?400:font.weight.value,1);
                    if(at.containsKey("transparency")){
                        try{
                            a=Math.clamp(1-Double.parseDouble(at.get("transparency")),0,1);
                        } catch(NumberFormatException ignored){
                        }
                    }
                }
                case "stroke" -> {
                    Map<String,String> at=t.attrs;
                    if(at.containsKey("color")){
                        double[] c=parseColor(at.get("color"));
                        if(c!=null){
                            sr=c[0];
                            sg=c[1];
                            sb=c[2];
                        }
                    }
                    if(at.containsKey("thickness")){
                        try{
                            strokePx=Math.max(0,Integer.parseInt(at.get("thickness")));
                        } catch(NumberFormatException ignored){
                        }
                    }
                    if(at.containsKey("transparency")){
                        try{
                            sa=Math.clamp(1-Double.parseDouble(at.get("transparency")),0,1);
                        } catch(NumberFormatException ignored){
                        }
                    }
                }
                case "mark" -> {
                    Map<String,String> at=t.attrs;
                    mark=true;
                    if(at.containsKey("color")){
                        double[] c=parseColor(at.get("color"));
                        if(c!=null){
                            mr=c[0];
                            mg=c[1];
                            mb=c[2];
                        }
                    }
                    ma=1;
                    if(at.containsKey("transparency")){
                        try{
                            ma=Math.clamp(1-Double.parseDouble(at.get("transparency")),0,1);
                        } catch(NumberFormatException ignored){
                        }
                    }
                }
            }
        }
        if(boldTag)font=new RbxFont(font.family,700,font.style==null?0:font.style.value);
        if(italicTag)font=new RbxFont(font.family,font.weight==null?400:font.weight.value,1);
        if(smallcaps)size=Math.max(1,(int)(size*0.8));
        Run out=new Run("",font,size,r,gg,b,a,u,s,strokePx,sr,sg,sb,sa,mark,mr,mg,mb,ma);
        return out;
    }

    public static double[] parseColor(String v){
        if(v==null)return null;
        v=v.trim();
        if(v.startsWith("#")){
            try{
                String hex=v.substring(1);
                if(hex.length()==3)hex=""+hex.charAt(0)+hex.charAt(0)+hex.charAt(1)+hex.charAt(1)+hex.charAt(2)+hex.charAt(2);
                if(hex.length()!=6)return null;
                return new double[]{Integer.parseInt(hex.substring(0,2),16)/255.0,Integer.parseInt(hex.substring(2,4),16)/255.0,Integer.parseInt(hex.substring(4,6),16)/255.0};
            } catch(NumberFormatException ex){
                return null;
            }
        }
        if(v.toLowerCase().startsWith("rgb(")&&v.endsWith(")")){
            try{
                String[] parts=v.substring(4,v.length()-1).split(",");
                return new double[]{Integer.parseInt(parts[0].trim())/255.0,Integer.parseInt(parts[1].trim())/255.0,Integer.parseInt(parts[2].trim())/255.0};
            } catch(RuntimeException ex){
                return null;
            }
        }
        return null;
    }

    static String utf8(String vm){
        boolean ascii=true;
        for(int i=0;i<vm.length();i++){
            char c=vm.charAt(i);
            if(c>0xFF)return vm;
            if(c>=0x80)ascii=false;
        }
        if(ascii)return vm;
        try{
            return java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(vm.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1))).toString();
        }catch(java.nio.charset.CharacterCodingException malformed){
            return vm;
        }
    }

    public static void drawPlaceholder(GuiGraphics g,GuiClasses.GuiInstance gui,double alphaMul,double cr,double cg,double cb){
        String ph=(String)gui.value("PlaceholderText");
        if(ph==null||ph.isEmpty())return;
        ph=utf8(ph);
        RbxFont base=baseFont(gui);
        int px=basePx(gui,base);
        RbxColor3 col=(RbxColor3)gui.value("PlaceholderColor3");
        double a=1-((Double)gui.value("TextTransparency"));
        Run r=new Run(ph,base,px,col.r,col.g,col.b,a,false,false,0,0,0,0,0,false,0,0,0,0);
        double lineHeight=Math.max(0.05,((Double)gui.value("LineHeight")));
        boolean wrapped=Boolean.TRUE.equals(gui.value("TextWrapped"));
        double boxW=Math.max(0,gui.absW-gui.padL-gui.padR);
        List<Line> lines=layoutRuns(List.of(r),boxW,px,lineHeight,wrapped,true,gui);
        draw(g,gui,new Shaped(lines,0,0,true,ph),alphaMul,cr,cg,cb);
    }

    public static void draw(GuiGraphics g,GuiClasses.GuiInstance gui,Shaped shaped,double alphaMul,double cr,double cg,double cb){
        if(shaped.lines.isEmpty())return;
        String xa=gui.text("TextXAlignment");
        String ya=gui.text("TextYAlignment");
        double areaW=Math.max(0,gui.absW-gui.padL-gui.padR);
        double areaH=Math.max(0,gui.absH-gui.padT-gui.padB);
        double totalH=0;
        for(Line l:shaped.lines)totalH+=l.height;
        boolean exact=UiStyle.modern();
        double startY=gui.absY+gui.padT;
        if(exact)startY=snap(startY+(ya.equals("Center")?(areaH-totalH)/2:ya.equals("Bottom")?areaH-totalH:0));
        else if(ya.equals("Center"))startY+=Math.round((areaH-totalH)/2);
        else if(ya.equals("Bottom"))startY+=Math.round(areaH-totalH);
        double y=startY;
        for(Line l:shaped.lines){
            double startX=gui.absX+gui.padL;
            if(exact)startX=xa.equals("Center")?snap(startX+areaW/2)-Math.floor(Math.ceil(l.width)/2):xa.equals("Right")?snap(startX+areaW-Math.ceil(l.width)):snap(startX);
            else if(xa.equals("Center"))startX+=Math.round((areaW-l.width)/2);
            else if(xa.equals("Right"))startX+=Math.round(areaW-l.width);
            drawLine(g,gui,l,startX,y,totalH,alphaMul,cr,cg,cb);
            y+=l.height;
        }
    }

    static double snap(double v){return Math.floor(v+.5);}

    static void drawLine(GuiGraphics g,GuiClasses.GuiInstance gui,Line line,double x,double y,double totalH,double alphaMul,double cr,double cg,double cb){
        double cursor=x;
        GuiClasses.GuiInstance grad=GuiMods.gradient(gui);
        for(int i=0;i<line.runs.size();i++){
            Run r=line.runs.get(i);
            double w=runWidth(r);
            var seq=i<line.seqs.size()?line.seqs.get(i):null;
            double[] t={1,1,1,1};
            if(grad!=null)t=GuiMods.sample(grad,(cursor+w/2-gui.absX)/Math.max(1e-6,gui.absW),(y+line.height/2-gui.absY)/Math.max(1e-6,gui.absH));
            if(seq==null)drawAwt(g,r,r.text,cursor,y,line.height,w,alphaMul*t[3],cr*t[0],cg*t[1],cb*t[2]);
            else drawMc(g,r,seq,cursor,y,line.height,w,alphaMul*t[3],cr*t[0],cg*t[1],cb*t[2]);
            cursor+=w;
        }
    }

    static void drawMc(GuiGraphics g,Run r,net.minecraft.util.FormattedCharSequence seq,double x,double y,double lineH,double w,double alphaMul,double cr,double cg,double cb){
        String text=r.text;
        if(text.isEmpty())return;
        double a=Math.clamp(r.a*alphaMul,0,1);
        double rr=Math.clamp(r.r*cr,0,1);
        double gg=Math.clamp(r.g*cg,0,1);
        double bb=Math.clamp(r.b*cb,0,1);
        String ship=shippedWeight(r.font);
        boolean italic=isItalic(r.font)&&systemFont(r.font)==null&&!PlaceFonts.realItalic(r.font);
        if(ship==null&&systemFont(r.font)!=null){
            drawAwt(g,r,text,x,y,lineH,w,alphaMul,cr,cg,cb);
            return;
        }
        if(ship==null)ship="regular";
        int bake=bakeLimit(ship);
        if(r.px>bake){
            double k=r.px/(double)bake;
            g.pose().pushPose();
            g.pose().translate((float)x,(float)(y+(lineH-r.px)/2.0),0);
            g.pose().scale((float)k,(float)k,1);
            drawMc(g,withPx(r,bake),seq,0,0,bake,w/k,alphaMul,cr,cg,cb);
            g.pose().popPose();
            return;
        }
        boolean bold=isBold(r.font);
        double asc=runAscent(r);
        double top=y+(lineH-r.px)/2.0;
        double baseline=top+asc;
        int textY=(int)Math.round(top)+(PlaceFonts.isTag(ship)?PlaceFonts.baselineShift(ship,r.px):0);
        if(r.mark&&r.ma*alphaMul>0.003){
            int ma=(int)Math.round(Math.clamp(r.ma*alphaMul,0,1)*255);
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(y),(int)Math.round(x+w),(int)Math.round(y+lineH),(ma<<24)|(((int)(Math.clamp(r.mr*cr,0,1)*255))<<16)|(((int)(Math.clamp(r.mg*cg,0,1)*255))<<8)|((int)(Math.clamp(r.mb*cb,0,1)*255)));
        }
        var seq2=seq;
        int color=((int)Math.round(a*255)<<24)|((int)(rr*255)<<16)|((int)(gg*255)<<8)|((int)(bb*255));
        Runnable fill=()->{
            if(a>0.003)UiDraw.flatText(g,seq2,(int)Math.round(x),textY,(int)Math.max(1,Math.round(w)),r.px,r.px,color,XAlign.LEFT,YAlign.TOP);
        };
        Runnable stroke=()->{
            double sal=Math.clamp(r.sa*alphaMul,0,1);
            if(sal<=0.05||r.strokePx<=0)return;
            int scol=((int)Math.round(sal*255)<<24)|((int)(Math.clamp(r.sr*cr,0,1)*255)<<16)|((int)(Math.clamp(r.sg*cg,0,1)*255)<<8)|((int)(Math.clamp(r.sb*cb,0,1)*255));
            if(r.strokePx<=1)UiDraw.stroked(g,seq2,(int)Math.round(x),textY,(int)Math.max(1,Math.round(w)),r.px,r.px,color,scol,XAlign.LEFT,YAlign.TOP);
            else for(int[] o:new int[][]{{-1,-1},{0,-1},{1,-1},{-1,0},{1,0},{-1,1},{0,1},{1,1}})UiDraw.flatText(g,seq2,(int)Math.round(x)+o[0],textY+o[1],(int)Math.max(1,Math.round(w)),r.px,r.px,scol,XAlign.LEFT,YAlign.TOP);
        };
        double ul=Math.clamp(lineH,1,100000);
        Runnable deco=()->{
            if(r.underline&&a>0.003){
                int uh=(int)Math.max(1,Math.round(r.px/16.0));
                UiDraw.fill(g,(int)Math.round(x),(int)Math.round(baseline+1),(int)Math.round(x+w),(int)Math.round(baseline+1)+uh,color);
            }
            if(r.strike&&a>0.003){
                int sh=(int)Math.max(1,Math.round(r.px/16.0));
                int sy=(int)Math.round(y+ul/2.0);
                UiDraw.fill(g,(int)Math.round(x),sy,(int)Math.round(x+w),sy+sh,color);
            }
        };
        if(!italic){
            stroke.run();
            fill.run();
            deco.run();
            return;
        }
        g.pose().pushPose();
        g.pose().translate(0,(float)baseline,0);
        g.pose().mulPose(new org.joml.Matrix4f().m10(-SLANT));
        g.pose().translate(0,(float)-baseline,0);
        try{
            stroke.run();
            fill.run();
            deco.run();
        } finally{
            g.pose().popPose();
        }
    }

    static void drawAwt(GuiGraphics g,Run r,String text,double x,double y,double lineH,double w,double alphaMul,double cr,double cg,double cb){
        Font font=awtFont(r.font,r.px,RobloxFonts.density());
        if(font==null)return;
        String key="t|"+font.getFamily()+"|"+font.getStyle()+"|"+font.getSize()+"|"+r.strokePx+"|"+text;
        Baked baked;
        synchronized(BAKED){baked=BAKED.get(key);}
        if(baked==null){
            baked=bake(key,font,text,r.strokePx);
            if(baked==null)return;
            synchronized(BAKED){BAKED.put(key,baked);}
        }
        float density=RobloxFonts.density();
        double dw=baked.w/density;
        double dh=baked.h/density;
        double asc=baked.ascent/density;
        double top=y+(lineH-r.px)/2.0;
        double baseline=top+asc;
        double dx=x;
        double dy=baseline-baked.ascent/density;
        if(r.mark&&r.ma*alphaMul>0.003){
            int ma=(int)Math.round(Math.clamp(r.ma*alphaMul,0,1)*255);
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(y),(int)Math.round(x+w),(int)Math.round(y+lineH),(ma<<24)|(((int)(Math.clamp(r.mr*cr,0,1)*255))<<16)|(((int)(Math.clamp(r.mg*cg,0,1)*255))<<8)|((int)(Math.clamp(r.mb*cb,0,1)*255)));
        }
        g.flush();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        try{
            double sal=Math.clamp(r.sa*alphaMul,0,1);
            if(sal>0.003&&r.strokePx>0){
                RenderSystem.setShaderColor((float)Math.clamp(r.sr*cr,0,1),(float)Math.clamp(r.sg*cg,0,1),(float)Math.clamp(r.sb*cb,0,1),(float)sal);
                for(int[] o:offsets(r.strokePx)){
                    g.blit(baked.loc,(int)Math.round(dx)+o[0],(int)Math.round(dy)+o[1],(int)Math.max(1,(int)Math.round(dw)),(int)Math.max(1,(int)Math.round(dh)),0,0,baked.w,baked.h,baked.w,baked.h);
                }
            }
            double a=Math.clamp(r.a*alphaMul,0,1);
            if(a>0.003){
                RenderSystem.setShaderColor((float)Math.clamp(r.r*cr,0,1),(float)Math.clamp(r.g*cg,0,1),(float)Math.clamp(r.b*cb,0,1),(float)a);
                g.blit(baked.loc,(int)Math.round(dx),(int)Math.round(dy),(int)Math.max(1,(int)Math.round(dw)),(int)Math.max(1,(int)Math.round(dh)),0,0,baked.w,baked.h,baked.w,baked.h);
            }
        } finally{
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            g.flush();
        }
        double a2=Math.clamp(r.a*alphaMul,0,1);
        int color=((int)Math.round(a2*255)<<24)|((int)(Math.clamp(r.r*cr,0,1)*255)<<16)|((int)(Math.clamp(r.g*cg,0,1)*255)<<8)|((int)(Math.clamp(r.b*cb,0,1)*255));
        if(r.underline&&a2>0.003){
            int uh=(int)Math.max(1,Math.round(r.px/16.0));
            UiDraw.fill(g,(int)Math.round(x),(int)Math.round(baseline+1),(int)Math.round(x+w),(int)Math.round(baseline+1)+uh,color);
        }
        if(r.strike&&a2>0.003){
            int sh=(int)Math.max(1,Math.round(r.px/16.0));
            int sy=(int)Math.round(y+lineH/2.0);
            UiDraw.fill(g,(int)Math.round(x),sy,(int)Math.round(x+w),sy+sh,color);
        }
    }

    static int[][] offsets(int t){
        if(t<=1)return new int[][]{{-1,-1},{1,-1},{-1,1},{1,1}};
        return new int[][]{{-1,-1},{0,-1},{1,-1},{-1,0},{1,0},{-1,1},{0,1},{1,1}};
    }

    static Baked bake(String key,Font font,String text,int strokePx){
        try{
            float density=RobloxFonts.density();
            BufferedImage scratch=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
            Graphics2D gm=scratch.createGraphics();
            gm.setFont(font);
            FontMetrics fm=gm.getFontMetrics();
            int sw=fm.stringWidth(text);
            int sh=fm.getAscent()+fm.getDescent();
            gm.dispose();
            if(sw<=0||sh<=0)return null;
            int pad=Math.max(1,strokePx)+1;
            BufferedImage image=new BufferedImage(sw+pad*2,sh+pad*2,BufferedImage.TYPE_INT_ARGB);
            Graphics2D gg=image.createGraphics();
            gg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gg.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            gg.setFont(font);
            gg.setColor(java.awt.Color.WHITE);
            gg.drawString(text,pad,pad+fm.getAscent());
            gg.dispose();
            long bytes=(long)image.getWidth()*image.getHeight()*6;
            synchronized(BAKED){
                if(bakedBytes+bytes>48L*1024*1024)return null;
                bakedBytes+=bytes;
            }
            NativeImage nativeImage=new NativeImage(image.getWidth(),image.getHeight(),false);
            for(int yy=0;yy<image.getHeight();yy++)for(int xx=0;xx<image.getWidth();xx++){
                int argb=image.getRGB(xx,yy);
                nativeImage.setPixelRGBA(xx,yy,(argb&0xff00ff00)|(argb>>16&255)|(argb&255)<<16);
            }
            DynamicTexture texture=new DynamicTexture(nativeImage);
            ResourceLocation name=ResourceLocation.fromNamespaceAndPath("roblocraft","luau/text_"+Math.abs(key.hashCode())+"_"+bakedBytes);
            Minecraft.getInstance().getTextureManager().register(name,texture);
            texture.setFilter(true,true);
            Baked b=new Baked();
            b.texture=texture;
            b.loc=name;
            b.w=image.getWidth();
            b.h=image.getHeight();
            b.ascent=pad+fm.getAscent();
            return b;
        } catch(RuntimeException ex){
            return null;
        }
    }
}

