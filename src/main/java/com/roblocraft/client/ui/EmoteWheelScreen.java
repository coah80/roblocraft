package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.EmoteWheel;
import com.roblocraft.client.ui.modern.ModernDraw;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.glfw.GLFW;
import java.util.List;

/**
 * Port of CoreScripts/Modules/EmotesMenu (Roblox's current emotes wheel): eight 45 degree segments starting at the top and running clockwise, the avatar's equipped
 * emotes by slot, a black 60% circle with the real SegmentedCircle/SelectedGradient/SelectedLine images. There are no tweens: the focused segment, its text and
 * its gradient change instantly. Failures show a banner that lasts 5 seconds.
 */
public final class EmoteWheelScreen extends UiDialogScreen {
    /** Constants.lua */
    private static final int EMOTES_PER_PAGE=8;
    private static final double INNER_RATIO=.45,SLOT_NUMBER_SIZE=.1,IMAGE_OUTSIDE_PADDING=.025,GRADIENT_ALPHA=.5,BACKGROUND_TRANSPARENCY=.4,SEGMENTS_START=-90;
    private static final int TEXT_PADDING=10;
    private static final double ERROR_SECONDS=5;
    private record Layout(boolean large,int min,int max,int middle,int number,int selectedLinePadding,int gradientW,int gradientH,int lineW,int lineH,int errorText){}
    private static final Layout LARGE=new Layout(true,200,400,28,24,4,183,141,11,67,36),SMALL=new Layout(false,150,300,18,16,2,138,106,8,50,24);
    private static String error="";
    private static long errorShown;
    private List<EmoteWheel.Slot> slots=List.of();
    private List<com.roblocraft.roblox.R15Data.Emote> equipped;
    private int focused;
    /** The pointer position the focus was last computed for: EmotesButtons only refocuses on MouseMovement, so a wheel opened under a resting cursor shows "Select an Emote". */
    private double lastX=Double.NaN,lastY;
    /** A press landed on the wheel square (its TextButton), so the release decides: Activated fires on mouse-up. */
    private boolean pressed;

    public EmoteWheelScreen(){super("Emotes");}

    @Override protected void init(){refresh();}
    private void refresh(){
        var player=minecraft.player;var current=player==null?List.<com.roblocraft.roblox.R15Data.Emote>of():com.roblocraft.client.avatar.EquippedEmotes.of(player);
        if(current!=equipped){equipped=current;slots=EmoteWheel.slots(current);}
    }
    public List<EmoteWheel.Slot> slots(){return slots;}
    /** Zero based slot under the cursor, -1 for none. */
    public int hovered(){return focused-1;}
    @Override public boolean isPauseScreen(){return false;}

    private static Layout layout(){return UiDraw.width()>=700&&UiDraw.height()>=500?LARGE:SMALL;}
    /** EmotesMenu Main: 90% of the width and 75% of the height at aspect ratio 1, then the layout's size constraint. */
    private static int size(Layout layout){return Math.clamp((int)Math.min(UiDraw.width()*.9,UiDraw.height()*.75),layout.min(),layout.max());}

    /** Utility/GetSegmentFromPosition.lua, y up. Segment 0 is "none". The Lua rounds half a segment up (23 degrees), which skews the borders one degree. */
    static int segment(double x,double y){
        double angle=Math.toDegrees(Math.atan2(x,y));if(angle<0)angle+=360;
        double segmentAngle=360.0/EMOTES_PER_PAGE;angle=(angle+Math.ceil(segmentAngle/2))%360;
        int index=(int)Math.ceil(angle/segmentAngle);index+=(int)Math.ceil((SEGMENTS_START+90)/segmentAngle);
        return index>EMOTES_PER_PAGE?index-EMOTES_PER_PAGE:index<1?index+EMOTES_PER_PAGE:index;
    }
    /** EmotesButtons getSegmentFromInput: only the ring between the inner circle and the edge counts. */
    private static int segmentAt(double mx,double my,double cx,double cy,double size){
        double dx=mx-cx,dy=-(my-cy),distance=Math.hypot(dx,dy);
        return distance>size/2*INNER_RATIO&&distance<size/2?segment(dx,dy):0;
    }
    private double[] ring(int slot,double inner,double padding){double angle=Math.toRadians(360.0/EMOTES_PER_PAGE*(slot-1)+SEGMENTS_START),r=INNER_RATIO/2+inner;return new double[]{Math.cos(angle)*(r+padding),Math.sin(angle)*(r+padding)};}

