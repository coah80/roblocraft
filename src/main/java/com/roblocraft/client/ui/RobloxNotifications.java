package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.world.item.ItemStack;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import java.util.*;

public final class RobloxNotifications {
    private record Layout(float height,float titleY,float titleH,float textY,float textH,String text,String extra,float extraH,boolean titleWraps){}
    private static final class Notice {
        Layout layout;
        float height(){if(!UiStyle.modern())return 64;if(layout==null)layout=layoutOf(content());return layout.height();}
        final Toast toast;
        final ToastContent.Content posted;
        final double duration;
        double ready=-1,begin,start,exit=-1,y,fromY,targetY,move;
        Notice(Toast toast){this.toast=toast;posted=null;duration=5;}
        Notice(ToastContent.Content posted,double duration){toast=null;this.posted=posted;this.duration=duration;}
        ToastContent.Content content(){return toast!=null?((ToastContent)toast).roblocraft$content():posted;}
        double y(double now){double t=Math.clamp((now-move)/.35,0,1);return fromY+(targetY-fromY)*ease(t);}
        void move(double target,double now){fromY=y(now);targetY=target;move=now;}
    }
    private static final List<Notice> active=new ArrayList<>();
    private static final List<Notice> exiting=new ArrayList<>();
    private static double lastInsert;
    private static final Deque<Notice> waiting=new ArrayDeque<>();
    private static String message;
    private static double messageAt,messageFor;
    private static double clock(){return System.nanoTime()/1e9;}
    private static double ease(double t){return (1-Math.cos(t*Math.PI))/2;}
    public static void add(Toast toast){if(toast instanceof ToastContent){waiting.addLast(new Notice(toast));promote(clock());}}
    /** NotificationScript2 sendNotifcation without a Minecraft toast: an icon-less notice with its own duration (Graphics Quality uses 2 s). */
    public static void post(String title,String text,double seconds){waiting.addLast(new Notice(new ToastContent.Content(title,text,ItemStack.EMPTY),seconds));promote(clock());}
    /** CoreGuiService::displayOnScreenMessage: a 50% black label at the bottom right, shown for {@code seconds}. */
    public static void message(String text,double seconds){message=text;messageAt=clock();messageFor=seconds;}
    public static <T extends Toast> T find(Class<? extends T> type,Object token){for(var n:active)if(n.toast!=null&&type.isInstance(n.toast)&&n.toast.getToken().equals(token))return type.cast(n.toast);for(var n:waiting)if(n.toast!=null&&type.isInstance(n.toast)&&n.toast.getToken().equals(token))return type.cast(n.toast);return null;}
    public static void clear(){active.clear();exiting.clear();waiting.clear();lastInsert=0;message=null;}
    /** The 5 s delay starts when a notice first clears the "fewer than 3 shown" check, before the 0.35 s spacing wait (NotificationScript2.lua:249-256). */
    private static void promote(double now){
        boolean changed=false;
        while(active.size()<3&&!waiting.isEmpty()){var n=waiting.peekFirst();if(n.ready<0)n.ready=now;if(now-lastInsert<.35)break;waiting.removeFirst();if(n.content().hidden())continue;n.begin=n.ready;n.start=now;n.y=n.fromY=n.targetY=-68;n.move=now;active.add(n);changed=true;lastInsert=now;}
        if(changed)restack(now);
    }
    private static void restack(double now){
        float offset=0;int pos=1;
        for(int i=active.size()-1;i>=0;i--){var n=active.get(i);offset+=n.height();n.move(-(offset+pos*4),now);pos++;}
    }
    private static boolean iconOf(ToastContent.Content c){return !c.item().isEmpty()||c.tutorial()!=null;}
    private static int textLines(String s,int width){return UiDraw.split(s,14,false,width).size();}
    private static Layout layoutOf(ToastContent.Content c){
        boolean icon=iconOf(c);int width=icon?128:184;float h=64,ty=-18,th=18,by=1,bh=28,extraH=0;String text=c.text(),extra=null;boolean wraps=false;
        if(UiDraw.width(c.title(),18,true)>width){
            wraps=true;float add=Math.min(UiDraw.split(c.title(),18,true,width).size()*18-th,36-th);th+=add;ty-=add/2;by+=add/2;h+=add;
            if(icon){bh-=14;ty+=5;by+=5;h-=18;}
        }
        int lines=textLines(text,width);
        if(lines*14>bh){
            if(!icon){float add=Math.min(lines*14-bh,56-bh);bh+=add;ty-=add/2;by-=add/2;h+=add;}
            else{
                for(int i=text.length()-2;i>=1;i--)if(text.charAt(i)==' '&&textLines(text.substring(0,i),width)*14<=bh){extra=text.substring(i+1);text=text.substring(0,i);break;}
                if(extra!=null){extraH=Math.min(textLines(extra,184)*14,56-bh);ty-=extraH/2;by-=extraH/2;h+=extraH;}
            }
        }
        lines=textLines(text,width);
        if(wraps&&lines*14<bh){float sub=bh-lines*14;bh-=sub;ty+=sub/2;by+=sub/2;h-=sub;}
        return new Layout(h,ty,th,by,bh,text,extra,extraH,wraps);
    }
    private static List<String> clipped(String s,int size,boolean bold,int width,int max){
        var out=new ArrayList<String>();var ranges=com.roblocraft.client.ui.modern.ModernChat.ChatWindowWrap.wrap(s,width,part->UiDraw.width(part,size,bold));
        for(int i=0;i<Math.min(max,ranges.size());i++){
            var r=ranges.get(i);String line=s.substring(r[0],r[1]);
            if(i==max-1&&ranges.size()>max){while(!line.isEmpty()&&UiDraw.width(line+"...",size,bold)>width)line=line.substring(0,line.length()-1);line+="...";}
            out.add(line);
        }
        return out;
    }
    private static void modern(GuiGraphics g,Notice n,ToastContent.Content c,float fx,float fy,int bg){
        n.height();Layout l=n.layout;boolean icon=iconOf(c);
        com.roblocraft.client.ui.modern.ModernDraw.fill(g,fx,fy,fx+200,fy+l.height(),bg);
        int x=snap(fx),left=x+(icon?64:8),width=icon?128:184;float mid=fy+l.height()*.5f;XAlign align=icon?XAlign.LEFT:XAlign.CENTER;
        int titleTop=snap(mid+l.titleY()),titleH=(int)l.titleH();
        if(!l.titleWraps())UiDraw.flatText(g,c.title(),left,titleTop,width,titleH,18,0xFFF7F7F7,true,align,YAlign.CENTER);
        else{var lines=clipped(c.title(),18,true,width,Math.max(1,titleH/18));int top=titleTop+(titleH-lines.size()*18)/2;for(String line:lines){UiDraw.flatText(g,line,left,top,width,18,18,0xFFF7F7F7,true,align,YAlign.TOP);top+=18;}}
        int textH=(int)l.textH();
        UiDraw.wrappedFlat(g,l.text(),left,snap(mid+l.textY()),width,textH,14,0xFFEBEBEB,false,align,YAlign.TOP,Math.max(1,textH/14));
        if(l.extra()!=null){int top=snap(mid+l.textY()+l.textH());for(String line:clipped(l.extra(),14,false,184,Math.max(1,(int)l.extraH()/14))){UiDraw.flatText(g,line,x+8,top,184,14,14,0xFFEBEBEB,false,XAlign.LEFT,YAlign.TOP);top+=14;}}
        if(icon){g.pose().pushPose();g.pose().translate(x+8,snap(fy)+8,0);if(c.tutorial()!=null){g.pose().scale(2.4f,2.4f,1);c.tutorial().render(g,0,0);}else{g.pose().scale(3,3,1);g.renderFakeItem(c.item(),0,0);}g.pose().popPose();}
    }
    private static int snap(float v){return (int)Math.floor(v+.5f);}
    public static void render(GuiGraphics g){
        double now=clock();exiting.removeIf(n->now-n.exit>=.35);boolean removed=false;
        for(var it=active.iterator();it.hasNext();){var n=it.next();if(now-n.begin>=n.duration||n.content().hidden()){n.exit=now;n.fromY=n.targetY=n.y(now);exiting.add(n);it.remove();removed=true;}}
        if(removed)restack(now);
        promote(now);var visible=new ArrayList<>(exiting);visible.addAll(active);
        int w=UiDraw.width(),h=UiDraw.height(),inset=CoreGui.inset(),base=inset+Math.round(.5f*(h-inset))+Math.round(.42f*(h-inset));boolean modern=UiStyle.modern();float bottom=inset+.92f*(h-inset);int bg=modern?0x66000000:0x4D000000;
        for(var n:visible){var content=n.content();
            double slide=n.exit>=0?ease(Math.clamp((now-n.exit)/.35,0,1)):1-ease(Math.clamp((now-n.start)/.35,0,1));
            if(modern){modern(g,n,content,w-204+(float)(slide*(n.exit>=0?200:204)),bottom+(float)n.y(now),bg);continue;}
            int x=w-204+(int)Math.round(slide*(n.exit>=0?200:204)),y=base+(int)Math.round(n.y(now));
            UiDraw.fill(g,x,y,x+200,y+64,bg);boolean icon=!content.item().isEmpty()||content.tutorial()!=null;int tx=x+(icon?64:8),tw=icon?136:184;
            UiDraw.fittedFlat(g,content.title(),icon?tx:x,y+11,icon?tw:200,18,18,0xFFF7F7F7,true,icon?XAlign.LEFT:XAlign.CENTER,YAlign.CENTER);
            UiDraw.wrappedFlat(g,content.text(),icon?tx:x+10,y+33,icon?tw:180,28,14,0xFFEBEBEB,false,icon?XAlign.LEFT:XAlign.CENTER,YAlign.TOP,2);
            if(icon){g.pose().pushPose();g.pose().translate(x+8,y+8,0);if(content.tutorial()!=null){g.pose().scale(2.4f,2.4f,1);content.tutorial().render(g,0,0);}else{g.pose().scale(3,3,1);g.renderFakeItem(content.item(),0,0);}g.pose().popPose();}
        }
        if(message!=null&&now-messageAt>=messageFor)message=null;
        if(message!=null){int tw=UiDraw.width(message,12,false),x=w-tw,y=h-41-Math.round(41*1.55f);UiDraw.fill(g,x,y,w,y+41,0x80000000);UiDraw.flatText(g,message,x,y,tw,41,12,0xFFFFFFFF,false,XAlign.CENTER,YAlign.CENTER);}
    }
}
