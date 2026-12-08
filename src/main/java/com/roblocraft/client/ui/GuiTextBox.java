package com.roblocraft.client.ui;

import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.GuiLayout;
import com.roblocraft.luau.env.RbxEnv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

public final class GuiTextBox {
    private GuiTextBox() {}

    static long lastEdit;
    static int dragAnchor=-1;

    public static GuiClasses.GuiInstance focused(){
        RbxEnv env=ClientHost.env();
        if(env==null)return null;
        GuiClasses.GuiInstance f=GuiClasses.focusedBox(env);
        if(f!=null&&!f.destroyed())return f;
        return null;
    }

    static boolean ctrlHeld(){
        var mc=Minecraft.getInstance();
        long w=mc.getWindow().getWindow();
        return GLFW.glfwGetKey(w,GLFW.GLFW_KEY_LEFT_CONTROL)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(w,GLFW.GLFW_KEY_RIGHT_CONTROL)==GLFW.GLFW_PRESS;
    }

    static boolean shiftHeld(){
        var mc=Minecraft.getInstance();
        long w=mc.getWindow().getWindow();
        return GLFW.glfwGetKey(w,GLFW.GLFW_KEY_LEFT_SHIFT)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(w,GLFW.GLFW_KEY_RIGHT_SHIFT)==GLFW.GLFW_PRESS;
    }

    public static boolean charTyped(int codePoint){
        GuiClasses.GuiInstance box=focused();
        if(box==null)return false;
        if(codePoint=='\r'||codePoint=='\n')return true;
        if(codePoint<32||codePoint==127)return true;
        RbxEnv env=ClientHost.env();
        if(env==null)return true;
        if(!box.bool("TextEditable"))return true;
        String s=new String(Character.toChars(codePoint));
        GuiClasses.insertText(box,s);
        lastEdit=System.nanoTime();
        return true;
    }

    public static boolean handleKey(int glfwKey,int action){
        GuiClasses.GuiInstance box=focused();
        if(box==null)return false;
        if(action==GLFW.GLFW_RELEASE)return true;
        boolean repeat=action==GLFW.GLFW_REPEAT;
        boolean press=action==GLFW.GLFW_PRESS||repeat;
        if(!press)return true;
        RbxEnv env=ClientHost.env();
        if(env==null)return true;
        boolean editable=box.bool("TextEditable");
            boolean multi=box.bool("MultiLine");
            boolean ctrl=ctrlHeld();
            boolean shift=shiftHeld();
            switch(glfwKey){
                case GLFW.GLFW_KEY_ESCAPE:
                case GLFW.GLFW_KEY_ENTER:
                case GLFW.GLFW_KEY_KP_ENTER:
                    return true;
                case GLFW.GLFW_KEY_BACKSPACE:
                    if(editable){GuiClasses.backspace(box,ctrl);lastEdit=System.nanoTime();}
                    return true;
                case GLFW.GLFW_KEY_DELETE:
                    if(editable){GuiClasses.deleteForward(box,ctrl);lastEdit=System.nanoTime();}
                    return true;
                case GLFW.GLFW_KEY_LEFT:
                    GuiClasses.moveCaret(box,-1,ctrl,shift);
                    return true;
                case GLFW.GLFW_KEY_RIGHT:
                    GuiClasses.moveCaret(box,1,ctrl,shift);
                    return true;
                case GLFW.GLFW_KEY_HOME:
                    GuiClasses.homeEnd(box,true,shift);
                    return true;
                case GLFW.GLFW_KEY_END:
                    GuiClasses.homeEnd(box,false,shift);
                    return true;
                case GLFW.GLFW_KEY_UP:
                    if(multi)moveLine(box,-1,shift);
                    return true;
                case GLFW.GLFW_KEY_DOWN:
                    if(multi)moveLine(box,1,shift);
                    return true;
                case GLFW.GLFW_KEY_A:
                    if(ctrl){GuiClasses.selectAll(box);return true;}
                    break;
                case GLFW.GLFW_KEY_C:
                    if(ctrl){copy(box,false);return true;}
                    break;
                case GLFW.GLFW_KEY_X:
                    if(ctrl){copy(box,true);return true;}
                    break;
                case GLFW.GLFW_KEY_V:
                    if(ctrl){paste(box);return true;}
                    break;
                default:
                    break;
            }
            return true;
    }