    @Override protected void draw(GuiGraphics g,int mx,int my,float partial){
        refresh();var layout=layout();int size=size(layout);double cx=UiDraw.width()/2.0,cy=UiDraw.height()/2.0;
        if(Double.isNaN(lastX)){lastX=mx;lastY=my;}
        if(mx!=lastX||my!=lastY){lastX=mx;lastY=my;int hover=segmentAt(mx,my,cx,cy,size);focused=hover>0&&!slots.get(hover-1).empty()?hover:0;}
        disc(g,(float)cx,(float)cy,size/2f,(int)Math.round(255*(1-BACKGROUND_TRANSPARENCY))<<24);
        String set=layout.large()?"large":"small";
        if(focused>0){double angle=360.0/EMOTES_PER_PAGE*(focused-1)+SEGMENTS_START;
            double gw=Math.min(size*.5,layout.gradientW()),gh=gw*layout.gradientH()/layout.gradientW();
            rotated(g,"emotes/"+set+"/selectedgradient",angle,cx,cy,0,-gh/2,gw,gh,layout.gradientW(),layout.gradientH(),(float)GRADIENT_ALPHA);}
        double space=(1-INNER_RATIO)/2,imageSize=space-SLOT_NUMBER_SIZE-IMAGE_OUTSIDE_PADDING,imagePadding=imageSize/2+SLOT_NUMBER_SIZE-IMAGE_OUTSIDE_PADDING/2;
        for(var slot:slots){if(slot.empty())continue;var texture=Thumbnails.asset(slot.assetId(),420);if(texture==null)continue;
            var p=ring(slot.index()+1,0,imagePadding);double s=imageSize*size;thumbnail(g,texture,cx+p[0]*size-s/2,cy+p[1]*size-s/2,s);}
        for(int slot=1;slot<=EMOTES_PER_PAGE;slot++){var p=ring(slot,0,SLOT_NUMBER_SIZE/2);int box=(int)Math.round(SLOT_NUMBER_SIZE*size);
            if(UiStyle.modern())ModernDraw.label(g,""+slot,(float)(cx+p[0]*size-box/2.0),(float)(cy+p[1]*size-box/2.0),box,box,Math.min(layout.number(),box),ModernDraw.REGULAR,0xFFFFFFFF,XAlign.CENTER,YAlign.CENTER);
            else UiDraw.flatText(g,""+slot,(int)Math.round(cx+p[0]*size-box/2.0),(int)Math.round(cy+p[1]*size-box/2.0),box,box,Math.min(layout.number(),box),0xFFFFFFFF,false,XAlign.CENTER,YAlign.CENTER);}
        image(g,"emotes/"+set+"/segmentedcircle",cx-size/2.0,cy-size/2.0,size,size,layout.max(),layout.max(),1);
        if(focused>0){double angle=360.0/EMOTES_PER_PAGE*(focused-1)+SEGMENTS_START,chord=INNER_RATIO*Math.sin(Math.toRadians(360.0/EMOTES_PER_PAGE/2)),lh=chord*size-layout.selectedLinePadding(),lw=lh*layout.lineW()/layout.lineH(),right=INNER_RATIO/2*size-layout.selectedLinePadding();
            rotated(g,"emotes/"+set+"/selectedline",angle,cx,cy,right-lw,-lh/2,lw,lh,layout.lineW(),layout.lineH(),1);}
        middleText(g,layout,size,cx,cy);
    }
    /** WheelText: "Select an Emote" or the focused emote's name, shrunk to fit the hub; "No Emotes equipped" when the wheel is empty. */
    private void middleText(GuiGraphics g,Layout layout,int size,double cx,double cy){
        String text=slots.stream().allMatch(EmoteWheel.Slot::empty)?"No Emotes equipped":focused>0?slots.get(focused-1).label():"Select an Emote";
        int box=(int)Math.round(INNER_RATIO*size)-TEXT_PADDING;
        if(UiStyle.modern()){fittedText(g,text,(float)(cx-box/2.0),(float)(cy-box/2.0),box,box,layout.middle(),XAlign.CENTER);return;}
        for(int fontSize=layout.middle();fontSize>=9;fontSize--){var lines=UiDraw.split(text,fontSize,false,box);
            boolean fits=lines.size()*fontSize<=box&&lines.stream().allMatch(l->UiDraw.width(l)<=box);
            if(fits||fontSize==9){int top=(int)Math.round(cy-lines.size()*fontSize/2.0);for(var line:lines){UiDraw.flatText(g,line,(int)Math.round(cx-box/2.0),top,box,fontSize,fontSize,0xFFFFFFFF,XAlign.CENTER,YAlign.TOP);top+=fontSize;}return;}}
    }

