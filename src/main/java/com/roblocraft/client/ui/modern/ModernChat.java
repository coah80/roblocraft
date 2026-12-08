package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public final class ModernChat {
    private ModernChat(){}
    public static int BACKGROUND=0x191B1D,TEXT_SIZE=14;
    public static final int PADDING=8,MAX_WIDTH=475,MAX_HEIGHT=275,CAP=8,BOX_RADIUS=20,TEXT_PAD_X=22,TEXT_PAD_Y=11,BOX_RESERVE=50,SEND=32,SEND_ICON=20,LIST_RIGHT=42,DOT=48,DOT_ICON=24,MENU_W=290,MENU_H=48,MENU_ICON=24,MENU_TEXT=20,MENU_LABEL_X=60,ENTRY=30,PLACEHOLDER=0xB2B2B2;
    public static final double BACKGROUND_FADE=3.5,TEXT_FADE=30,WINDOW_ALPHA=.7,BAR_ALPHA=.8,STROKE_ALPHA=.5,FADE_SPRING=8,SCROLL_SPRING=28,WHEEL_STEP=100,ROWS_HIDE_AT=.85;
    public static final String PLACEHOLDER_TEXT="To chat click here or press / key";
    private static final int INFO_SIZE=12,INFO_WEIGHT=600,INFO_COLOR=0xD4D4D4,BODY_WEIGHT=500,BODY_COLOR=0xFFFFFF;
    private static final int[][] DIAGONALS={{-1,-1},{1,-1},{-1,1},{1,1}};
    private static final int THUMB_W=8,THUMB_INSET=3,THUMB_TINT=0xD0D9FB,ZONE_NONE=0,ZONE_BAR=1,ZONE_WINDOW=2;
    private static final double THUMB_ALPHA=.5;
    private static final float[][] THUMB_CAP={{0,.11f,.2f,.23f},{.04f,.48f,.75f,.78f},{.37f,.89f,1,1},{.88f,.98f,1,1}};
    public static ChatTransport transport=new ChatTransport.Legacy();
    private record Frag(FormattedCharSequence text,float x,float width,ChatRichText.Span span){}
    private record Line(List<Frag> frags,int height,int ascent){}
    private record Row(List<Line> lines,int height){}
    private static long lastActivity=System.nanoTime(),lastMessage=System.nanoTime(),scrollAt=System.nanoTime(),openedAt,caretSwap;
    private static double bgT,textT;
    private static int content,unread,messageCount,seenCount,lastWidth,lastHeight,hoverZone,pendingRows;
    private static float viewH,scroll,scrollFrom;
    private static boolean focused,caretShown,dotMenu,hudFocused;
    public static int cursor;
    private static final List<String> HISTORY=new ArrayList<>();
    private static int historyPos=-1;
    private static String historyBuffer="";
    private static int autoIndex;
    private static List<ChatTransport.Command> auto=List.of();
    private static final Map<String,Row> ROWS=new HashMap<>();

    public static int left(){return 8;}
    public static int top(){return CoreGui.inset()+4;}
    public static int width(){return Math.min(MAX_WIDTH,(int)Math.round(UiDraw.width()*.4));}
    public static float windowHeight(){return Math.min(MAX_HEIGHT,(UiDraw.height()-CoreGui.inset())*.25f);}
    static int boxHeight(){int lines=Math.max(1,barLines().size());return lines*TEXT_SIZE+TEXT_PAD_Y*2;}
    static int barHeight(){return PADDING+boxHeight()+1;}
    public static int windowTop(){return top()+CAP;}
    public static float barTop(){return windowTop()+windowHeight();}
    public static float bottom(){return barTop()+barHeight()+CAP;}
    private static float maxScroll(){return Math.max(0,content-viewH);}
    public static void fontsChanged(){ROWS.clear();}
    static void refresh(){
        var view=com.roblocraft.luau.client.ClientHost.chatView();
        if(view==null||!view.modern){BACKGROUND=0x191B1D;TEXT_SIZE=14;return;}
        BACKGROUND=view.windowBg;TEXT_SIZE=Math.clamp(view.textSize,8,48);
    }
    public static boolean visible(){refresh();var view=com.roblocraft.luau.client.ClientHost.chatView();boolean window=view==null||!view.modern||view.window;return window&&CoreGui.chat&&CoreGui.active()&&UiStyle.modern();}
    public static boolean focused(){return focused;}
    public static int unread(){return CoreGui.chat?0:unread;}
    public static void join(){reset();scroll=0;}
    public static void disconnect(){reset();ROWS.clear();}
    private static void reset(){long n=System.nanoTime();lastActivity=n;lastMessage=n;scroll=0;scrollFrom=0;pendingRows=0;unread=0;messageCount=seenCount=0;focused=false;dotMenu=false;auto=List.of();HISTORY.clear();historyPos=-1;}
    public static void added(boolean silently){
        if(!silently){messageCount++;if(!CoreGui.chat)unread++;}
        pendingRows++;
        if(!silently)lastMessage=System.nanoTime();
    }
    public static void toggled(){if(CoreGui.chat){unread=0;touch();}else dotMenu=false;}
    static void touch(){lastActivity=System.nanoTime();lastMessage=lastActivity;}
    public static void open(char opening){var mc=Minecraft.getInstance();if(!CoreGui.chat){CoreGui.chat=true;toggled();}mc.setScreen(new ModernChatScreen(opening));}
    static void focusGained(){focused=true;touch();cursor=ChatInput.draft.length();caretShown=false;caretSwap=System.nanoTime();openedAt=System.nanoTime();historyPos=HISTORY.size();historyBuffer="";updateAuto();}
    static void focusLost(){focused=false;dotMenu=false;touch();auto=List.of();}
    private static int menuX(){return left()+width()+PADDING;}
    private static boolean inside(int x,int y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
    private static boolean overDots(int x,int y){return inside(x,y,left()+width()-DOT,top(),DOT,DOT);}
    private static boolean overReport(int x,int y){return dotMenu&&inside(x,y,menuX(),top(),MENU_W,MENU_H);}
    public static boolean over(int x,int y){return visible()&&(x>=left()&&x<left()+width()&&y>=top()&&y<bottom()||overReport(x,y));}
    private static boolean overWindow(int x,int y){return visible()&&x>=left()&&x<left()+width()&&y>=windowTop()&&y<barTop();}
    private static int zoneAt(int x,int y){if(!over(x,y))return ZONE_NONE;return y<barTop()||overReport(x,y)?ZONE_WINDOW:ZONE_BAR;}
    public static void closeMenu(){dotMenu=false;}
    static boolean menuClick(int x,int y){
        if(overReport(x,y)){dotMenu=false;Minecraft.getInstance().setScreen(new ModernMenu(ModernMenu.Tab.REPORT));return true;}
        if(overDots(x,y)){dotMenu=!dotMenu;return true;}
        dotMenu=false;return false;
    }
    public static boolean click(int x,int y){
        if(!visible())return false;
        if(menuClick(x,y))return true;
        if(x>=left()&&x<left()+width()&&y>=barTop()&&y<barTop()+barHeight()){open('\0');return true;}
        return over(x,y);
    }
    public static boolean wheel(int x,int y,double dy){
        if(!overWindow(x,y)||dy==0)return false;
        scrollFrom=scrollShown();scrollAt=System.nanoTime();scroll=Math.clamp(scroll+(float)(dy*WHEEL_STEP),0,maxScroll());return true;
    }
    public static boolean pagingKey(int key){
        if(!visible())return false;
        int page=Math.max(1,(int)viewH);
        switch(key){case GLFW.GLFW_KEY_PAGE_UP->scroll=Math.min(maxScroll(),scroll+page);case GLFW.GLFW_KEY_PAGE_DOWN->scroll=Math.max(0,scroll-page);case GLFW.GLFW_KEY_HOME->scroll=maxScroll();case GLFW.GLFW_KEY_END->scroll=0;default->{return false;}}
        touch();return true;
    }
    private static float scrollShown(){double u=(System.nanoTime()-scrollAt)/1e9*SCROLL_SPRING;return (float)(scroll+(scrollFrom-scroll)*(1+u)*Math.exp(-u));}
    private static Row row(CoreGui.Message m,int width){
        String key=width+"|"+TEXT_SIZE+"|"+m.time()+"|"+m.kind()+"|"+m.prefix()+"|"+m.name()+"|"+m.body();
        Row cached=ROWS.get(key);if(cached!=null)return cached;
        if(ROWS.size()>400)ROWS.clear();
        Row r=layout(spans(m),width);ROWS.put(key,r);return r;
    }
    private static List<ChatRichText.Span> spans(CoreGui.Message m){
        var out=new ArrayList<ChatRichText.Span>();var gap=ChatRichText.literal(" ",TEXT_SIZE,BODY_WEIGHT,BODY_COLOR);
        if(m.kind()==CoreGui.Kind.INFO){out.add(ChatRichText.literal(m.body(),INFO_SIZE,INFO_WEIGHT,INFO_COLOR));return out;}
        if(m.prefix()!=null){
            if(!m.prefix().isEmpty()){out.addAll(ChatRichText.parse(m.prefix(),TEXT_SIZE,BODY_WEIGHT,BODY_COLOR));out.add(gap);}
            out.addAll(ChatRichText.parse(m.body(),TEXT_SIZE,BODY_WEIGHT,BODY_COLOR));return out;
        }
        if(!m.name().isEmpty()){out.add(ChatRichText.literal(prefixOf(m),TEXT_SIZE,BODY_WEIGHT,nameColor(m)&0xFFFFFF));out.add(gap);}
        out.add(ChatRichText.literal(m.body(),TEXT_SIZE,BODY_WEIGHT,BODY_COLOR));return out;
    }
    private static FormattedCharSequence sequence(String text,ChatRichText.Span s){return FormattedCharSequence.forward(com.roblocraft.client.ui.ComplexScripts.shape(com.roblocraft.client.ui.EmojiSequences.apply(ModernDraw.ligatures(text,ModernDraw.CHAT))),Style.EMPTY.withFont(ChatFonts.location(s.size(),s.weight(),s.italic())));}
    private static float pen(FormattedCharSequence text){return RobloxTextRun.width(Minecraft.getInstance().font,text);}
    private static int measure(String text,int[] owner,List<ChatRichText.Span> spans,int a,int b){
        float width=0;
        for(int i=a;i<b;){int j=i;while(j<b&&owner[j]==owner[i])j++;width+=pen(sequence(text.substring(i,j),spans.get(owner[i])));i=j;}
        return (int)Math.ceil(width);
    }
    private static Line line(String text,int[] owner,List<ChatRichText.Span> spans,int a,int b){
        var frags=new ArrayList<Frag>();float x=0;int tallest=0;
        for(int i=a;i<b;){
            int j=i;while(j<b&&owner[j]==owner[i])j++;
            var span=spans.get(owner[i]);var seq=sequence(text.substring(i,j),span);float w=pen(seq);
            frags.add(new Frag(seq,x,w,span));x+=w;tallest=Math.max(tallest,span.size());i=j;
        }
        return new Line(frags,tallest,Math.round(968f*(tallest+1)/1219));
    }
    private static Row layout(List<ChatRichText.Span> spans,int width){
        StringBuilder all=new StringBuilder();for(var s:spans)all.append(s.text());
        String text=all.toString();int[] owner=new int[text.length()];int at=0;
        for(int k=0;k<spans.size();k++)for(int c=0;c<spans.get(k).text().length();c++)owner[at++]=k;
        var lines=new ArrayList<Line>();int height=0,start=0;
        while(true){
            int end=text.indexOf('\n',start),stop=end<0?text.length():end,base=start;String paragraph=text.substring(start,stop);
            if(paragraph.isEmpty()){int size=spans.isEmpty()?TEXT_SIZE:spans.get(owner.length==0?0:owner[Math.min(start,owner.length-1)]).size();lines.add(new Line(List.of(),size,0));height+=size;}
            else for(int[] r:ChatWindowWrap.wrap(paragraph,width,(java.util.function.IntBinaryOperator)(a,b)->measure(text,owner,spans,base+a,base+b))){var made=line(text,owner,spans,base+r[0],base+r[1]);lines.add(made);height+=made.height();}
            if(end<0)break;start=end+1;
        }
        return new Row(lines,height);
    }
    private static void drawRow(GuiGraphics g,Row r,float x,float y,double keep){
        float top=y;
        for(var line:r.lines()){float ly=ModernDraw.snap(top);for(var f:line.frags())if(f.span().markAlpha()>0)ModernDraw.fill(g,x+f.x(),ly,x+f.x()+f.width(),ly+line.height(),ModernDraw.alpha(f.span().markColor(),f.span().markAlpha()*keep));top+=line.height();}
        top=y;
        for(var line:r.lines()){float py=ModernDraw.snap(top)+line.ascent()-7;for(var f:line.frags())stroke(g,f,x+f.x(),py,keep);top+=line.height();}
        top=y;
        for(var line:r.lines()){float base=ModernDraw.snap(top)+line.ascent();for(var f:line.frags())ink(g,f,x+f.x(),base,keep);top+=line.height();}
    }
    private static void stroke(GuiGraphics g,Frag f,float x,float y,double keep){
        var s=f.span();
        if(s.strokeSize()<0){int c=ModernDraw.alpha(0,STROKE_ALPHA*keep);if(c>>>24>=13)for(int[] o:DIAGONALS)ModernDraw.draw(g,f.text(),x+o[0],y+o[1],c);return;}
        int t=s.strokeSize(),c=ModernDraw.alpha(s.strokeColor(),s.strokeAlpha()*keep);if(t<=0||c>>>24<4)return;
        double reach=(t+.5)*(t+.5);
        for(int dx=-t;dx<=t;dx++)for(int dy=-t;dy<=t;dy++)if((dx!=0||dy!=0)&&dx*dx+dy*dy<=reach)ModernDraw.draw(g,f.text(),x+dx,y+dy,c);
    }
    private static void ink(GuiGraphics g,Frag f,float x,float base,double keep){
        var s=f.span();int c=ModernDraw.alpha(s.color(),s.alpha()*keep);if(c>>>24<4)return;
        ModernDraw.draw(g,f.text(),x,base-7,c);
        float em=(s.size()+1)*1000f/1219;int t=Math.max(1,Math.round(em*.05f));
        if(s.underline()){float u=base+Math.round(em*.1f);ModernDraw.fill(g,x,u,x+f.width(),u+t,c);}
        if(s.strike()){float u=base-Math.round(em*.31f);ModernDraw.fill(g,x,u,x+f.width(),u+t,c);}
    }
    private static int nameColor(CoreGui.Message m){
        if(m.kind()==CoreGui.Kind.WHISPER_TO||m.kind()==CoreGui.Kind.WHISPER_FROM)return 0xFF000000|UiMath.nameColor(m.name());
        return 0xFF000000|CoreGui.playerNameColor(m.name());
    }
    public static void hud(GuiGraphics g){
        var mc=Minecraft.getInstance();
        if(!visible())return;
        hudFocused=mc.screen instanceof ModernChatScreen;
        draw(g,hudFocused);
    }
    static boolean takeHudFocused(){boolean drawn=hudFocused;hudFocused=false;return drawn;}
    private static void update(boolean focus){
        var mc=Minecraft.getInstance();long n=System.nanoTime();
        int zone=ZONE_NONE;
        if(!mc.mouseHandler.isMouseGrabbed()&&(mc.screen==null||focus))zone=zoneAt(CoreGui.uiX(mc.mouseHandler.xpos()),CoreGui.uiY(mc.mouseHandler.ypos()));
        if(zone!=hoverZone){hoverZone=zone;lastActivity=n;}
        if(focus||dotMenu)lastActivity=n;
        bgT=fadeOut((n-lastActivity)/1e9-BACKGROUND_FADE);textT=fadeOut((n-Math.max(lastActivity,lastMessage))/1e9-TEXT_FADE);
        int w=UiDraw.width(),h=UiDraw.height();if(w!=lastWidth||h!=lastHeight){lastWidth=w;lastHeight=h;scroll=0;}
    }
    private static double fadeOut(double t){if(t<=0)return 0;double u=t*FADE_SPRING;return 1-(1+u)*Math.exp(-u);}
    public static void draw(GuiGraphics g,boolean focus){
        update(focus);
        int x=left(),y=top(),w=width(),barH=barHeight();float winH=windowHeight();
        double keep=1-bgT;
        ModernDraw.roundRect(g,x,y,w,CAP+winH+barH+CAP,CAP,ModernDraw.fade(ModernDraw.surface(BACKGROUND,WINDOW_ALPHA),keep));
        messages(g,x,y+CAP,w,winH);
        bar(g,focus,x,y+CAP+winH,w,keep);
        dots(g,x,y,w,keep);
    }
    private static void dots(GuiGraphics g,int x,int y,int w,double keep){
        int dx=x+w-DOT;if(keep*255>=1)ModernDraw.glyph(g,"three-dots-horizontal",dx+(DOT-DOT_ICON)/2f,y+(DOT-DOT_ICON)/2f,DOT_ICON,(float)keep,ModernDraw.CONTENT);
        if(!dotMenu)return;
        int mx=menuX();ModernDraw.roundRect(g,mx,y,MENU_W,MENU_H,CAP,ModernDraw.surface(ModernDraw.CHAT_SURFACE,WINDOW_ALPHA));
        var mc=Minecraft.getInstance();if(overReport(CoreGui.uiX(mc.mouseHandler.xpos()),CoreGui.uiY(mc.mouseHandler.ypos())))ModernDraw.roundRect(g,mx,y,MENU_W,MENU_H,CAP,ModernDraw.STATE_08);
        ModernDraw.glyph(g,"speech-bubble-exclamation",mx+18,y+12,MENU_ICON,1,ModernDraw.EMPHASIS);
        ModernDraw.label(g,"Report abuse",mx+MENU_LABEL_X,y,MENU_W-MENU_LABEL_X,MENU_H,MENU_TEXT,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.CENTER);
    }
    private static void messages(GuiGraphics g,int x,float y,int w,float h){
        if(ChatFonts.stale())ROWS.clear();
        var history=transport.history();int inner=w-PADDING*2-LIST_RIGHT;viewH=h;
        List<Row> rows=new ArrayList<>(history.size());int total=0;
        for(var m:history){var r=row(m,inner);rows.add(r);total+=r.height();}
        if(pendingRows>0){if(scroll>4)for(int i=Math.max(0,rows.size()-pendingRows);i<rows.size();i++)scroll+=rows.get(i).height();pendingRows=0;}
        content=total;scroll=Math.clamp(scroll,0,maxScroll());
        if(textT>=ROWS_HIDE_AT)return;
        double keep=1-textT;float shown=scrollShown();
        ModernDraw.clip(g,x+PADDING,y,x+w,y+h);
        float ty=y+Math.min(0,viewH-content)+shown;
        for(var r:rows){
            if(ty+r.height()>y&&ty<y+h)drawRow(g,r,x+PADDING,ty,keep);
            ty+=r.height();
        }
        ModernDraw.unclip(g);
        if(hoverZone==ZONE_WINDOW&&content>viewH)thumb(g,x+w-PADDING-THUMB_W,y,h,content-h-shown);
    }
    private static void thumb(GuiGraphics g,int x,float y,float h,float pos){
        int top=(int)Math.floor(y+pos*h/content+THUMB_INSET),bottom=(int)Math.floor(y+(pos+h)*h/content-THUMB_INSET),cap=THUMB_CAP.length;
        if(bottom-top<cap*2)bottom=top+cap*2;
        ModernDraw.fill(g,x,top+cap,x+THUMB_W,bottom-cap,ModernDraw.alpha(THUMB_TINT,THUMB_ALPHA));
        for(int r=0;r<cap;r++)for(int i=0;i<THUMB_W;i++){
            float cover=THUMB_CAP[r][Math.min(i,THUMB_W-1-i)];if(cover<=0)continue;
            int c=ModernDraw.alpha(THUMB_TINT,THUMB_ALPHA*cover);
            ModernDraw.fill(g,x+i,top+r,x+i+1,top+r+1,c);ModernDraw.fill(g,x+i,bottom-1-r,x+i+1,bottom-r,c);
        }
    }
    private static String prefixOf(CoreGui.Message m){String lead=switch(m.kind()){case TEAM->"[Team] ";case WHISPER_TO->"[To ";case WHISPER_FROM->"[From ";default->"";};return lead+m.name()+(m.kind()==CoreGui.Kind.WHISPER_TO||m.kind()==CoreGui.Kind.WHISPER_FROM?"]":"")+":";}
    static List<int[]> barLines(){
        String text=ChatInput.draft;int ww=width()-PADDING*2-TEXT_PAD_X-BOX_RESERVE-labelWidth();
        return ChatWindowWrap.wrap(text,TEXT_SIZE,ModernDraw.CHAT,Math.max(40,ww));
    }
    private static int labelWidth(){String label=transport.targetLabel();return label.isEmpty()?0:ModernDraw.width(label,TEXT_SIZE,ModernDraw.CHAT)+PADDING;}
    private static void bar(GuiGraphics g,boolean focus,int x,float y,int w,double keep){
        var view=com.roblocraft.luau.client.ClientHost.chatView();if(view!=null&&view.modern&&!view.input)return;
        float by=y+PADDING;int bx=x+PADDING,bw=w-PADDING*2,bh=boxHeight(),drop=ModernDraw.chatDrop(TEXT_SIZE);
        ModernDraw.roundRect(g,bx,by,bw,bh,BOX_RADIUS,ModernDraw.fade(ModernDraw.surface(view!=null&&view.modern?view.inputBg:BACKGROUND,BAR_ALPHA),keep));
        ModernDraw.roundStroke(g,bx,by,bw,bh,BOX_RADIUS,1,ModernDraw.fade(ModernDraw.STATE_12,keep));
        float tx=bx+TEXT_PAD_X,ty=by+TEXT_PAD_Y;String label=transport.targetLabel();
        if(!label.isEmpty()){ModernDraw.label(g,label,tx,ty+drop,bw,TEXT_SIZE,TEXT_SIZE,ModernDraw.CHAT,ModernDraw.fade(0xFFFFFFFF,focus?1:keep),XAlign.LEFT,YAlign.TOP);tx+=labelWidth();}
        String text=ChatInput.draft;
        send(g,bx,by,bw,bh,text.isEmpty(),keep);
        if(text.isEmpty()&&!focus){ModernDraw.label(g,PLACEHOLDER_TEXT,tx,ty+drop,bw-TEXT_PAD_X-BOX_RESERVE,TEXT_SIZE,TEXT_SIZE,ModernDraw.CHAT,ModernDraw.alpha(PLACEHOLDER,.5*keep),XAlign.LEFT,YAlign.TOP);return;}
        var lines=barLines();int textColor=ModernDraw.fade(0xFFFFFFFF,focus?1:keep);
        for(int i=0;i<lines.size();i++){var l=lines.get(i);if(l[1]>l[0])ModernDraw.label(g,text.substring(l[0],l[1]),tx,ty+i*TEXT_SIZE+drop,bw,TEXT_SIZE,TEXT_SIZE,ModernDraw.CHAT,textColor,XAlign.LEFT,YAlign.TOP);}
        if(focus){long n=System.nanoTime();if(n-caretSwap>500_000_000L){caretShown=!caretShown;caretSwap=n;}
            if(caretShown){int[] c=caret(text,lines,Math.clamp(cursor,0,text.length()));ModernDraw.fill(g,tx+c[1],ty+c[0]*TEXT_SIZE,tx+c[1]+1,ty+c[0]*TEXT_SIZE+TEXT_SIZE,0xFFFFFFFF);}
            autocomplete(g,bx,by,bw);
        }
    }
    private static void send(GuiGraphics g,int bx,float by,int bw,int bh,boolean empty,double keep){
        int sx=bx+bw-SEND-4;float sy=by+bh-SEND-2,a=(float)keep;
        if(!empty)ModernDraw.circle(g,sx+SEND/2f,sy+SEND/2f,SEND/2f,ModernDraw.fade(ModernDraw.ACTION,keep));
        ModernDraw.glyph(g,empty?"microphone":"arrow-medium-up",sx+6,sy+6,SEND_ICON,a,ModernDraw.EMPHASIS);
    }
    static boolean sendAt(double x,double y){int bx=left()+PADDING,bw=width()-PADDING*2,bh=boxHeight(),sx=bx+bw-SEND-4;float sy=barTop()+PADDING+bh-SEND-2;return x>=sx&&x<sx+SEND&&y>=sy&&y<sy+SEND;}
    private static int[] caret(String text,List<int[]> lines,int pos){
        int li=0;for(int i=0;i<lines.size();i++)if(lines.get(i)[0]<=pos)li=i;
        var line=lines.get(li);int a=line[0],b=Math.max(a,Math.min(pos,line[1]));
        return new int[]{li,a==b?0:ModernDraw.width(text.substring(a,b),TEXT_SIZE,ModernDraw.CHAT)};
    }
    static void updateAuto(){
        String d=ChatInput.draft;auto=List.of();autoIndex=0;
        if(!d.startsWith("/")||d.contains(" "))return;
        String lower=d.toLowerCase(Locale.ROOT);List<ChatTransport.Command> out=new ArrayList<>();
        for(var c:transport.commands()){boolean hit=c.name().startsWith(lower);for(String a:c.aliases())if(a.startsWith(lower))hit=true;if(hit)out.add(c);}
        auto=out;
    }
    static boolean autoKey(int key){
        if(auto.isEmpty())return false;
        if(key==GLFW.GLFW_KEY_UP){autoIndex=Math.max(0,autoIndex-1);return true;}
        if(key==GLFW.GLFW_KEY_DOWN){autoIndex=Math.min(auto.size()-1,autoIndex+1);return true;}
        if(key==GLFW.GLFW_KEY_TAB){ChatInput.draft=auto.get(autoIndex).name()+" ";cursor=ChatInput.draft.length();auto=List.of();return true;}
        return false;
    }
    private static int autoHeight(){return Math.min(auto.size(),3)*ENTRY+(auto.size()>3?ENTRY/2:0);}
    static boolean autoClick(int x,int y){
        if(auto.isEmpty())return false;int bx=left()+PADDING,h=autoHeight(),bw=width()-PADDING*2;float by=barTop()+PADDING-h-2;
        if(x<bx||x>=bx+bw||y<by||y>=by+h)return false;int i=(int)((y-by)/ENTRY);if(i<auto.size()){ChatInput.draft=auto.get(i).name()+" ";cursor=ChatInput.draft.length();auto=List.of();}return true;
    }
    private static void autocomplete(GuiGraphics g,int x,float barY,int w){
        if(auto.isEmpty())return;int h=autoHeight();float y=barY-h-2;
        ModernDraw.roundRect(g,x,y,w,h,CAP,ModernDraw.alpha(BACKGROUND,BAR_ALPHA));
        ModernDraw.roundStroke(g,x,y,w,h,CAP,1,ModernDraw.STATE_12);
        ModernDraw.clip(g,x,y,x+w,y+h);
        int start=Math.max(0,Math.min(autoIndex-2,auto.size()-3));
        for(int i=start;i<auto.size();i++){float ry=y+(i-start)*ENTRY;if(ry>=y+h)break;
            if(i==autoIndex)ModernDraw.fill(g,x,ry,x+w,ry+ENTRY,0x26FFFFFF);
            var c=auto.get(i);String aliases=c.aliases().length>0?"  "+String.join(" ",c.aliases()):"";
            ModernDraw.label(g,c.name()+aliases,x+TEXT_PAD_X,ry+ModernDraw.chatDrop(TEXT_SIZE),w-TEXT_PAD_X*2,ENTRY,TEXT_SIZE,ModernDraw.CHAT,0xFFFFFFFF,XAlign.LEFT,YAlign.CENTER);
            ModernDraw.label(g,c.description(),x+TEXT_PAD_X,ry+ModernDraw.chatDrop(TEXT_SIZE),w-TEXT_PAD_X*2,ENTRY,TEXT_SIZE,ModernDraw.CHAT,0xFFB2B2B2,XAlign.RIGHT,YAlign.CENTER);
            if(i<auto.size()-1)ModernDraw.fill(g,x+TEXT_PAD_X,ry+ENTRY-1,x+w-TEXT_PAD_X,ry+ENTRY,0x1AFFFFFF);
        }
        ModernDraw.unclip(g);
    }
    static void submit(){
        String line=ChatInput.draft.strip();
        if(!line.isEmpty()){HISTORY.remove(line);HISTORY.add(line);if(HISTORY.size()>50)HISTORY.removeFirst();}
        ChatInput.draft=transport.send(ChatInput.draft);cursor=ChatInput.draft.length();auto=List.of();touch();
    }
    static void history(int step){
        int next=Math.clamp(historyPos+step,0,HISTORY.size());if(next==historyPos)return;
        if(historyPos==HISTORY.size())historyBuffer=ChatInput.draft;
        ChatInput.draft=next==HISTORY.size()?historyBuffer:HISTORY.get(next);historyPos=next;cursor=ChatInput.draft.length();updateAuto();
    }
    static boolean inBox(double x,double y){int bx=left()+PADDING;float by=barTop()+PADDING;return x>=bx&&x<bx+width()-PADDING*2&&y>=by&&y<by+boxHeight();}
    static void restartBlink(){caretShown=false;caretSwap=System.nanoTime();}
    public static final class ChatWindowWrap{
        static List<int[]> wrap(String s,int size,String weight,int width){return wrap(s,width,part->ModernDraw.width(part,size,weight));}
        public static List<int[]> wrap(String s,int width,java.util.function.ToIntFunction<String> measure){return wrap(s,width,(java.util.function.IntBinaryOperator)(a,b)->measure.applyAsInt(s.substring(a,b)));}
        public static List<int[]> wrap(String s,int width,java.util.function.IntBinaryOperator measure){
            var out=new ArrayList<int[]>();int len=s.length(),start=0,i=0;width=Math.max(1,width);
            while(i<len){
                while(i<len&&s.charAt(i)==' ')i++;int ws=i;int word=i;while(i<len&&s.charAt(i)!=' ')i++;int end=i;
                if(word==end)break;
                if(measure.applyAsInt(start,end)<=width)continue;
                if(ws>start){out.add(new int[]{start,ws});start=word;if(measure.applyAsInt(start,end)<=width)continue;}
                while(measure.applyAsInt(start,end)>width){int k=start+1;while(k<end&&measure.applyAsInt(start,k+1)<=width)k++;out.add(new int[]{start,k});start=k;if(k>=end)break;}
            }
            out.add(new int[]{start,len});return out;
        }
    }
}
