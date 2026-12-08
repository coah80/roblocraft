package com.roblocraft.client.ui;

import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;
import java.util.*;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

/**
 * Modules/Chat.lua's chat window and chat bar: message rows, the fade / hover / visibility state machine (CreateChatWindowWidget), the scrolling frame and the
 * bar's layout, caret and draft (CreateChatBarWidget). {@code CoreGui.chat} (the topbar toggle), {@code CoreGui.scroll} (pixels above the newest line) and
 * {@code CoreGui.lastChat} (Chat.lua lastChatActivity) stay in CoreGui because the probes and autotests write them.
 */
public final class ChatWindow {
    private ChatWindow(){}
    public static final List<CoreGui.Message> MESSAGES=new ArrayList<>();
    private static final long SEC=1_000_000_000L;
    /** One laid-out history line: Chat.lua stacks [Team]/To/From, the bracketed name and the body label, whose first line is padded with spaces to clear the name. */
    private record Row(CoreGui.Message message,String lead,int leadColor,int leadWidth,String name,int nameColor,int nameWidth,int offset,List<net.minecraft.util.FormattedCharSequence> lines,int height){}
    /** A clickable [Team] or name label of the last draw, in window pixels. */
    private record Hit(int x,int y,int w,int h,boolean team,String name){}
    private static final List<Hit> hits=new ArrayList<>();

    // ---- window state (CreateChatWindowWidget) -------------------------------------------------------------------------------------------------------------------------------------
    private static double tFrom=1,tTo=1,tDur;
    private static long tStart;
    private static boolean tween=true,bgVisible,barFadedIn,chatsVisible,fadeLock,hold,focused,prevOn=true;
    private static long chatsOutAt,lastMove=System.nanoTime(),unlockAt,hintStart;
    private static int toggleCount,focusCount,unlockToggle,unlockFocus,clickCount;
    private static double mouseX,mouseY,lastX=Double.NaN,lastY;
    private static final List<long[]> ups=new ArrayList<>();
    private static int messageCount,lastCount,lastW,lastH;
    /** Pixel height of all history lines and of the scroll frame at the last draw, for paging, the wheel and the thumb. */
    private static int content,viewHeight;
    private static int thumbX,thumbY,thumbH,drag=-1;
    private static long lastUp,lastDown;
    private static int multiplier=1;
    /** Set by KeyboardHandlerMixin: the key event being delivered is an OS auto-repeat (Chat.lua InputBegan fires once per press). */
    public static boolean repeat;
    // ---- bar state (CreateChatBarWidget / TextBox) ----------------------------------------------------------------------------------------------------------------------------------
    /** TextBox cursorPos into {@link ChatInput#draft}. */
    public static int cursor;
    private static boolean caretShown;
    private static long caretSwap;
    private static String wrapKey="";
    private static List<int[]> wrapped=List.of(new int[]{0,0});

    // ---- geometry ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    private static double frac(){int w=UiDraw.width();return w<=640?.5:w<=1024?.3:.25;}
    /** Chat.lua:1937-1953 width: 0.3 (0.4, 0.5 on narrow screens) of the screen, rounded like GuiBase2d (iRound). */
    public static int width(){int w=UiDraw.width();return (int)Math.round(w*(w<=640?.5:w<=1024?.4:.3));}
    /** Top of the chat bar: {@code round(36 + frac*(H-36) + 2)}; the window height is rounded on its own, see {@link #winBottom}. */
    public static int barTop(){return (int)Math.round(CoreGui.inset()+2+frac()*(UiDraw.height()-CoreGui.inset()));}
    public static int winBottom(){return CoreGui.inset()+2+(int)Math.round(frac()*(UiDraw.height()-CoreGui.inset())-2);}
    /** AbsoluteWindowSize.Y of the scroll frame: the window less 48 px above and 10 px below. */
    public static int view(){return winBottom()-10-viewTop();}
    static int viewTop(){return CoreGui.inset()+12;}
    private static double logicalX(Minecraft mc,double raw){return raw*mc.getWindow().getWidth()/mc.getWindow().getScreenWidth()/UiConfig.scale();}
    private static double logicalY(Minecraft mc,double raw){return raw*mc.getWindow().getHeight()/mc.getWindow().getScreenHeight()/UiConfig.scale();}
    /** The container rect (MouseEnter / MouseLeave). */
    private static boolean inContainer(double x,double y){return x>=0&&x<=width()&&y>=CoreGui.inset()+2&&y<=winBottom();}
    /** PointInChatWindow: the container plus 34 px for the bar. */
    private static boolean inWindow(double x,double y){return x>=0&&x<=width()&&y>=CoreGui.inset()+2&&y<=winBottom()+34;}
    private static int frameRight(){return width()-4;}