    static void copy(GuiClasses.GuiInstance box,boolean cut){
            String s=GuiClasses.boxText(box);
            int c=GuiClasses.boxCaret(box);
            int a=GuiClasses.boxAnchor(box);
            if(a<1||a==c)return;
            int lo=Math.min(a,c);
            int hi=Math.max(a,c);
            int len=s.codePointCount(0,s.length());
            if(lo<1)lo=1;
            if(hi>len+1)hi=len+1;
            String sel=s.substring(offset(s,lo-1),offset(s,hi-1));
            Minecraft.getInstance().keyboardHandler.setClipboard(GuiText.utf8(sel));
            if(cut&&box.bool("TextEditable")){
                GuiClasses.backspace(box,false);
                lastEdit=System.nanoTime();
            }
    }

    static int offset(String s,int cp){
        if(cp<=0)return 0;
        int len=s.codePointCount(0,s.length());
        if(cp>=len)return s.length();
        return s.offsetByCodePoints(0,cp);
    }

    static void paste(GuiClasses.GuiInstance box){
            if(!box.bool("TextEditable"))return;
            String clip=Minecraft.getInstance().keyboardHandler.getClipboard();
            if(clip==null||clip.isEmpty())return;
            if(!box.bool("MultiLine"))clip=clip.replaceAll("[\\r\\n]","");
            GuiClasses.insertText(box,clip);
            lastEdit=System.nanoTime();
    }

    static void moveLine(GuiClasses.GuiInstance box,int dir,boolean select){
            String s=GuiClasses.boxText(box);
            int c=GuiClasses.boxCaret(box);
            int a=GuiClasses.boxAnchor(box);
            String[] rows=s.split("\n",-1);
            int idx=c-1;
            int row=0;
            int col=0;
            int acc=0;
            for(int r=0;r<rows.length;r++){
                int rl=rows[r].codePointCount(0,rows[r].length());
                if(idx<=acc+rl){
                    row=r;
                    col=idx-acc;
                    break;
                }
                acc+=rl+1;
                if(r==rows.length-1){row=r;col=rl;}
            }
            int nr=row+dir;
            if(nr<0)nr=0;
            if(nr>=rows.length)nr=rows.length-1;
            int nrl=rows[nr].codePointCount(0,rows[nr].length());
            if(col>nrl)col=nrl;
            int nacc=0;
            for(int r=0;r<nr;r++)nacc+=rows[r].codePointCount(0,rows[r].length())+1;
            int next=nacc+col+1;
            if(select){
                int anchor=(a>=1)?a:c;
                GuiClasses.setCaret(box,next,anchor);
            } else GuiClasses.setCaret(box,next,-1);
    }

    public static void pressAt(double fx,double fy){
        GuiClasses.GuiInstance box=focused();
        if(box==null){dragAnchor=-1;return;}
        double[] c=GuiClasses.canvasXY(box.env,box,fx,fy);
        int caret=caretAt(box,c[0],c[1]);
        GuiClasses.setCaret(box,caret,-1);
        dragAnchor=caret;
    }

    public static void dragTo(double fx,double fy){
        GuiClasses.GuiInstance box=focused();
        if(box==null||dragAnchor<0)return;
        RbxEnv env=ClientHost.env();
        if(env==null)return;
        Object b=env.input.buttons.get("MouseButton1");
        if(!Boolean.TRUE.equals(b))return;
        GuiClasses.GuiInstance press=GuiClasses.guiState(env).press1;
        if(press!=null&&press!=box)return;
        double[] c=GuiClasses.canvasXY(box.env,box,fx,fy);
        int caret=caretAt(box,c[0],c[1]);
        GuiClasses.setCaret(box,caret,dragAnchor);
    }