    private static void fittedText(GuiGraphics g,String text,float x,float y,int w,int h,int largest,XAlign xa){
        for(int fontSize=largest;fontSize>=9;fontSize--){var lines=ModernDraw.wrap(text,fontSize,ModernDraw.REGULAR,w);
            boolean fits=lines.size()*fontSize<=h&&lines.stream().allMatch(l->ModernDraw.width(l)<=w);
            if(fits||fontSize==9){ModernDraw.wrapped(g,text,x,y,w,h,fontSize,ModernDraw.REGULAR,0xFFFFFFFF,xa,YAlign.CENTER,lines.size());return;}}
    }
    /** The failure banner of EmotesMenu/ErrorMessage; it outlives the wheel, so it is drawn from the HUD. */
    public static void error(String message){error=message;errorShown=System.nanoTime();}
    public static boolean bannerVisible(){return !error.isEmpty()&&(System.nanoTime()-errorShown)/1e9<ERROR_SECONDS;}
    private static int[] banner(Layout layout){
        int width=(int)Math.min(UiDraw.width()*.6,UiDraw.height()*.2*6);width=Math.clamp(width,336,432);int height=Math.clamp(Math.round(width/6f),56,72);
        return new int[]{0,(int)Math.round(UiDraw.height()*.1),width,height};
    }
    public static boolean bannerClick(int x,int y){if(!bannerVisible())return false;var b=banner(layout());if(x>=b[0]&&x<b[0]+b[2]&&y>=b[1]&&y<b[1]+b[3]){error="";return true;}return false;}
    public static void banner(GuiGraphics g){
        if(!bannerVisible())return;var layout=layout();var b=banner(layout);int x=b[0],y=b[1],w=b[2],h=b[3];
        UiDraw.fill(g,x,y,x+w,y+h,(int)Math.round(255*(1-.3))<<24);
        int icon=Math.max(0,Math.min((int)Math.round(w*.2)-20,h-20));UiDraw.image(g,"emotes/erroricon",x+10,y+(h-icon)/2,icon,icon,52,52);
        int tx=x+(int)Math.round(w*.2)-10,tw=(int)Math.min(w*.8,432),th=Math.min(h,layout.errorText()+TEXT_PADDING);
        if(UiStyle.modern()){fittedText(g,error,tx,y+(h-th)/2f,tw,th,layout.errorText(),XAlign.LEFT);return;}
        var font=net.minecraft.client.Minecraft.getInstance().font;
        for(int fontSize=layout.errorText();fontSize>=9;fontSize--){var lines=UiDraw.split(error,fontSize,false,tw);final int fs=fontSize;
            if(lines.size()*fontSize<=th&&lines.stream().allMatch(l->UiDraw.width(l)<=tw)||fontSize==9){int top=y+(h-th)/2+(th-lines.size()*fs)/2;for(var line:lines){UiDraw.flatText(g,line,tx,top,tw,fs,fs,0xFFFFFFFF,XAlign.LEFT,YAlign.TOP);top+=fs;}break;}}
    }