    // ---- the Chat.lua tween / fade functions -----------------------------------------------------------------------------------------------------------------------------------
    private static double pct(long n){return tDur<=0?1:Math.clamp((n-tStart)/1e9/tDur,0,1);}
    private static double transparency(long n){return tFrom+(tTo-tFrom)*pct(n);}
    private static void start(double to,double dur,long n){tFrom=transparency(n);tTo=to;tDur=dur;tStart=n;tween=true;}
    /** ChatWindowWidget:FadeIn. Also what FadeInSignal does to the bar (ChatBarWidget:FadeIn). */
    private static void fadeIn(double dur){if(fadeLock)return;long n=System.nanoTime();start(.5,dur,n);bgVisible=true;barFadedIn=true;CoreGui.lastChat=n;fadeInChats();}
    private static void fadeOut(double dur){if(fadeLock)return;long n=System.nanoTime();start(1,dur,n);bgVisible=false;barFadedIn=false;CoreGui.lastChat=n;}
    private static void fadeInChats(){chatsVisible=true;}
    private static void fadeOutChats(){if(!chatsVisible)return;chatsVisible=false;chatsOutAt=System.nanoTime();}
    /** Chat.lua SetVisbility(true): the window fades in and the fade lock holds it for 5 s unless the chat is toggled or focused again. */
    static void shown(){toggleCount++;unlockToggle=toggleCount;unlockFocus=focusCount;fadeIn(.75);fadeLock=true;unlockAt=System.nanoTime()+5*SEC;barFadedIn=true;}
    static void focusGained(){focusCount++;focused=true;fadeIn(.25);fadeLock=true;cursor=ChatInput.draft.length();caretShown=false;caretSwap=System.nanoTime();}
    static void focusLost(){focused=false;fadeLock=false;hintStart=System.nanoTime();}
    public static boolean focused(){return focused;}
    /** Fresh widget: FadeOut(0), nothing visible, no lock, no history position. */
    private static void reset(){long n=System.nanoTime();tFrom=tTo=1;tDur=0;tStart=n;tween=true;bgVisible=barFadedIn=chatsVisible=fadeLock=hold=focused=false;unlockAt=0;toggleCount=focusCount=clickCount=0;ups.clear();drag=-1;hits.clear();
        messageCount=lastCount=0;lastMove=n;mouseX=mouseY=0;lastX=Double.NaN;hintStart=0;CoreGui.lastChat=n;prevOn=CoreGui.chat;}
    /** JOIN: the welcome line is pushed silently, then the topbar's ToggleVisibility(true) shows the window and bar for 5 s. */
    public static void join(){reset();CoreGui.scroll=0;if(UiStyle.modern())add("","Roblox automatically translates supported languages in chat",CoreGui.Kind.INFO,true);else add("","Please chat '/?' for a list of commands",CoreGui.Kind.NORMAL,true);CoreGui.chat=true;prevOn=true;shown();}
    public static void disconnect(){MESSAGES.clear();CoreGui.scroll=0;content=0;reset();}

