package com.roblocraft.client.roblox;

import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.ui.GameSettings;
import com.roblocraft.client.ui.PhysicsLimitSetting;
import com.roblocraft.client.ui.RobloxMenu;
import com.roblocraft.client.ui.UiButton;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.client.ui.UiDialogScreen;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.UiEditBox;
import com.roblocraft.client.ui.UiSelector;
import com.roblocraft.client.ui.UiSlider;
import com.roblocraft.client.ui.UiStyle;
import com.roblocraft.parts.PhysicsLimit;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class RoblocraftSettingsScreen extends UiDialogScreen {
    public static final int AVATAR=0,CONTROLS=1,GAMEPLAY=2,GRAPHICS=3,TUTORIAL=4;
    private static final String[] TABS={"Avatar","Controls","Gameplay","Graphics","API key tutorial"};
    private static final String[] HINTS={
        "Your Roblox look. The username picks the avatar; the API key lets Roblocraft download it.",
        "Camera and input, laid out like the 2016 Roblox settings.",
        "Sounds, effects and world rules.",
        "Quality, lighting and the look of the interface.",
        "How to make an Open Cloud API key for the Avatar tab."};
    private static final int SECONDARY=0x80FFFFFF,VALUE=0xBFFFFFFF,ROW=50,BAR=60,FOOTER=56,SELECTOR=502;
    private static final double[] SCALES=new double[26];
    static{for(int i=0;i<SCALES.length;i++)SCALES[i]=Math.round((.5+i*.1)*10)/10.0;}
    private static final int[] LIMITS=PhysicsLimitSetting.presets();
    private record Row(String label,String description,Supplier<String> value,BooleanSupplier enabled,Supplier<String> reason){}
    private final Screen parent;
    private final List<Row> rows=new ArrayList<>();
    private final List<AbstractWidget> page=new ArrayList<>();
    private final Map<AbstractWidget,Integer> base=new HashMap<>();
    private final AvatarPreview avatar=new AvatarPreview();
    private int left,top,panelWidth,panelHeight,tab,selectedRow=-1,hoverRow=-1,scroll,contentHeight,pendingScaleIndex,pendingLimit=-1;
    private boolean showKey;

    public RoblocraftSettingsScreen(Screen parent){super("Roblocraft settings");this.parent=parent;pendingScaleIndex=scaleIndex(UiConfig.uiScale);}
    public RoblocraftSettingsScreen(Screen parent,int tab){this(parent);this.tab=Math.clamp(tab,0,TABS.length-1);}

    private static int scaleIndex(double scale){int best=0;for(int i=1;i<SCALES.length;i++)if(Math.abs(SCALES[i]-scale)<Math.abs(SCALES[best]-scale))best=i;return best;}
    private static int limitIndex(int limit){int best=0;for(int i=1;i<LIMITS.length;i++)if(LIMITS[i]<=limit)best=i;return best;}
    private static String scaleLabel(double scale){return String.format(java.util.Locale.ROOT,"%.1fx",scale);}
    private int pageTop(){return top+BAR;}
    private int viewHeight(){return panelHeight-BAR-FOOTER;}
    private int pageBottom(){return pageTop()+viewHeight();}
    private int selectorX(){return left+panelWidth-20-SELECTOR;}
    private int labelX(){return left+20;}
    private int labelWidth(){return Math.max(40,selectorX()-20-labelX());}
    private int fields(){return Math.max(200,panelWidth-300);}
    private int previewX(){return left+panelWidth-240;}
    private static int rowBase(int row){return 6+row*ROW;}
    private boolean inPage(double x,double y){return x>=left&&x<left+panelWidth&&y>=pageTop()&&y<pageBottom();}
    private int scrollMax(){return Math.max(0,contentHeight-viewHeight());}

    @Override protected void init(){
        rows.clear();page.clear();base.clear();hoverRow=-1;
        panelWidth=Math.min(900,UiDraw.width()-32);left=(UiDraw.width()-panelWidth)/2;
        panelHeight=Math.min(520,UiDraw.height()-16);top=(UiDraw.height()-panelHeight)/2;
        int[] widths=new int[TABS.length];int total=0;
        for(int i=0;i<TABS.length;i++){widths[i]=UiDraw.width(TABS[i],24,true)+36;total+=widths[i];}
        int bar=panelWidth-40,x=left+20;
        for(int i=0;i<TABS.length;i++){
            int w=total<=bar?widths[i]+(bar-total)/TABS.length:(int)Math.round(widths[i]*(double)bar/total);final int target=i;
            addWidget(new UiButton(TABS[i],x,top,w,BAR,true,tab==i?UiButton.Style.MENU_TAB_SELECTED:UiButton.Style.MENU_TAB,b->{tab=target;scroll=0;selectedRow=-1;rebuildWidgets();}));x+=w;
        }
        switch(tab){case AVATAR->avatarTab();case CONTROLS->controlsTab();case GAMEPLAY->gameplayTab();case GRAPHICS->graphicsTab();default->tutorialTab();}
        addWidget(new UiButton("Done",left+panelWidth-220,top+panelHeight-46,200,36,true,UiButton.Style.MENU,b->onClose()));
        if(selectedRow<0)for(int r=0;r<rows.size();r++)if(rows.get(r).enabled().getAsBoolean()){selectedRow=r;break;}
        scroll=Math.clamp(scroll,0,scrollMax());layout();
    }
    private void place(AbstractWidget widget,int baseY){addWidget(widget);page.add(widget);base.put(widget,baseY);}
    private void layout(){for(var widget:page)widget.setY(pageTop()-scroll+base.get(widget));}
    private int row(String label,String description,Supplier<String> value,BooleanSupplier enabled,Supplier<String> reason){rows.add(new Row(label,description,value,enabled,reason));contentHeight=rowBase(rows.size());return rows.size()-1;}
    private void selector(String label,String description,String[] values,IntSupplier get,IntConsumer set){selector(label,description,values,get,set,()->true,null);}
    private void selector(String label,String description,String[] values,IntSupplier get,IntConsumer set,BooleanSupplier enabled,Supplier<String> reason){
        int r=row(label,description,null,enabled,reason);var widget=new UiSelector(selectorX(),0,values,get,set);widget.active=enabled.getAsBoolean();place(widget,rowBase(r));
    }
    private void toggle(String label,String description,BooleanSupplier get,Consumer<Boolean> set){selector(label,description,new String[]{"On","Off"},()->get.getAsBoolean()?0:1,i->set.accept(i==0));}
    private UiSlider slider(String label,String description,Supplier<String> value,int steps,IntSupplier get,IntConsumer set,BooleanSupplier enabled,Supplier<String> reason){
        int r=row(label,description,value,enabled,reason);var widget=new UiSlider(selectorX(),0,steps,get,set);widget.active=enabled.getAsBoolean();place(widget,rowBase(r));return widget;
    }
    private static void saveUi(){UiConfig.save();}

    private void avatarTab(){
        selector("Avatar rig","R6 is the classic six-part body. R15 bends at the elbows and knees and plays the modern animations.",new String[]{"R6","R15"},()->AvatarConfig.r15?1:0,i->UsernameClient.setRig(i==1));
        int fields=fields();
        var username=new UiEditBox(font,left+20,0,fields,32,Component.literal("Roblox Username")).roblox();
        username.setMaxLength(20);username.setValue(AvatarConfig.robloxUsername);username.setResponder(UsernameClient::setUsername);place(username,98);
        var key=new UiEditBox(font,left+20,0,fields-90,32,Component.literal("Open Cloud API key")).roblox().masked(()->!showKey);
        key.setMaxLength(4096);key.setValue(UsernameClient.key());key.setResponder(UsernameClient::setKey);place(key,214);
        place(new UiButton(showKey?"Hide":"Show",left+fields-60,0,80,32,true,UiButton.Style.MENU,b->{showKey=!showKey;b.setMessage(Component.literal(showKey?"Hide":"Show"));}),214);
        place(new UiButton("Test Key",left+20,0,fields/2-5,32,true,UiButton.Style.MENU,b->UsernameClient.testKey()),254);
        place(new UiButton("Clear avatar cache",left+25+fields/2,0,fields/2-5,32,true,UiButton.Style.MENU,b->UsernameClient.clearCache()),254);
        contentHeight=396;
    }
    private void controlsTab(){
        toggle("Shift lock switch","Shift toggles mouse lock, so the camera turns with the mouse and your character faces where you look.",()->UiConfig.shiftLockEnabled,on->{UiConfig.shiftLockEnabled=on;RobloxCamera.INSTANCE.shiftLockAllowedChanged();saveUi();});
        selector("Camera mode","Default and Classic let the camera orbit freely. Follow turns the camera to look where your character walks.",new String[]{"Default (Classic)","Follow","Classic"},()->UiConfig.cameraMode,i->{UiConfig.cameraMode=i;UiConfig.followCamera=i==1;saveUi();});
        selector("Movement mode","Default (Keyboard) walks with the movement keys. Keyboard + Mouse is the 2016 alternative.",new String[]{"Default (Keyboard)","Keyboard + Mouse"},()->UiConfig.movementMode,i->{UiConfig.movementMode=i;saveUi();});
        selector("Trackpad camera","Auto turns two-finger trackpad gestures into camera orbit and zoom. Off leaves the trackpad to Minecraft.",new String[]{"Auto","Off"},()->UiConfig.trackpadCamera?0:1,i->{UiConfig.trackpadCamera=i==0;saveUi();});
        toggle("Avatar context menu","Clicking another player's avatar opens their context menu.",()->UiConfig.avatarContextMenu,on->{UiConfig.avatarContextMenu=on;saveUi();});
    }
    private void gameplayTab(){
        selector("Play as","Roblox plays as your 2016 Roblox character with the Roblox camera and interface. Minecraft plays with normal Minecraft controls, camera and hotbar, keeping Roblox gears.",new String[]{"Roblox","Minecraft"},()->RobloxPlayerState.INSTANCE.isEnabled()?0:1,i->{if(canSwitchMode()&&(i==0)!=RobloxPlayerState.INSTANCE.isEnabled())RobloxPlayerState.INSTANCE.toggle();},this::canSwitchMode,()->"Join a world to switch");
        toggle("Mob oof","Mobs that break apart play the Roblox oof instead of their own death sound.",()->UiConfig.mobOof,on->{UiConfig.mobOof=on;saveUi();});
        toggle("Faithful night","On keeps Roblox parts and avatars fully lit at night, as in 2016. Off dims them with the Minecraft sky.",()->AvatarConfig.faithfulNight,on->{AvatarConfig.faithfulNight=on;AvatarConfig.saveSettings();});
        toggle("Legacy ForceField","Spawn protection draws the older pulsing blue spheres instead of the 2016 ForceField.",()->FxSystem.legacyForceField,on->{FxSystem.legacyForceField=on;FxSystem.saveSettings();});
        toggle("Soft particles","Particles fade where they meet blocks instead of cutting into them.",()->UiConfig.softParticles,on->{UiConfig.softParticles=on;saveUi();});
        toggle("Run server LocalScripts","Runs LocalScripts and client RunContext scripts from the server. Off leaves this client without a script VM.",()->UiConfig.runLocalScripts,on->com.roblocraft.luau.client.ClientHost.setEnabled(on));
        BooleanSupplier local=()->minecraft.hasSingleplayerServer();
        Supplier<String> worldReason=()->minecraft.level==null?"Open a singleplayer world to change this.":"Set by the server.";
        selector("Hunger","Food drains and heals you in this world. Off keeps everyone full. Singleplayer only.",new String[]{"On","Off"},()->com.roblocraft.HungerRule.remote()?0:1,i->GameSettings.setHunger(i==0),local,worldReason);
        selector("Doomspire tools","Use Doomspire gear values and blast protection. Off uses classic tools.",new String[]{"On","Off"},()->com.roblocraft.DoomspireRule.remote()?0:1,i->GameSettings.setDoomspire(i==0),local,worldReason);
        selector("Debris despawn","Pause debris lifetimes in this world. Singleplayer only.",new String[]{"On","Off"},()->com.roblocraft.DebrisRule.remote()?0:1,i->GameSettings.setDebris(i==0),local,worldReason);
        slider("Physics limit","Most physics parts the world keeps moving at once. The oldest parts clear first past the limit.",()->Integer.toString(pendingLimit>=0?LIMITS[pendingLimit]:PhysicsLimit.get()),LIMITS.length,()->pendingLimit>=0?pendingLimit:limitIndex(PhysicsLimit.get()),i->pendingLimit=i,local,()->minecraft.level==null?"Open a singleplayer world to change this.":"Set by the server. An operator changes it with /roblocraft physicslimit <number>.")
            .onRelease(()->{if(pendingLimit>=0)PhysicsLimitSetting.set(LIMITS[pendingLimit]);pendingLimit=-1;});
    }
    private boolean canSwitchMode(){return minecraft.player!=null&&minecraft.level!=null;}
    private void graphicsTab(){
        selector("Graphics mode","Automatic raises and lowers graphics quality to hold the frame rate. Manual keeps the quality you pick.",new String[]{"Automatic","Manual"},()->UiConfig.graphicsAutomatic?0:1,i->{UiConfig.graphicsAutomatic=i==0;GameSettings.applyGraphics();saveUi();rebuildWidgets();});
        slider("Graphics quality","Render distance and fancy graphics, from 1 to 10.",()->Integer.toString(UiConfig.graphicsQuality),10,()->UiConfig.graphicsQuality-1,i->GameSettings.setStep(GameSettings.GRAPHICS_QUALITY,i+1),()->!UiConfig.graphicsAutomatic,()->"Pick Manual graphics mode to change it.");
        selector("Lighting","Blended: Roblox things take their light, sun, weather, fog and shadows from Minecraft and your shader pack. Classic Roblox: the strict 2016 look.",new String[]{"Blended","Classic Roblox"},()->AvatarConfig.blendedLighting?0:1,i->{AvatarConfig.blendedLighting=i==0;AvatarConfig.saveSettings();});
        selector("UI style","Roblox 2016 is the 2016 CoreGui, Roblox 2026 the current Roblox client UI. Minecraft UI keeps the vanilla screens.",new String[]{"Roblox 2016","Roblox 2026","Minecraft UI"},()->UiConfig.uiStyle==UiConfig.Style.ROBLOX_2016?0:UiConfig.uiStyle==UiConfig.Style.ROBLOX_2026?1:2,i->UiStyle.set(i==0?UiConfig.Style.ROBLOX_2016:i==1?UiConfig.Style.ROBLOX_2026:UiConfig.Style.MINECRAFT));
        slider("UI scale","Size of the Roblox UI, 0.5x to 3x. Applies when you close this menu.",()->scaleLabel(SCALES[pendingScaleIndex]),SCALES.length,()->pendingScaleIndex,i->pendingScaleIndex=i,()->true,null);
    }
    private void tutorialTab(){
        place(new UiButton("Open Creator Dashboard",left+20,0,Math.min(320,panelWidth-40),36,true,UiButton.Style.MENU,b->net.minecraft.Util.getPlatform().openUri("https://create.roblox.com/dashboard/credentials")),292);
        contentHeight=336;
    }

    @Override protected void draw(GuiGraphics g,int mx,int my,float partial){}
    private void scissor(GuiGraphics g,int x,int y,int w,int h){double scale=UiConfig.scale()/minecraft.getWindow().getGuiScale();g.flush();g.enableScissor((int)Math.floor(x*scale),(int)Math.floor(y*scale),(int)Math.ceil((x+w)*scale),(int)Math.ceil((y+h)*scale));}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);int lx=(int)px(mx),ly=(int)py(my);
        UiDraw.fill(g,0,0,UiDraw.width(),UiDraw.height(),0xCC292929);UiDraw.menuBar(g,left,top,panelWidth,BAR);
        int cy=pageTop()-scroll;
        hoverRow=-1;
        if(inPage(lx,ly)){int r=Math.floorDiv(ly-cy-6,ROW);if(r>=0&&r<rows.size()&&lx>=left+10&&lx<left+panelWidth-10){hoverRow=r;if(rows.get(r).enabled().getAsBoolean())selectedRow=r;}}
        scissor(g,left,pageTop(),panelWidth,viewHeight());
        if(tab==AVATAR)avatarPage(g,cy,lx,ly);else if(tab==TUTORIAL)tutorialPage(g,cy);
        rowsPage(g,cy);
        for(var widget:page)widget.render(g,lx,ly,partial);
        g.flush();g.disableScissor();
        UiDraw.scrollbar(g,left+panelWidth,pageTop(),viewHeight(),contentHeight,scroll);
        int footerRow=hoverRow>=0?hoverRow:selectedRow;String hint=HINTS[tab];
        if(footerRow>=0&&footerRow<rows.size()){var row=rows.get(footerRow);hint=row.enabled().getAsBoolean()||row.reason()==null?row.description():row.reason().get();}
        UiDraw.wrappedFlat(g,hint,left+20,top+panelHeight-52,panelWidth-260,44,18,SECONDARY,false,XAlign.LEFT,YAlign.CENTER,2);
        for(var child:children())if(child instanceof AbstractWidget widget&&!page.contains(widget))widget.render(g,lx,ly,partial);
        UiDraw.end(g);
    }
    private void rowsPage(GuiGraphics g,int cy){
        for(int r=0;r<rows.size();r++){
            var row=rows.get(r);int ry=cy+rowBase(r);boolean enabled=row.enabled().getAsBoolean();
            if(enabled&&selectedRow==r)UiDraw.fill(g,left+10,ry,left+panelWidth-10,ry+ROW,0x80A3A2A5);
            int color=enabled?-1:0x59FFFFFF;
            UiDraw.fittedFlat(g,row.label(),labelX(),ry,labelWidth(),ROW,24,color,true,XAlign.LEFT,YAlign.CENTER);
            if(row.value()!=null)UiDraw.flatText(g,row.value().get(),labelX(),ry,labelWidth(),ROW,24,enabled?VALUE:0x59FFFFFF,false,XAlign.RIGHT,YAlign.CENTER);
        }
    }
    private void label(GuiGraphics g,String text,int y,int size,boolean bold,int color,int width){UiDraw.wrappedFlat(g,text,left+20,y,width,28,size,color,bold,XAlign.LEFT,YAlign.CENTER);}
    private void avatarPage(GuiGraphics g,int cy,int mx,int my){
        int w=fields();
        label(g,"Roblox Username",cy+66,24,true,-1,w);label(g,UsernameClient.status(),cy+134,18,false,SECONDARY,w);label(g,UsernameClient.previewIdentity(),cy+156,18,false,SECONDARY,w);
        label(g,"Open Cloud API key",cy+182,24,true,-1,w);label(g,UsernameClient.keyStatus(),cy+292,18,false,SECONDARY,w);
        label(g,"Stored locally; sent only to apis.roblox.com",cy+314,18,false,SECONDARY,w);
        int x=previewX(),y=cy+86,pw=220,ph=285;
        UiDraw.flatText(g,"Preview",x,y-24,pw,24,24,-1,true,XAlign.LEFT,YAlign.CENTER);
        UiDraw.inset(g,x,y,x+pw,y+ph,0xFF2B2B2B,false);
        UiDraw.flatText(g,"Drag to rotate",x,y+ph+2,pw,18,18,SECONDARY,false,XAlign.CENTER,YAlign.CENTER);g.flush();
        avatar.draw(g,UsernameClient.preview(),x,y,pw,ph,mx,my);
    }
    private void tutorialPage(GuiGraphics g,int cy){
        String[] steps={"1. Open create.roblox.com and sign in.","2. Creator Dashboard > Open Cloud > API Keys.","3. Create API Key and give it a name.","4. Add ONLY Legacy Assets: legacy-asset:manage.","5. Optional: set expiry and an IP restriction.","6. Copy the key and paste it into the Avatar tab.","Reads public avatar assets. Private assets stay restricted.","No account login. No uploads or asset-permission changes.","Stored locally; sent only to apis.roblox.com."};
        for(int i=0;i<steps.length;i++)label(g,steps[i],cy+8+i*28+(i<6?0:12),18,false,i<6?-1:SECONDARY,panelWidth-40);
    }

    @Override public boolean mouseClicked(double x,double y,int button){
        double lx=px(x),ly=py(y);boolean page=inPage(lx,ly);
        if(tab==AVATAR&&button==0&&page&&avatar.press(lx,ly,previewX(),pageTop()-scroll+86,220,285))return true;
        for(GuiEventListener child:List.copyOf(children())){
            if(child instanceof AbstractWidget widget&&this.page.contains(widget)&&!page)continue;
            if(child.mouseClicked(lx,ly,button)){setFocused(child);if(button==0)setDragging(true);return true;}
        }
        setFocused(null);return false;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        double lx=px(x),ly=py(y);avatar.release();setDragging(false);boolean handled=false;
        for(GuiEventListener child:List.copyOf(children()))handled|=child.mouseReleased(lx,ly,button);
        return handled;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(avatar.drag(px(dx)))return true;return super.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(!inPage(px(x),py(y))||scrollMax()==0)return false;
        scroll=Math.clamp(scroll-(int)Math.round(dy*40),0,scrollMax());layout();return true;
    }
    @Override public void onClose(){
        UiConfig.uiScale=SCALES[pendingScaleIndex];UiConfig.save();
        var mc=minecraft;
        if(mc.level!=null&&parent instanceof PauseScreen&&CoreGui.active())mc.setScreen(new RobloxMenu());
        else if(mc.level!=null&&parent instanceof RobloxMenu&&!CoreGui.active())mc.setScreen(new PauseScreen(true));
        else mc.setScreen(parent);
    }
}
