package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.roblocraft.ui.ResetPayload;
import com.roblocraft.ui.ClearPhysicsPayload;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.roblox.UsernameClient;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class RobloxMenu extends RobloxScreen {
    public boolean resetConfirm,leaveConfirm,clearConfirm;
    private boolean help;
    /** SettingsHub PageView.CanvasPosition is never reset by switching pages or reopening the hub, only clamped. */
    private static int scroll;
    private final GameSettingsPanel settings=new GameSettingsPanel();
    private UiEditBox username;
    private long opened=System.nanoTime(),closing,slideStart,wheelUp=System.nanoTime()-1_000_000_000_000L,wheelDown=wheelUp;
    /** TweenPosition(override=true) retargets from the current position: where an open or close tween started, and the last drawn position. */
    private double openFrom,closeFrom,lastEased,shieldDy,wheelMultiplier=1;
    /** PopMenu from ESC hides the page contents 0.1 s in while the shield keeps sliding; Resume/hamburger do not. */
    private boolean closedByEscape;
    private int pressTarget=-1,confirmSelected,slideFrom,slideEnter,slideDir;
    private final java.util.Set<Integer> down=new java.util.HashSet<>();
    private static final int TAB=10,RESET=20,LEAVE=21,RESUME=22,CLEAR=23,AVATAR=30,GRAPHICS=31,MINECRAFT=32,CONFIRM=40;
    /** SettingsHub tab headers: SettingsPageFactory gives GameSettings 169 px and Help 130 px, spread over the bar by SettingsHub.AddHeader. */
    private static final int[] TAB_WIDTH={169,130},TAB_ICON={45,44},TAB_ICON_X={15,10};
    public RobloxMenu(){super("Roblox menu");}
    @Override protected void init(){
        username=new UiEditBox(font,left()+298,top()+485+EXTRA,502,32,Component.literal("Roblox Username")).roblox();
        username.setMaxLength(20);username.setValue(AvatarConfig.robloxUsername);username.setResponder(UsernameClient::setUsername);
        addWidget(username);
    }
    /** SettingsHub never pauses the game; it only frees the mouse and swallows movement keys. */
    public boolean isPauseScreen(){return false;}
    public void onClose(){close(false);}
    private void close(boolean escape){if(confirming()){super.onClose();return;}if(closing==0){closing=System.nanoTime();closeFrom=lastEased;closedByEscape=escape;}}
    private void reopen(){closing=0;opened=System.nanoTime();openFrom=lastEased;closedByEscape=false;}
    private int left(){return UiDraw.width()/2-400;}
    /** SettingsHub.onScreenSizeChanged: a 600 px page when the screen allows it, else the space between the tab bar and the button row. */
    private int pageSize(){int h=UiDraw.height();double usable=h-(h*.05*2+120);return usable>600?600:(int)Math.max(150,usable);}
    private int pageTop(){return UiDraw.height()/2-pageSize()/2;}
    /** PageViewClipper starts at the bottom of the 60 px hub bar, so the first row sits at top()+60. */
    private static final int EXTRA=(GameSettings.ROWS-8)*50;
    private int top(){return pageTop()-60;}
    private int bottom(){return pageTop()+pageSize();}
    private int contentHeight(){return help?550:600+EXTRA;}
    private int tabX(int tab){return left()+(int)Math.round((tab+.5)/TAB_WIDTH.length*800-TAB_WIDTH[tab]/2.0);}
    private boolean confirming(){return resetConfirm||leaveConfirm||clearConfirm;}
    /** Hub open tween InOut Quart 0.5 s, close tween In Quad 0.4 s, each from wherever the shield currently is. */
    private double eased(){long now=System.nanoTime();if(closing!=0){double close=Math.clamp((now-closing)/4e8,0,1);return closeFrom*(1-close*close);}double t=Math.clamp((now-opened)/5e8,0,1);return openFrom+(1-openFrom)*(t<.5?8*Math.pow(t,4):1-Math.pow(-2*t+2,4)/2);}
    private void button(GuiGraphics g,String label,int x,int y,int w,int h,double mx,double my,boolean selected){UiDraw.menuButton(g,x,y,w,h,selected||in(mx,my,x,y,w,h),1f);UiDraw.wrappedFlat(g,label,x+(h==70?10:0),y+(h==70?-4:0),w,h==70?70:h-8,24,-1,true,XAlign.CENTER,YAlign.CENTER);}
    private void tab(GuiGraphics g,int tab,String title,String icon,boolean selected){int x=tabX(tab),ix=x+TAB_ICON_X[tab],y=top(),size=TAB_ICON[tab];int alpha=selected?255:128;
        UiDraw.image(g,icon,ix,y+8,size,size,size,size,alpha/255f);
        UiDraw.flatText(g,title,ix+Math.round(size*1.2f),y+8,200,size,24,alpha<<24|0xFFFFFF,true,XAlign.LEFT,YAlign.CENTER);
        if(selected)UiDraw.menuSelection(g,x,y+54,TAB_WIDTH[tab],6);}
    /** The scissor is not moved by the pose, so the shield tween offset is added by hand. */
    private void scissor(GuiGraphics g,int x,int y,int w,int h){double scale=UiConfig.scale()/minecraft.getWindow().getGuiScale();g.flush();g.enableScissor((int)Math.floor(x*scale),(int)Math.floor((y+shieldDy)*scale),(int)Math.ceil((x+w)*scale),(int)Math.ceil((y+h+shieldDy)*scale));}
    private void endScissor(GuiGraphics g){g.flush();g.disableScissor();}
    public void render(GuiGraphics g,int mx,int my,float partial){UiDraw.begin(g);
        long now=System.nanoTime();double eased=eased();lastEased=eased;
        if(closing!=0&&now-closing>=4e8){minecraft.setScreen(null);UiDraw.end(g);return;}
        boolean confirm=confirming();shieldDy=confirm?0:-(UiDraw.height()+CoreGui.inset())*(1-eased);scroll=Math.clamp(scroll,0,scrollMax());
        int x=left(),y=top(),contentY=y+60-scroll,pageW=800-(contentHeight()>pageSize()?13:0);
        double lx=px(mx),ly=py(my),hy=ly-shieldDy;
        int cur=help?1:0;double[] off={Double.NaN,Double.NaN};
        if(slideStart!=0){double t=Math.clamp((now-slideStart)/1e8,0,1);if(t>=1)slideStart=0;else{off[cur]=slideEnter*800*(1-t*t);off[slideFrom]=-slideDir*800*(t*(2-t));}}
        if(slideStart==0)off[cur]=0;
        if(closedByEscape&&closing!=0&&now-closing>1e8){off[0]=off[1]=Double.NaN;username.setFocused(false);}
        g.pose().translate(0,shieldDy,0);
        if(!confirm&&!Double.isNaN(off[0])){scissor(g,x,y+60,pageW,pageSize());g.pose().pushPose();g.pose().translate(off[0],0,0);settings.render(g,x,contentY,lx-off[0],hy,false);g.pose().popPose();endScissor(g);}
        UiDraw.fill(g,0,0,UiDraw.width(),UiDraw.height(),0xCC292929);
        if(confirm){String question=resetConfirm?"Are you sure you want to reset your character?":clearConfirm?"Are you sure you want to clear all physics items?":"Are you sure you want to leave the game?";int cy=pageTop();UiDraw.wrappedFlat(g,question,UiDraw.width()/2-400,cy,800,200,36,-1,true,XAlign.CENTER,YAlign.CENTER);button(g,resetConfirm?"Reset":clearConfirm?"Clear":"Leave",UiDraw.width()/2-220,cy+170,200,50,lx,hy,confirmSelected==0);button(g,resetConfirm?"Don't Reset":clearConfirm?"Don't Clear":"Don't Leave",UiDraw.width()/2+20,cy+170,200,50,lx,hy,confirmSelected==1);}
        else{UiDraw.menuBar(g,x,y,800,60);tab(g,0,"Settings","settings/menubaricons/gamesettingstab",!help);tab(g,1,"Help","settings/menubaricons/helptab",help);
            if(!Double.isNaN(off[1])){scissor(g,x,y+60,pageW,pageSize());g.pose().pushPose();g.pose().translate(off[1],0,0);helpPage(g,x,contentY);g.pose().popPose();endScissor(g);}
            if(!Double.isNaN(off[0])){scissor(g,x,y+60,pageW,pageSize());g.pose().pushPose();g.pose().translate(off[0],0,0);double ox=lx-off[0];settings.render(g,x,contentY,ox,hy,true);
                UiDraw.flatText(g,"Roblox Username",x+10,contentY+400+EXTRA,240,50,24,-1,true,XAlign.LEFT,YAlign.CENTER);username.setY(contentY+410+EXTRA);username.render(g,(int)ox,(int)hy,partial);UiDraw.flatText(g,UsernameClient.status(),x+298,contentY+447+EXTRA,502,30,14,-1,false,XAlign.LEFT,YAlign.CENTER);button(g,"Avatar...",x+10,contentY+485+EXTRA,260,50,ox,hy,false);button(g,"Graphics and Options",x+298,contentY+485+EXTRA,502,50,ox,hy,false);button(g,"Clear Physics Items",x+10,contentY+545+EXTRA,260,50,ox,hy,false);button(g,"Minecraft Menu",x+298,contentY+545+EXTRA,502,50,ox,hy,false);g.pose().popPose();endScissor(g);}
            UiDraw.scrollbar(g,x+800,y+60,pageSize(),contentHeight(),scroll);
            int by=bottom();button(g,"    Reset Character",x,by+5,260,70,lx,hy,false);button(g,"Leave Game",x+270,by+5,260,70,lx,hy,false);button(g,"Resume Game",x+540,by+5,260,70,lx,hy,false);UiDraw.image(g,"settings/help/reseticon",x+10,by+13,48,48,48,48);UiDraw.image(g,"settings/help/leaveicon",x+280,by+13,48,48,48,48);UiDraw.image(g,"settings/help/escapeicon",x+550,by+13,48,48,48,48);
        }UiDraw.end(g);
    }
    private static String key(net.minecraft.client.KeyMapping mapping){return mapping.getTranslatedKeyMessage().getString();}
    private void helpPage(GuiGraphics g,int x,int y){var o=minecraft.options;
        String[][][] groups={
            {{"Character Movement"},{"Move Forward",key(o.keyUp)},{"Move Backward",key(o.keyDown)},{"Move Left",key(o.keyLeft)},{"Move Right",key(o.keyRight)},{"Jump",key(o.keyJump)}},
            {{"Accessories"},{"Equip Tools","1,2,3..."},{"Unequip Tools","1,2,3..."},{"Drop Tool","Backspace"},{"Use Tool","Left Mouse Button"}},
            {{"Misc"},{"Screenshot","Print Screen"},{"Dev Console","F9"},{"Mouselock","Shift"},{"Graphics Level","F10"},{"Fullscreen","F11"}},
            {{"Camera Movement"},{"Rotate","Right Mouse Button"},{"Zoom In/Out","Mouse Wheel"},{"Zoom In","I"},{"Zoom Out","O"}},
            {{"Menu Items"},{"ROBLOX Menu","ESC"},{"Backpack","~"},{"Playerlist","TAB"},{"Chat","/"},{"Emotes","."}}};
        int[] column={0,1,2,0,1},row={0,0,0,300,300};
        for(int i=0;i<groups.length;i++){int w=(int)Math.round(800/3.0-4),gx=x+(int)Math.round(column[i]*(800/3.0+4)),gy=y+row[i];var group=groups[i];
            UiDraw.flatText(g,group[0][0],gx+9,gy,w-9,30,18,-1,true,XAlign.LEFT,YAlign.CENTER);
            for(int r=1;r<group.length;r++){int ry=gy+30+(r-1)*44;UiDraw.fill(g,gx,ry,gx+w,ry+42,0x59A3A2A5);UiDraw.flatText(g,group[r][0],gx+9,ry,(int)(w*.4)-9,42,18,-1,true,XAlign.LEFT,YAlign.CENTER);UiDraw.flatText(g,group[r][1],gx+(int)Math.round(w/2.0-4),ry,(int)(w*.6),42,18,-1,false,XAlign.LEFT,YAlign.CENTER);}
        }
    }
    /** Hit target under a logical point, shared by press and release so a click only fires when both land on the same button. */
    private int targetAt(double x,double y){
        int mid=UiDraw.width()/2,cy=pageTop()+170;
        if(confirming())return in(x,y,mid-220,cy,200,50)?CONFIRM:in(x,y,mid+20,cy,200,50)?CONFIRM+1:-1;
        for(int tab=0;tab<TAB_WIDTH.length;tab++)if(in(x,y,tabX(tab),top(),TAB_WIDTH[tab],60))return TAB+tab;
        if(in(x,y,left(),bottom()+5,260,70))return RESET;if(in(x,y,left()+270,bottom()+5,260,70))return LEAVE;if(in(x,y,left()+540,bottom()+5,260,70))return RESUME;
        if(!help&&y>=top()+60&&y<bottom()){int by=top()+60-scroll+485+EXTRA;if(in(x,y,left()+10,by,260,50))return AVATAR;if(in(x,y,left()+298,by,502,50))return GRAPHICS;if(in(x,y,left()+10,by+60,260,50))return CLEAR;if(in(x,y,left()+298,by+60,502,50))return MINECRAFT;}
        return -1;
    }
    private void fire(int target){
        switch(target){
            case RESET->{String action=com.roblocraft.luau.client.ClientHost.resetAction();if("callback".equals(action)||"disabled".equals(action))onClose();else if(ClientPlayNetworking.canSend(ResetPayload.TYPE)||minecraft.player!=null&&minecraft.player.hasPermissions(2)){resetConfirm=true;confirmSelected=0;}else{CoreGui.system("Reset Character is unavailable on this server.");onClose();}}
            case LEAVE->{leaveConfirm=true;confirmSelected=0;}
            case CLEAR->{if(ClientPlayNetworking.canSend(ClearPhysicsPayload.TYPE)&&(minecraft.hasSingleplayerServer()||minecraft.player!=null&&minecraft.player.hasPermissions(2))){clearConfirm=true;confirmSelected=0;}else{CoreGui.system("Clearing physics is unavailable on this server.");onClose();}}
            case RESUME->close(false);
            case AVATAR->minecraft.setScreen(new com.roblocraft.client.roblox.RoblocraftSettingsScreen(this));
            case GRAPHICS->minecraft.setScreen(new OptionsScreen(this,minecraft.options));
            case MINECRAFT->minecraft.setScreen(new PauseScreen(true));
            case CONFIRM,CONFIRM+1->confirm(target-CONFIRM);
            default->{if(target>=TAB&&target<TAB+TAB_WIDTH.length)switchTab(target-TAB,target-TAB>(help?1:0)?1:-1);}
        }
    }
    /** Reset/Leave (0) or Don't Reset/Don't Leave (1). */
    private void confirm(int choice){if(choice==0){if(resetConfirm){if(ClientPlayNetworking.canSend(ResetPayload.TYPE))ClientPlayNetworking.send(new ResetPayload());else if(minecraft.player!=null)minecraft.player.connection.sendCommand("kill");onClose();}else if(clearConfirm){ClientPlayNetworking.send(new ClearPhysicsPayload());onClose();}else leave();}else{resetConfirm=false;leaveConfirm=false;clearConfirm=false;confirmSelected=0;}}
    /** SwitchToPage: the new page slides in from (newIndex-oldIndex) page widths (In Quad 0.1 s) while the old one leaves towards -direction (Out Quad 0.1 s). */
    private void switchTab(int tab,int direction){int old=help?1:0;if(tab==old)return;slideFrom=old;slideEnter=tab-old;slideDir=direction;slideStart=System.nanoTime();help=tab==1;if(!help)settings.show();username.setFocused(false);scroll=Math.clamp(scroll,0,scrollMax());}
    public boolean mouseClicked(double mx,double my,int button){double x=px(mx),y=py(my);if(button!=0||closing!=0)return true;
        boolean pageArea=!help&&!confirming()&&y>=top()+60&&y<bottom();
        if(pageArea&&username.mouseClicked(x,y,button)){setFocused(username);return true;}
        username.setFocused(false);pressTarget=targetAt(x,y);
        if(pressTarget<0&&pageArea)settings.press(x,y,left(),top()+60-scroll);
        return true;}
    /** MouseButton1Click: the button fires only when the release lands on the button the press began on. */
    @Override public boolean mouseReleased(double mx,double my,int button){double x=px(mx),y=py(my);settings.release(x,y,left(),top()+60-scroll);int target=pressTarget;pressTarget=-1;if(button==0&&closing==0&&target>=0&&target==targetAt(x,y))fire(target);return true;}
    private int scrollMax(){return Math.max(0,contentHeight()-pageSize());}
    /** ScrollingFrame.getScrollWheelDelta: 10 px per notch, scaled by a multiplier (1, 2, 8, 32...) while the same direction repeats within 250 ms, capped at 10% of the canvas height / 10. */
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(confirming()||dy==0)return false;
        boolean downward=dy<0;long now=System.nanoTime(),last=downward?wheelDown:wheelUp;if(downward)wheelDown=now;else wheelUp=now;double delta=10;
        if((now-last)/1e6<=250){delta*=wheelMultiplier;wheelMultiplier=Math.min(wheelMultiplier==1?2:wheelMultiplier*4,contentHeight()*.1/10);}else wheelMultiplier=1;
        scroll=Math.clamp(scroll+(int)Math.round(downward?delta:-delta),0,scrollMax());return true;}
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){return !help&&settings.drag(px(mx),left());}
    @Override public boolean charTyped(char character,int modifiers){return !help&&!confirming()&&closing==0&&username.isFocused()&&username.charTyped(character,modifiers);}
    private void leave(){boolean single=minecraft.hasSingleplayerServer();var server=minecraft.getCurrentServer();minecraft.level.disconnect();if(single)minecraft.disconnect(new GenericMessageScreen(net.minecraft.network.chat.Component.translatable("menu.savingLevel")));else minecraft.disconnect();var title=new TitleScreen();minecraft.setScreen(single?title:new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(title));}
    /** SettingsHub.switchTabFromKeyboard: Tab goes to the next tab, Shift+Tab to the previous, wrapping. */
    private void cycleTab(int direction){switchTab(Math.floorMod((help?1:0)+direction,TAB_WIDTH.length),direction);}
    /** Menu hotkeys fire once per physical press: a key already down (GLFW repeat) is ignored. ESC toggles the hub at any time, also while it is tweening. */
    public boolean keyPressed(int key,int scan,int mods){boolean repeat=!down.add(key);
        boolean typing=!help&&!confirming()&&username.isFocused();
        if(key==GLFW.GLFW_KEY_ESCAPE){if(repeat)return true;if(confirming()){resetConfirm=false;leaveConfirm=false;clearConfirm=false;confirmSelected=0;}else if(typing)username.setFocused(false);else if(closing!=0)reopen();else close(true);return true;}
        if(typing)return username.keyPressed(key,scan,mods);
        if(repeat)return true;
        if(key==GLFW.GLFW_KEY_F9){DeveloperConsole.open();return true;}
        if(confirming()){if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)confirm(confirmSelected);else if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT)confirmSelected=1-confirmSelected;return true;}
        if(!help){int before=settings.selected;if(settings.key(key)){if(settings.selected!=before)ensureVisible(settings.selected);return true;}}
        if(key==GLFW.GLFW_KEY_R)fire(RESET);if(key==GLFW.GLFW_KEY_L)fire(LEAVE);if(key==GLFW.GLFW_KEY_TAB)cycleTab((mods&GLFW.GLFW_MOD_SHIFT)!=0?-1:1);if(key==GLFW.GLFW_KEY_PAGE_UP||key==GLFW.GLFW_KEY_PAGE_DOWN)scroll=Math.clamp(scroll+(key==GLFW.GLFW_KEY_PAGE_UP?-100:100),0,scrollMax());return true;}
    @Override public boolean keyReleased(int key,int scan,int mods){down.remove(key);settings.keyReleased(key);if(!help&&!confirming())username.keyReleased(key,scan,mods);return true;}
    /** SettingsHub:ScrollToFrame: keyboard selection scrolls its row fully into the page view. */
    private void ensureVisible(int row){int rowTop=row*50;if(rowTop<scroll)scroll=rowTop;else if(rowTop+50>scroll+pageSize())scroll=rowTop+50-pageSize();scroll=Math.clamp(scroll,0,scrollMax());}
}