    // ---- messages ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    /** PushMessageIntoQueue: stay glued to the newest line only if the view was within 5 px of it, otherwise keep showing the same content; silent lines do not wake the text. */
    public static void add(String name,String body,CoreGui.Kind kind,boolean silently){add(name,body,kind,silently,null);}
    public static void add(String name,String body,CoreGui.Kind kind,boolean silently,String prefix){
        var message=new CoreGui.Message(name,body,System.nanoTime(),kind,prefix);int width=width()-22;
        boolean atBottom=CoreGui.scroll<=5||content<=viewHeight;
        MESSAGES.add(message);int h=row(message,width).height();CoreGui.scroll=atBottom?0:CoreGui.scroll+h;
        while(MESSAGES.size()>50){var oldest=MESSAGES.removeFirst();CoreGui.scroll=Math.max(0,CoreGui.scroll-row(oldest,width).height());}
        if(!silently){messageCount++;fadeInChats();CoreGui.lastChat=System.nanoTime();}
    }
    /** Topbar ChatCounter: non-silent lines since the chat was last on screen, snapped to the total while it is on. */
    public static int unread(){if(CoreGui.chat)lastCount=messageCount;return messageCount-lastCount;}
    /** The 18x18 MessageCounter badge on the chat icon at (icon.x+16, icon.y-4), text Size14 bold in a 13x9 rect at +2,+2; "!" from 100. */
    public static void badge(GuiGraphics g,int iconX,int iconY){
        int n=unread();if(n<=0)return;int x=iconX+16,y=iconY-4;
        UiDraw.image(g,"chat/messagecounter",x,y,18,18,18,18);UiDraw.flatText(g,n<100?""+n:"!",x+2,y+2,13,9,14,0xFFFFFFFF,true,XAlign.CENTER,YAlign.CENTER);
    }
    private static Row row(CoreGui.Message m,int width){
        var font=Minecraft.getInstance().font;String lead=switch(m.kind()){case TEAM->"[Team]";case WHISPER_TO->"To ";case WHISPER_FROM->"From ";default->"";};
        boolean whisper=m.kind()==CoreGui.Kind.WHISPER_TO||m.kind()==CoreGui.Kind.WHISPER_FROM;int hash=0xFF000000|UiMath.nameColor(m.name()),team=chatNameColor(m.name(),hash);
        int leadWidth=lead.isEmpty()?0:UiDraw.width(lead,18,true),leadColor=m.kind()==CoreGui.Kind.TEAM?team:0xFFFFFFF3,offset=leadWidth+(m.kind()==CoreGui.Kind.TEAM?1:0);
        String name=m.name().isEmpty()?"":"["+m.name()+"]:";int nameWidth=name.isEmpty()?0:UiDraw.width(name,18,true),spaces=name.isEmpty()?0:(int)Math.ceil(nameWidth/(double)UiDraw.width(" ",18,true))+1;
        var lines=UiDraw.split(" ".repeat(spaces)+m.plainBody(),18,true,Math.max(40,width-offset));
        return new Row(m,lead,leadColor,leadWidth,name,whisper?hash:team,nameWidth,offset,lines,Math.max(1,lines.size())*18+1);
    }
    private static int chatNameColor(String name,int hash){
        if(!com.roblocraft.client.LuauClient.robloxTeams())return 0xFF000000|CoreGui.nameColor(name);
        var member=com.roblocraft.client.LuauClient.memberByName(name);
        if(member==null||member.neutral())return hash;
        return 0xFF000000|(member.rgb()&0xFFFFFF);
    }

