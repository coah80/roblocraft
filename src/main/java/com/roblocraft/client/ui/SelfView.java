package com.roblocraft.client.ui;

import com.google.gson.*;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.*;
import com.roblocraft.client.lighting.RbxLighting;
import com.roblocraft.client.roblox.AvatarResources;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Port of CoreScripts/Modules/SelfieView (Roblox's Self View) as a modern overlay like the emote wheel: a draggable window showing your own avatar's head live, with the FACS face of the mood
 * and emotes. Window: Flint (57, 59, 61) with an 8 px corner, 188 x 130 small and 188 x 285 large (SizingUtils: 70% of the screen height up to 285, width 188/285 of it, small is 130/285 of the height), a
 * close button at the top left and an expand/shrink button at the top right (36 px circles in 44 px frames) that show on interaction and fade out 2 s after the last mouse movement. Opens at the
 * Chrome default (16, 8 below the top bar), remembers its position, size and open state (cachePosition, persistWindowState), is closed by default, drags after 25 px, and is kept on screen.
 * The picture is FaceClone's ViewportFrame: a Camera with a 70 degree field of view in front of the head at the head's own height, mirrored, framed by the head and hat extents (boundsSize.Z).
 * Not ported: the camera button, tracker messages and tooltips (they need a webcam and Roblox's permission model), the Iris style webcam framing and the SocialService toggle API.
 * Toggle: the Self View key (V), or /selfview.
 */
public final class SelfView {
    /** SizingUtils. */
    private static final double WIDTH_TO_HEIGHT=188/285.0,SMALL_TO_LARGE=130/285.0,MAX_RATIO=.7;
    private static final int MAX_HEIGHT=285;
    /** Window.lua: close and expand button frames (CLOSE_BUTTON_FRAME), their circle, the expand icon, and the focus timeout. */
    private static final int FRAME=44,BUTTON=36,ICON=28,RADIUS=8;
    private static final double UNFOCUS=2;
    /** Chrome Constants: MENU_ICON_SCREEN_SIDE_OFFSET (Gap.Large) and WINDOW_DEFAULT_PADDING (Padding.Small), WINDOW_MIN_DRAG_DISTANCE. WindowHost springs the size (frequency 3) and tweens a reposition 0.35 s. */
    private static final int SIDE_OFFSET=16,DEFAULT_PADDING=8,MIN_DRAG=25;
    private static int TOP_BAR(){return CoreGui.inset();}
    private static final double SPRING_FREQUENCY=3,REPOSITION=.35;
    /** FaceClone: SELF_VIEW_CAMERA_FIELD_OF_VIEW and the ViewportFrame's mirror. */
    private static final double FIELD_OF_VIEW=70;
    private static final int BACKGROUND=0xFF272930;
    /** FaceClone defaults while the head is not measured yet (headHeight 1.31, boundsSize.Z 1.1578). */
    private static final float DEFAULT_HEAD_HEIGHT=1.31f,DEFAULT_BOUNDS_Z=1.1578f;
    private static final int FULL_BRIGHT=15728880;
    /** The picture is drawn at twice the window's pixels and filtered down, the antialiasing a ViewportFrame has. */
    private static final int SUPERSAMPLE=2;

    private static boolean loaded,open,large,placed;
    private static double x,y,width,height,velocityW,velocityH;
    private static boolean sized;
    private static long interacted=System.nanoTime(),frameTime=System.nanoTime(),tweenStart;
    private static double tweenFromX,tweenFromY,tweenToX,tweenToY;
    private static boolean tweening;
    private static double lastMouseX=Double.NaN,lastMouseY;
    private enum Hit{NONE,CLOSE,EXPAND}
    private static boolean pressing,dragging;
    private static Hit pressed=Hit.NONE;
    private static double pressX,pressY,startX,startY;
    private static TextureTarget target;
    private static final Map<AvatarDefinition,float[]> HEAD=new IdentityHashMap<>();

    public static void initialize(){
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,registry)->dispatcher.register(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("selfview").executes(c->{toggle();return 1;})));
    }
    public static boolean open(){load();return open;}
    public static boolean large(){load();return large;}
    /** The window rectangle in UI units: x, y, width, height. */
    public static double[] bounds(){load();return new double[]{x,y,width,height};}
    public static void toggle(){load();open=!open;if(open)interact();cancelPress();save();}
    public static void setOpen(boolean value){load();if(open!=value)toggle();}
    public static void toggleLarge(){load();large=!large;interact();save();}
    /** Forgets the remembered state (probe hook): closed, small, default position. */
    public static void reset(){loaded=true;open=false;large=false;placed=false;sized=false;cancelPress();tweening=false;try{Files.deleteIfExists(path());}catch(Exception ignored){}}

    private static Path path(){return FabricLoader.getInstance().getConfigDir().resolve("roblocraft-selfview.json");}
    private static void load(){
        if(loaded)return;loaded=true;
        try{if(Files.exists(path())){var o=JsonParser.parseString(Files.readString(path())).getAsJsonObject();open=o.has("open")&&o.get("open").getAsBoolean();large=o.has("large")&&o.get("large").getAsBoolean();
            if(o.has("x")&&o.has("y")){x=o.get("x").getAsDouble();y=o.get("y").getAsDouble();placed=Double.isFinite(x)&&Double.isFinite(y);}}}
        catch(Exception e){Roblocraft.LOGGER.warn("Could not load Self View state",e);}
    }
    private static void save(){
        try{var o=new JsonObject();o.addProperty("open",open);o.addProperty("large",large);if(placed){o.addProperty("x",x);o.addProperty("y",y);}Files.writeString(path(),new GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");}
        catch(Exception e){Roblocraft.LOGGER.warn("Could not save Self View state",e);}
    }
    private static void interact(){interacted=System.nanoTime();}
    private static boolean focused(){return (System.nanoTime()-interacted)/1e9<UNFOCUS;}
    private static void cancelPress(){pressing=false;dragging=false;pressed=Hit.NONE;}

    /** SizingUtils.getSize for the current screen. */
    private static double[] targetSize(boolean large){
        double screen=UiDraw.height();double h=Math.min(Math.round(screen*MAX_RATIO),MAX_HEIGHT),w=h*WIDTH_TO_HEIGHT;
        return new double[]{w,large?h:h*SMALL_TO_LARGE};
    }
    private static boolean available(Minecraft mc){return CoreGui.active()&&mc.player!=null&&mc.level!=null&&!mc.options.hideGui;}
    private static double[] mouse(Minecraft mc){
        var h=mc.mouseHandler;var w=mc.getWindow();
        return new double[]{h.xpos()*w.getWidth()/w.getScreenWidth()/UiConfig.scale(),h.ypos()*w.getHeight()/w.getScreenHeight()/UiConfig.scale()};
    }
    private static boolean live(Minecraft mc){return mc.screen==null&&!mc.mouseHandler.isMouseGrabbed()&&!mc.options.hideGui;}
    private static boolean inside(double mx,double my){return mx>=x&&mx<x+width&&my>=y&&my<y+height;}
    private static Hit hit(double mx,double my){
        if(!focused()||!inside(mx,my))return Hit.NONE;
        if(Math.hypot(mx-(x+FRAME/2.0),my-(y+FRAME/2.0))<=BUTTON/2.0)return Hit.CLOSE;
        if(Math.hypot(mx-(x+width-FRAME/2.0),my-(y+FRAME/2.0))<=BUTTON/2.0)return Hit.EXPAND;
        return Hit.NONE;
    }
    private static double maxX(){return Math.max(0,UiDraw.width()-width);}
    private static double minY(){return TOP_BAR();}
    private static double maxY(){return Math.max(minY(),UiDraw.height()-height);}
    private static void clampToScreen(){x=Math.clamp(x,0,maxX());y=Math.clamp(y,minY(),maxY());}

    /** Left button press and release from the mouse handler: a press inside the window grabs it (drag after 25 px), a release without a drag on a button presses it. */
    public static boolean mouse(int button,int action,double rawX,double rawY){
        var mc=Minecraft.getInstance();load();
        if(button!=0||!open||!available(mc))return false;
        double[] m=mouse(mc);
        if(action==1){
            if(!live(mc)||!inside(m[0],m[1])||com.roblocraft.client.ui.modern.ModernWindows.covered((int)m[0],(int)m[1])||com.roblocraft.client.ui.modern.ModernTopBar.overSubmenu((int)m[0],(int)m[1]))return false;
            pressing=true;dragging=false;pressed=hit(m[0],m[1]);pressX=m[0];pressY=m[1];startX=x;startY=y;tweening=false;interact();return true;
        }
        if(!pressing)return false;
        boolean wasDragging=dragging;Hit start=pressed;
        updateDrag(m[0],m[1]);cancelPress();
        if(wasDragging){placed=true;save();}
        else if(start!=Hit.NONE&&hit(m[0],m[1])==start){if(start==Hit.CLOSE)toggle();else toggleLarge();}
        return true;
    }
    /** WindowHost touchBegan: the window follows the pointer once it is 25 px from where it was pressed, clamped to the screen. */
    private static void updateDrag(double mx,double my){
        if(!pressing)return;
        double dx=mx-pressX,dy=my-pressY;
        if(!dragging&&Math.hypot(dx,dy)>MIN_DRAG)dragging=true;
        if(dragging){x=Math.clamp(startX+dx,0,maxX());y=Math.clamp(startY+dy,minY(),maxY());placed=true;}
    }

    /** Drawn by the HUD between UiDraw.begin and end (already in UI units). */
    public static void render(GuiGraphics g){
        var mc=Minecraft.getInstance();load();
        if(!open||!available(mc)){cancelPress();sized=false;return;}
        long now=System.nanoTime();double dt=Math.min(.1,(now-frameTime)/1e9);frameTime=now;
        double[] goal=targetSize(large);
        if(!sized){width=goal[0];height=goal[1];velocityW=velocityH=0;sized=true;}
        else{double[] w=spring(width,velocityW,goal[0],dt),h=spring(height,velocityH,goal[1],dt);width=w[0];velocityW=w[1];height=h[0];velocityH=h[1];}
        if(!placed&&!pressing){x=SIDE_OFFSET;y=TOP_BAR()+DEFAULT_PADDING;}
        double[] m=mouse(mc);boolean mouseLive=live(mc);
        if(mouseLive&&inside(m[0],m[1])&&(m[0]!=lastMouseX||m[1]!=lastMouseY))interact();
        lastMouseX=m[0];lastMouseY=m[1];
        if(pressing){if(mouseLive)updateDrag(m[0],m[1]);else cancelPress();}
        else reposition(now);
        int px=(int)Math.round(x),py=(int)Math.round(y),pw=(int)Math.round(width),ph=(int)Math.round(height);
        if(!viewport(g,mc,px,py,pw,ph))polygon(g,px,py,pw,ph,RADIUS,BACKGROUND);
        if(focused()){
            Hit hover=mouseLive?hit(m[0],m[1]):Hit.NONE;
            button(g,px+FRAME/2f,py+FRAME/2f,hover==Hit.CLOSE);
            double bars=16;for(int sign:new int[]{1,-1}){g.pose().pushPose();g.pose().translate(px+FRAME/2f,py+FRAME/2f,0);g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(45*sign));UiDraw.fill(g,(int)-bars/2,-1,(int)bars/2,1,0xFFFFFFFF);g.pose().popPose();}
            button(g,px+pw-FRAME/2f,py+FRAME/2f,hover==Hit.EXPAND);
            UiDraw.image(g,large?"selfview/shrink":"selfview/expand",px+pw-FRAME/2-ICON/2,py+FRAME/2-ICON/2,ICON,ICON,112,112);
        }
    }
    /** otter's critically damped spring (dampingRatio 1) toward {@code goal}. */
    private static double[] spring(double value,double velocity,double goal,double dt){
        double omega=2*Math.PI*SPRING_FREQUENCY,c1=value-goal,c2=velocity+omega*c1,e=Math.exp(-omega*dt);
        return new double[]{goal+(c1+c2*dt)*e,(c2-omega*(c1+c2*dt))*e};
    }
    /** repositionWindowWithinScreenBounds: a window left outside the screen (a smaller window, a resize) glides back in 0.35 s, Quad InOut. */
    private static void reposition(long now){
        double cx=Math.clamp(x,0,maxX()),cy=Math.clamp(y,minY(),maxY());
        if(!tweening&&(cx!=x||cy!=y)){tweening=true;tweenStart=now;tweenFromX=x;tweenFromY=y;tweenToX=cx;tweenToY=cy;}
        if(!tweening)return;
        double t=Math.min(1,(now-tweenStart)/1e9/REPOSITION),k=t<.5?2*t*t:1-Math.pow(-2*t+2,2)/2;
        x=tweenFromX+(tweenToX-tweenFromX)*k;y=tweenFromY+(tweenToY-tweenFromY)*k;
        if(t>=1){tweening=false;clampToScreen();if(placed)save();}
    }

    /** A 36 px circle in its 44 px frame: black at 20% opacity, white at 20% while hovered (BackgroundUIContrast and BackgroundOnHover at BackgroundTransparency 0.8). */
    private static void button(GuiGraphics g,float cx,float cy,boolean hover){
        int color=(hover?0x33FFFFFF:0x33000000);
        g.flush();var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);var matrix=g.pose().last().pose();
        buffer.addVertex(matrix,cx,cy,0).setColor(color);for(int i=0;i<=48;i++){double a=Math.PI*2*i/48;buffer.addVertex(matrix,cx+(float)Math.cos(a)*BUTTON/2f,cy+(float)Math.sin(a)*BUTTON/2f,0).setColor(color);}
        RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
        BufferUploader.drawWithShader(buffer.buildOrThrow());RenderSystem.enableCull();
    }
    /** The rounded rectangle outline as a convex fan; {@code textured} maps the offscreen picture on it, mirrored left to right like the ViewportFrame's IsMirrored. */
    private static void polygon(GuiGraphics g,int x,int y,int w,int h,int radius,int color){fan(g,x,y,w,h,radius,color,false);}
    private static void fan(GuiGraphics g,int x,int y,int w,int h,int radius,int color,boolean textured){
        g.flush();
        var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,textured?DefaultVertexFormat.POSITION_TEX:DefaultVertexFormat.POSITION_COLOR);var matrix=g.pose().last().pose();
        float cx=x+w/2f,cy=y+h/2f;
        corner(buffer,matrix,cx,cy,x,y,w,h,textured,color);
        int steps=10;float[][] centers={{x+w-radius,y+radius,-90},{x+w-radius,y+h-radius,0},{x+radius,y+h-radius,90},{x+radius,y+radius,180}};
        for(var c:centers)for(int i=0;i<=steps;i++){double a=Math.toRadians(c[2]+90.0*i/steps);corner(buffer,matrix,c[0]+(float)Math.cos(a)*radius,c[1]+(float)Math.sin(a)*radius,x,y,w,h,textured,color);}
        corner(buffer,matrix,x+w-radius,y,x,y,w,h,textured,color);
        if(textured){RenderSystem.setShader(GameRenderer::getPositionTexShader);RenderSystem.setShaderTexture(0,target.getColorTextureId());RenderSystem.disableBlend();}
        else{RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();}
        RenderSystem.disableCull();RenderSystem.disableDepthTest();BufferUploader.drawWithShader(buffer.buildOrThrow());RenderSystem.enableDepthTest();RenderSystem.enableCull();
    }
    private static void corner(BufferBuilder buffer,Matrix4f matrix,float px,float py,int x,int y,int w,int h,boolean textured,int color){
        if(textured)buffer.addVertex(matrix,px,py,0).setUv(1-(px-x)/w,1-(py-y)/h);else buffer.addVertex(matrix,px,py,0).setColor(color);
    }

    // ---- the picture: FaceClone's viewport ----

    /** Draws the avatar into the offscreen target and the target into the window. False when there is nothing to draw. */
    private static boolean viewport(GuiGraphics g,Minecraft mc,int x,int y,int w,int h){
        var player=mc.player;
        if(player==null||w<8||h<8)return false;
        int pw=Math.max(8,(int)Math.round(w*UiConfig.scale()*SUPERSAMPLE)),ph=Math.max(8,(int)Math.round(h*UiConfig.scale()*SUPERSAMPLE));
        try{
            if(target==null){target=new TextureTarget(pw,ph,true,Minecraft.ON_OSX);target.setFilterMode(9729);}
            else if(target.width!=pw||target.height!=ph)target.resize(pw,ph,Minecraft.ON_OSX);
            g.flush();
            renderAvatar(mc,pw,ph);
            fan(g,x,y,w,h,RADIUS,0xFFFFFFFF,true);
            return true;
        }catch(RuntimeException e){Roblocraft.LOGGER.warn("Self View could not draw",e);mc.getMainRenderTarget().bindWrite(true);return false;}
    }

    /** Head extents of the avatar for the camera: head height and the depth of the head with its hats (CalculateHeadExtents, measured on the meshes). */
    private static float[] head(AvatarDefinition definition){
        var cached=HEAD.get(definition);if(cached!=null)return cached;
        float headHeight=definition.isR15()?definition.layout().sizes[R15Rig.HEAD][1]:R6Rig.SIZES[0].y;
        float headDepth=definition.isR15()?definition.layout().sizes[R15Rig.HEAD][2]:R6Rig.SIZES[0].z;
        float low=-headDepth/2,high=headDepth/2;
        try{for(var part:definition.parts()){
            if(part.index()!=R15Rig.HEAD)continue;
            float[] bounds=AvatarResources.meshBounds(part.mesh(),part.local(),-Float.MAX_VALUE);
            if(bounds!=null){low=Math.min(low,bounds[2]);high=Math.max(high,bounds[5]);}
        }}catch(RuntimeException e){Roblocraft.LOGGER.warn("Self View could not measure the head",e);}
        float depth=high>low?high-low:DEFAULT_BOUNDS_Z;
        var result=new float[]{headHeight>0?headHeight:DEFAULT_HEAD_HEIGHT,depth};
        if(HEAD.size()>16)HEAD.clear();
        HEAD.put(definition,result);return result;
    }

    private static Matrix4f[] aliveFrame;
    private static Vector3f fallenHead(net.minecraft.client.player.LocalPlayer player,boolean r15,float partial){
        int rootIndex=r15?com.roblocraft.parts.PhysicsPartEntity.R15_PART+R15Rig.LOWER_TORSO:1,headIndex=r15?com.roblocraft.parts.PhysicsPartEntity.R15_PART+R15Rig.HEAD:0;
        com.roblocraft.parts.PhysicsPartEntity root=null,head=null;
        for(var part:com.roblocraft.client.ClientEntities.parts()){if(!player.getUUID().equals(part.avatarOwner()))continue;if(part.avatarPart()==rootIndex)root=part;else if(part.avatarPart()==headIndex)head=part;}
        if(root==null||head==null)return null;
        var offset=head.interpolatedPosition(partial).subtract(root.interpolatedPosition(partial));
        return new Quaternionf(root.interpolatedRotation(partial)).conjugate().transform(new Vector3f((float)offset.x,(float)offset.y,(float)offset.z).div(R6Rig.STUD));
    }

    private static void renderAvatar(Minecraft mc,int pw,int ph){
        var player=mc.player;float partial=mc.getTimer().getGameTimeDeltaPartialTick(false);
        var definition=AvatarClient.definition(player);boolean r15=definition.isR15();
        target.setClearColor((BACKGROUND>>16&255)/255f,(BACKGROUND>>8&255)/255f,(BACKGROUND&255)/255f,1);target.clear(Minecraft.ON_OSX);
        // The clone's HumanoidRootPart sits at the origin, facing -Z: the poses are in rig space with the feet at y = 0.
        int count=r15?R15Rig.PARTS:6;Matrix4f[] posed=aliveFrame;
        boolean dead=!player.isAlive();
        if(!dead||posed==null||posed.length!=count){
            Matrix4f[] pose15=r15?AvatarClient.poses15(player,partial):null,pose6=r15?null:AvatarClient.poses(player,partial);
            float root=AvatarClient.rootHeight(player);
            var shift=new Matrix4f().translation(0,-root,0);
            posed=new Matrix4f[count];
            for(int i=0;i<count;i++)posed[i]=new Matrix4f(shift).mul(r15?pose15[i]:pose6[i]);
            aliveFrame=posed;
        }
        // FaceClone framing without a webcam: camera at center + offset + targetPos, looking at centerLowXimpact, all from the head in root space.
        var headMatrix=posed[R15Rig.HEAD];float hx=headMatrix.m30(),hy=headMatrix.m31(),hz=headMatrix.m32();
        Vector3f fallen=dead?fallenHead(player,r15,partial):null;
        float[] extents=head(definition);float headHeight=extents[0],boundsZ=extents[1];
        float nx=hx,ny=hy,nz=hz,restY=1.5f;
        if(r15){var layout=definition.layout();var neck=new Matrix4f(posed[R15Rig.UPPER_TORSO]).mul(layout.joint0(R15Rig.HEAD)).mul(layout.joint1(R15Rig.HEAD).invert());nx=neck.m30();ny=neck.m31();nz=neck.m32();restY=layout.headCenter-layout.rootHeight;}
        float centerY=(restY+ny+ny*.75f)*.33333f;
        if(fallen!=null){hx=fallen.x;hy=fallen.y;hz=fallen.z;}
        float ex=nx*.6f+hx*.15f+.125f,ey=centerY+(headHeight*.25f-1.25f)+hy,ez=nz-(boundsZ+1)+.125f+hz*.05f;
        var view=new Matrix4f().lookAt(ex,ey,ez,nx*.25f,centerY,nz,0,1,0);
        view.transformDirection(-9.5f,12,-7.5f,RbxLighting.VIEWPORT_LIGHT).normalize();

        target.bindWrite(true);
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());var sorting=RenderSystem.getVertexSorting();
        var modelView=RenderSystem.getModelViewStack();modelView.pushMatrix().identity();RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().perspective((float)Math.toRadians(FIELD_OF_VIEW),(float)pw/ph,.05f,500,false),VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();RenderSystem.depthFunc(515);
        Lighting.setupForEntityInInventory();VertexLighting.preview=true;RbxLighting.viewport=true;
        AvatarResources.faceValues=r15?AvatarClient.faceValues(player):null;
        try{
            var buffers=mc.renderBuffers().bufferSource();var stack=new PoseStack();stack.mulPose(view);
            for(int i=0;i<count;i++){stack.pushPose();AvatarRenderer.multiply(stack,posed[i]);AvatarRenderer.renderPart(definition,i,stack,buffers,FULL_BRIGHT,1);stack.popPose();}
            if(r15)AvatarResources.renderSkinned(definition,posed,stack,buffers,FULL_BRIGHT,1,0xffffff);
            buffers.endBatch();
        }finally{
            AvatarResources.faceValues=null;VertexLighting.preview=false;RbxLighting.viewport=false;Lighting.setupFor3DItems();
            RenderSystem.setProjectionMatrix(projection,sorting);modelView.popMatrix();RenderSystem.applyModelViewMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }
}
