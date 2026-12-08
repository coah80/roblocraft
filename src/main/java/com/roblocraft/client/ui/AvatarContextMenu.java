package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * Port of CoreScripts/AvatarContextMenu (AvatarContextMenu.lua, ContextMenuGui, ContextMenuItems, ContextMenuUtil, PlayerCarousel, ThemeHandler's default theme): clicking another player's avatar opens a small
 * menu at the bottom of the screen with a headshot carousel of the players near the click, the selected player's name, and Chat (whisper), View (inspect) and Wave. Add Friend is left out, there are no Roblox friendships here.
 * A click that ends on a player opens it (cancelled if the closed menu's cursor strays over 20 px during the press), a click on another player selects them, a click on anything else closes it, Escape closes it and movement keys are swallowed while it is open.
 * It is an overlay drawn with the HUD, not a screen: the world stays interactive like the real menu, which only frees the mouse. No menu while a tool is equipped.
 */
public final class AvatarContextMenu {
    private static final double MAX_DISTANCE=100*R6Rig.STUD,OPEN=.2,CLOSE=.2,PAGE=.25,MOVE=20,ASPECT=1.15;
    private static final int FRAME=0xFF4F4F4F,HOVER=0xFF79797A,UNDERLINE=0xFF898989,SELECTED=0xFF00A2FF,ROW=52,PADDING=5;
    private enum State{CLOSED,OPENING,OPEN,CLOSING}
    private static final class Entry{final UUID id;final String name;final int order;Entry(UUID id,String name,int order){this.id=id;this.name=name;this.order=order;}}
    private record Hit(AbstractClientPlayer player){}
    private record Item(String label,boolean enabled,Runnable action){}
    private static State state=State.CLOSED;
    private static long stateAt,pageAt;
    private static double closeFrom,from,to;
    private static boolean tweening,divider,armed,consumed;
    private static final List<Entry> PAGES=new ArrayList<>();
    private static int current;
    private static UUID selected;
    private static int scroll,pressed=-1,pressX,pressY;
    private static double pressMouseX,pressMouseY;

    public static boolean open(){return state!=State.CLOSED;}
    public static UUID selected(){return state==State.CLOSED?null:selected;}
    /** A playerlist row click, standing in for PlayerDropDown: opens the menu on that player, selects them when it is open, or closes it when they already are selected. */
    public static void togglePlayer(UUID id){
        var mc=Minecraft.getInstance();if(!enabled()||mc.player==null||tool(mc.player)||state==State.CLOSING)return;
        if(state!=State.CLOSED&&id.equals(selected)){close();return;}
        var p=player(id);if(p==null)return;if(state==State.CLOSED)openMenu(p,p.position());else select(p,true);
    }
    private static boolean enabled(){var mc=Minecraft.getInstance();return UiConfig.avatarContextMenu&&UiConfig.robloxUi&&mc.player!=null&&mc.level!=null&&!mc.options.hideGui;}
    public static void initialize(){
        ClientTickEvents.START_CLIENT_TICK.register(AvatarContextMenu::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->reset());
        AvatarContextArrow.initialize();
    }
    private static void reset(){state=State.CLOSED;PAGES.clear();selected=null;armed=false;consumed=false;pressed=-1;tweening=false;}
    private static boolean tool(AbstractClientPlayer player){return com.roblocraft.gear.GearServer.holding(player)||com.roblocraft.client.F3xClient.equipped()||!com.roblocraft.EquipState.unequipped(player)&&!player.getMainHandItem().isEmpty();}

    // ---- layout (UI units) ----
    private static double[] size(){
        int w=UiDraw.width(),h=UiDraw.height();double bw=.95*w,bh=.9*h,width,height;
        if(w<h){width=bw;height=width/ASPECT;if(height>bh){height=bh;width=height*ASPECT;}}else{height=bh;width=height*ASPECT;if(width>bw){width=bw;height=width/ASPECT;}}
        double k=Math.min(1,Math.min(300/width,300/height));width*=k;height*=k;k=Math.max(1,Math.max(200/width,200/height));return new double[]{width*k,height*k};
    }
    private static double ease(double t,int kind){t=Math.clamp(t,0,1);return kind==0?1-(1-t)*(1-t):kind==1?t*t:t<.5?2*t*t:1-Math.pow(-2*t+2,2)/2;}
    private static double bottom(double height){
        int h=UiDraw.height();double on=.98*h,t=(System.nanoTime()-stateAt)/1e9;
        return switch(state){case OPENING->h+300+(on-(h+300))*ease(t/OPEN,0);case CLOSING->closeFrom+(h+height-closeFrom)*ease(t/CLOSE,1);default->on;};
    }
    /** Menu rectangle: x, y, w, h. */
    private static int[] rect(){var s=size();double bottom=bottom(s[1]);return new int[]{(int)Math.round((UiDraw.width()-s[0])/2),(int)Math.round(bottom-s[1]),(int)Math.round(s[0]),(int)Math.round(s[1])};}
    private static int carouselHeight(int[] r){return (int)Math.round(r[3]*.28);}
    private static int nameHeight(int[] r){return (int)Math.round(r[3]*.16);}
    private static int listTop(int[] r){return r[1]+carouselHeight(r)+nameHeight(r);}
    private static int listHeight(int[] r){return (int)Math.round(r[3]*.54);}
    private static int page(int[] r){return carouselHeight(r)-10;}
    private static int closeSize(int[] r){return (int)Math.round(Math.min(.05*r[2],.1*r[3]));}
    private static int arrowSize(int[] r){return (int)Math.round(Math.min(.3*r[2],.3*carouselHeight(r)));}
    private static boolean inside(double x,double y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}

    // ---- carousel ----
    private static int total(){return PAGES.size()+(divider?1:0);}
    private static double position(){
        if(!tweening)return to;double t=(System.nanoTime()-pageAt)/1e9/PAGE;
        if(t>=1){tweening=false;return to;}return from+(to-from)*ease(t,0);
    }
    private static int wrap(int i){int n=Math.max(1,total());return Math.floorMod(i,n);}
    private static void moveTo(double target,boolean tween){from=position();to=target;tweening=tween&&from!=to;pageAt=System.nanoTime();}
    /** PlayerCarousel:SwitchToPlayerEntry / JumpTo: the shortest way round the circle. */
    private static void jump(int index,boolean tween){
        int n=total();double now=position();double delta=Math.floorMod(index-(int)Math.round(now),n);if(delta>n/2.0)delta-=n;
        current=index;selected=PAGES.get(index).id;moveTo(Math.round(now)+delta,tween);
    }
    /** Next / Previous: the divider page is skipped straight away. */
    private static void step(int direction){
        int n=total();if(n<=1)return;int next=wrap(current+direction),steps=direction;
        if(divider&&next==PAGES.size()){next=wrap(next+direction);steps+=direction;}
        current=next;selected=PAGES.get(current).id;moveTo(Math.round(position())+steps,true);
    }
    private static Entry entry(UUID id){for(var e:PAGES)if(e.id.equals(id))return e;return null;}
    private static AbstractClientPlayer player(UUID id){var level=Minecraft.getInstance().level;return level==null?null:level.getPlayerByUUID(id) instanceof AbstractClientPlayer p?p:null;}
    private static void select(AbstractClientPlayer player,boolean tween){
        if(player.getUUID().equals(selected))return;
        if(entry(player.getUUID())==null){int order=0;PAGES.add(new Entry(player.getUUID(),name(player),order));PAGES.sort(Comparator.comparingInt(e->e.order));}
        for(int i=0;i<PAGES.size();i++)if(PAGES.get(i).id.equals(player.getUUID())){jump(i,tween);break;}
        scroll=0;
    }
    private static String name(AbstractClientPlayer p){return RobloxNames.name(p.getUUID(),p.getGameProfile().getName());}

    // ---- open / close ----
    private static void openMenu(AbstractClientPlayer player,Vec3 point){
        var mc=Minecraft.getInstance();PAGES.clear();
        for(var p:mc.level.players())if(p!=mc.player)PAGES.add(new Entry(p.getUUID(),name(p),(int)(p.position().add(0,AvatarClient.rootHeight(p)*R6Rig.STUD,0).distanceTo(point)/R6Rig.STUD)));
        PAGES.sort(Comparator.comparingInt(e->e.order));
        divider=PAGES.size()>=4;selected=null;scroll=0;
        select(player,false);state=State.OPENING;stateAt=System.nanoTime();pressed=-1;
        mc.options.keyUp.setDown(false);mc.options.keyDown.setDown(false);mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);mc.options.keyJump.setDown(false);
        if(RobloxCamera.INSTANCE.active())RobloxCamera.INSTANCE.syncMouse();else mc.mouseHandler.releaseMouse();
    }
    public static void close(){
        if(state==State.CLOSED||state==State.CLOSING)return;
        var s=size();closeFrom=bottom(s[1]);state=State.CLOSING;stateAt=System.nanoTime();pressed=-1;
    }
    public static void dismiss(){closeNow();}
    private static void closeNow(){if(state==State.CLOSED)return;reset();net.minecraft.client.KeyMapping.setAll();var mc=Minecraft.getInstance();if(RobloxCamera.INSTANCE.active())RobloxCamera.INSTANCE.syncMouse();else if(mc.screen==null)mc.mouseHandler.grabMouse();}

    private static void tick(Minecraft mc){
        if(armed&&state==State.CLOSED&&!mc.mouseHandler.isMouseGrabbed()&&strayed(mc,mc.mouseHandler.xpos(),mc.mouseHandler.ypos()))armed=false;
        if(state==State.CLOSED)return;
        if(!enabled()||mc.screen!=null||mc.player==null||tool(mc.player)){closeNow();return;}
        double t=(System.nanoTime()-stateAt)/1e9;
        if(state==State.OPENING&&t>=OPEN)state=State.OPEN;
        if(state==State.CLOSING&&t>=CLOSE){closeNow();return;}
        // ContextMenuUtil:DisablePlayerMovement sinks forward, backward, left, right and jump.
        mc.options.keyUp.setDown(false);mc.options.keyDown.setDown(false);mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);mc.options.keyJump.setDown(false);
        // PlayerRemoving: an entry leaves the carousel unless it is the selected player.
        boolean removed=false;for(var it=PAGES.iterator();it.hasNext();){var e=it.next();if(!e.id.equals(selected)&&player(e.id)==null){it.remove();removed=true;}}
        if(removed){divider=PAGES.size()>=4;for(int i=0;i<PAGES.size();i++)if(PAGES.get(i).id.equals(selected))current=i;moveTo(current,false);}
    }

    // ---- world click (AvatarContextMenu.lua clickedOnPoint) ----
    private static double[] cursor(Minecraft mc){return !RobloxCamera.INSTANCE.active()&&mc.mouseHandler.isMouseGrabbed()?new double[]{mc.getWindow().getScreenWidth()/2.0,mc.getWindow().getScreenHeight()/2.0}:state!=State.CLOSED?new double[]{mc.mouseHandler.xpos(),mc.mouseHandler.ypos()}:new double[]{RobloxCamera.INSTANCE.cursorX(),RobloxCamera.INSTANCE.cursorY()};}
    /** The nearest thing under the cursor within 100 studs: a player (not the local one, unless it is nearer and so blocks the others), anything else is no player. */
    private static Hit pick(Minecraft mc,double[] cursor,Vec3[] hitPoint){
        var ray=RobloxCamera.INSTANCE.ray(1,cursor[0],cursor[1]);Vec3 start=ray[0],end=start.add(ray[1].scale(MAX_DISTANCE));
        var block=mc.level.clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,mc.player));
        double best=block.getType()==net.minecraft.world.phys.HitResult.Type.MISS?Double.POSITIVE_INFINITY:start.distanceToSqr(block.getLocation());Entity found=null;Vec3 point=block.getLocation();
        boolean ignoreLocal=RobloxCamera.INSTANCE.active()?RobloxCamera.INSTANCE.firstPerson():mc.options.getCameraType().isFirstPerson();
        for(var entity:mc.level.getEntities((Entity)null,new AABB(start,end).inflate(1),e->!e.isSpectator()&&(ignoreLocal?e!=mc.player:true))){
            Optional<Vec3> hit=entity instanceof AbstractClientPlayer p?parts(p,start,end):entity.getBoundingBox().inflate(entity.getPickRadius()).clip(start,end);
            if(hit.isPresent()&&start.distanceToSqr(hit.get())<best){best=start.distanceToSqr(hit.get());found=entity;point=hit.get();}
        }
        hitPoint[0]=point;return new Hit(found instanceof AbstractClientPlayer p?p:null);
    }
    /** workspace:Raycast hits the character's actual parts: the rig's part boxes posed like the avatar (R6 or R15), the first one the ray enters. */
    private static Optional<Vec3> parts(AbstractClientPlayer p,Vec3 start,Vec3 end){
        if(!com.roblocraft.RobloxServer.visual(p))return p.getBoundingBox().clip(start,end);
        float partial=WorldProjection.partial();boolean r15=AvatarClient.r15(p);var root=com.roblocraft.client.avatar.VanillaAvatarPose.root(p,partial);
        var poses=r15?AvatarClient.poses15(p,partial):AvatarClient.poses(p,partial);int n=r15?com.roblocraft.client.avatar.R15Rig.PARTS:R6Rig.SIZES.length;var layout=r15?AvatarClient.definition(p).layout():null;
        Vec3 origin=p.getPosition(partial);double nearest=Double.POSITIVE_INFINITY;float k=1/R6Rig.STUD;
        for(int i=0;i<n;i++){
            float[] size=r15?layout.sizes[i]:new float[]{R6Rig.SIZES[i].x,R6Rig.SIZES[i].y,R6Rig.SIZES[i].z};var inverse=new org.joml.Matrix4f(root).mul(poses[i]).invert();
            org.joml.Vector3f s=inverse.transformPosition(new org.joml.Vector3f((float)(start.x-origin.x)*k,(float)(start.y-origin.y)*k,(float)(start.z-origin.z)*k)),e=inverse.transformPosition(new org.joml.Vector3f((float)(end.x-origin.x)*k,(float)(end.y-origin.y)*k,(float)(end.z-origin.z)*k));
            double t0=0,t1=1;float[] a={s.x,s.y,s.z},b={e.x-s.x,e.y-s.y,e.z-s.z};boolean miss=false;
            for(int axis=0;axis<3&&!miss;axis++){double half=size[axis]/2;
                if(Math.abs(b[axis])<1e-9){if(Math.abs(a[axis])>half)miss=true;}
                else{double u=(-half-a[axis])/b[axis],v=(half-a[axis])/b[axis];t0=Math.max(t0,Math.min(u,v));t1=Math.min(t1,Math.max(u,v));if(t0>t1)miss=true;}}
            if(!miss&&t0<nearest)nearest=t0;
        }
        return nearest==Double.POSITIVE_INFINITY?Optional.empty():Optional.of(start.add(end.subtract(start).scale(nearest)));
    }
    /** More than 20 px of cursor travel since the press (UI units). */
    private static boolean strayed(Minecraft mc,double xpos,double ypos){return Math.hypot(ux(mc,xpos)-ux(mc,pressMouseX),uy(mc,ypos)-uy(mc,pressMouseY))>MOVE;}
    /**
     * Left button press and release in the world. The press only decides whether the click is swallowed (a press on a player, so no punch, and its release); like
     * AvatarContextMenu.lua clickedOnPoint the pick happens at the release. A closed menu drops the click once the cursor strays over 20 px; an open one has no tolerance.
     */
    public static boolean world(int button,int action,double xpos,double ypos){
        var mc=Minecraft.getInstance();if(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT)return false;
        if(action==GLFW.GLFW_PRESS){
            armed=false;consumed=false;
            if(!enabled()||mc.screen!=null||mc.player==null||tool(mc.player))return false;
            var hit=pick(mc,cursor(mc),new Vec3[1]);consumed=hit.player()!=null&&hit.player()!=mc.player;armed=true;pressMouseX=xpos;pressMouseY=ypos;
            return consumed;
        }
        if(action!=GLFW.GLFW_RELEASE)return false;
        boolean was=consumed,act=armed;armed=false;consumed=false;
        if(act&&mc.screen==null&&enabled()&&mc.player!=null&&!tool(mc.player)&&(state!=State.CLOSED||mc.mouseHandler.isMouseGrabbed()||!strayed(mc,xpos,ypos))){
            var point=new Vec3[1];var hit=pick(mc,cursor(mc),point);var player=hit.player();
            if(player!=null&&player!=mc.player){if(state==State.CLOSED)openMenu(player,point[0]);else select(player,true);}
            else if(player==null&&state!=State.CLOSED)close();
        }
        return was;
    }

    // ---- menu input ----
    private static List<Item> items(){
        var mc=Minecraft.getInstance();var entry=entry(selected);var player=selected==null?null:player(selected);List<Item> items=new ArrayList<>();
        if(entry==null||player==null)return items;String name=entry.name;boolean blocked=ChatInput.hidden(name);
        items.add(new Item(blocked?"Chat Disabled":"Chat",!blocked,()->{close();CoreGui.chat=true;mc.setScreen(new RobloxChatScreen("/w "+name+" "));}));
        long userId=UsernameClient.userId(selected);
        if(userId>0){UUID id=selected;items.add(new Item("View",true,()->{close();mc.setScreen(new InspectScreen(id));}));}
        items.add(new Item("Wave",true,()->{close();AvatarClient.emote("wave");}));
        return items;
    }
    private static double ux(Minecraft mc,double x){return x*mc.getWindow().getWidth()/mc.getWindow().getScreenWidth()/UiConfig.scale();}
    private static double uy(Minecraft mc,double y){return y*mc.getWindow().getHeight()/mc.getWindow().getScreenHeight()/UiConfig.scale();}
    /** What lies under a point of the menu: 0 close button, 1 previous arrow, 2 next arrow, 100+i carousel page, 200+i item, -1 nothing clickable. */
    private static int hit(int[] r,double x,double y){
        int cs=closeSize(r);if(inside(x,y,r[0]+r[2]-10-cs,r[1]+10,cs,cs))return 0;
        int ch=carouselHeight(r),as=arrowSize(r),ay=r[1]+ch/2-as/2;
        if(total()>1&&inside(x,y,r[0]+5,ay,as,as))return 1;if(total()>1&&inside(x,y,r[0]+r[2]-5-as,ay,as,as))return 2;
        if(y>=r[1]&&y<r[1]+ch){double p=position();int ps=page(r);double cx=r[0]+r[2]/2.0;for(int i=0;i<PAGES.size();i++){double d=offset(i,p);double px=cx+d*(ps+PADDING)-ps/2.0;if(x>=Math.max(px,r[0]+r[2]*.1)&&x<Math.min(px+ps,r[0]+r[2]*.9)&&y>=r[1]+5&&y<r[1]+5+ps)return 100+i;}}
        int lt=listTop(r),lh=listHeight(r),lw=r[2]-12;
        if(inside(x,y,r[0]+6,lt,lw,lh)){int row=(int)((y-lt+scroll)/ROW),count=items().size();if(row>=0&&row<count)return 200+row;}
        return -1;
    }
    private static double offset(int index,double position){int n=Math.max(1,total());double d=(index-position)%n;if(d<-n/2.0)d+=n;else if(d>n/2.0)d-=n;return d;}
    /** Mouse events over the menu. Returns whether the menu used them up. */
    public static boolean mouse(int button,int action,double xpos,double ypos){
        if(state==State.CLOSED)return false;var mc=Minecraft.getInstance();if(mc.screen!=null)return false;
        var r=rect();double x=ux(mc,xpos),y=uy(mc,ypos);if(!inside(x,y,r[0],r[1],r[2],r[3]))return false;
        if(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT)return true;
        int h=hit(r,x,y);
        if(action==GLFW.GLFW_PRESS){pressed=h;return true;}
        if(action==GLFW.GLFW_RELEASE){int was=pressed;pressed=-1;if(state!=State.OPEN||was<0||was!=h)return true;
            if(was==0)close();else if(was==1)step(-1);else if(was==2)step(1);else if(was>=200){var items=items();int i=was-200;if(i<items.size()&&items.get(i).enabled())items.get(i).action().run();}
            else if(was>=100&&was-100<PAGES.size()&&!PAGES.get(was-100).id.equals(selected))jump(was-100,true);}
        return true;
    }
    public static boolean scrolled(double xpos,double ypos,double dy){
        if(state==State.CLOSED)return false;var mc=Minecraft.getInstance();var r=rect();double x=ux(mc,xpos),y=uy(mc,ypos);
        if(!inside(x,y,r[0],r[1],r[2],r[3]))return false;
        if(inside(x,y,r[0]+6,listTop(r),r[2]-12,listHeight(r))){int canvas=items().size()*ROW;scroll=Math.clamp(scroll-(int)(dy*40),0,Math.max(0,canvas-listHeight(r)));}
        return true;
    }
    /** Escape (the BindCoreAction of OpenMenu). */
    public static boolean key(int key){if(state==State.CLOSED||key!=GLFW.GLFW_KEY_ESCAPE)return false;close();return true;}

    /** Window-space centre of a menu element ({@code item:N}, {@code page:N}, {@code next}, {@code prev}, {@code close}, {@code menu}), for the capture probe's synthetic mouse. */
    public static double[] capturePoint(String what){
        var mc=Minecraft.getInstance();var r=rect();double x,y;int ch=carouselHeight(r),as=arrowSize(r),cs=closeSize(r);
        if(what.startsWith("item:")){int i=Integer.parseInt(what.substring(5));x=r[0]+r[2]/2.0;y=listTop(r)+i*ROW+ROW/2.0-scroll;}
        else if(what.startsWith("page:")){int i=Integer.parseInt(what.substring(5));x=r[0]+r[2]/2.0+offset(i,position())*(page(r)+PADDING);y=r[1]+5+page(r)/2.0;}
        else switch(what){case "next"->{x=r[0]+r[2]-5-as/2.0;y=r[1]+ch/2.0;}case "prev"->{x=r[0]+5+as/2.0;y=r[1]+ch/2.0;}case "close"->{x=r[0]+r[2]-10-cs/2.0;y=r[1]+10+cs/2.0;}default->{x=r[0]+r[2]/2.0;y=r[1]+r[3]/2.0;}}
        return new double[]{x*UiConfig.scale()*mc.getWindow().getScreenWidth()/mc.getWindow().getWidth(),y*UiConfig.scale()*mc.getWindow().getScreenHeight()/mc.getWindow().getHeight()};
    }
    // ---- drawing ----
    public static void render(GuiGraphics g){
        if(state==State.CLOSED)return;var mc=Minecraft.getInstance();var r=rect();if(r[1]>=UiDraw.height())return;
        double mx=ux(mc,mc.mouseHandler.xpos()),my=uy(mc,mc.mouseHandler.ypos());boolean overMenu=inside(mx,my,r[0],r[1],r[2],r[3]);
        UiDraw.nine(g,"avatarcontextmenu/background",r[0],r[1],r[2],r[3],24,24,12,12,12,12);
        carousel(g,r,mx,my);
        // NameTag: 16% high, 24 px SourceSansBold, a 2 px white underline.
        int nh=nameHeight(r),ny=r[1]+carouselHeight(r);var entry=entry(selected);
        UiDraw.fill(g,r[0]+6,ny,r[0]+r[2]-6,ny+nh,FRAME);UiDraw.fill(g,r[0]+6,ny+nh-2,r[0]+r[2]-6,ny+nh,0xFFFFFFFF);
        UiDraw.flatText(g,entry==null?"":entry.name,r[0]+6,ny,r[2]-12,nh,24,0xFFFFFFFF,true,XAlign.CENTER,YAlign.CENTER);
        list(g,r,mx,my,overMenu);
        int cs=closeSize(r);UiDraw.image(g,"avatarcontextmenu/close",r[0]+r[2]-10-cs,r[1]+10,cs,cs,100,100);
    }
    private static void carousel(GuiGraphics g,int[] r,double mx,double my){
        int ch=carouselHeight(r),ps=page(r);double p=position(),cx=r[0]+r[2]/2.0;int innerL=(int)Math.round(r[0]+r[2]*.1),innerR=(int)Math.round(r[0]+r[2]*.9);
        double scale=UiConfig.scale()/Minecraft.getInstance().getWindow().getGuiScale();
        g.flush();g.enableScissor((int)(innerL*scale),(int)(r[1]*scale),(int)(innerR*scale),(int)((r[1]+ch)*scale));
        List<Integer> order=new ArrayList<>();for(int i=0;i<total();i++)order.add(i);order.sort(Comparator.comparingDouble(i->-Math.abs(offset(i,p))));
        int n=PAGES.size();double time=System.nanoTime()/1e9;
        for(int i:order){
            double d=offset(i,p);double px=cx+d*(ps+PADDING)-ps/2.0;if(px+ps<innerL||px>innerR)continue;int x=(int)Math.round(px),y=r[1]+5;
            if(i>=n){for(int k=1;k<=3;k++)UiDraw.fill(g,(int)Math.round(px+ps*k/4.0),y-3,(int)Math.round(px+ps*k/4.0)+2,y+ps+3,0xFFFFFFFF);continue;}
            var e=PAGES.get(i);long userId=UsernameClient.userId(e.id);var texture=Thumbnails.headshot(userId,150);
            int dl=Math.floorMod(current-i,n),dr=Math.floorMod(i-current,n),distance=Math.min(dl,dr);float alpha=distance>=2?.3f:distance==1?.6f:1;
            int background=0xFF000000;
            if(texture==null&&!Thumbnails.failed(true,userId,150)&&userId>0){double t=time%2,phase=t<1?t:2-t;int v=(int)Math.round(255*ease(phase,2));background=0xFF000000|v<<16|v<<8|v;}
            else if(i==current)background=SELECTED;
            UiDraw.fill(g,x,y,x+ps,y+ps,background);
            if(texture!=null){g.flush();RenderSystem.setShaderColor(1,1,1,alpha);RenderSystem.enableBlend();g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(ps/150f,ps/150f,1);g.blit(texture,0,0,150,150,0,0,150,150,150,150);g.pose().popPose();RenderSystem.disableBlend();RenderSystem.setShaderColor(1,1,1,1);}
        }
        g.flush();g.disableScissor();
        if(total()>1){int as=arrowSize(r),ay=r[1]+ch/2-as/2;
            UiDraw.image(g,"avatarcontextmenu/arrow",r[0]+r[2]-5-as,ay,as,as,20,22);
            g.pose().pushPose();g.pose().translate(r[0]+5+as/2f,ay+as/2f,0);g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180));UiDraw.image(g,"avatarcontextmenu/arrow",-as/2,-as/2,as,as,20,22);g.pose().popPose();}
    }
    private static void list(GuiGraphics g,int[] r,double mx,double my,boolean overMenu){
        int lt=listTop(r),lh=listHeight(r),lw=r[2]-12,lx=r[0]+6;UiDraw.fill(g,lx,lt,lx+lw,lt+lh,FRAME);
        var items=items();int canvas=items.size()*ROW;scroll=Math.clamp(scroll,0,Math.max(0,canvas-lh));
        double scale=UiConfig.scale()/Minecraft.getInstance().getWindow().getGuiScale();g.flush();g.enableScissor((int)(lx*scale),(int)(lt*scale),(int)((lx+lw)*scale),(int)((lt+lh)*scale));
        int itemW=(int)Math.round(lw*.96),ix=lx+(lw-itemW)/2;
        for(int i=0;i<items.size();i++){var item=items.get(i);int y=lt+i*ROW-scroll;if(y+ROW<lt||y>lt+lh)continue;
            boolean hover=overMenu&&item.enabled()&&state==State.OPEN&&inside(mx,my,ix,y,itemW,ROW)&&inside(mx,my,lx,lt,lw,lh);
            if(hover)UiDraw.fill(g,ix,y,ix+itemW,y+ROW,HOVER);
            if(i<items.size()-1)UiDraw.fill(g,ix+(int)Math.round(itemW*.025),y+ROW-1,ix+(int)Math.round(itemW*.975),y+ROW,UNDERLINE);
            UiDraw.flatText(g,item.label(),ix,y,itemW,ROW-8,24,item.enabled()?0xFFFFFFFF:0x40FFFFFF,true,XAlign.CENTER,YAlign.CENTER);}
        g.flush();g.disableScissor();
        if(canvas>lh){int track=lh,thumb=Math.max(8,track*lh/canvas),ty=lt+(track-thumb)*scroll/Math.max(1,canvas-lh);UiDraw.fill(g,lx+lw-4,ty,lx+lw,ty+thumb,0xFF000000);}
    }
}