    // ---- per frame: the poll loop and mouse events of CreateChatWindow -------------------------------------------------------------------------------------
    /** Runs the HUD pass every frame: chat toggle, 5 s lock, mouse events, the hover / fade-out / message-fade poll. */
    public static void hud(GuiGraphics g){var mc=Minecraft.getInstance();update(CoreGui.chat);if(CoreGui.chat&&!(mc.screen instanceof RobloxChatScreen))draw(g,false);}
    private static void update(boolean chatOn){
        var mc=Minecraft.getInstance();long n=System.nanoTime();
        if(chatOn!=prevOn){prevOn=chatOn;if(chatOn)shown();}
        if(unlockAt!=0&&n>=unlockAt){if(unlockToggle==toggleCount&&unlockFocus==focusCount)fadeLock=false;unlockAt=0;}
        if(!mc.mouseHandler.isMouseGrabbed()){
            double x=logicalX(mc,mc.mouseHandler.xpos()),y=logicalY(mc,mc.mouseHandler.ypos());
            if(Double.isNaN(lastX)){lastX=x;lastY=y;}else if(x!=lastX||y!=lastY){lastX=x;lastY=y;moved(x,y,n);}
        }
        for(var it=ups.iterator();it.hasNext();){var up=it.next();if(n>=up[0]){if(clickCount==up[1])hold=false;it.remove();}}
        if(drag>=0&&chatOn)dragThumb();
        boolean hovering=chatOn&&inWindow(mouseX,mouseY);
        if(hovering){if(n-lastMove>1_300_000_000L&&!bgVisible)fadeIn(.75);}
        else if(bgVisible){if(!hold)fadeOut(.25);}
        else if(chatsVisible&&n-CoreGui.lastChat>30*SEC)fadeOutChats();
    }
    /** InputChanged MouseMovement plus the container's MouseEnter / MouseLeave. */
    private static void moved(double x,double y,long n){
        boolean was=inContainer(mouseX,mouseY),now=inContainer(x,y);lastMove=n;mouseX=x;mouseY=y;
        if(tween&&pct(n)<.5&&bgVisible&&!hold)fadeOut(.75);
        if(!was&&now){if(tween&&pct(n)<1&&!bgVisible)fadeIn(.75);}
        else if(was&&!now){if(tween&&pct(n)<1&&bgVisible&&!hold)fadeOut(.75);}
    }
    /** Called from MouseHandlerMixin.onPress for every button event: a left press inside the window holds it open, 1.3 s after the last release it lets go. */
    public static void mouseButton(int button,int action){
        if(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT)return;var mc=Minecraft.getInstance();
        if(action==GLFW.GLFW_PRESS){if(inWindow(logicalX(mc,mc.mouseHandler.xpos()),logicalY(mc,mc.mouseHandler.ypos()))){clickCount++;hold=true;}}
        else if(action==GLFW.GLFW_RELEASE){ups.add(new long[]{System.nanoTime()+1_300_000_000L,clickCount});drag=-1;}
    }

    // ---- scrolling (ScrollingFrame) ----------------------------------------------------------------------------------------------------------------------------------------------------
    private static int maxScroll(){return Math.max(0,content-Math.max(1,view()));}
    private static void scrollTo(long value){CoreGui.scroll=(int)Math.clamp(value,0,maxScroll());}
    /** Wheel over the scroll frame while the window is faded in: sunk (no camera zoom), WHEEL_SCROLL_DELTA 10 px that grows 1 -> 2 -> 8 -> 32 for events within 250 ms in one direction. */
    public static boolean wheel(double rawX,double rawY,double dy){var mc=Minecraft.getInstance();return wheelAt(logicalX(mc,rawX),logicalY(mc,rawY),dy);}
    public static boolean wheelAt(double x,double y,double dy){
        if(!CoreGui.chat||!bgVisible||dy==0||!(x>=10&&x<frameRight()&&y>=viewTop()&&y<winBottom()-10))return false;
        if(content<=view())return true;
        long n=System.nanoTime();boolean down=dy<0;long last=down?lastDown:lastUp;if(down)lastDown=n;else lastUp=n;
        double delta=10;
        if((n-last)/1e6<=250){delta*=multiplier;multiplier=multiplier==1?2:multiplier*4;multiplier=(int)Math.max(1,Math.min(multiplier,content*.10/10));}else multiplier=1;
        scrollTo(Math.round(CoreGui.scroll+(down?-delta:delta)));return true;
    }
    /** PageUp / PageDown move one frame height, Home / End jump to the oldest / newest line; active whenever the window is faded in (FadeIn..FadeOut). */
    public static boolean pagingKey(int key){
        if(!CoreGui.chat||!bgVisible)return false;
        switch(key){
            case GLFW.GLFW_KEY_PAGE_UP->scrollTo((long)CoreGui.scroll+Math.max(1,view()));
            case GLFW.GLFW_KEY_PAGE_DOWN->scrollTo((long)CoreGui.scroll-Math.max(1,view()));
            case GLFW.GLFW_KEY_HOME->scrollTo(Integer.MAX_VALUE);
            case GLFW.GLFW_KEY_END->scrollTo(0);
            default->{return false;}
        }
        return true;
    }
    private static void dragThumb(){int range=maxScroll(),room=viewHeight-thumbH;if(range<=0||room<=0)return;double pos=(mouseY-drag-viewTop())*(range+7)/room;scrollTo(range-Math.round(pos));}

