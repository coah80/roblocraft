package com.roblocraft.client.ui.modern;

import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import java.util.function.*;

final class MenuSettingsPage extends MenuPage {
    private enum Type{HEADER,DIVIDER,SELECTOR,SLIDER,LABELLED,BOX,DROPDOWN,BUTTON,TEXT}
    private static final class Row{
        final Type type;final Supplier<String> label;final String desc;final float height;
        Supplier<String> value=()->"";IntConsumer change=d->{};IntSupplier step=()->0,min=()->0;IntConsumer set=v->{};BooleanSupplier on=()->true;Runnable press=()->{};Predicate<Character> typed=c->true;Consumer<String> commit=s->{};
        String left="",right="",button="";int steps=10,limit=20;float top,sliderY;boolean arrow=true,bright,inert;Supplier<List<String>> options=List::of;IntConsumer pick=i->{};
        Row(Type type,Supplier<String> label,String desc,float height){this.type=type;this.label=label;this.desc=desc;this.height=height;}
        boolean interactive(){return type!=Type.HEADER&&type!=Type.DIVIDER&&on.getAsBoolean();}
    }
    private static final int ROW_X=12,ROW_W=776,LABEL_X=10,LABEL_TEXT=17,DESC_TEXT=12,DESC_Y=35,CONTROL_H=50,SELECT_ARROW_R=751,ARROW_W=18,ARROW_H=30,HOST_W=32,RIGHT_HOST=744,MORE_X=745,ROUND_W=30,STEP_Y=13,STEP_H=24,STEP_GAP=4,BOX_MORE_X=665,BOX_X=706,BOX_W=60,BOX_H=35,DROP_H=40,DROP_TEXT_X=15,DROP_ARROW_Y=15,DROP_ARROW_W=15,DROP_ARROW_H=10,BUTTON_W=455,BUTTON_H=35,LABELS_Y=50,RADIUS=8,HOVER=0xFF232527,STEP_ON=0xFFD9D9D9,STEP_OFF=0xFF393B3D,ARROW=0xCCCCCC,ARROW_HOVER=0xFFFFFF,ARROW_OFF=0x969696,FIELD=0xFF333333,LIST_W=400,LIST_PAD=10,LIST_BOTTOM=15,ITEM_X=24,ITEM_W=352,ITEM_H=50,ITEM_PITCH=51,LIST_BG=0xFF393B3D,ITEM_HOVER=0xFF595A5C,STROKE=0x33FFFFFF;
    private static final float LABEL_W=290.4f,CONTROL_X=310.4f,SELECT_ARROW_L=317.4f,VALUE_X=342.4f,VALUE_W=401.6f,LESS_X=311.4f,STEP_X=362.4f,STEPS_W=365.6f,BOX_STEPS_W=285.6f,BOX_Y=7.5f,DROP_X=310.4f,DROP_W=465.6f,DROP_ARROW_X=438.6f,BUTTON_X=320.4f,BUTTON_Y=7.5f,LABELS_X=360.4f,CONTENT_Y=5,CAP=.25f;
    private static final double DROP_DIM=.8;
    private static final int[] FRAME_CAPS={0,60,120,144,160,165,180,200,240};
    private final List<Row> rows=new ArrayList<>();
    private int canvas,selected,drag=-1,holdRow=-1,holdDir,openDrop=-1,dropScroll,editRow=-1,caret,lastX=-1,lastY=-1;
    private long lastStep,caretSwap;
    private String editing="";
    MenuSettingsPage(ModernMenu menu){
        super(menu);build();
        float top=0;for(var r:rows){r.top=top;top+=r.height;}canvas=Math.round(top)+11;
        for(int i=0;i<rows.size();i++)if(rows.get(i).interactive()){selected=i;break;}
    }
    private static String onOff(boolean on){return on?"On":"Off";}
    private void header(String text){rows.add(new Row(Type.HEADER,()->text,null,33));}
    private void divider(){rows.add(new Row(Type.DIVIDER,()->"",null,21));}
    private Row game(Type type,String label,int setting){
        var r=new Row(type,label==null?()->GameSettings.label(setting):()->label,null,CONTROL_H);
        r.value=()->GameSettings.value(setting);r.change=d->GameSettings.change(setting,d);r.step=()->GameSettings.step(setting);r.min=()->GameSettings.minStep(setting);r.set=v->GameSettings.setStep(setting,v);r.on=()->GameSettings.enabled(setting);
        rows.add(r);return r;
    }
    private Row selector(String label,String desc,float height,Supplier<String> value,IntConsumer change){var r=new Row(Type.SELECTOR,()->label,desc,height);r.value=value;r.change=change;rows.add(r);return r;}
    private void inert(String label,String desc,float height,String value){var r=selector(label,desc,height,()->value,d->{});r.on=()->false;r.inert=true;}
    private void inertDrop(String label,String value,boolean arrow){var r=new Row(Type.DROPDOWN,()->label,null,CONTROL_H);r.value=()->value;r.on=()->false;r.inert=true;r.arrow=arrow;r.bright=!arrow;rows.add(r);}
    private void button(String label,String text,Runnable press){var r=new Row(Type.BUTTON,()->label,null,CONTROL_H);r.button=text;r.press=press;rows.add(r);}
    private void build(){
        var mc=Minecraft.getInstance();var o=mc.options;
        header("Audio");
        game(Type.SLIDER,"Volume",GameSettings.VOLUME);
        selector("Output Device",null,CONTROL_H,MenuSettingsPage::device,this::cycleDevice);
        divider();header("Chat & Language");
        inert("Automatic Translations","Automatically translate all experiences when your selected language is not supported",69,"Off");
        inertDrop("Game Language","Unavailable",false);
        inert("Automatic Chat Translation",null,CONTROL_H,"On");
        inertDrop("Chat Translation Language","English",true);
        inert("Option to View Untranslated Message",null,CONTROL_H,"Off");
        inert("In-game friends chat notifications",null,CONTROL_H,"On");
        divider();header("Display & Graphics");
        game(Type.SELECTOR,"Fullscreen",GameSettings.FULLSCREEN);
        var transparency=new Row(Type.LABELLED,()->"Background transparency","Improve contrast by adjusting transparency on some backgrounds",69);
        transparency.left="Transparent";transparency.right="Opaque";transparency.sliderY=3.5f;
        transparency.step=()->(int)Math.round((1-UiConfig.backgroundTransparency)*10);transparency.set=v->{UiConfig.backgroundTransparency=(10-Math.clamp(v,0,10))/10.0;UiConfig.save();};rows.add(transparency);
        var size=new Row(Type.LABELLED,()->"Text size","Adjust text size across Roblox according to your preferences",59.5f);
        size.left="Default";size.right="Largest";size.steps=3;size.sliderY=-2.5f;size.on=()->false;size.inert=true;size.step=()->0;size.min=()->1;rows.add(size);
        selector("Performance Stats",null,CONTROL_H,()->onOff(mc.getDebugOverlay().showDebugScreen()),d->mc.getDebugOverlay().toggleOverlay());
        inert("MicroProfiler",null,CONTROL_H,"Off");
        game(Type.SELECTOR,"Graphics Mode",GameSettings.GRAPHICS_MODE);
        game(Type.SLIDER,"Graphics Quality",GameSettings.GRAPHICS_QUALITY);
        inert("Haptics",null,CONTROL_H,"On");
        selector("Reduce motion","Stop or reduce motion effects",57,()->onOff(UiConfig.reduceMotion),d->{UiConfig.reduceMotion=!UiConfig.reduceMotion;UiConfig.save();});
        var frames=new Row(Type.DROPDOWN,()->"Maximum Frame Rate","Adjust your frame rate for smoother gameplay. Higher frame rates consume more power, and frames beyond your display's refresh rate won't be shown.",81);
        frames.value=MenuSettingsPage::frameCap;frames.options=MenuSettingsPage::frameCaps;frames.pick=i->{UiConfig.framerateCap=FRAME_CAPS[i];UiConfig.save();GameSettings.applyFramerate();};rows.add(frames);
        divider();header("View & Controls");
        game(Type.SELECTOR,"Camera Mode",GameSettings.CAMERA);
        selector("Camera Inverted",null,CONTROL_H,()->onOff(o.invertYMouse().get()),d->{o.invertYMouse().set(!o.invertYMouse().get());o.save();});
        var sensitivity=new Row(Type.BOX,()->"Camera Sensitivity",null,CONTROL_H);
        sensitivity.step=MenuSettingsPage::sensitivityStep;sensitivity.min=()->1;sensitivity.set=v->setSensitivity(engineOf(Math.clamp(v,1,10)));sensitivity.value=()->trim(engine());sensitivity.limit=8;sensitivity.typed=c->c>='0'&&c<='9'||c=='.';sensitivity.commit=s->{try{setSensitivity(Double.parseDouble(s));}catch(NumberFormatException ignored){}};rows.add(sensitivity);
        game(Type.SELECTOR,"Movement Mode",GameSettings.MOVEMENT);
        game(Type.SELECTOR,"Shift Lock Switch",GameSettings.SHIFT_LOCK);
        inert("UI navigation toggle","Use the \\ key to enter and exit UI navigation mode",57,"On");
        button("Developer Console","Open",DeveloperConsole::open);
        selector("People's Names","Show or hide names above people in games. Some games may have custom settings that override your preference.",69,()->UiConfig.peopleNames?"Show":"Hide",d->{UiConfig.peopleNames=!UiConfig.peopleNames;UiConfig.save();});
        inert("My Badges","Show or hide your badges from other people in games.",57,"Show");
        divider();header("Roblocraft");
        game(Type.SELECTOR,null,GameSettings.TRACKPAD);
        game(Type.SELECTOR,null,GameSettings.UI_STYLE);
        game(Type.SELECTOR,null,GameSettings.PHYSICS_LIMIT);
        game(Type.SELECTOR,null,GameSettings.HUNGER);
        game(Type.SELECTOR,null,GameSettings.DEBRIS);
        game(Type.SELECTOR,null,GameSettings.LOCAL_SCRIPTS);
        game(Type.SELECTOR,null,GameSettings.DOOMSPIRE);
        var username=new Row(Type.TEXT,()->"Roblox Username",null,CONTROL_H);
        username.value=()->AvatarConfig.robloxUsername;username.limit=20;username.typed=c->c>=0x20&&c<=0x7E;username.commit=s->{if(!s.equals(AvatarConfig.robloxUsername))UsernameClient.setUsername(s);};rows.add(username);
        button("Avatar","Open",()->minecraft.setScreen(new com.roblocraft.client.roblox.RoblocraftSettingsScreen(menu)));
        button("Minecraft graphics and options","Open",()->minecraft.setScreen(new OptionsScreen(menu,minecraft.options)));
        button("Physics items","Clear all",menu::requestClear);
        button("Minecraft menu","Open",()->minecraft.setScreen(new PauseScreen(true)));
    }
    private static String device(){String d=Minecraft.getInstance().options.soundDevice().get();return d.isEmpty()?I18n.get("options.audioDevice.default"):d.startsWith("OpenAL Soft on ")?d.substring(15):d;}
    private void cycleDevice(int dir){
        var o=minecraft.options;var all=new ArrayList<String>();all.add("");all.addAll(minecraft.getSoundManager().getAvailableSoundDevices());
        o.soundDevice().set(all.get(Math.floorMod(all.indexOf(o.soundDevice().get())+dir,all.size())));o.save();
    }
    private static String frameCap(){return UiConfig.framerateCap>0?UiConfig.framerateCap+" FPS":defaultFrames();}
    private static String defaultFrames(){int limit=Minecraft.getInstance().options.framerateLimit().get();return limit>=260?"Default (Unlimited)":"Default ("+limit+" FPS)";}
    private static List<String> frameCaps(){var out=new ArrayList<String>();out.add(defaultFrames());for(int i=1;i<FRAME_CAPS.length;i++)out.add(FRAME_CAPS[i]+" FPS");return out;}
    private static double engine(){return Math.pow(Minecraft.getInstance().options.sensitivity().get()*.6+.2,3)*8;}
    private static int sensitivityStep(){double e=engine();return Math.clamp((int)Math.floor((e<=1?(e-.2)/.16:(e+2)/.6)+.5),1,10);}
    private static double engineOf(int step){return step<=5?.16*step+.2:.6*step-2;}
    private void setSensitivity(double engine){var o=minecraft.options;o.sensitivity().set(GameSettings.vanillaSensitivity(Math.abs(engine)));o.save();}
    private static String trim(double v){String s=String.format(Locale.ROOT,"%.5f",v);return s.indexOf('.')<0?s:s.replaceAll("0+$","").replaceAll("\\.$","");}
    @Override int canvas(){return canvas;}
    private static float rowY(float y,Row r){return y+CONTENT_Y+r.top;}
    private int rowAt(float y,int my){for(int i=0;i<rows.size();i++){var r=rows.get(i);float ry=rowY(y,r);if(my>=ry&&my<ry+r.height)return i;}return -1;}
    @Override void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down){
        float rx=x+ROW_X;
        if((mx!=lastX||my!=lastY)&&menu.inView(mx,my)&&openDrop<0){int over=rowAt(y,my);if(over>=0&&rows.get(over).interactive())selected=over;}
        lastX=mx;lastY=my;
        float top=menu.visibleTop(),bottom=menu.visibleBottom();
        for(int i=0;i<rows.size();i++){
            var r=rows.get(i);float ry=rowY(y,r),h=r.height;if(ry+h<=top||ry>=bottom)continue;
            switch(r.type){
                case HEADER->ModernDraw.label(g,r.label.get(),rx+LABEL_X,ry,ROW_W,25,25,ModernDraw.BOLD,ModernDraw.EMPHASIS,XAlign.LEFT,YAlign.TOP);
                case DIVIDER->ModernDraw.fill(g,rx+LABEL_X,ry+4,rx+ROW_W,ry+5,0x1FFFFFFF);
                default->{
                    if(i==selected&&r.interactive())ModernDraw.roundRect(g,rx,ry,ROW_W,h,RADIUS,HOVER);
                    float a=r.on.getAsBoolean()||r.inert?1f:.5f;label(g,r,rx,ry,h,a);
                    switch(r.type){
                        case SELECTOR->selector(g,r,i,rx,ry,h,a,hover);
                        case SLIDER->slider(g,r,i,rx,ry+(h-CONTROL_H)/2,pitch(r),MORE_X,a,hover);
                        case LABELLED->{slider(g,r,i,rx,ry+r.sliderY,pitch(r),MORE_X,a,hover);ModernDraw.label(g,r.left,rx+LABELS_X,ry+r.sliderY+LABELS_Y,STEPS_W,DESC_TEXT,DESC_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,.75*a),XAlign.LEFT,YAlign.TOP);ModernDraw.label(g,r.right,rx+LABELS_X,ry+r.sliderY+LABELS_Y,STEPS_W,DESC_TEXT,DESC_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,.75*a),XAlign.RIGHT,YAlign.TOP);}
                        case BOX->{slider(g,r,i,rx,ry,pitch(r),BOX_MORE_X,a,hover);field(g,r,i,rx+BOX_X,ry+BOX_Y,BOX_W,BOX_H,14,XAlign.CENTER);}
                        case DROPDOWN->dropdown(g,r,i,rx,ry,h,a);
                        case BUTTON->button(g,r,i,rx,ry,hover);
                        case TEXT->{field(g,r,i,rx+DROP_X,ry+(h-DROP_H)/2,DROP_W,DROP_H,LABEL_TEXT,XAlign.LEFT);String status=UsernameClient.status();if(!status.isEmpty())ModernDraw.label(g,status,rx+DROP_X,ry+(h-DROP_H)/2,DROP_W-DROP_TEXT_X,DROP_H,DESC_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,.75),XAlign.RIGHT,YAlign.CENTER);}
                        default->{}
                    }
                }
            }
        }
    }
    private void label(GuiGraphics g,Row r,float rx,float ry,float h,float a){
        int color=ModernDraw.alpha(0xFFFFFF,a);
        if(r.desc==null){ModernDraw.label(g,r.label.get(),rx+LABEL_X,ry,LABEL_W,h,LABEL_TEXT,ModernDraw.MEDIUM,color,XAlign.LEFT,YAlign.CENTER);return;}
        ModernDraw.label(g,r.label.get(),rx+LABEL_X,ry+LABEL_X,LABEL_W,LABEL_TEXT,LABEL_TEXT,ModernDraw.MEDIUM,color,XAlign.LEFT,YAlign.TOP);
        ModernDraw.wrapped(g,r.desc,rx+LABEL_X,ry+DESC_Y,LABEL_W,h-DESC_Y,DESC_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,.75*a),XAlign.LEFT,YAlign.TOP,3);
    }
    private static int tint(boolean on,boolean over){return !on?ARROW_OFF:over?ARROW_HOVER:ARROW;}
    private void selector(GuiGraphics g,Row r,int i,float rx,float ry,float h,float a,String hover){
        boolean on=r.on.getAsBoolean()||r.inert;float cy=ry+(h-CONTROL_H)/2;
        ModernDraw.texture(g,"ui/Settings/Slider/Left",rx+SELECT_ARROW_L,cy+10,ARROW_W,ARROW_H,a,tint(on,("left:"+i).equals(hover)));
        ModernDraw.texture(g,"ui/Settings/Slider/Right",rx+SELECT_ARROW_R,cy+10,ARROW_W,ARROW_H,a,tint(on,("right:"+i).equals(hover)));
        ModernDraw.label(g,r.value.get(),rx+VALUE_X,cy,VALUE_W,CONTROL_H,LABEL_TEXT,ModernDraw.REGULAR,ModernDraw.alpha(0xFFFFFF,a),XAlign.CENTER,YAlign.CENTER);
    }
    private void slider(GuiGraphics g,Row r,int i,float rx,float cy,float pitch,int moreX,float a,String hover){
        boolean on=r.on.getAsBoolean()||r.inert;int value=on?r.step.getAsInt():0,min=r.min.getAsInt();float stepW=pitch-STEP_GAP;
        if(!on||value>min)ModernDraw.texture(g,"ui/Settings/Slider/Less",rx+LESS_X,cy+10,ROUND_W,ROUND_W,a,tint(on,("left:"+i).equals(hover)));
        if(!on||value<r.steps)ModernDraw.texture(g,"ui/Settings/Slider/More",rx+moreX,cy+10,ROUND_W,ROUND_W,a,tint(on,("right:"+i).equals(hover)));
        for(int s=0;s<r.steps;s++){
            float sx=rx+STEP_X+pitch*s,sy=cy+STEP_Y;int color=ModernDraw.fade(s<value?STEP_ON:STEP_OFF,a);
            if(s==0){ModernDraw.roundRect(g,sx,sy,stepW,STEP_H,RADIUS,color);ModernDraw.fill(g,sx+stepW*(1-CAP),sy,sx+stepW,sy+STEP_H,color);}
            else if(s==r.steps-1){ModernDraw.roundRect(g,sx,sy,stepW,STEP_H,RADIUS,color);ModernDraw.fill(g,sx,sy,sx+stepW*CAP,sy+STEP_H,color);}
            else ModernDraw.fill(g,sx,sy,sx+stepW,sy+STEP_H,color);
        }
    }
    private void field(GuiGraphics g,Row r,int i,float x,float y,float w,float h,int size,XAlign align){
        ModernDraw.roundRect(g,x,y,w,h,RADIUS,FIELD);
        boolean active=editRow==i;String text=active?editing:r.value.get();float pad=align==XAlign.LEFT?DROP_TEXT_X:0;
        ModernDraw.label(g,text,x+pad,y,w-pad,h,size,ModernDraw.REGULAR,0xFFFFFFFF,align,YAlign.CENTER);
        if(!active)return;
        ModernDraw.roundStroke(g,x,y,w,h,RADIUS,1,0xFFFFFFFF);
        long n=System.nanoTime();if(n-caretSwap>1_000_000_000L)caretSwap=n;if(n-caretSwap>500_000_000L)return;
        int tw=ModernDraw.width(text,size,ModernDraw.REGULAR),before=ModernDraw.width(text.substring(0,Math.clamp(caret,0,text.length())),size,ModernDraw.REGULAR);float cx=(align==XAlign.LEFT?x+pad:x+(w-tw)/2)+before;
        ModernDraw.fill(g,cx,y+8,cx+1,y+h-8,0xFFFFFFFF);
    }
    private void dropdown(GuiGraphics g,Row r,int i,float rx,float ry,float h,float a){
        float x=rx+DROP_X,y=ry+(h-DROP_H)/2;
        ModernDraw.roundRect(g,x,y,DROP_W,DROP_H,RADIUS,HOVER);ModernDraw.roundStroke(g,x,y,DROP_W,DROP_H,RADIUS,1,STROKE);
        ModernDraw.label(g,r.value.get(),x+DROP_TEXT_X,y,DROP_W-DROP_TEXT_X*2,DROP_H,LABEL_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(0xFFFFFF,r.bright?1:.7*a),XAlign.LEFT,YAlign.CENTER);
        if(r.arrow)ModernDraw.texture(g,ModernAssets.DROPDOWN,x+DROP_ARROW_X,y+DROP_ARROW_Y,DROP_ARROW_W,DROP_ARROW_H,a,0xFFFFFF);
    }
    private void button(GuiGraphics g,Row r,int i,float rx,float ry,String hover){
        float x=rx+BUTTON_X,y=ry+BUTTON_Y;boolean over=("press:"+i).equals(hover);
        ModernDraw.roundStroke(g,x,y,BUTTON_W,BUTTON_H,RADIUS,1,ModernDraw.alpha(0xFFFFFF,over?1:.7));
        ModernDraw.label(g,r.button,x,y,BUTTON_W,BUTTON_H,LABEL_TEXT,ModernDraw.REGULAR,ModernDraw.alpha(0xFFFFFF,over?1:.7),XAlign.CENTER,YAlign.CENTER);
    }
    private int listH(int count){return Math.min((int)(UiDraw.height()*.9),count*ITEM_PITCH+LIST_PAD+LIST_BOTTOM);}
    @Override void overlay(GuiGraphics g,int mx,int my,String hover){
        if(openDrop<0)return;
        var options=rows.get(openDrop).options.get();int h=listH(options.size());float x=UiDraw.width()/2f-LIST_W/2f,y=UiDraw.height()/2f-h/2f;
        ModernDraw.fill(g,0,0,UiDraw.width(),UiDraw.height(),ModernDraw.alpha(0,DROP_DIM));
        ModernDraw.roundRect(g,x,y,LIST_W,h,RADIUS,LIST_BG);
        dropScroll=Math.clamp(dropScroll,0,Math.max(0,options.size()*ITEM_PITCH-(h-LIST_PAD-LIST_BOTTOM)));
        ModernDraw.clip(g,x,y+LIST_PAD,x+LIST_W,y+h-LIST_BOTTOM);
        for(int i=0;i<options.size();i++){
            float iy=y+LIST_PAD+i*ITEM_PITCH-dropScroll;
            if(("pick:"+i).equals(hover))ModernDraw.roundRect(g,x+ITEM_X,iy,ITEM_W,ITEM_H,RADIUS,ITEM_HOVER);
            ModernDraw.label(g,options.get(i),x+ITEM_X,iy,ITEM_W,ITEM_H,LABEL_TEXT,ModernDraw.MEDIUM,0xFFFFFFFF,XAlign.CENTER,YAlign.CENTER);
        }
        ModernDraw.unclip(g);
    }
    @Override String overlayTarget(int mx,int my){
        if(openDrop<0)return null;
        var options=rows.get(openDrop).options.get();int h=listH(options.size());float x=UiDraw.width()/2f-LIST_W/2f,y=UiDraw.height()/2f-h/2f;
        if(in(mx,my,x+ITEM_X,y+LIST_PAD,ITEM_W,h-LIST_PAD-LIST_BOTTOM)){int i=(int)((my-y-LIST_PAD+dropScroll)/ITEM_PITCH);if(i>=0&&i<options.size())return "pick:"+i;}
        return "pick:";
    }
    @Override boolean scrolled(int mx,int my,double dy){if(openDrop<0)return false;dropScroll-=(int)Math.round(dy*ITEM_PITCH);return true;}
    @Override String target(float x,float y,int mx,int my){
        int i=rowAt(y,my);if(i<0)return null;var r=rows.get(i);float rx=x+ROW_X,ry=rowY(y,r),h=r.height;
        if(r.type==Type.HEADER||r.type==Type.DIVIDER||!r.on.getAsBoolean())return null;
        switch(r.type){
            case SELECTOR->{float cy=ry+(h-CONTROL_H)/2;if(in(mx,my,rx+CONTROL_X,cy,HOST_W,CONTROL_H))return "left:"+i;if(in(mx,my,rx+RIGHT_HOST,cy,HOST_W,CONTROL_H))return "right:"+i;if(in(mx,my,rx+VALUE_X,cy,VALUE_W,CONTROL_H))return "right:"+i;}
            case SLIDER,LABELLED,BOX->{
                float cy=r.type==Type.LABELLED?ry+r.sliderY:ry+(h-CONTROL_H)/2;int more=r.type==Type.BOX?BOX_MORE_X:MORE_X;
                if(in(mx,my,rx+CONTROL_X,cy,HOST_W,CONTROL_H))return "left:"+i;
                if(in(mx,my,rx+more-1,cy,HOST_W,CONTROL_H))return "right:"+i;
                if(in(mx,my,rx+STEP_X,cy,more-STEP_X-1,CONTROL_H))return "step:"+i;
                if(r.type==Type.BOX&&in(mx,my,rx+BOX_X,ry+BOX_Y,BOX_W,BOX_H))return "edit:"+i;
            }
            case DROPDOWN->{if(in(mx,my,rx+DROP_X,ry+(h-DROP_H)/2,DROP_W,DROP_H))return "drop:"+i;}
            case BUTTON->{if(in(mx,my,rx+BUTTON_X,ry+BUTTON_Y,BUTTON_W,BUTTON_H))return "press:"+i;}
            case TEXT->{if(in(mx,my,rx+DROP_X,ry+(h-DROP_H)/2,DROP_W,DROP_H))return "edit:"+i;}
            default->{}
        }
        return null;
    }
    private static float pitch(Row r){return (r.type==Type.BOX?BOX_STEPS_W:STEPS_W)/r.steps;}
    private static int stepAt(Row r,float rx,int mx){return Math.clamp((int)Math.floor((mx-(rx+STEP_X))/pitch(r))+1,1,r.steps);}
    private static int index(String id){return Integer.parseInt(id.substring(id.indexOf(':')+1));}
    @Override boolean press(String id,float x,float y,int mx,int my){
        if(id.startsWith("step:")){int i=index(id);var r=rows.get(i);r.set.accept(stepAt(r,x+ROW_X,mx));drag=i;return true;}
        if(id.startsWith("left:")||id.startsWith("right:")){
            int i=index(id);var r=rows.get(i);if(r.type==Type.SELECTOR)return false;
            holdRow=i;holdDir=id.startsWith("left:")?-1:1;lastStep=System.nanoTime();r.set.accept(r.step.getAsInt()+holdDir);return true;
        }
        return false;
    }
    @Override void drag(float x,int mx){if(drag>=0){var r=rows.get(drag);r.set.accept(stepAt(r,x+ROW_X,mx));}}
    @Override void release(){drag=-1;holdRow=-1;}
    @Override void tick(){if(holdRow>=0){long now=System.nanoTime();if(now-lastStep>=ModernMenu.repeatNanos()){lastStep=now;var r=rows.get(holdRow);r.set.accept(r.step.getAsInt()+holdDir);}}}
    @Override void fire(String id){
        if(id.equals("pick:")){openDrop=-1;return;}
        int i=index(id);
        if(id.startsWith("pick:")){int row=openDrop;openDrop=-1;if(row>=0)rows.get(row).pick.accept(i);return;}
        var r=rows.get(i);
        if(id.startsWith("left:"))r.change.accept(-1);
        else if(id.startsWith("right:"))r.change.accept(1);
        else if(id.startsWith("drop:")){if(!r.options.get().isEmpty()){openDrop=i;dropScroll=0;}}
        else if(id.startsWith("press:"))r.press.run();
        else if(id.startsWith("edit:")){editRow=i;editing=r.value.get();caret=editing.length();caretSwap=System.nanoTime();}
    }
    private void commit(){if(editRow<0)return;var r=rows.get(editRow);editRow=-1;r.commit.accept(editing);}
    @Override void clicked(){commit();}
    @Override void closed(){commit();openDrop=-1;}
    @Override boolean chars(char c){
        if(editRow<0)return false;var r=rows.get(editRow);
        if(r.typed.test(c)&&editing.length()<r.limit){int at=Math.clamp(caret,0,editing.length());editing=editing.substring(0,at)+c+editing.substring(at);caret=at+1;}
        return true;
    }
    @Override boolean key(int key,int mods){
        if(openDrop>=0){if(key==GLFW.GLFW_KEY_ESCAPE)openDrop=-1;return true;}
        if(editRow>=0)return editKey(key,mods);
        switch(key){
            case GLFW.GLFW_KEY_UP,GLFW.GLFW_KEY_DOWN->{moveSelection(key==GLFW.GLFW_KEY_DOWN?1:-1);return true;}
            case GLFW.GLFW_KEY_LEFT,GLFW.GLFW_KEY_RIGHT,GLFW.GLFW_KEY_A,GLFW.GLFW_KEY_D->{
                var r=rows.get(selected);if(!r.interactive())return true;int dir=key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_A?-1:1;
                if(r.type==Type.SELECTOR)r.change.accept(dir);else if(r.type==Type.SLIDER||r.type==Type.LABELLED||r.type==Type.BOX)r.set.accept(r.step.getAsInt()+dir);
                return true;
            }
            default->{return false;}
        }
    }
    private void moveSelection(int dir){
        for(int i=selected+dir;i>=0&&i<rows.size();i+=dir)if(rows.get(i).interactive()){selected=i;var r=rows.get(i);menu.reveal(Math.round(r.top),Math.round(r.top+r.height+CONTENT_Y));return;}
    }
    private boolean editKey(int key,int mods){
        int at=Math.clamp(caret,0,editing.length());
        switch(key){
            case GLFW.GLFW_KEY_ESCAPE,GLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER->commit();
            case GLFW.GLFW_KEY_BACKSPACE->{if(at>0){editing=editing.substring(0,at-1)+editing.substring(at);caret=at-1;}}
            case GLFW.GLFW_KEY_DELETE->{if(at<editing.length())editing=editing.substring(0,at)+editing.substring(at+1);}
            case GLFW.GLFW_KEY_LEFT->caret=Math.max(0,at-1);
            case GLFW.GLFW_KEY_RIGHT->caret=Math.min(editing.length(),at+1);
            default->{if(ModernMenu.paste(key,mods))for(char c:ModernMenu.pasted().toCharArray())chars(c);}
        }
        return true;
    }
}
