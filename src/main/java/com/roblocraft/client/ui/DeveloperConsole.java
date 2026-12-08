package com.roblocraft.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.roblocraft.luau.env.Output;
import com.roblocraft.luau.mc.LuauConsolePayload;
import com.roblocraft.luau.mc.LuauConsoleRequestPayload;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class DeveloperConsole extends RobloxScreen {
    public record Line(int type,long time,String text){}
    record Tab(String key,String title,int width){}
    record Row(Line line,int y,int height,List<String> lines){}
    record Chart(String title,int statIndex,int kind){}
    static final Tab[] TABS={new Tab("LocalLog","Local Log",60),new Tab("ServerLog","Server Log",70),new Tab("ServerScripts","Server Scripts",80),new Tab("ServerStats","Server Stats",70),new Tab("ServerJobs","Server Jobs",70)};
    static final int HANDLE=24,TAB=28,GEAR=24,BORDER=2,CMD=22,OPTION_AREA=56,CHECKBOX=24,CHART_TITLE=20,CHART_GRAPH=64,CHART_DATA=24,CHART_WIDTH=620,CHART_HEIGHT=CHART_TITLE+CHART_GRAPH+CHART_DATA+BORDER,SIDE_MENU=196,BAR_WIDTH=4,NUM_BARS=(int)Math.ceil((CHART_WIDTH-BORDER*2)/(double)(BAR_WIDTH+1)),SCROLL_DISTANCE=120,MAX_LINES=2048,MAX_STORED=5000,MAX_POINTS=600;
    static final float[] FRAME_RGB={.1f,.1f,.1f},SCRIPT_RGB={0,1/3f,2/3f},RUNNING_RGB={0,.5f,0};
    static final int[] MESSAGE_COLORS={0xFFFFFFFF,0xFF6680FF,0xFFFF9966,0xFFFF0000};
    static final float[][] MESSAGE_RGB={{1,1,1},{.4f,.5f,1},{1,.6f,.4f},{1,0,0}};
    static final int TEXT_COLOR=0xFFFFFFFF,UNKNOWN_COLOR=0xFF8000FF,ALPHA=0x80;
    static final String EXIT_IMAGE="rbxassetid://261878266",RESIZE_IMAGE="rbxassetid://261880743",GEAR_IMAGE="rbxassetid://261882463",ARROW_IMAGE="rbxassetid://261880783",GRIP_IMAGE="rbxassetid://261904959";
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm:ss");

    static final List<Line> LOCAL=new ArrayList<>(),SERVER=new ArrayList<>();
    static final Map<String,List<double[]>> SCRIPTS=new HashMap<>(),STATS=new HashMap<>(),JOBS=new HashMap<>();
    static int statsVersion;
    static long statsAt;
    static int frameX=Integer.MIN_VALUE,frameY,frameW,frameH,tab;
    static final boolean[] show={true,true,true,true};
    static boolean wrap,showInactive=true,optionsOpen,logSubscribed,statsSubscribed;
    static String contains="";
    static final double[] savedScroll={1,1,1,1,1};
    static final boolean[] hasSaved=new boolean[5];
    static final String[] openChart=new String[5];
    static final int[] sideScroll=new int[5];
    static final Cmd[] CMDS={new Cmd(),new Cmd()};
    static final Box FILTER=new Box();
    static long optionsStart=-1;
    static double optionsFrom;

    static final class Box{String text="";int cursor;boolean focused;long blink;
        void focus(){focused=true;text="";cursor=0;blink=System.nanoTime();}
        void insert(String s){text=text.substring(0,cursor)+s+text.substring(cursor);cursor+=s.length();}
        void set(String s){text=s;cursor=s.length();}
        boolean key(int key,int mods){
            switch(key){
                case GLFW.GLFW_KEY_BACKSPACE->{if(cursor>0){text=text.substring(0,cursor-1)+text.substring(cursor);cursor--;}}
                case GLFW.GLFW_KEY_DELETE->{if(cursor<text.length())text=text.substring(0,cursor)+text.substring(cursor+1);}
                case GLFW.GLFW_KEY_LEFT->cursor=Math.max(0,cursor-1);
                case GLFW.GLFW_KEY_RIGHT->cursor=Math.min(text.length(),cursor+1);
                case GLFW.GLFW_KEY_HOME->cursor=0;
                case GLFW.GLFW_KEY_END->cursor=text.length();
                default->{if(pasteChord(key,mods))insert(clipboard());else return false;}
            }
            return true;
        }
    }
    static final class Cmd{final Box box=new Box();final List<String> inputted=new ArrayList<>();int backtrack;boolean isLastWeak,focusLostWithoutEnter;
        Cmd(){box.text="Type command here";}
        void add(String text,boolean weak){
            if(isLastWeak&&!inputted.isEmpty())inputted.remove(0);
            if(!inputted.isEmpty()&&inputted.get(0).equals(text)){isLastWeak=isLastWeak&&weak;return;}
            isLastWeak=weak;
            if(!weak)inputted.removeIf(text::equals);
            inputted.add(0,text);
        }
        void back(int direction){backtrack=Math.clamp(backtrack+direction,inputted.isEmpty()?0:1,inputted.size());if(backtrack>=1&&backtrack<=inputted.size())box.set(inputted.get(backtrack-1));}
        void focus(){box.focus();backtrack=0;}
        void lost(){box.focused=false;backtrack=0;focusLostWithoutEnter=true;add(box.text,true);}
        String enter(){focusLostWithoutEnter=false;String text=box.text;add(text,false);box.set("");box.blink=System.nanoTime();return text;}
        void up(){if(backtrack==0&&!focusLostWithoutEnter){add(box.text,true);backtrack=1;}back(1);}
    }
    static final class Fx{float[] from,to,cur;long start;double length;}
    final Map<String,Fx> fx=new HashMap<>();
    final Map<String,double[]> scales=new HashMap<>();
    final List<Row> rows=new ArrayList<>();
    String rowsKey="",hoverTarget;
    int bodyHeight,bodyY;
    double scrollValue=1,scrollHeight=.25;
    int windowH=1,bodyH=1;
    String pressTarget,dragTarget;
    double dragX,dragY,dragValue;
    int dragFrameX,dragFrameY,dragFrameW,dragFrameH;
    final Set<Integer> down=new HashSet<>();
    int fx0,fy0,W,H,opt,tabExtra,ix,iy,iw,ih,tabsW,wcx,wcy,wcw,wch,wx,wy,ww,wh,sbX,sbY,sbH,trackY,trackH,cmdX,cmdY,cmdW,cmdH,gearX,gearY,optTop,optH;
    double mouseX,mouseY;

    public DeveloperConsole(){super("Developer Console");}
    public boolean isPauseScreen(){return false;}

    public static boolean key(int key,int action){var mc=Minecraft.getInstance();if(key!=GLFW.GLFW_KEY_F9||action!=GLFW.GLFW_PRESS||mc.screen!=null||mc.level==null||mc.player==null)return false;open();return true;}
    public static void open(){var mc=Minecraft.getInstance();if(mc.screen instanceof DeveloperConsole||mc.level==null)return;mc.setScreen(new DeveloperConsole());}
    public static void localLine(Output.Kind kind,String text){add(LOCAL,new Line(switch(kind){case INFO->1;case WARNING->2;case ERROR->3;default->0;},System.currentTimeMillis()/1000,text));}
    static void add(List<Line> list,Line line){list.add(line);if(list.size()>MAX_STORED)list.subList(0,list.size()-MAX_STORED).clear();}
    public static void receive(LuauConsolePayload p){
        if(p.kind()==LuauConsolePayload.HISTORY)SERVER.clear();
        if(p.kind()==LuauConsolePayload.HISTORY||p.kind()==LuauConsolePayload.LINES){for(var l:p.lines())add(SERVER,new Line(l.type(),l.time(),l.text()));return;}
        if(p.kind()!=LuauConsolePayload.STATS)return;
        Map<String,double[]> scripts=new HashMap<>(),stats=new HashMap<>(),jobs=new HashMap<>();
        for(var s:p.stats()){switch(s.group()){case LuauConsolePayload.GROUP_SCRIPTS->scripts.put(s.name(),new double[]{s.a()/100,s.b()});case LuauConsolePayload.GROUP_JOBS->jobs.put(s.name(),new double[]{s.a(),s.b(),s.c()});default->stats.put(s.name(),new double[]{s.a()});}}
        update(SCRIPTS,scripts);update(STATS,stats);update(JOBS,jobs);statsVersion++;statsAt=System.nanoTime();
    }
    static void update(Map<String,List<double[]>> history,Map<String,double[]> fresh){history.keySet().removeIf(name->!fresh.containsKey(name));for(var e:fresh.entrySet()){var points=history.computeIfAbsent(e.getKey(),k->new ArrayList<>());points.add(e.getValue());if(points.size()>MAX_POINTS)points.remove(0);}}
    public static void disconnected(){SERVER.clear();SCRIPTS.clear();STATS.clear();JOBS.clear();logSubscribed=false;statsSubscribed=false;}
    static boolean permitted(){var mc=Minecraft.getInstance();if(mc.player==null)return false;if(mc.player.hasPermissions(2))return true;var server=mc.getSingleplayerServer();return server!=null&&server.isSingleplayerOwner(mc.player.getGameProfile());}
    static boolean request(int action,String code){if(ClientPlayNetworking.canSend(LuauConsoleRequestPayload.TYPE)){ClientPlayNetworking.send(new LuauConsoleRequestPayload(action,code));return true;}return false;}
    static void subscribe(boolean log,boolean stats){if(log!=logSubscribed&&request(log?LuauConsoleRequestPayload.LOG_ON:LuauConsoleRequestPayload.LOG_OFF,""))logSubscribed=log;if(stats!=statsSubscribed&&request(stats?LuauConsoleRequestPayload.STATS_ON:LuauConsoleRequestPayload.STATS_OFF,""))statsSubscribed=stats;}
    static int top(){return CoreGui.active()?CoreGui.inset():0;}
    static boolean tabVisible(int i){return i==0||permitted();}
    static boolean logTab(int i){return i<=1;}
    static String time(long epoch){return CLOCK.format(LocalTime.ofInstant(Instant.ofEpochSecond(epoch),ZoneId.systemDefault()));}
    static boolean modern(){return UiStyle.modern();}
    static final float[] MODERN_FRAME_RGB={30/255f,30/255f,30/255f};
    static float[] frameRgb(){return modern()?MODERN_FRAME_RGB:FRAME_RGB;}
    static int rgb(float[] c){return (modern()?0xA3:ALPHA)<<24|Math.round(c[0]*255)<<16|Math.round(c[1]*255)<<8|Math.round(c[2]*255);}
    static float[] hover(float[] c){return new float[]{1-.875f*(1-c[0]),1-.875f*(1-c[1]),1-.875f*(1-c[2])};}
    static float[] press(float[] c){return new float[]{1-.75f*(1-c[0]),1-.75f*(1-c[1]),1-.75f*(1-c[2])};}

    @Override protected void init(){
        int sw=UiDraw.width(),sh=UiDraw.height()-top();
        if(frameX==Integer.MIN_VALUE||frameX+frameW>UiDraw.width()||frameY+frameH>UiDraw.height()||frameX<0||frameY<top()){frameW=sw/2+20;frameH=sh/2+20;frameX=sw/4-10;frameY=top()+sh/8-10;}
        if(!tabVisible(tab))tab=0;
        optionsStart=-1;
    }
    @Override public void removed(){subscribe(false,false);for(var c:CMDS)if(c.box.focused)c.lost();FILTER.focused=false;KeyMapping.releaseAll();}
    public void onClose(){minecraft.setScreen(null);}

    double optionsT(){if(optionsStart<0)return optionsOpen?1:0;double p=Math.clamp((System.nanoTime()-optionsStart)/5e8,0,1),e=Math.sin(p*Math.PI/2);return optionsFrom+((optionsOpen?1:0)-optionsFrom)*e;}
    double gearT(){if(optionsStart<0)return optionsOpen?1:0;double p=Math.clamp((System.nanoTime()-optionsStart)/5e8,0,1),e=(1-Math.cos(p*Math.PI))/2;return optionsFrom+((optionsOpen?1:0)-optionsFrom)*e;}
    boolean commandLine(){return logTab(tab);}
    void layout(){
        fx0=frameX;fy0=frameY;W=frameW;H=frameH;double t=optionsT();opt=(int)Math.round(OPTION_AREA*t);tabExtra=(int)Math.round((GEAR+2+BORDER)*t);
        ix=fx0;iy=fy0+HANDLE+opt;iw=W-(HANDLE+BORDER*2);ih=H-(HANDLE+BORDER)-opt;
        tabsW=iw-(GEAR+BORDER)+tabExtra;
        wcx=ix+BORDER;wcy=iy+TAB;wcw=iw;wch=ih-TAB;
        wx=wcx;wy=wcy;ww=wcw;wh=wch-(commandLine()?HANDLE:0);
        sbX=fx0+W-HANDLE;sbY=fy0+HANDLE+BORDER;sbH=H-(HANDLE+BORDER)*2;trackY=sbY+HANDLE+1;trackH=sbH-HANDLE*2-2;
        cmdX=fx0+BORDER;cmdY=fy0+H-(CMD+BORDER);cmdW=W-(HANDLE+BORDER*2);cmdH=CMD;
        gearX=fx0+W-(GEAR+2+HANDLE);gearY=fy0+HANDLE+2;
        optTop=fy0+HANDLE;optH=opt;
    }
    int color(String id,float[] normal,boolean clicking,boolean hovering){
        float[] target=clicking?press(normal):hovering?hover(normal):normal;long now=System.nanoTime();
        Fx f=fx.computeIfAbsent(id,k->{Fx n=new Fx();n.from=normal;n.to=normal;n.cur=normal.clone();n.start=now;n.length=.25;return n;});
        if(!Arrays.equals(f.to,target)){f.from=f.cur.clone();f.to=target;f.start=now;f.length=clicking?.125:.25;}
        double p=Math.clamp((now-f.start)/1e9/f.length,0,1),e=(1-Math.cos(p*Math.PI))/2;
        for(int i=0;i<3;i++)f.cur[i]=(float)(f.from[i]+(f.to[i]-f.from[i])*e);
        return rgb(f.cur);
    }
    boolean hovered(String id){return id.equals(hoverTarget);}
    boolean clicking(String id){return id.equals(pressTarget)&&hovered(id)||id.equals(dragTarget);}
    int fill(String id,float[] normal){return color(id,normal,clicking(id),hovered(id)||id.equals(dragTarget));}
    static void image(GuiGraphics g,String content,int x,int y,int w,int h,float rotation){
        ResourceLocation loc=com.roblocraft.client.LuauFxClient.texture(content);if(loc==null)return;
        g.flush();RenderSystem.disableDepthTest();RenderSystem.enableBlend();g.pose().pushPose();
        if(rotation!=0){g.pose().translate(x+w/2f,y+h/2f,0);g.pose().mulPose(Axis.ZP.rotationDegrees(rotation));g.pose().translate(-(x+w/2f),-(y+h/2f),0);}
        g.blit(loc,x,y,w,h,0,0,1,1,1,1);g.pose().popPose();g.flush();RenderSystem.disableBlend();RenderSystem.enableDepthTest();
    }
    static List<int[]> wrapRanges(String text,int size,int width){
        List<int[]> out=new ArrayList<>();int start=0;
        while(true){
            int nl=text.indexOf('\n',start);int end=nl<0?text.length():nl;int at=start;
            if(at==end)out.add(new int[]{at,at});
            while(at<end){
                if(UiDraw.width(text.substring(at,end),size,false)<=width){out.add(new int[]{at,end});break;}
                int lo=at+1,hi=end;
                while(lo<hi){int mid=(lo+hi+1)/2;if(UiDraw.width(text.substring(at,mid),size,false)<=width)lo=mid;else hi=mid-1;}
                int cut=lo,space=text.lastIndexOf(' ',cut);
                int stop=space>at?space:cut;
                out.add(new int[]{at,stop});
                at=stop;while(at<end&&text.charAt(at)==' ')at++;
            }
            if(nl<0)break;start=nl+1;
        }
        return out;
    }
    static List<String> wrapLines(String text,int size,int width){List<String> out=new ArrayList<>();for(int[] r:wrapRanges(text,size,width))out.add(text.substring(r[0],r[1]));return out;}
    boolean messageFilter(Line l){return l.type()>=0&&l.type()<4&&show[l.type()]&&(contains.isEmpty()||l.text().toLowerCase(Locale.ROOT).contains(contains));}
    void refreshRows(List<Line> messages,int width){
        String key=messages.size()+":"+(messages.isEmpty()?"":messages.get(messages.size()-1).hashCode())+":"+Arrays.toString(show)+":"+contains+":"+wrap+":"+width+":"+(messages==LOCAL);
        if(key.equals(rowsKey))return;rowsKey=key;rows.clear();int y=1;
        for(int i=Math.max(0,messages.size()-MAX_LINES);i<messages.size();i++){Line l=messages.get(i);if(!messageFilter(l))continue;String text=time(l.time())+" -- "+l.text();List<String> lines=wrap?wrapLines(text,10,width):Arrays.asList(text.split("\n",-1));int height=lines.size()*10;rows.add(new Row(l,y,height,lines));y+=height;if(height>16)y+=4;}
        bodyHeight=y+4;
    }
    void setScrollHeight(double h){h=Math.max(Math.clamp(h,0,1),.1);scrollHeight=h;}
    void refreshDimension(int windowHNew,int bodyHNew){
        if(bodyH!=bodyHNew||windowH!=windowHNew){
            if(bodyH!=bodyHNew&&windowH==windowHNew&&scrollValue!=1&&scrollValue!=0&&bodyHNew!=windowHNew)scrollValue=Math.clamp(-bodyY/(double)(bodyHNew-windowHNew),0,1);
            bodyH=bodyHNew;windowH=windowHNew;setScrollHeight(windowH/(double)bodyH);bodyY=-(int)Math.floor((bodyH-windowH)*scrollValue);
        }
    }
    void setScrollValue(double v){v=Math.clamp(v,0,1);scrollValue=v;bodyY=-(int)Math.floor((bodyH-windowH)*scrollValue);}
    void scroll(int direction){setScrollValue(scrollValue+direction/(double)bodyH);}
    List<Line> messages(){return tab==0?LOCAL:SERVER;}
    Map<String,List<double[]>> history(){return tab==2?SCRIPTS:tab==3?STATS:JOBS;}
    boolean chartFilter(String name,List<double[]> points){
        if(tab==2){boolean active=false;if(!points.isEmpty()){double[] s=points.get(points.size()-1);active=s[0]>.000001||s[1]>.000001;}if(!(showInactive||active))return false;}
        return contains.isEmpty()||name.toLowerCase(Locale.ROOT).contains(contains);
    }
    List<String> chartNames(){List<String> names=new ArrayList<>();for(var e:history().entrySet())if(chartFilter(e.getKey(),e.getValue()))names.add(e.getKey());names.sort(String::compareTo);return names;}
    Chart[] charts(){return tab==2?new Chart[]{new Chart("Script Activity",0,1),new Chart("Script Rate",1,2)}:tab==3?new Chart[]{new Chart(openChart[tab]==null?"":openChart[tab],0,0)}:new Chart[]{new Chart("Duty Cycle",0,3),new Chart("Steps Per Sec",1,4),new Chart("Step Time",2,5)};}
    int chartPageHeight(){return 16+charts().length*(CHART_HEIGHT+16);}
    static String luaNumber(double v){
        if(Double.isNaN(v))return "nan";if(Double.isInfinite(v))return v>0?"inf":"-inf";
        if(v==Math.rint(v)&&Math.abs(v)<1e15)return Long.toString((long)v);
        var bd=new java.math.BigDecimal(v).round(new java.math.MathContext(14)).stripTrailingZeros();
        return bd.scale()<-14||bd.scale()>20?String.format(Locale.ROOT,"%.14g",v):bd.toPlainString();
    }
    static String pointToString(int kind,double point){
        return switch(kind){
            case 1->luaNumber(Math.ceil(point*100000*100)/100000)+"%";
            case 2->luaNumber(Math.floor(point*100000)/100000)+"/s";
            case 3->luaNumber(Math.floor(point*10000000+.5)/100000)+"%";
            case 4->luaNumber(Math.floor(point*10000+.5)/10000)+"/s";
            case 5->luaNumber(Math.floor(point*10000000+.5)/10000)+"ms";
            default->{double value=point*10000;yield value<1&&value>0?"<"+luaNumber(1/10000.0):luaNumber(Math.floor(value+.5)/10000);}
        };
    }
    static float[] greenYellowRed(double unit,boolean has){
        double b=.9;if(!has)return new float[]{0,0,0};if(unit<=0)return new float[]{1,1,1};
        if(unit<=.5){unit*=2;return new float[]{(float)(unit*b),(float)b,0};}
        if(unit<=1){unit=unit*2-1;return new float[]{(float)b,(float)((1-unit)*b),0};}
        return new float[]{1,0,0};
    }
    float[] notifyColor(List<double[]> points){
        if(tab!=2)return new float[]{.5f,.5f,.5f};
        if(points.isEmpty())return greenYellowRed(0,false);
        double[] s=points.get(points.size()-1);double point=Math.clamp(s[0],0,1);point=Math.max(s[1]>0?.000001:0,Math.pow(point,.25));
        return greenYellowRed(point,true);
    }
    int sideViewH(){return wch-1;}
    int sideCanvasH(){return chartNames().size()*17;}

    public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);mouseX=px(mx);mouseY=py(my);
        if(!tabVisible(tab)){closeChart();tab=0;rowsKey="";}
        subscribe(tab==1&&permitted(),tab>=2&&permitted());
        layout();hoverTarget=targetAt(mouseX,mouseY);
        UiDraw.fill(g,fx0,fy0,fx0+W,fy0+H,rgb(frameRgb()));
        UiDraw.fill(g,fx0,fy0,fx0+W-(HANDLE+BORDER),fy0+HANDLE,modern()?0xA3000000:fill("handle",FRAME_RGB));
        UiDraw.flatText(g,modern()?"Developer Console":"ROBLOX Developer Console",fx0+5,fy0,W-26-5,HANDLE,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
        int ex=fx0+W-HANDLE;
        UiDraw.fill(g,ex,fy0,ex+HANDLE,fy0+HANDLE,modern()?(hovered("exit")?0x1AFFFFFF:0):fill("exit",FRAME_RGB));
        boolean big=hovered("exit")&&!clicking("exit");int es=big?18:16;image(g,EXIT_IMAGE,ex+(HANDLE-es)/2,fy0+(HANDLE-es)/2,es,es,0);
        int ry=fy0+H-HANDLE;
        UiDraw.fill(g,ex,ry,ex+HANDLE,ry+HANDLE,modern()?0:fill("resize",FRAME_RGB));
        image(g,RESIZE_IMAGE,ex,ry,HANDLE,HANDLE,0);
        if(optH>0){
            CoreGui.clip(g,ix,optTop,ix+iw,optTop+optH);int oy=optTop+(OPTION_AREA-optH);
            if(logTab(tab)){
                UiDraw.flatText(g,"Filters",ix+4,oy+2,54,CHECKBOX,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
                int x=ix+54;for(int i=0;i<4;i++){checkbox(g,"check:"+i,x,oy+4,MESSAGE_RGB[i],show[i]);x+=CHECKBOX+4;}
                x+=8;UiDraw.flatText(g,"Word Wrap",x+4,oy+2,54+CHECKBOX,CHECKBOX,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
                checkbox(g,"check:4",x+54+CHECKBOX,oy+4,new float[]{.65f,.65f,.65f},wrap);
            }else if(tab==2){
                int lw=UiDraw.width("Show inactive",18,false)+6;UiDraw.flatText(g,"Show inactive",ix+4,oy+2,lw,CHECKBOX,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
                checkbox(g,"check:5",ix+4+lw,oy+4,new float[]{1,1,1},showInactive);
            }
            UiDraw.flatText(g,"Contains:",ix+4,oy+4+CHECKBOX+4,60,CHECKBOX,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
            int bx=ix+68,by=oy+4+CHECKBOX+4,bw=Math.max(UiDraw.width(FILTER.text,18,false),150);
            UiDraw.fill(g,bx,by,bx+bw,by+CHECKBOX,rgb(contains.isEmpty()?FRAME_RGB:RUNNING_RGB));
            UiDraw.flatText(g,FILTER.text,bx,by,bw,CHECKBOX,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
            caret(g,FILTER,bx+UiDraw.width(FILTER.text.substring(0,FILTER.cursor),18,false),by+(CHECKBOX-18)/2,18);
            CoreGui.unclip(g);
        }
        CoreGui.clip(g,ix,iy,ix+tabsW,iy+TAB);
        int tx=ix+BORDER;
        for(int i=0;i<TABS.length;i++){if(!tabVisible(i))continue;tx+=3;boolean open=i==tab;int ly=iy+4,lh=TAB-(open?4:7);
            if(modern()){int tw=UiDraw.width(TABS[i].title,16,true)+16;if(hovered("tab:"+i))UiDraw.fill(g,tx,iy,tx+tw,iy+TAB,0x1AFFFFFF);UiDraw.flatText(g,TABS[i].title,tx,iy,tw,TAB,16,open?0xFFFFFFFF:0x80FFFFFF,true,XAlign.CENTER,YAlign.CENTER);if(open)UiDraw.fill(g,tx,iy+TAB-4,tx+tw,iy+TAB,0xFF32B5FF);tx+=tw+3;continue;}
            UiDraw.fill(g,tx,ly,tx+TABS[i].width,ly+lh,fill("tab:"+i,FRAME_RGB));
            UiDraw.flatText(g,TABS[i].title,tx,ly,TABS[i].width,lh,14,TEXT_COLOR,false,XAlign.CENTER,YAlign.CENTER);
            tx+=TABS[i].width+3;}
        CoreGui.unclip(g);
        UiDraw.fill(g,wx,wy,wx+ww,wy+wh,modern()?0x40000000:rgb(FRAME_RGB));
        if(logTab(tab))renderLog(g);else renderStats(g);
        renderScrollbar(g);
        if(commandLine())renderCommandLine(g);
        g.pose().pushPose();g.pose().translate(0,0,10);image(g,GEAR_IMAGE,gearX,gearY,GEAR,GEAR,(float)(-90*gearT()));g.pose().popPose();
        UiDraw.end(g);
    }
    void checkbox(GuiGraphics g,String id,int x,int y,float[] color,boolean value){
        int opaque=0xFF000000|rgb(color)&0xFFFFFF;
        UiDraw.fill(g,x,y,x+CHECKBOX,y+2,opaque);UiDraw.fill(g,x,y+CHECKBOX-2,x+CHECKBOX,y+CHECKBOX,opaque);UiDraw.fill(g,x,y,x+2,y+CHECKBOX,opaque);UiDraw.fill(g,x+CHECKBOX-2,y,x+CHECKBOX,y+CHECKBOX,opaque);
        UiDraw.fill(g,x+2,y+2,x+CHECKBOX-2,y+CHECKBOX-2,fill(id,FRAME_RGB));
        if(value)UiDraw.fill(g,x+6,y+6,x+CHECKBOX-6,y+CHECKBOX-6,opaque);
    }
    void caret(GuiGraphics g,Box box,int x,int y,int size){if(!box.focused)return;long now=System.nanoTime();boolean shown=((now-box.blink)/300_000_000L)%2==1;if(shown)UiDraw.fill(g,x,y,x+1,y+size,TEXT_COLOR);}
    void renderLog(GuiGraphics g){
        refreshRows(messages(),ww-5);
        refreshDimension(wh,bodyHeight);
        CoreGui.clip(g,wx,wy,wx+ww,wy+wh);
        for(Row r:rows){int y=wy+bodyY+r.y();if(y+r.height()<wy||y>wy+wh)continue;int color=r.line().type()>=0&&r.line().type()<4?MESSAGE_COLORS[r.line().type()]:UNKNOWN_COLOR;int ly=y;
            for(String s:r.lines()){UiDraw.flatText(g,s,wx+5,ly,ww-5,10,10,color,false,XAlign.LEFT,YAlign.TOP);ly+=10;}}
        CoreGui.unclip(g);
    }
    void renderStats(GuiGraphics g){
        List<String> names=chartNames();String open=openChart[tab];
        if(open!=null&&!history().containsKey(open)){openChart[tab]=null;open=null;}
        int pageH=open==null?wh:chartPageHeight();
        refreshDimension(wh,pageH);
        if(open!=null){
            CoreGui.clip(g,wx,wy,wx+ww,wy+wh);
            int cx=wx+SIDE_MENU+16,cy=wy+bodyY+16;var points=history().get(open);
            for(Chart c:charts()){chart(g,c,points,cx,cy);cy+=CHART_HEIGHT+16;}
            CoreGui.unclip(g);
        }
        UiDraw.fill(g,wcx,wcy,wcx+SIDE_MENU,wcy+wch,rgb(FRAME_RGB));
        int viewH=sideViewH(),canvasH=sideCanvasH();sideScroll[tab]=Math.clamp(sideScroll[tab],0,Math.max(0,canvasH-viewH));
        CoreGui.clip(g,wcx,wcy+1,wcx+SIDE_MENU,wcy+1+viewH);
        int y=wcy+1-sideScroll[tab];
        for(String name:names){boolean isOpen=name.equals(open);int bw=SIDE_MENU-(isOpen?14:24),bx=wcx+1;
            if(y+16>=wcy&&y<=wcy+1+viewH){
                UiDraw.fill(g,bx,y,bx+bw,y+16,fill("chart:"+name,SCRIPT_RGB));
                float[] n=notifyColor(history().get(name));UiDraw.fill(g,bx,y,bx+8,y+16,0xFF000000|rgb(n)&0xFFFFFF);
                UiDraw.flatText(g,name,bx+12,y,bw-13,16,14,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);}
            y+=17;}
        CoreGui.unclip(g);
        UiDraw.scrollbar(g,wcx+SIDE_MENU,wcy+1,viewH,canvasH,sideScroll[tab]);
    }
    void chart(GuiGraphics g,Chart c,List<double[]> points,int x,int y){
        UiDraw.fill(g,x,y,x+CHART_WIDTH,y+CHART_HEIGHT,rgb(FRAME_RGB));
        UiDraw.fill(g,x,y,x+CHART_WIDTH,y+CHART_TITLE,rgb(FRAME_RGB));
        UiDraw.flatText(g,c.title(),x+4,y,CHART_WIDTH-4,CHART_TITLE,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
        double[] last=points.isEmpty()?null:points.get(points.size()-1);
        UiDraw.flatText(g,"Current: "+(last==null?"":pointToString(c.kind(),last[c.statIndex()])),x+4,y+CHART_TITLE+1,CHART_WIDTH-4,CHART_TITLE,14,TEXT_COLOR,false,XAlign.LEFT,YAlign.CENTER);
        int gx=x+BORDER,gy=y+CHART_TITLE+CHART_DATA,gw=CHART_WIDTH-BORDER*2,gh=CHART_GRAPH;
        UiDraw.fill(g,gx,gy,gx+gw,gy+gh,rgb(FRAME_RGB));
        CoreGui.clip(g,gx,gy,gx+gw,gy+gh);
        int first=Math.max(0,points.size()-NUM_BARS);double max=0;
        for(int i=first;i<points.size();i++)max=Math.max(max,points.get(i)[c.statIndex()]);
        double[] st=scales.computeIfAbsent(tab+":"+c.title(),k->new double[]{1,1,0});
        double scale=max>0?1/max*.95:st[0];
        long now=System.nanoTime();
        if(Math.abs(scale-st[0])>=.0000001){st[1]=currentScale(st,now);st[0]=scale;st[2]=now;}
        double drawScale=currentScale(st,now);
        double slide=Math.clamp((now-statsAt)/2.5e8,0,1);double shift=-(BAR_WIDTH+1)*(1-Math.sin(slide*Math.PI/2));
        for(int i=points.size()-1,k=0;i>=first;i--,k++){double h=Math.clamp(points.get(i)[c.statIndex()]*drawScale,0,1);int bh=(int)Math.round(h*gh),bx=gx+1+(BAR_WIDTH+1)*k+(int)Math.round(shift);if(bh>0)UiDraw.fill(g,bx,gy+gh-bh,bx+BAR_WIDTH,gy+gh,0xFF0080FF);}
        for(int p=0;p<=NUM_BARS;p++){int h=p%60==0?24:p%30==0?12:p%15==0?4:p%5==0?1:0;if(h==0)continue;int nx=gx+p*(BAR_WIDTH+1);UiDraw.fill(g,nx,gy+gh-h,nx+1,gy+gh,0xFFFFFFFF);}
        CoreGui.unclip(g);
    }
    static double currentScale(double[] st,long now){double p=Math.clamp((now-(long)st[2])/2.5e8,0,1),e=Math.sin(p*Math.PI/2);return st[1]+(st[0]-st[1])*e;}
    void renderScrollbar(GuiGraphics g){
        boolean visible=scrollHeight<1&&bodyH>windowH;
        if(!visible){UiDraw.fill(g,sbX,sbY,sbX+HANDLE,sbY+sbH,rgb(FRAME_RGB));return;}
        UiDraw.fill(g,sbX,trackY,sbX+HANDLE,trackY+trackH,rgb(FRAME_RGB));
        UiDraw.fill(g,sbX,sbY,sbX+HANDLE,sbY+HANDLE,fill("up",FRAME_RGB));image(g,ARROW_IMAGE,sbX,sbY,HANDLE,HANDLE,0);
        int dy=trackY+trackH+1;UiDraw.fill(g,sbX,dy,sbX+HANDLE,dy+HANDLE,fill("down",FRAME_RGB));image(g,ARROW_IMAGE,sbX,dy,HANDLE,HANDLE,180);
        int barH=(int)Math.round(trackH*scrollHeight),barY=trackY+(int)Math.round(scrollValue*(trackH-barH));
        UiDraw.fill(g,sbX,barY,sbX+HANDLE,barY+barH,rgb(FRAME_RGB));image(g,GRIP_IMAGE,sbX+HANDLE/2-8,barY+barH/2-8,16,16,0);
    }
    int cmdBoxWidth(){return cmdW-4-4-12;}
    List<String> cmdLines(Cmd c){return wrapLines(c.box.text,18,cmdBoxWidth());}
    void renderCommandLine(GuiGraphics g){
        Cmd c=CMDS[tab];List<String> lines=cmdLines(c);int textH=Math.max(1,lines.size())*18;int frameH=textH>CMD?textH+2:CMD;
        UiDraw.fill(g,cmdX,cmdY,cmdX+cmdW,cmdY+frameH,rgb(FRAME_RGB));
        CoreGui.clip(g,cmdX,cmdY,cmdX+cmdW,cmdY+frameH);
        UiDraw.flatText(g,">",cmdX+4,cmdY,12,frameH-1,14,TEXT_COLOR,false,XAlign.CENTER,YAlign.CENTER);
        int bx=cmdX+4+12+2,ly=cmdY;
        for(String s:lines){UiDraw.flatText(g,s,bx,ly,cmdBoxWidth(),18,18,TEXT_COLOR,false,XAlign.LEFT,YAlign.TOP);ly+=18;}
        if(c.box.focused){int[] pos=caretPosition(c.box);caret(g,c.box,bx+pos[0],cmdY+pos[1]*18,18);}
        CoreGui.unclip(g);
    }
    int[] caretPosition(Box box){
        List<int[]> ranges=wrapRanges(box.text,18,cmdBoxWidth());
        for(int i=0;i<ranges.size();i++){int[] r=ranges.get(i);if(box.cursor<=r[1]||i==ranges.size()-1){int at=Math.clamp(box.cursor,r[0],r[1]);return new int[]{UiDraw.width(box.text.substring(r[0],at),18,false),i};}}
        return new int[]{0,0};
    }
    void closeChart(){openChart[tab]=null;}
    String targetAt(double x,double y){
        if(in(x,y,fx0+W-HANDLE,fy0,HANDLE,HANDLE))return "exit";
        if(in(x,y,fx0+W-HANDLE,fy0+H-HANDLE,HANDLE,HANDLE))return "resize";
        if(in(x,y,fx0,fy0,W-(HANDLE+BORDER),HANDLE))return "handle";
        if(in(x,y,gearX,gearY,GEAR,GEAR))return "gear";
        if(optH>0&&in(x,y,ix,optTop,iw,optH)){int oy=optTop+(OPTION_AREA-optH);
            if(logTab(tab)){int cx=ix+54;for(int i=0;i<4;i++){if(in(x,y,cx+2,oy+6,CHECKBOX-4,CHECKBOX-4))return "check:"+i;cx+=CHECKBOX+4;}cx+=8;if(in(x,y,cx+54+CHECKBOX+2,oy+6,CHECKBOX-4,CHECKBOX-4))return "check:4";}
            else if(tab==2){int lw=UiDraw.width("Show inactive",18,false)+6;if(in(x,y,ix+4+lw+2,oy+6,CHECKBOX-4,CHECKBOX-4))return "check:5";}
            int bw=Math.max(UiDraw.width(FILTER.text,18,false),150);if(in(x,y,ix+68,oy+4+CHECKBOX+4,bw,CHECKBOX))return "filter";
            return "options";}
        if(in(x,y,ix,iy,tabsW,TAB)){int tx=ix+BORDER;for(int i=0;i<TABS.length;i++){if(!tabVisible(i))continue;tx+=3;if(in(x,y,tx,iy,TABS[i].width,TAB))return "tab:"+i;tx+=TABS[i].width+3;}return "tabs";}
        if(commandLine()){List<String> lines=cmdLines(CMDS[tab]);int textH=Math.max(1,lines.size())*18,frameH=textH>CMD?textH+2:CMD;if(in(x,y,cmdX,cmdY,cmdW,frameH))return "cmd";}
        boolean visible=scrollHeight<1&&bodyH>windowH;
        if(visible){if(in(x,y,sbX,sbY,HANDLE,HANDLE))return "up";if(in(x,y,sbX,trackY+trackH+1,HANDLE,HANDLE))return "down";int barH=(int)Math.round(trackH*scrollHeight),barY=trackY+(int)Math.round(scrollValue*(trackH-barH));if(in(x,y,sbX,barY,HANDLE,barH))return "bar";if(in(x,y,sbX,trackY,HANDLE,trackH))return "track";}
        if(!logTab(tab)&&in(x,y,wcx,wcy+1,SIDE_MENU,sideViewH())){int cy=wcy+1-sideScroll[tab];for(String name:chartNames()){if(in(x,y,wcx+1,cy,SIDE_MENU-(name.equals(openChart[tab])?14:24),16))return "chart:"+name;cy+=17;}return "side";}
        if(in(x,y,wx,wy,ww,wh))return "window";
        if(in(x,y,fx0,fy0,W,H))return "frame";
        return null;
    }
    void unfocus(){for(var c:CMDS)if(c.box.focused)c.lost();FILTER.focused=false;}
    @Override public boolean mouseClicked(double mx,double my,int button){
        double x=px(mx),y=py(my);layout();String t=targetAt(x,y);
        if(button==1){if("window".equals(t)&&logTab(tab)){for(Row r:rows){int ry=wy+bodyY+r.y();if(y>=ry&&y<ry+r.height()){minecraft.keyboardHandler.setClipboard(r.line().text());break;}}}return true;}
        if(button!=0)return true;
        if("cmd".equals(t)){if(!CMDS[tab].box.focused){unfocus();CMDS[tab].focus();}return true;}
        if("filter".equals(t)){if(!FILTER.focused){unfocus();FILTER.focus();applyFilter();}return true;}
        unfocus();
        pressTarget=t;
        if(t==null)return true;
        if(t.equals("handle")||t.equals("resize")){dragTarget=t;dragX=x;dragY=y;dragFrameX=frameX;dragFrameY=frameY;dragFrameW=frameW;dragFrameH=frameH;}
        else if(t.equals("bar")){dragTarget=t;dragX=x;dragY=y;dragValue=scrollValue;}
        else if(t.startsWith("chart:"))openChart[tab]=t.substring(6);
        return true;
    }
    @Override public boolean mouseReleased(double mx,double my,int button){
        if(button!=0)return true;double x=px(mx),y=py(my);layout();String t=pressTarget;pressTarget=null;dragTarget=null;
        if(t==null||!t.equals(targetAt(x,y)))return true;
        switch(t){
            case "exit"->onClose();
            case "gear"->{optionsFrom=optionsT();optionsOpen=!optionsOpen;optionsStart=System.nanoTime();}
            case "up"->scroll(-SCROLL_DISTANCE);
            case "down"->scroll(SCROLL_DISTANCE);
            default->{
                if(t.startsWith("tab:"))openTab(Integer.parseInt(t.substring(4)));
                else if(t.startsWith("check:")){int i=Integer.parseInt(t.substring(6));if(i<4)show[i]=!show[i];else if(i==4)wrap=!wrap;else showInactive=!showInactive;}
            }
        }
        return true;
    }
    void openTab(int next){
        if(next==tab||!tabVisible(next))return;
        savedScroll[tab]=scrollValue;hasSaved[tab]=true;closeChart();
        tab=next;rowsKey="";bodyH=windowH=1;bodyY=0;
        if(hasSaved[tab])setScrollValue(savedScroll[tab]);
        if(!logTab(tab))setScrollValue(0);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double ddx,double ddy){
        if(dragTarget==null||button!=0)return true;double x=px(mx),y=py(my);int dx=(int)Math.round(x-dragX),dy=(int)Math.round(y-dragY);
        switch(dragTarget){
            case "handle"->{frameX=dragFrameX+dx;frameY=Math.max(top(),dragFrameY+dy);}
            case "resize"->{frameW=Math.max(300,dragFrameW+dx);frameH=Math.max(200,dragFrameH+dy);}
            case "bar"->setScrollValue(dragValue+(y-dragY)/trackH/(1-scrollHeight));
            default->{}
        }
        return true;
    }
    long wheelUp=System.nanoTime()-1_000_000_000_000L,wheelDown=wheelUp;
    double wheelMultiplier=1;
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(dy==0)return true;double x=px(mx),y=py(my);layout();String t=targetAt(x,y);
        if("side".equals(t)||t!=null&&t.startsWith("chart:")){
            boolean downward=dy<0;long now=System.nanoTime(),last=downward?wheelDown:wheelUp;if(downward)wheelDown=now;else wheelUp=now;double delta=10;int canvas=sideCanvasH();
            if((now-last)/1e6<=250){delta*=wheelMultiplier;wheelMultiplier=Math.min(wheelMultiplier==1?2:wheelMultiplier*4,Math.max(1,canvas*.1/10));}else wheelMultiplier=1;
            sideScroll[tab]=Math.clamp(sideScroll[tab]+(int)Math.round(downward?delta:-delta),0,Math.max(0,canvas-sideViewH()));return true;}
        if("window".equals(t))scroll(dy>0?-SCROLL_DISTANCE:SCROLL_DISTANCE);
        return true;
    }
    void applyFilter(){String text=FILTER.text.toLowerCase(Locale.ROOT);if(!text.equals(contains)){contains=text;rowsKey="";}}
    @Override public boolean charTyped(char c,int mods){
        if(c<0x20||c>0x7E)return true;
        for(var cmd:CMDS)if(cmd.box.focused){cmd.box.insert(String.valueOf(c));cmd.box.blink=System.nanoTime();return true;}
        if(FILTER.focused){FILTER.insert(String.valueOf(c));FILTER.blink=System.nanoTime();applyFilter();return true;}
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        boolean repeat=!down.add(key);
        Cmd typing=null;for(var c:CMDS)if(c.box.focused)typing=c;
        if(key==GLFW.GLFW_KEY_F9){if(!repeat)onClose();return true;}
        if(key==GLFW.GLFW_KEY_ESCAPE){if(repeat)return true;if(typing!=null||FILTER.focused)unfocus();else onClose();return true;}
        if(typing!=null){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){String text=typing.enter();run(text);return true;}
            if(key==GLFW.GLFW_KEY_UP){if(!repeat)typing.up();return true;}
            if(key==GLFW.GLFW_KEY_DOWN){if(!repeat)typing.back(-1);return true;}
            if(typing.box.key(key,mods))typing.box.blink=System.nanoTime();
            return true;
        }
        if(FILTER.focused){
            if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){FILTER.focused=false;return true;}
            if(FILTER.key(key,mods)){FILTER.blink=System.nanoTime();applyFilter();}
            return true;
        }
        if(!repeat)KeyMapping.set(InputConstants.getKey(key,scan),true);
        return true;
    }
    @Override public boolean keyReleased(int key,int scan,int mods){down.remove(key);KeyMapping.set(InputConstants.getKey(key,scan),false);return true;}
    void run(String text){
        if(text.length()<=1)return;
        if(tab==0)com.roblocraft.luau.client.ClientHost.runConsole(text);
        else if(tab==1&&permitted()){
            if(text.length()>32000){add(SERVER,new Line(3,System.currentTimeMillis()/1000,"Command exceeds the 32000 character limit"));return;}
            request(LuauConsoleRequestPayload.RUN,text);
        }
    }
}