    static int caretAt(GuiClasses.GuiInstance box,double fx,double fy){
        GuiLayout.sync(box.env);
        GuiText.Shaped sh=GuiText.shaped(box);
        double areaW=box.absW-box.padL-box.padR;
        double areaH=box.absH-box.padT-box.padB;
        double lx=fx-(box.absX+box.padL);
        double ly=fy-(box.absY+box.padT);
        String raw=GuiClasses.boxText(box);
        boolean rich=Boolean.TRUE.equals(box.value("RichText"));
        String eff=raw;
        if(rich){
            eff=sh.content();
        }
        if(sh.lines().isEmpty())return 1;
        String xa=box.text("TextXAlignment");
        double totalH=0;
        for(GuiText.Line l:sh.lines())totalH+=l.height();
        String ya=box.text("TextYAlignment");
        double startY=0;
        if(ya.equals("Center"))startY=(areaH-totalH)/2;
        else if(ya.equals("Bottom"))startY=areaH-totalH;
        int lineIdx=0;
        double y=startY;
        for(int i=0;i<sh.lines().size();i++){
            double h=sh.lines().get(i).height();
            if(ly<y+h||i==sh.lines().size()-1){lineIdx=i;break;}
            y+=h;
        }
        GuiText.Line line=sh.lines().get(lineIdx);
        double startX=0;
        if(xa.equals("Center"))startX=(areaW-line.width())/2;
        else if(xa.equals("Right"))startX=areaW-line.width();
        double rel=lx-startX;
        if(rel<=0){
            int before=0;
            for(int i=0;i<lineIdx;i++)before+=codePoints(lineText(sh.lines().get(i),eff,lineIdx,raw,rich))+1;
            return before+1;
        }
        double acc=0;
        int colCp=0;
        java.util.ArrayList<String> cps=lineCps(line);
        for(String cp:cps){
            double w=widthFor(line,cp);
            if(rel<acc+w/2)break;
            acc+=w;
            colCp++;
        }
        int before=0;
        for(int i=0;i<lineIdx;i++)before+=codePoints(lineText(sh.lines().get(i),eff,lineIdx,raw,rich))+1;
        int total=eff.codePointCount(0,eff.length());
        int caret=before+colCp+1;
        if(rich){
            caret=mapContentToRaw(raw,caret);
        }
        if(caret<1)caret=1;
        if(caret>total+1&&!rich)caret=total+1;
        if(rich){
            int rawLen=raw.codePointCount(0,raw.length());
            if(caret>rawLen+1)caret=rawLen+1;
        }
        return fromDisplay(raw,caret);
    }

    static int toDisplay(String raw,int caret){
        if(caret<=1||GuiText.utf8(raw).equals(raw))return caret;
        String head=GuiText.utf8(raw.substring(0,Math.min(raw.length(),caret-1)));
        return head.codePointCount(0,head.length())+1;
    }

    static int fromDisplay(String raw,int caret){
        String shown=GuiText.utf8(raw);
        if(caret<=1||shown.equals(raw))return caret;
        int cps=Math.min(caret-1,shown.codePointCount(0,shown.length()));
        return shown.substring(0,shown.offsetByCodePoints(0,cps)).getBytes(java.nio.charset.StandardCharsets.UTF_8).length+1;
    }

    static int codePoints(String s){
        return s.codePointCount(0,s.length());
    }

    static String lineText(GuiText.Line line,String eff,int lineIdx,String raw,boolean rich){
        if(!rich)return lineRunsText(line);
        int acc=0;
        StringBuilder sb=new StringBuilder();
        return sb.toString();
    }

    static String lineRunsText(GuiText.Line line){
        StringBuilder sb=new StringBuilder();
        for(GuiText.Run r:line.runs())sb.append(r.text());
        return sb.toString();
    }

    static java.util.ArrayList<String> lineCps(GuiText.Line line){
        java.util.ArrayList<String> out=new java.util.ArrayList<>();
        for(GuiText.Run r:line.runs()){
            r.text().codePoints().forEach(cp->out.add(new String(Character.toChars(cp))));
        }
        return out;
    }