    private static void disc(GuiGraphics g,float cx,float cy,float radius,int argb){
        g.flush();var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);var matrix=g.pose().last().pose();
        buffer.addVertex(matrix,cx,cy,0).setColor(argb);for(int i=0;i<=120;i++){double a=Math.PI*2*i/120;buffer.addVertex(matrix,cx+(float)Math.cos(a)*radius,cy+(float)Math.sin(a)*radius,0).setColor(argb);}
        RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
        BufferUploader.drawWithShader(buffer.buildOrThrow());RenderSystem.enableCull();
    }
    /** A texture stretched over a float rectangle, filtered (the emote images carry a blur mcmeta). */
    private static void image(GuiGraphics g,String path,double x,double y,double w,double h,int tw,int th,float alpha){
        g.flush();g.pose().pushPose();g.pose().translate((float)x,(float)y,0);g.pose().scale((float)(w/tw),(float)(h/th),1);
        RenderSystem.setShaderColor(1,1,1,alpha);RenderSystem.disableDepthTest();RenderSystem.enableBlend();g.blit(UiDraw.texture(path),0,0,tw,th,0,0,tw,th,tw,th);RenderSystem.disableBlend();RenderSystem.enableDepthTest();RenderSystem.setShaderColor(1,1,1,1);g.pose().popPose();
    }
    /** SelectionEffect/SelectionGradient: a frame the size of the wheel rotated about its centre; the image is placed inside it. */
    private static void rotated(GuiGraphics g,String path,double degrees,double cx,double cy,double x,double y,double w,double h,int tw,int th,float alpha){
        g.flush();g.pose().pushPose();g.pose().translate((float)cx,(float)cy,0);g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float)degrees));
        image(g,path,x,y,w,h,tw,th,alpha);g.pose().popPose();
    }
    private static void thumbnail(GuiGraphics g,net.minecraft.resources.ResourceLocation texture,double x,double y,double s){
        g.flush();g.pose().pushPose();g.pose().translate((float)x,(float)y,0);g.pose().scale((float)(s/420),(float)(s/420),1);
        RenderSystem.disableDepthTest();RenderSystem.enableBlend();g.blit(texture,0,0,420,420,0,0,420,420,420,420);RenderSystem.disableBlend();RenderSystem.enableDepthTest();g.pose().popPose();
    }

    /** PlayEmote thunk: hide the menu, then play; MaybeSendEmoteFailureAnalyticsFromPlayer and a refused animation show their banner instead. */
    private void play(int slot){
        var entry=slots.get(slot-1);if(entry.empty())return;onClose();
        var player=minecraft.player;var definition=player==null?null:AvatarClient.definition(player);
        if(player==null||!player.isAlive()||definition==null)error("You can't use Emotes right now.");
        else if(!definition.isR15())error("Switch to your R15 avatar to play Emote.");
        else if(!AvatarClient.emote(entry.key()))error("You can't use Emotes right now.");
    }

    private static boolean inSquare(double ux,double uy){double half=size(layout())/2.0;return Math.abs(ux-UiDraw.width()/2.0)<=half&&Math.abs(uy-UiDraw.height()/2.0)<=half;}
    /** A press on the wheel arms its button; a press anywhere else is game input outside the menu and hides it (EmotesMenu InputBegan). */
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0){if(inSquare(px(x),py(y)))pressed=true;else onClose();return true;}
        return super.mouseClicked(x,y,button);
    }
    /** EmotesButtons Activated: on mouse-up over the wheel, the hub closes it and a segment plays its emote. */
    @Override public boolean mouseReleased(double x,double y,int button){
        if(button==0){double ux=px(x),uy=py(y);boolean armed=pressed;pressed=false;
            if(armed&&inSquare(ux,uy)){int segment=segmentAt(ux,uy,UiDraw.width()/2.0,UiDraw.height()/2.0,size(layout()));if(segment==0)onClose();else play(segment);}
            return true;}
        return super.mouseReleased(x,y,button);
    }
    /** Keys that leave the menu without being swallowed: movement, jump and the chat, player list and backpack keys. */
    private static boolean passThrough(int key){return switch(key){case GLFW.GLFW_KEY_W,GLFW.GLFW_KEY_A,GLFW.GLFW_KEY_S,GLFW.GLFW_KEY_D,GLFW.GLFW_KEY_UP,GLFW.GLFW_KEY_LEFT,GLFW.GLFW_KEY_DOWN,GLFW.GLFW_KEY_RIGHT,GLFW.GLFW_KEY_SPACE,GLFW.GLFW_KEY_TAB,GLFW.GLFW_KEY_SLASH,GLFW.GLFW_KEY_GRAVE_ACCENT->true;default->false;};}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_8){play(key-GLFW.GLFW_KEY_0);return true;}
        if(key==GLFW.GLFW_KEY_PERIOD||key==GLFW.GLFW_KEY_ESCAPE){onClose();return true;}
        if(passThrough(key)){onClose();KeyMapping.setAll();if(key==GLFW.GLFW_KEY_TAB||key==GLFW.GLFW_KEY_SLASH||key==GLFW.GLFW_KEY_GRAVE_ACCENT)CoreGui.key(key,GLFW.GLFW_PRESS);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
}