    // ---- clicks ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    /** HUD click inside the chat area; true when consumed (a name or [Team] label, the scroll thumb, the bar). Anything else falls through to the world. */
    public static boolean click(int x,int y){
        var mc=Minecraft.getInstance();if(!CoreGui.chat)return false;
        if(bgVisible&&chatsVisible&&y>=viewTop()&&y<winBottom()-10&&x>=10&&x<frameRight())for(var hit:hits)if(x>=hit.x()&&x<hit.x()+hit.w()&&y>=hit.y()&&y<hit.y()+hit.h()){
            if(hit.team())ChatInput.setMode(ChatInput.Mode.TEAM,ChatInput.target);else ChatInput.whisper(hit.name());
            mc.setScreen(new RobloxChatScreen());return true;}
        if(bgVisible&&thumbH>0&&x>=thumbX&&x<thumbX+7&&y>=thumbY&&y<thumbY+thumbH){drag=y-thumbY;return true;}
        int top=barTop();
        if(barFadedIn&&x>=14&&x<width()-14&&y>=top+5&&y<top+27){mc.setScreen(new RobloxChatScreen());return true;}
        return false;
    }
    /** Opening hotkey: shows the chat first if it was hidden (Chat.lua ChatHotkey), then focuses the bar. */
    static void open(char opening){if(!CoreGui.chat){CoreGui.chat=true;prevOn=true;shown();}Minecraft.getInstance().setScreen(new RobloxChatScreen(opening));}
    private static boolean modifier(Minecraft mc,int... keys){for(int k:keys)if(GLFW.glfwGetKey(mc.getWindow().getWindow(),k)==GLFW.GLFW_PRESS)return true;return false;}
    /** GuiService.processKeyDown: '/' counts unless Ctrl or Alt is down (Shift makes it '?'), and the key must produce '/' on this layout. */
    static boolean slashHotkey(){
        var mc=Minecraft.getInstance();String name=GLFW.glfwGetKeyName(GLFW.GLFW_KEY_SLASH,0);
        return !modifier(mc,GLFW.GLFW_KEY_LEFT_CONTROL,GLFW.GLFW_KEY_RIGHT_CONTROL,GLFW.GLFW_KEY_LEFT_ALT,GLFW.GLFW_KEY_RIGHT_ALT,GLFW.GLFW_KEY_LEFT_SHIFT,GLFW.GLFW_KEY_RIGHT_SHIFT)&&(name==null||name.equals("/"));
    }
    /** Layout-aware '/' (Shift+7 on some layouts): a typed '/' in the game opens the bar. True when consumed. */
    public static boolean slashTyped(int codepoint,int modifiers){
        var mc=Minecraft.getInstance();
        if(codepoint!='/'||!CoreGui.active()||mc.screen!=null||(modifiers&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_ALT))!=0)return false;
        if(UiStyle.modern())com.roblocraft.client.ui.modern.ModernChat.open('\0');else open('\0');return true;
    }

    // ---- bar text layout (TextBox + typesetter wrap) ---------------------------------------------------------------------------------------------------------------------------
    private static String disp(String s){return s.replace('\t',' ');}
    /** Word-granular wrap like TypesetterBitmap: a word that no longer fits moves to the next line and the whitespace before it is dropped; a longer word is cut. Returns [start,end) per line. */
    static List<int[]> wrap(String s,int width){
        var out=new ArrayList<int[]>();int len=s.length(),start=0,i=0;width=Math.max(1,width);
        while(i<len){
            int ws=i;while(i<len&&s.charAt(i)==' ')i++;int word=i;while(i<len&&s.charAt(i)!=' ')i++;int end=i;
            if(word==end)break;
            if(UiDraw.width(s.substring(start,end),18,true)<=width)continue;
            if(ws>start){out.add(new int[]{start,ws});start=word;if(UiDraw.width(s.substring(start,end),18,true)<=width)continue;}
            while(UiDraw.width(s.substring(start,end),18,true)>width){int k=start+1;while(k<end&&UiDraw.width(s.substring(start,k+1),18,true)<=width)k++;out.add(new int[]{start,k});start=k;if(k>=end)break;}
        }
        out.add(new int[]{start,len});return out;
    }
    private static int labelWidth(){String label=ChatInput.modeLabel();return label.isEmpty()?0:UiDraw.width(label,18,true);}
    /** Chat.lua SetMessageMode offset: 0 until the first mode change, afterwards label width + 7 for the rest of the session. */
    private static int indent(){return ChatInput.indented?labelWidth()+7:0;}
    private static List<int[]> barLines(){
        String text=disp(ChatInput.draft);int ww=width()-28-indent();String key=ww+"|"+text;
        if(!key.equals(wrapKey)){wrapKey=key;wrapped=wrap(text,ww);}
        return wrapped;
    }
    /** OnChatBarBoundsChanged: 1 line 40 px, 2 lines 58, 3 or more 76 while focused; 32 px otherwise. */
    private static int barHeight(boolean focus){if(!focus)return 32;int n=barLines().size();return n<=1?40:n==2?58:76;}
    /** x of the caret and its line index, from the same advances as the drawn text. */
    private static int[] caret(String text,List<int[]> lines,int pos){
        int li=0;for(int i=0;i<lines.size();i++)if(lines.get(i)[0]<=pos)li=i;
        var line=lines.get(li);int a=line[0],b=Math.max(a,Math.min(pos,line[1]));
        return new int[]{li,a==b?0:UiDraw.width(text.substring(a,b),18,true)};
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public static void draw(GuiGraphics g,boolean focus){
        var mc=Minecraft.getInstance();int cw=width(),barTop=barTop(),winBottom=winBottom(),viewTop=viewTop(),viewBottom=winBottom-10;long n=System.nanoTime();
        int w=UiDraw.width(),h=UiDraw.height();if(w!=lastW||h!=lastH){if(lastW!=0)CoreGui.scroll=0;lastW=w;lastH=h;}
        int bg=(int)Math.round((1-transparency(n))*255);if(bg>0)UiDraw.fill(g,0,CoreGui.inset()+2,cw,winBottom,bg<<24|0x1F1F1F);
        double out=chatsVisible?0:(n-chatsOutAt)/1e9;int alpha=(int)Math.round(255*Math.clamp(1-out,0,1)),strokeAlpha=(int)Math.round(255*.25*Math.clamp(1-out/.85,0,1));
        hits.clear();thumbH=0;viewHeight=viewBottom-viewTop;
        if(!MESSAGES.isEmpty()){
            int width=cw-22;var rows=new ArrayList<Row>();int total=0;for(var m:MESSAGES){var r=row(m,width);rows.add(r);total+=r.height();}content=total;int viewH=viewBottom-viewTop;CoreGui.scroll=Math.clamp(CoreGui.scroll,0,Math.max(0,total-viewH));
            boolean scrollable=total>viewH;
            if(alpha>0){
                double scale=UiConfig.scale()/mc.getWindow().getGuiScale();int right=scrollable?frameRight()-(bgVisible?7:0)-1:frameRight();g.flush();g.enableScissor((int)(10*scale),(int)(viewTop*scale),(int)(right*scale),(int)(viewBottom*scale));
                int stroke=strokeAlpha<<24|0x222222,y=viewBottom+CoreGui.scroll;
                for(int i=rows.size()-1;i>=0;i--){var r=rows.get(i);y-=r.height();if(y+r.height()<=viewTop)break;if(y>=viewBottom)continue;
                    if(!r.lead().isEmpty()){UiDraw.stroked(g,r.lead(),10,y,cw,18,18,alpha<<24|r.leadColor()&0xFFFFFF,stroke,true,XAlign.LEFT,YAlign.TOP);if(r.message().kind()==CoreGui.Kind.TEAM)hits.add(new Hit(10,y,r.leadWidth(),18,true,""));}
                    if(!r.name().isEmpty()){UiDraw.stroked(g,r.name(),10+r.offset(),y,cw,18,18,alpha<<24|r.nameColor()&0xFFFFFF,stroke,true,XAlign.LEFT,YAlign.TOP);hits.add(new Hit(10+r.offset(),y,r.nameWidth(),18,false,r.message().name()));}
                    int by=y;for(var line:r.lines()){UiDraw.stroked(g,line,10+r.offset(),by,cw,18,18,alpha<<24|0xFFFFF3,stroke,XAlign.LEFT,YAlign.TOP);by+=18;}}
                g.disableScissor();
            }
            if(bgVisible&&scrollable){
                int range=total-viewH,thumb=Math.max(15,Math.round((float)viewH*viewH/total)),ty=Math.round(viewTop+(float)(viewH-thumb)*(range-CoreGui.scroll)/(range+7)),tx=cw-4-7;
                UiDraw.image(g,"scroll-top",tx,ty,7,7,7,7);UiDraw.image(g,"scroll-middle",tx,ty+7,7,thumb-14,7,2);UiDraw.image(g,"scroll-bottom",tx,ty+thumb-7,7,7,7,7);thumbX=tx;thumbY=ty;thumbH=thumb;
            }
        }else content=0;
        if(barFadedIn||focus)bar(g,focus,cw,barTop,n);
    }
    private static void bar(GuiGraphics g,boolean focus,int cw,int barTop,long n){
        int barH=barHeight(focus);UiDraw.fill(g,0,barTop,cw,barTop+barH,0x801F1F1F);UiDraw.fill(g,7,barTop+5,cw-7,barTop+barH-5,focus?0xFFD1D8DD:0x80D1D8DD);
        if(!focus){
            int ha=hintStart==0?255:(int)Math.round(255*Math.clamp((n-hintStart)/1e9/.25,0,1));
            if(ha>3)UiDraw.flatText(g,"To chat click here or press \"/\" key",14,barTop+5,cw-28,22,18,ha<<24|0x706E6A,true,XAlign.LEFT,YAlign.CENTER);return;
        }
        String label=ChatInput.modeLabel();if(!label.isEmpty())UiDraw.flatText(g,label,14,barTop+5,cw,barH-10,18,0xFF000000|ChatInput.modeColor(),true,XAlign.LEFT,YAlign.CENTER);
        int x=14+indent();String text=disp(ChatInput.draft);var lines=barLines();int shown=Math.max(1,(barH-10)/18),count=Math.min(lines.size(),shown);
        int top=(int)Math.round(barTop+5+(barH-10)/2.0)-(count*18)/2;
        for(int i=0;i<count;i++){var line=lines.get(i);if(line[1]>line[0])UiDraw.flatText(g,text.substring(line[0],line[1]),x,top+18*i,cw,18,18,0xFF706E6A,true,XAlign.LEFT,YAlign.TOP);}
        if(n-caretSwap>300_000_000L){caretShown=!caretShown;caretSwap=n;}
        if(caretShown){int[] c=caret(text,lines,Math.clamp(cursor,0,text.length()));if(c[0]<count){int cx=x+c[1];UiDraw.fill(g,cx,top+18*c[0],cx+1,top+18*c[0]+18,0xFF706E6A);}}
    }
    /** TextBox click inside the box: the cursor goes to the end and the blink restarts hidden. */
    static void restartBlink(){cursor=ChatInput.draft.length();caretShown=false;caretSwap=System.nanoTime();}
    /** The TextBox rect {@code [14+offset, cw-14] x [barTop+5, barTop+barH-5]}, in window pixels (clicks outside it release focus). */
    static int textLeft(){return 14+indent();}
    static int textRight(){return width()-14;}
    static int barBottom(){return barTop()+barHeight(true);}
    static boolean inTextBox(double x,double y){int top=barTop();return x>=14+indent()&&x<=width()-14&&y>=top+5&&y<=top+barHeight(true)-5;}
}