    static double widthFor(GuiText.Line line,String cp){
        for(GuiText.Run r:line.runs()){
            if(r.text().contains(cp))return GuiText.runWidth(new GuiText.Run(cp,r.font(),r.px(),r.r(),r.g(),r.b(),r.a(),r.underline(),r.strike(),r.strokePx(),r.sr(),r.sg(),r.sb(),r.sa(),r.mark(),r.mr(),r.mg(),r.mb(),r.ma()));
        }
        if(!line.runs().isEmpty()){
            GuiText.Run r=line.runs().get(0);
            return GuiText.runWidth(new GuiText.Run(cp,r.font(),r.px(),r.r(),r.g(),r.b(),r.a(),r.underline(),r.strike(),r.strokePx(),r.sr(),r.sg(),r.sb(),r.sa(),r.mark(),r.mr(),r.mg(),r.mb(),r.ma()));
        }
        return 0;
    }

    static int mapContentToRaw(String raw,int contentCaret){
        return Math.min(raw.codePointCount(0,raw.length())+1,contentCaret);
    }

    public static boolean caretVisible(){
        if(System.nanoTime()-lastEdit<600_000_000L)return true;
        return (System.nanoTime()/530_000_000L)%2==0;
    }

    public static void drawCaret(GuiGraphics g,GuiClasses.GuiInstance box){
        RbxEnv env=box.env;
        if(env==null)return;
        if(GuiClasses.focusedBox(env)!=box)return;
        GuiText.Shaped sh=GuiText.shaped(box);
        if(sh.lines().isEmpty())return;
        String raw=GuiClasses.boxText(box);
        int caret=toDisplay(raw,GuiClasses.boxCaret(box));
        int anchor=GuiClasses.boxAnchor(box);
        if(anchor>=1)anchor=toDisplay(raw,anchor);
        boolean hasSel=anchor>=1&&anchor!=caret;
        String xa=box.text("TextXAlignment");
        String ya=box.text("TextYAlignment");
        double totalH=0;
        for(GuiText.Line l:sh.lines())totalH+=l.height();
        double startY=box.absY+box.padT;
        if(ya.equals("Center"))startY+=Math.round((box.absH-box.padT-box.padB-totalH)/2);
        else if(ya.equals("Bottom"))startY+=Math.round(box.absH-box.padT-box.padB-totalH);
        double y=startY;
        int lo=hasSel?Math.min(anchor,caret):-1;
        int hi=hasSel?Math.max(anchor,caret):-1;
        int acc=1;
        for(GuiText.Line line:sh.lines()){
            String txt=lineRunsText(line);
            int ll=txt.codePointCount(0,txt.length());
            double startX=box.absX+box.padL;
            if(xa.equals("Center"))startX+=Math.round((box.absW-box.padL-box.padR-line.width())/2);
            else if(xa.equals("Right"))startX+=Math.round(box.absW-box.padL-box.padR-line.width());
            if(hasSel){
                int s0=Math.max(lo,acc);
                int s1=Math.min(hi,acc+ll);
                if(s0<s1){
                    double x0=startX+widthOf(line,s0-acc);
                    double x1=startX+widthOf(line,s1-acc);
                    UiDraw.fill(g,(int)Math.round(x0),(int)Math.round(y),(int)Math.round(x1),(int)Math.round(y+line.height()),0x803A9DFF);
                }
            }
            if(caret>=acc&&caret<=acc+ll&&caretVisible()){
                double cx=startX+widthOf(line,caret-acc);
                com.roblocraft.luau.env.types.RbxColor3 col=(com.roblocraft.luau.env.types.RbxColor3)box.value("TextColor3");
                int color=0xFF000000|(((int)(Math.clamp(col.r,0,1)*255))<<16)|(((int)(Math.clamp(col.g,0,1)*255))<<8)|((int)(Math.clamp(col.b,0,1)*255));
                UiDraw.fill(g,(int)Math.round(cx),(int)Math.round(y),(int)Math.round(cx+1),(int)Math.round(y+line.height()),color);
            }
            acc+=ll+1;
            y+=line.height();
            String shown=GuiText.utf8(raw);
            if(acc>shown.codePointCount(0,shown.length())+1&&!box.bool("MultiLine"))break;
        }
    }

    static double widthOf(GuiText.Line line,int cps){
        if(cps<=0)return 0;
        java.util.ArrayList<String> all=lineCps(line);
        if(cps>all.size())cps=all.size();
        double w=0;
        for(int i=0;i<cps;i++)w+=widthFor(line,all.get(i));
        return w;
    }
}
