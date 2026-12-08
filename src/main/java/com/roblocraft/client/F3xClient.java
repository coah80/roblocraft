package com.roblocraft.client;

import com.roblocraft.f3x.*;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.client.ui.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import org.joml.*;
import org.lwjgl.glfw.GLFW;
import java.lang.Math;
import java.util.*;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class F3xClient {
    public static final String[] TOOLS={"Move","Resize","Rotate","Paint","Surface","Material","Anchor","Collision","New Part","Mesh","Texture","Weld","Lighting","Decorate"};
    private static final String KEYS="ZXCVBNMKJHGFUP";
    private static final int[] COLORS={0xffaf00,0x04afec,0x4b974b,0xff0000,0x6b327c,0x6b327c,0x111111,0x111111,0x111111,0x6b327c,0x6b327c,0x111111,0x111111,0x111111};
    public static final LinkedHashSet<UUID> PARTS=new LinkedHashSet<>();
    public static final LinkedHashSet<BlockPos> BLOCKS=new LinkedHashSet<>();
    public static int tool,mode,color=0xa3a2a5,material,undo,redo;
    public static double increment=1,angleIncrement=15,moved;
    private static double moveIncrement=1,resizeIncrement=1;
    private static final int[] modes=new int[14];
    private static int surfaceFace=-1,textureFace=2;
    private static String surfaceType="Studs",newShape="Normal",meshKind="Brick",meshAsset="",textureAsset="",lightKind="PointLight";
    private static final String[] FACES={"Top","Bottom","Front","Back","Right","Left"};
    private static final String[] EFFECTS={"Fire","Smoke","Sparkles"};
    private record Control(String text,int x,int row,int width,Runnable action) {}
    private record Dropdown(List<String> options,java.util.function.Consumer<String> apply,int y) {}
    private static Dropdown dropdown;
    public static boolean down,rectangle;
    public static boolean materialOpen;
    private static final ArrayList<Object> selectionOrder=new ArrayList<>();
    private static boolean blockFocus(){return !selectionOrder.isEmpty()&&selectionOrder.getLast() instanceof BlockPos;}
    public static double downX,downY;
    private static Vec3 downWorld;
    private static EntityHitResult shapeHit;
    private static F3xGeometry.RayHit shapeFace;
    private static Vec3 newNormal=new Vec3(0,1,0);
    private static int handleAxis=-1,handleSign=1;
    private static double previewAmount;
    private static Vec3 rotateStart;
    private static String notification="";
    private static long notificationUntil;
    private static final F3xMath.ShiftRelease SHIFT=new F3xMath.ShiftRelease();
    public static boolean equipped(){var mc=Minecraft.getInstance();return F3xServer.holding(mc.player);}
    public static boolean active(){return equipped()&&Minecraft.getInstance().screen==null;}
    public static boolean dragging(){return down&&(handleAxis>=0||tool==8);}
    public static boolean available(int t){return t>=0&&t<TOOLS.length;}
    public static void notice(String text){notification=text;notificationUntil=System.currentTimeMillis()+4000;if(!Boolean.getBoolean("roblocraft.autotest"))Minecraft.getInstance().setScreen(new F3xNoticeScreen(text));}
    public static void clearNotice(){notificationUntil=0;notification="";}
    public static void initialize(){
        ClientPlayNetworking.registerGlobalReceiver(F3xResult.TYPE,(p,c)->{PARTS.clear();PARTS.addAll(p.parts());BLOCKS.clear();BLOCKS.addAll(p.blocks());selectionOrder.removeIf(o->o instanceof UUID id?!PARTS.contains(id):!BLOCKS.contains(o));for(var id:PARTS)if(!selectionOrder.contains(id))selectionOrder.add(id);for(var pos:BLOCKS)if(!selectionOrder.contains(pos))selectionOrder.add(pos);undo=p.undo();redo=p.redo();if(!p.message().isEmpty())notice(p.message());});
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{PARTS.clear();BLOCKS.clear();selectionOrder.clear();SHIFT.reset();down=false;dropdown=null;});
        HudRenderCallback.EVENT.register((g,d)->{if(active())draw(g);});
        WorldRenderEvents.AFTER_ENTITIES.register(F3xClient::world);
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((c,h)->!active());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc->{if(!equipped()||mc.screen!=null){down=false;SHIFT.reset();}else if(active()&&down)updateDrag();});
    }
    private static boolean shift(){long w=Minecraft.getInstance().getWindow().getWindow();return GLFW.glfwGetKey(w,GLFW.GLFW_KEY_LEFT_SHIFT)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(w,GLFW.GLFW_KEY_RIGHT_SHIFT)==GLFW.GLFW_PRESS;}
    private static boolean control(){long w=Minecraft.getInstance().getWindow().getWindow();return GLFW.glfwGetKey(w,GLFW.GLFW_KEY_LEFT_CONTROL)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(w,GLFW.GLFW_KEY_RIGHT_CONTROL)==GLFW.GLFW_PRESS;}
    public static boolean key(int key,int action,int mods){
        if(!active())return false;
        if(key==GLFW.GLFW_KEY_LEFT_SHIFT||key==GLFW.GLFW_KEY_RIGHT_SHIFT){if(action==GLFW.GLFW_PRESS)SHIFT.press();else if(action==GLFW.GLFW_RELEASE&&!shift()&&SHIFT.release())com.roblocraft.client.camera.RobloxCamera.INSTANCE.shiftLock();return true;}
        if(action==GLFW.GLFW_PRESS)SHIFT.use();
        boolean modifier=(mods&(GLFW.GLFW_MOD_SHIFT|GLFW.GLFW_MOD_CONTROL))!=0;
        if(modifier){if(action==GLFW.GLFW_PRESS)switch(key){case GLFW.GLFW_KEY_Z->send("undo",0,0,0);case GLFW.GLFW_KEY_Y->send("redo",0,0,0);case GLFW.GLFW_KEY_C->send("clone",0,0,0);case GLFW.GLFW_KEY_X->send("delete",0,0,0);case GLFW.GLFW_KEY_P->notice("Export isn't available in Minecraft");case GLFW.GLFW_KEY_R->{PARTS.clear();BLOCKS.clear();selectionOrder.clear();}case GLFW.GLFW_KEY_K->enclosed();}return "ZYCXPRK".indexOf(key)>=0;}
        int index=KEYS.indexOf(key);
        if(index>=0){if(action==GLFW.GLFW_PRESS)choose(index);return true;}
        return false;
    }
    public static void choose(int t){if(!available(t))return;modes[tool]=mode;if(tool==0)moveIncrement=increment;if(tool==1)resizeIncrement=increment;tool=t;mode=modes[t];increment=tool==1?resizeIncrement:moveIncrement;if(!BLOCKS.isEmpty()&&(tool==0||tool==2&&mode==1))mode=0;moved=0;materialOpen=false;dropdown=null;}
    public static void send(String action,int axis,int requestedMode,double amount){
        var mc=Minecraft.getInstance();if(mc.level==null||!ClientPlayNetworking.canSend(F3xPayload.TYPE))return;
        ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),action,List.copyOf(PARTS),List.copyOf(BLOCKS),axis,requestedMode,amount,0,0,0,action.equals("resize")?handleSign:color,F3xServer.MATERIALS.get(material).name(),1,1,blockFocus()));
        if(Set.of("move","resize","rotate").contains(action))moved=amount;
        if(action.equals("clone"))choose(0);
    }
    private static void numeric(String label,double value,java.util.function.DoubleConsumer apply){Minecraft.getInstance().setScreen(new F3xNumberScreen(label,value,apply));}
    private static void decorate(int axis,int property,double value){
        decorate(axis,property,value,color);
    }
    private static void decorate(int axis,int property,double value,int tint){
        if(!BLOCKS.isEmpty()){notice("Decorate requires Parts");return;}
        edit("decorate",axis,property,value,EFFECTS[mode],tint);
    }
    private static void edit(String action,int axis,int requestedMode,double amount,String key,int tint){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!ClientPlayNetworking.canSend(F3xPayload.TYPE))return;
        if(!BLOCKS.isEmpty()){notice(TOOLS[tool]+" requires Parts");return;}
        if(PARTS.isEmpty())return;
        ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),action,List.copyOf(PARTS),List.of(),axis,requestedMode,amount,0,0,0,tint,key,1,1,blockFocus()));
    }
    public static AABB bounds(){
        var mc=Minecraft.getInstance();AABB b=null;if(mc.level==null)return null;
        for(var id:PARTS)for(var e:mc.level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&p.getUUID().equals(id))b=b==null?p.getBoundingBox():b.minmax(p.getBoundingBox());
        for(var pos:BLOCKS)b=b==null?new AABB(pos):b.minmax(new AABB(pos));return b;
    }
    private static PhysicsPartEntity focus(){var mc=Minecraft.getInstance();if(PARTS.isEmpty()||mc.level==null||blockFocus())return null;var id=new ArrayList<>(PARTS).getLast();for(var e:mc.level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&p.getUUID().equals(id))return p;return null;}
    private static Vector3d axis(int a){var p=focus();return p==null||tool!=1&&mode==0?new Vector3d().setComponent(a,1):F3xMath.direction(a,F3xMath.Axes.LAST,new Quaterniond(p.rotation()),new Quaterniond(p.rotation()));}
    public static double[] project(Vec3 point){
        var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera();var v=point.subtract(camera.getPosition()).toVector3f().rotate(new Quaternionf(camera.rotation()).conjugate());if(v.z>=-.01)return null;
        double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,1,true),t=Math.tan(Math.toRadians(fov)/2),w=mc.getWindow().getScreenWidth(),h=mc.getWindow().getScreenHeight();return new double[]{(v.x/-v.z/(t*w/h)+1)*w/2,(1-v.y/-v.z/t)*h/2};
    }
    public static void pick(float partial){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return;var camera=mc.gameRenderer.getMainCamera();camera.setup(mc.level,mc.player,!mc.options.getCameraType().isFirstPerson(),mc.options.getCameraType().isMirrored(),partial);
        double width=mc.getWindow().getScreenWidth(),height=mc.getWindow().getScreenHeight();boolean free=com.roblocraft.client.camera.RobloxCamera.INSTANCE.active()&&!com.roblocraft.client.camera.RobloxCamera.INSTANCE.firstPerson()&&!com.roblocraft.client.camera.RobloxCamera.INSTANCE.wantsGrab();double x=free?mc.mouseHandler.xpos():width/2,y=free?mc.mouseHandler.ypos():height/2;double tan=Math.tan(Math.toRadians(((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,partial,true))/2);var direction=new Vector3f((float)((2*x/width-1)*tan*width/height),(float)((1-2*y/height)*tan),-1).rotate(camera.rotation()).normalize();var start=camera.getPosition();var end=start;for(double distance=0;distance<=360+start.distanceTo(mc.player.position());distance+=.5){var point=start.add(new Vec3(direction).scale(distance));if(!mc.level.hasChunkAt(BlockPos.containing(point)))break;end=point;}
        var block=mc.level.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));HitResult result=block;double nearest=start.distanceToSqr(block.getLocation());
        shapeHit=null;shapeFace=null;
        for(var part:mc.level.getEntitiesOfClass(PhysicsPartEntity.class,new AABB(start,end).inflate(1))){
            var hit=F3xGeometry.raycast(part.buildingShape(),new Vector3d(part.getX(),part.getY(),part.getZ()),new Vector3d(part.size()),new Quaterniond(part.rotation()),start,end);
            if(hit.isPresent()&&hit.get().position().distanceToSqr(start)<nearest){
                shapeFace=hit.get();nearest=shapeFace.position().distanceToSqr(start);
                shapeHit=new EntityHitResult(part,shapeFace.position());result=shapeHit;
            }
        }
        mc.hitResult=result;mc.crosshairPickEntity=result instanceof EntityHitResult e?e.getEntity():null;
    }
    private static Vec3 gizmoCenter(AABB b){var f=focus();return f!=null&&(tool==1||mode==1||mode==2)?f.position():tool==2&&mode==2&&!BLOCKS.isEmpty()?Vec3.atCenterOf(new ArrayList<>(BLOCKS).getLast()):b.getCenter();}
    private static Vec3 handle(AABB b,int a,int sign){var d=axis(a);var f=focus();double extent=f!=null&&(tool==1||mode!=0)?f.size().get(a):a==0?b.getXsize():a==1?b.getYsize():b.getZsize();return gizmoCenter(b).add(d.x*sign*(extent/2+.35),d.y*sign*(extent/2+.35),d.z*sign*(extent/2+.35));}
    private static Vec3 arc(AABB b,int a,double theta){double radius=Math.max(b.getXsize(),Math.max(b.getYsize(),b.getZsize()))/2+.35;var u=axis((a+1)%3).mul(Math.cos(theta)*radius);var v=axis((a+2)%3).mul(Math.sin(theta)*radius);return gizmoCenter(b).add(u.x+v.x,u.y+v.y,u.z+v.z);}
    private static Vec3 rotationPoint(AABB box,int a){
        var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera();double w=mc.getWindow().getScreenWidth(),h=mc.getWindow().getScreenHeight();double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,1,true),t=Math.tan(Math.toRadians(fov)/2);var ray=new Vector3f((float)((2*mc.mouseHandler.xpos()/w-1)*t*w/h),(float)((1-2*mc.mouseHandler.ypos()/h)*t),-1).rotate(camera.rotation()).normalize();var n=axis(a);var normal=new Vec3(n.x,n.y,n.z);double denominator=normal.dot(new Vec3(ray));if(Math.abs(denominator)<1e-5)return null;Vec3 center=gizmoCenter(box);double distance=normal.dot(center.subtract(camera.getPosition()))/denominator;return distance<=0?null:camera.getPosition().add(new Vec3(ray).scale(distance)).subtract(center);
    }
    public static boolean mouse(int button,int action){
        if(!active())return false;SHIFT.use();if(button!=GLFW.GLFW_MOUSE_BUTTON_LEFT)return false;
        var mc=Minecraft.getInstance();double x=mc.mouseHandler.xpos(),y=mc.mouseHandler.ypos();
        if(action==GLFW.GLFW_PRESS){
            if(panelClick(x,y))return true;
            down=true;downX=x;downY=y;handleAxis=-1;previewAmount=0;rectangle=shift();downWorld=mc.hitResult==null?mc.player.position():mc.hitResult.getLocation();
            newNormal=new Vec3(0,1,0);
            if(mc.hitResult instanceof BlockHitResult hit)newNormal=Vec3.atLowerCornerOf(hit.getDirection().getNormal());
            else if(mc.hitResult==shapeHit&&shapeFace!=null)newNormal=shapeFace.normal();
            else if(mc.hitResult instanceof EntityHitResult hit&&hit.getEntity() instanceof PhysicsPartEntity p){int face=face(hit);var n=new Vector3f(face==4?1:face==5?-1:0,face==0?1:face==1?-1:0,face==2?1:face==3?-1:0).rotate(p.rotation());newNormal=new Vec3(n);}
            var b=bounds();if(b!=null&&tool<=2&&!rectangle){
                if(tool==2){for(int a=0;a<3;a++)for(int i=0;i<64;i++){var projected=project(arc(b,a,i*Math.PI/32));if(projected!=null&&Math.hypot(projected[0]-x,projected[1]-y)<12)handleAxis=a;}}
                else for(int a=0;a<3;a++)for(int sign:new int[]{-1,1}){var screen=project(handle(b,a,sign));if(screen!=null&&Math.hypot(screen[0]-x,screen[1]-y)<18){handleAxis=a;handleSign=sign;}}
                if(tool==2&&handleAxis>=0)rotateStart=rotationPoint(b,handleAxis);
            }
        }else if(action==GLFW.GLFW_RELEASE&&down){
            down=false;updateDrag();
            if(handleAxis>=0){send(tool==0?"move":tool==1?"resize":"rotate",handleAxis,mode,previewAmount);moved=previewAmount;handleAxis=-1;}
            else if(rectangle&&Math.hypot(x-downX,y-downY)>5)rectangleSelect(Math.min(x,downX),Math.min(y,downY),Math.max(x,downX),Math.max(y,downY));
            else if(tool==8){Vec3 end=mc.hitResult==null?downWorld:mc.hitResult.getLocation();double sx=Math.max(1,Math.abs(end.x-downWorld.x)),sy=Math.max(1,Math.abs(end.y-downWorld.y)),sz=Math.max(1,Math.abs(end.z-downWorld.z));Vec3 point=downWorld.lerp(end,.5).add(newNormal.scale((Math.abs(newNormal.x)*sx+Math.abs(newNormal.y)*sy+Math.abs(newNormal.z)*sz)/2));ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),"new",List.of(),List.of(),0,0,sx,point.x,point.y,point.z,color,newShape,sy,sz));choose(0);}
            else if(!faceClick(mc.hitResult,shift()||control()))select(mc.hitResult,shift()||control(),tool==3);
            rectangle=false;
        }
        return true;
    }
    private static int face(EntityHitResult hit){
        if(hit==shapeHit&&shapeFace!=null)return shapeFace.side();
        var p=(PhysicsPartEntity)hit.getEntity();var point=hit.getLocation().subtract(p.position());
        var local=new Quaterniond(p.rotation()).conjugate().transform(new Vector3d(point.x,point.y,point.z));
        var size=p.size();double x=Math.abs(local.x)/(size.x/2),y=Math.abs(local.y)/(size.y/2),z=Math.abs(local.z)/(size.z/2);
        return y>=x&&y>=z?local.y>=0?0:1:z>=x?local.z>=0?2:3:local.x>=0?4:5;
    }
    private static boolean faceClick(HitResult hit,boolean modifier){
        if(modifier||!(hit instanceof EntityHitResult e)||!(e.getEntity() instanceof PhysicsPartEntity p)||!PARTS.contains(p.getUUID()))return false;
        if(tool!=4&&tool!=10&&tool!=12)return false;
        int face=face(e);selectionOrder.remove(p.getUUID());selectionOrder.add(p.getUUID());PARTS.remove(p.getUUID());PARTS.add(p.getUUID());dropdown=null;
        if(tool==4){surfaceFace=face;edit("surface",0,0,face,surfaceType,color);}
        else if(tool==10)textureFace=face;
        else if(common("Light","Kind",lightKind).equals("SpotLight"))edit("lightface",0,0,face,"",color);
        return true;
    }
    private static void updateDrag(){
        if(handleAxis<0)return;var mc=Minecraft.getInstance();var b=bounds();if(b==null)return;
        if(tool==2){var current=rotationPoint(b,handleAxis);if(current!=null&&rotateStart!=null){var d=axis(handleAxis);double degrees=Math.toDegrees(Math.atan2(rotateStart.cross(current).dot(new Vec3(d.x,d.y,d.z)),rotateStart.dot(current)));previewAmount=F3xMath.snap(degrees,BLOCKS.isEmpty()?angleIncrement:90);}}
        else{var c=project(b.getCenter());var d=axis(handleAxis);var e=project(b.getCenter().add(d.x,d.y,d.z));if(c==null||e==null)return;double px=e[0]-c[0],py=e[1]-c[1],length=px*px+py*py;if(length<1)return;double blocks=((mc.mouseHandler.xpos()-downX)*px+(mc.mouseHandler.ypos()-downY)*py)/length;if(tool==1)blocks*=handleSign;previewAmount=F3xMath.snap(blocks/(BLOCKS.isEmpty()?.36:1),BLOCKS.isEmpty()?increment:1);}
    }
    public static void select(HitResult hit,boolean toggle,boolean paint){
        var mc=Minecraft.getInstance();if(hit==null)return;
        UUID part=null;BlockPos block=null;
        if(hit instanceof EntityHitResult e&&e.getEntity() instanceof PhysicsPartEntity p&&p.avatarPart()<0)part=p.getUUID();
        if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK&&F3xBlocks.selectable(mc.level.getBlockState(b.getBlockPos())))block=b.getBlockPos().immutable();
        if(!toggle){PARTS.clear();BLOCKS.clear();selectionOrder.clear();}
        if(part!=null){selectionOrder.remove(part);if(toggle&&PARTS.contains(part))PARTS.remove(part);else{PARTS.add(part);selectionOrder.add(part);}}
        if(block!=null){selectionOrder.remove(block);if(toggle&&BLOCKS.contains(block))BLOCKS.remove(block);else{BLOCKS.add(block);selectionOrder.add(block);}}
        if(!BLOCKS.isEmpty()&&(tool==0||tool==2&&mode==1))mode=0;
        if(paint&&(!PARTS.isEmpty()||!BLOCKS.isEmpty()))send("paint",0,0,0);
    }
    private static boolean inside(double[] p,double x0,double y0,double x1,double y1){return p!=null&&p[0]>=x0&&p[0]<=x1&&p[1]>=y0&&p[1]<=y1;}
    public static void rectangleSelect(double x0,double y0,double x1,double y1){
        var mc=Minecraft.getInstance();for(var e:mc.level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&p.avatarPart()<0&&inside(project(p.position()),x0,y0,x1,y1)&&PARTS.size()<512)addPart(p.getUUID());
        var eye=mc.gameRenderer.getMainCamera().getPosition();var origin=BlockPos.containing(eye);
        for(var mutable:BlockPos.betweenClosed(origin.offset(-64,-64,-64),origin.offset(64,64,64))){
            if(!mc.level.hasChunkAt(mutable)||!F3xBlocks.selectable(mc.level.getBlockState(mutable)))continue;var pos=mutable.immutable();var center=Vec3.atCenterOf(pos);if(center.distanceToSqr(eye)>64*64||!inside(project(center),x0,y0,x1,y1))continue;
            var hit=mc.level.clip(new net.minecraft.world.level.ClipContext(eye,center,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));if(hit.getBlockPos().equals(pos)&&BLOCKS.size()<32768)addBlock(pos);
        }
    }
    public static void enclosed(){var mc=Minecraft.getInstance();var b=bounds();if(b==null)return;for(var p:mc.level.getEntitiesOfClass(PhysicsPartEntity.class,b))if(p.avatarPart()<0&&b.contains(p.position())&&PARTS.size()<512)addPart(p.getUUID());if(b.getXsize()*b.getYsize()*b.getZsize()>32768){notice("Region limit");return;}for(var mutable:BlockPos.betweenClosed(BlockPos.containing(b.minX,b.minY,b.minZ),BlockPos.containing(b.maxX-1e-6,b.maxY-1e-6,b.maxZ-1e-6))){var pos=mutable.immutable();if(mc.level.hasChunkAt(pos)&&F3xBlocks.selectable(mc.level.getBlockState(pos)))addBlock(pos);}}
    private static void addPart(UUID id){if(PARTS.add(id)){selectionOrder.remove(id);selectionOrder.add(id);}}
    private static void addBlock(BlockPos pos){if(BLOCKS.add(pos)){selectionOrder.remove(pos);selectionOrder.add(pos);}}
    private static String field(int a,double fallback){Double first=null;var mc=Minecraft.getInstance();for(var entity:mc.level.entitiesForRendering())if(entity instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID())){double value=tool==0?p.position().get(a==0?net.minecraft.core.Direction.Axis.X:a==1?net.minecraft.core.Direction.Axis.Y:net.minecraft.core.Direction.Axis.Z)/.36:tool==1?p.size().get(a)/.36:new Quaterniond(p.rotation()).getEulerAnglesYXZ(new Vector3d()).get(a)*180/Math.PI;if(first!=null&&Math.abs(first-value)>.001)return "*";first=value;}double value=first==null?fallback:first;return String.format(Locale.ROOT,"%.2f",Math.abs(value)<.005?0:value);}
    private static int mouseX(){var mc=Minecraft.getInstance();return (int)(mc.mouseHandler.xpos()*UiDraw.width()/mc.getWindow().getScreenWidth());}
    private static int mouseY(){var mc=Minecraft.getInstance();return (int)(mc.mouseHandler.ypos()*UiDraw.height()/mc.getWindow().getScreenHeight());}
    private static void slant(GuiGraphics g,int x,int y,int w,int h,int color){for(int i=0;i<h;i++)UiDraw.fill(g,x+(h-i)/5,y+i,x+w+(h-i)/5,y+i+1,color);}
    private static void button(GuiGraphics g,String text,int x,int y,int w,boolean enabled,boolean selected){slant(g,x,y,w,25,selected?0xff000000:enabled?0xff333333:0xff777777);int size=UiDraw.width(text,14,true)>w-6?12:14;UiDraw.text(g,text,x,y,w,25,size,enabled?0xffffffff:0xffbbbbbb,true,XAlign.CENTER,YAlign.CENTER);}
    private static String materialName(com.roblocraft.physics.Material m){return m.name().replaceAll("([a-z])([A-Z])","$1 $2");}
    private static String materialValue(){com.roblocraft.physics.Material first=null;for(var entity:Minecraft.getInstance().level.entitiesForRendering())if(entity instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID())){if(first!=null&&first!=p.material)return "*";first=p.material;}return first==null?"":materialName(first);}
    private static boolean propertySelected(boolean value){var mc=Minecraft.getInstance();boolean found=false;for(var entity:mc.level.entitiesForRendering())if(entity instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID())){if((tool==6?p.anchored:p.canCollide())!=value)return false;found=true;}return found;}
    private static boolean advanced(){return tool==4||tool>=8;}
    private static int panelY(){int height=tool==5&&materialOpen?345:advanced()?270:310;return Math.max(8,Math.min(Math.max(70,UiDraw.height()/2-70),UiDraw.height()-height-12));}
    private static int dockStep(){return Math.min(35,Math.max(18,(UiDraw.height()-42)/10));}
    private static int dockY(){return Math.max(5,Math.min(Math.max(45,UiDraw.height()/2-175),UiDraw.height()-10*dockStep()-37));}
    private static CompoundTag properties(PhysicsPartEntity part,String group){
        if(part==null)return new CompoundTag();
        return group.startsWith("Effects/")?part.effects().getCompound(group.substring(8)):group.equals("Texture")?part.building().getCompound("Textures").getCompound(""+textureFace):part.building().getCompound(group);
    }
    private static double value(String group,String field,double fallback){var tag=properties(focus(),group);return tag.contains(field)?tag.getDouble(field):fallback;}
    private static String common(String group,String field,String fallback){
        String result=null;
        for(var e:Minecraft.getInstance().level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID())){
            var tag=properties(p,group);var entry=tag.get(field);String next=entry instanceof net.minecraft.nbt.NumericTag n?n.getAsNumber().toString():entry==null?fallback:entry.getAsString();
            if(result!=null&&!result.equals(next))return "*";result=next;
        }
        return result==null?fallback:result;
    }
    private static String number(String group,String field,double fallback){
        String result=common(group,field,Double.toString(fallback));
        if(result.equals("*"))return result;
        try{return String.format(Locale.ROOT,"%.2f",Double.parseDouble(result));}catch(NumberFormatException ignored){return result;}
    }
    private static String friendly(String key){return key.equals("SmoothNoOutlines")?"No outline":key.replaceAll("([a-z])([A-Z])","$1 $2");}
    private static void add(List<Control> controls,String text,int row,Runnable action){controls.add(new Control(text,8,row,232,action));}
    private static void pair(List<Control> controls,String left,String right,int row,Runnable first,Runnable second){controls.add(new Control(left,8,row,110,first));controls.add(new Control(right,127,row,113,second));}
    private static void options(List<Control> controls,String text,int row,List<String> keys,java.util.function.Consumer<String> apply){
        add(controls,text+"  v",row,()->dropdown=new Dropdown(List.copyOf(keys),apply,panelY()+31+row*28));
    }
    private static void numericControl(List<Control> controls,String label,String group,String field,double fallback,int row,String action,int axis){
        add(controls,label+"  "+number(group,field,fallback),row,()->numeric(label,value(group,field,fallback),v->edit(action,axis,0,v,"",color)));
    }
    private static void colorControl(List<Control> controls,String label,String group,String field,int fallback,int row,java.util.function.IntConsumer apply){
        String current=common(group,field,Integer.toString(fallback));String display=current.equals("*")?"*":String.format(Locale.ROOT,"#%06X",(int)value(group,field,fallback)&0xffffff);
        add(controls,label+"  "+display,row,()->Minecraft.getInstance().setScreen(new F3xColorScreen((int)value(group,field,fallback),apply::accept)));
    }
    private static List<String> faceOptions(boolean all){var list=new ArrayList<String>();if(all)list.add("All");list.addAll(List.of("Top","Bottom","Front","Back","Left","Right"));return list;}
    private static int faceIndex(String name){return Arrays.asList(FACES).indexOf(name);}
    private static String surfaceValue(){
        String result=null;
        for(var e:Minecraft.getInstance().level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID()))for(int face=0;face<6;face++)if(surfaceFace<0||face==surfaceFace){
            var surfaces=p.building().getCompound("Surfaces");String key=""+face,next=surfaces.contains(key)?surfaces.getString(key):face==0?"Studs":face==1?"Inlets":"Smooth";
            if(result!=null&&!result.equals(next))return "*";result=next;
        }
        return result==null?surfaceType:result;
    }
    private static List<Control> controls(){
        var list=new ArrayList<Control>();
        if(tool==4){
            options(list,"Face  "+(surfaceFace<0?"All":FACES[surfaceFace]),0,faceOptions(true),v->surfaceFace=faceIndex(v));
            options(list,"Surface  "+friendly(surfaceValue()),1,F3xProperties.SURFACES,v->{surfaceType=v;edit("surface",0,0,surfaceFace,v,color);});
            add(list,"APPLY "+friendly(surfaceType).toUpperCase(),2,()->edit("surface",0,0,surfaceFace,surfaceType,color));
        }else if(tool==8){
            options(list,"Shape  "+friendly(newShape),0,List.copyOf(F3xProperties.SHAPES),v->newShape=v);
        }else if(tool==9){
            options(list,"Kind  "+friendly(common("Mesh","Kind",meshKind)),0,F3xProperties.MESHES,v->{meshKind=v;edit("mesh",0,0,0,v,color);});
            if(meshKind.equals("FileMesh")||common("Mesh","Kind",meshKind).equals("FileMesh"))options(list,"Asset  "+common("Mesh","Asset",meshAsset),1,F3xProperties.FILE_MESHES,v->{meshAsset=v;edit("meshasset",0,0,0,v,color);});
            for(int row=2;row<=3;row++){
                boolean scale=row==2;String prefix=scale?"Scale":"Offset";
                for(int axis=0;axis<3;axis++){int a=axis;String field=prefix+"XYZ".charAt(a);double fallback=scale?1:0;
                    list.add(new Control("XYZ".charAt(a)+" "+number("Mesh",field,fallback),58+axis*61,row,59,()->numeric(prefix+" "+"XYZ".charAt(a)+(scale?"":" (studs)"),value("Mesh",field,fallback),v->edit(scale?"meshscale":"meshoffset",a,0,v,"",color))));
                }
            }
            colorControl(list,"Tint","Mesh","Color",0xffffff,4,v->edit("meshcolor",0,0,0,"",v));
            pair(list,"ADD MESH","REMOVE",5,()->edit("mesh",0,0,0,meshKind,color),()->edit("mesh",0,0,0,"Remove",color));
        }else if(tool==10){
            pair(list,mode==0?"[DECAL]":"DECAL",mode==1?"[TEXTURE]":"TEXTURE",0,()->mode=0,()->mode=1);
            options(list,"Face  "+FACES[textureFace],1,faceOptions(false),v->textureFace=faceIndex(v));
            options(list,"Asset  "+common("Texture","Asset",textureAsset),2,F3xProperties.TEXTURES,v->{textureAsset=v;edit("texture",0,mode,textureFace,v,color);});
            numericControl(list,"Transparency","Texture","Transparency",0,3,"texalpha",textureFace);
            if(mode==1){numericControl(list,"Tile U (studs)","Texture","U",2,4,"texu",textureFace);numericControl(list,"Tile V (studs)","Texture","V",2,5,"texv",textureFace);}
            pair(list,"ADD "+(mode==0?"DECAL":"TEXTURE"),"REMOVE",6,()->edit("texture",0,mode,textureFace,textureAsset.isEmpty()?F3xProperties.TEXTURES.getFirst():textureAsset,color),()->edit("texture",0,2,textureFace,"",color));
        }else if(tool==11){
            pair(list,"CREATE WELDS","REMOVE WELDS",0,()->edit("weld",0,0,1,"",color),()->edit("weld",0,0,0,"",color));
        }else if(tool==12){
            options(list,"Type  "+friendly(common("Light","Kind",lightKind)),0,List.of("PointLight","SpotLight"),v->{lightKind=v;edit("light",0,0,0,v,color);});
            colorControl(list,"Color","Light","Color",0xffffff,1,v->edit("lightcolor",0,0,0,"",v));
            numericControl(list,"Brightness","Light","Brightness",1,2,"brightness",0);
            numericControl(list,"Range (studs)","Light","Range",8,3,"range",0);
            if(lightKind.equals("SpotLight")||common("Light","Kind",lightKind).equals("SpotLight")){
                numericControl(list,"Angle (degrees)","Light","Angle",90,4,"lightangle",0);
                int face=Math.clamp((int)value("Light","Face",2),0,5);
                String faceValue=common("Light","Face",Integer.toString(face));
                options(list,"Face  "+(faceValue.equals("*")?"*":FACES[face]),5,faceOptions(false),v->edit("lightface",0,0,faceIndex(v),"",color));
            }
            pair(list,"ADD LIGHT","REMOVE",6,()->edit("light",0,0,0,lightKind,color),()->edit("light",0,0,0,"Remove",color));
        }else if(tool==13){
            for(int i=0;i<3;i++){int type=i;list.add(new Control((mode==i?"[":"")+EFFECTS[i].toUpperCase()+(mode==i?"]":""),8+i*77,0,75,()->mode=type));}
            String type=EFFECTS[mode],group="Effects/"+type;var defaults=com.roblocraft.fx.EffectProperties.defaults(type);
            pair(list,"ADD / ENABLE","REMOVE",1,()->decorate(0,0,1),()->decorate(0,1,0));
            String enabled=common(group,"Enabled","0");add(list,enabled.equals("*")?"Enabled  *":enabled.equals("1")?"DISABLE":"ENABLE",2,()->decorate(0,0,properties(focus(),group).getBoolean("Enabled")?0:1));
            colorControl(list,mode==2?"Sparkle color":"Color",group,"Color",defaults.getInt("Color"),3,v->decorate(0,2,0,v));
            if(mode<2){
                add(list,"Size  "+number(group,"Size",defaults.getFloat("Size")),4,()->numeric("Size",value(group,"Size",defaults.getFloat("Size")),v->decorate(1,0,v)));
                if(mode==0){add(list,"Heat  "+number(group,"Heat",defaults.getFloat("Heat")),5,()->numeric("Heat",value(group,"Heat",defaults.getFloat("Heat")),v->decorate(1,1,v)));colorControl(list,"Secondary color",group,"SecondaryColor",defaults.getInt("SecondaryColor"),6,v->decorate(1,2,0,v));}
                else{add(list,"Rise velocity  "+number(group,"RiseVelocity",defaults.getFloat("RiseVelocity")),5,()->numeric("Rise velocity",value(group,"RiseVelocity",defaults.getFloat("RiseVelocity")),v->decorate(2,1,v)));add(list,"Opacity  "+number(group,"Opacity",.5),6,()->numeric("Opacity",value(group,"Opacity",.5),v->decorate(2,0,v)));}
            }
        }
        return list;
    }
    private static int dropdownStep(){return Math.min(25,Math.max(18,(UiDraw.height()-20)/((dropdown.options.size()+1)/2)));}
    private static int dropdownY(){int rows=(dropdown.options.size()+1)/2;return Math.max(8,Math.min(dropdown.y+26,UiDraw.height()-rows*dropdownStep()-10));}
    private static void drawControls(GuiGraphics g,int py){
        if(tool==9){UiDraw.text(g,"Scale",8,py+87,48,25,12,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);UiDraw.text(g,"Offset",8,py+115,48,25,12,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);}
        for(var control:controls())button(g,control.text,control.x,py+31+control.row*28,control.width,true,false);
        if(dropdown!=null){int top=dropdownY(),rows=(dropdown.options.size()+1)/2,step=dropdownStep();UiDraw.fill(g,4,top-3,245,top+rows*step+3,0xff151515);
            for(int i=0;i<dropdown.options.size();i++){int x=8+i%2*118,y=top+i/2*step;slant(g,x,y,113,step-1,0xff333333);UiDraw.text(g,friendly(dropdown.options.get(i)),x,y,113,step-1,12,0xffffffff,true,XAlign.CENTER,YAlign.CENTER);}
        }
    }
    private static boolean advancedClick(int mx,int my,int py){
        if(dropdown!=null){var menu=dropdown;int top=dropdownY(),step=dropdownStep(),index=(my-top)/step*2+(mx-8)/118;dropdown=null;
            if(mx>=8&&mx<244&&my>=top&&my<top+((menu.options.size()+1)/2)*step&&index<menu.options.size())menu.apply.accept(menu.options.get(index));
            return true;
        }
        if(!advanced())return false;
        if(mx<2||mx>247||my<py||my>=py+238)return false;
        for(var control:controls()){int top=py+31+control.row*28;if(mx>=control.x&&mx<control.x+control.width&&my>=top&&my<top+25){control.action.run();break;}}
        return true;
    }
    public static void draw(GuiGraphics g){
        UiDraw.begin(g);int h=UiDraw.height(),w=UiDraw.width(),dx=w-82,dy=dockY(),py=panelY(),step=dockStep();
        UiDraw.fill(g,dx,dy,dx+78,dy+10*step+32,0x88777777);
        for(int i=0;i<14;i++){int x=dx+(i%2)*38,y=dy+(i/2)*step;if(i==tool)slant(g,x,y,36,step-1,0xff000000|COLORS[i]);UiDraw.text(g,""+KEYS.charAt(i),x+2,y,12,12,11,available(i)?0xffffffff:0xffbbbbbb,false,XAlign.LEFT,YAlign.TOP);icon(g,TOOLS[i].replace(" ","").toLowerCase(),x+8,y+8,Math.min(24,step-10),available(i));}
        String[] utils={"undo","redo","delete","export","clone"};for(int i=0;i<5;i++){int x=dx+i%2*38,y=dy+7*step+6+i/2*step;boolean enabled=i==0?undo>0:i==1?redo>0:!PARTS.isEmpty()||!BLOCKS.isEmpty();icon(g,utils[i],x+8,y+5,Math.min(24,step-8),enabled);}
        UiDraw.text(g,"F3X",dx+3,dy+10*step+1,72,31,20,0xffffffff,true,XAlign.LEFT,YAlign.CENTER);
        UiDraw.fill(g,2,py,247,py+2,0xff000000|COLORS[tool]);UiDraw.text(g,TOOLS[tool].toUpperCase()+" TOOL",7,py+2,235,25,14,0xffffffff,true,XAlign.LEFT,YAlign.CENTER);
        if(tool<=2){String[] labels=tool==0?new String[]{"GLOBAL","LOCAL","LAST"}:tool==1?new String[]{"NORMAL","BOTH"}:new String[]{"CENTER","LOCAL","LAST"};UiDraw.text(g,tool==0?"Axes":tool==1?"Direction":"Pivot",8,py+31,50,25,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);for(int i=0;i<labels.length;i++)button(g,labels[i],58+i*61,py+31,60,BLOCKS.isEmpty()||i!=1&&tool==2||i==0||tool==1,i==mode);UiDraw.text(g,"Increment",8,py+65,72,25,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);button(g,String.format(Locale.ROOT,"%.2f",tool==2?BLOCKS.isEmpty()?angleIncrement:90:BLOCKS.isEmpty()?increment:1),80,py+65,55,true,false);
            var b=bounds();if(b!=null){for(int i=0;i<3;i++){double v=tool==1?(i==0?b.getXsize():i==1?b.getYsize():b.getZsize())/(BLOCKS.isEmpty()?.36:1):tool==0?(i==0?b.getCenter().x:i==1?b.getCenter().y:b.getCenter().z)/(BLOCKS.isEmpty()?.36:1):focus()==null?0:new Quaterniond(focus().rotation()).getEulerAnglesYXZ(new Vector3d()).get(i)*180/Math.PI;UiDraw.text(g,""+"XYZ".charAt(i),8,py+98+i*32,20,25,14,0xffffffff,true,XAlign.LEFT,YAlign.CENTER);button(g,field(i,v),28,py+98+i*32,105,true,false);button(g,"-",144,py+98+i*32,35,true,false);button(g,"+",185,py+98+i*32,35,true,false);}}
            UiDraw.fill(g,2,py+(b==null?103:204),247,py+(b==null?105:206),0xff000000|COLORS[tool]);UiDraw.text(g,(tool==0?"moved ":tool==1?"resized ":"rotated ")+String.format(Locale.ROOT,"%.2f",tool==0?Math.abs(moved):moved)+(tool==2?" degrees":BLOCKS.isEmpty()?" studs":" blocks"),2,py+(b==null?105:206),245,25,14,0xffffffff,false,XAlign.RIGHT,YAlign.CENTER);
        }else if(tool==3){int[] palette=com.roblocraft.gear.GearServer.BRICK_COLORS;for(int i=0;i<palette.length;i++){int x=8+i%13*18,y=py+31+i/13*18;UiDraw.fill(g,x,y,x+16,y+16,0xff000000|palette[i]);}button(g,"HSV CUSTOM COLOR",8,py+225,222,true,false);
        }else if(tool==5){UiDraw.text(g,"Material",8,py+31,50,25,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);button(g,materialValue()+"  v",75,py+31,165,true,false);var selected=focus();button(g,"Transparency "+String.format(Locale.ROOT,"%.2f",selected==null?0:selected.transparency()),8,py+69,113,true,false);button(g,"Reflectance "+String.format(Locale.ROOT,"%.2f",selected==null?0:selected.reflectance()),127,py+69,113,true,false);if(materialOpen)for(int i=0;i<F3xServer.MATERIALS.size();i++){int x=8+i%2*118,y=py+100+i/2*22;slant(g,x,y,113,21,i==material?0xff000000:0xff333333);UiDraw.text(g,materialName(F3xServer.MATERIALS.get(i)),x+5,y,103,21,12,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);}
        }else if(tool==6||tool==7){UiDraw.text(g,tool==6?"Anchored":"CanCollide",8,py+28,222,25,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);button(g,"TRUE",8,py+58,110,true,propertySelected(true));button(g,"FALSE",127,py+58,110,true,propertySelected(false));
        }else if(advanced())drawControls(g,py);
        int mx=mouseX(),my=mouseY();if(mx>=dx&&mx<dx+76&&my>=dy&&my<dy+7*step){int i=(my-dy)/step*2+(mx-dx)/38;if(i<14){String text=available(i)?TOOLS[i]+" ("+KEYS.charAt(i)+")":"Coming soon";int width=UiDraw.width(text,14,false)+14;UiDraw.fill(g,dx-width-7,my,dx-3,my+24,0xdd111111);UiDraw.text(g,text,dx-width,my,width-4,24,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);}}
        if(mx>=dx&&mx<dx+76&&my>=dy+7*step+6&&my<dy+10*step+6){int i=(my-dy-7*step-6)/step*2+(mx-dx)/38;if(i<5){String text=new String[]{"Undo (Shift+Z)","Redo (Shift+Y)","Delete (Shift+X)","Export (Shift+P)","Clone (Shift+C)"}[i];int width=UiDraw.width(text,14,false)+14;UiDraw.fill(g,dx-width-7,my,dx-3,my+24,0xdd111111);UiDraw.text(g,text,dx-width,my,width-4,24,14,0xffffffff,false,XAlign.LEFT,YAlign.CENTER);}}
        if(rectangle&&down){int x=(int)(downX*w/Minecraft.getInstance().getWindow().getScreenWidth()),y=(int)(downY*h/Minecraft.getInstance().getWindow().getScreenHeight());int loX=Math.min(x,mx),loY=Math.min(y,my),hiX=Math.max(x,mx),hiY=Math.max(y,my);UiDraw.fill(g,loX,loY,hiX,hiY,0x80646464);UiDraw.fill(g,loX,loY,hiX,loY+1,0xff000000);UiDraw.fill(g,loX,hiY-1,hiX,hiY,0xff000000);UiDraw.fill(g,loX,loY,loX+1,hiY,0xff000000);UiDraw.fill(g,hiX-1,loY,hiX,hiY,0xff000000);}
        if(System.currentTimeMillis()<notificationUntil){int nw=UiDraw.width(notification,16,false)+32;UiDraw.fill(g,w/2-nw/2,75,w/2+nw/2,118,0xee222222);UiDraw.text(g,notification,w/2-nw/2,75,nw,43,16,0xffffffff,false,XAlign.CENTER,YAlign.CENTER);}UiDraw.end(g);
    }
    private static void icon(GuiGraphics g,String name,int x,int y,int size,boolean enabled){g.flush();com.mojang.blaze3d.systems.RenderSystem.enableBlend();com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1,1,1,enabled?1:.35f);g.blit(ResourceLocation.fromNamespaceAndPath("roblocraft","textures/f3x/"+name+".png"),x,y,size,size,0,0,64,64,64,64);com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1,1,1,1);com.mojang.blaze3d.systems.RenderSystem.disableBlend();}
    private static boolean panelClick(double x,double y){
        int mx=mouseX(),my=mouseY(),w=UiDraw.width(),dx=w-82,dy=dockY(),py=panelY(),step=dockStep();
        if(dropdown!=null)return advancedClick(mx,my,py);
        if(mx>=dx&&mx<dx+78&&my>=dy&&my<dy+10*step+32){int i=(my-dy)/step*2+(mx-dx)/38;if(my<dy+7*step){if(i<14)choose(i);}else if(my>=dy+7*step+6){int u=(my-dy-7*step-6)/step*2+(mx-dx)/38;if(u>=0&&u<5){if(u==3)notice("Export isn't available in Minecraft");else send(new String[]{"undo","redo","delete","export","clone"}[u],0,0,0);}}return true;}
        if(advanced())return advancedClick(mx,my,py);
        if(mx<2||mx>247||my<py||my>py+(tool==5&&materialOpen?345:310))return false;
        if(tool<=2){if(my>=py+31&&my<py+56&&mx>=58){int m=(mx-58)/61;if(m<(tool==1?2:3)&&(BLOCKS.isEmpty()||m==0||tool==1||tool==2&&m==2))mode=m;}
            else if(my>=py+65&&my<py+90&&mx>=80&&BLOCKS.isEmpty()){numeric("Increment",tool==2?angleIncrement:increment,v->{if(v>0){if(tool==2)angleIncrement=v;else increment=v;}});}
            else if(my>=py+98&&my<py+194){int a=(my-py-98)/32;if(a<3){if(mx>=144){handleSign=1;send(tool==0?"move":tool==1?"resize":"rotate",a,mode,(mx<185?-1:1)*(BLOCKS.isEmpty()?(tool==2?angleIncrement:increment):tool==2?90:1));}else if(mx>=28&&BLOCKS.isEmpty()){var f=focus();if(f!=null){Vector3d v=tool==0?new Vector3d(f.getX()/.36,f.getY()/.36,f.getZ()/.36):tool==1?new Vector3d(f.size()).div(.36):new Quaterniond(f.rotation()).getEulerAnglesYXZ(new Vector3d()).mul(180/Math.PI);numeric(""+"XYZ".charAt(a),v.get(a),value->{v.setComponent(a,value);var mc=Minecraft.getInstance();ClientPlayNetworking.send(new F3xPayload(mc.level.dimension().location().toString(),tool==0?"position":tool==1?"size":"rotation",List.copyOf(PARTS),List.of(),a,mode,0,v.x,v.y,v.z,color,"Plastic"));});}}}}
        }else if(tool==3){if(my>=py+225){Minecraft.getInstance().setScreen(new F3xColorScreen(color));}else{int i=(my-py-31)/18*13+(mx-8)/18;int[] colors=com.roblocraft.gear.GearServer.BRICK_COLORS;if(i>=0&&i<colors.length){color=colors[i];send("paint",0,0,0);}}}
        else if(tool==5){if(my>=py+31&&my<py+56){materialOpen=!materialOpen;}else if(my>=py+69&&my<py+94){String field=mx<127?"transparency":"reflectance";var f=focus();numeric(field,f==null?0:field.equals("transparency")?f.transparency():f.reflectance(),v->send(field,0,0,v));}else if(materialOpen&&my>=py+100){int i=(my-py-100)/22*2+(mx-8)/118;if(i>=0&&i<F3xServer.MATERIALS.size()){material=i;materialOpen=false;send("material",0,0,0);}}}
        else if((tool==6||tool==7)&&my>=py+58&&my<py+83)send(tool==6?"anchor":"collision",0,0,mx<127?1:0);
        return true;
    }
    private static void world(WorldRenderContext c){
        if(!active()||c.matrixStack()==null||c.consumers()==null)return;var mc=Minecraft.getInstance();var stack=c.matrixStack();var camera=c.camera().getPosition();var lines=c.consumers().getBuffer(RenderType.lines());
        if(down&&tool==8&&downWorld!=null){var end=mc.hitResult==null?downWorld:mc.hitResult.getLocation();double sx=Math.max(1,Math.abs(end.x-downWorld.x)),sy=Math.max(1,Math.abs(end.y-downWorld.y)),sz=Math.max(1,Math.abs(end.z-downWorld.z));var point=downWorld.lerp(end,.5).add(newNormal.scale((Math.abs(newNormal.x)*sx+Math.abs(newNormal.y)*sy+Math.abs(newNormal.z)*sz)/2));LevelRenderer.renderLineBox(stack,lines,new AABB(point.x-sx/2,point.y-sy/2,point.z-sz/2,point.x+sx/2,point.y+sy/2,point.z+sz/2).move(-camera.x,-camera.y,-camera.z),1,1,0,.7f);}
        for(var e:mc.level.entitiesForRendering())if(e instanceof PhysicsPartEntity p&&PARTS.contains(p.getUUID())){stack.pushPose();var center=p.position().subtract(camera);stack.translate(center.x,center.y,center.z);stack.mulPose(p.rotation());var s=p.size();boolean orange=tool==11&&PARTS.size()>1&&p==focus();LevelRenderer.renderLineBox(stack,lines,-s.x/2,-s.y/2,-s.z/2,s.x/2,s.y/2,s.z/2,orange?1:4/255f,175/255f,orange?0:236/255f,.5f);stack.popPose();}
        for(var pos:BLOCKS)LevelRenderer.renderLineBox(stack,lines,new AABB(pos).move(-camera.x,-camera.y,-camera.z),4/255f,175/255f,236/255f,.5f);
        AABB hover=null;boolean valid=true;if(mc.hitResult instanceof EntityHitResult e&&e.getEntity() instanceof PhysicsPartEntity p){valid=p.avatarPart()<0;stack.pushPose();var center=p.position().subtract(camera);stack.translate(center.x,center.y,center.z);stack.mulPose(p.rotation());var s=p.size();LevelRenderer.renderLineBox(stack,lines,-s.x/2,-s.y/2,-s.z/2,s.x/2,s.y/2,s.z/2,1,valid?1:0,valid?1:0,.5f);stack.popPose();}else if(mc.hitResult instanceof BlockHitResult b&&b.getType()==HitResult.Type.BLOCK){hover=new AABB(b.getBlockPos());valid=F3xBlocks.selectable(mc.level.getBlockState(b.getBlockPos()));}if(hover!=null)LevelRenderer.renderLineBox(stack,lines,hover.move(-camera.x,-camera.y,-camera.z),1,valid?1:0,valid?1:0,.5f);
        var b=bounds();if(b==null||tool>2)return;int[] colors={0xff4444,0x44ff44,0x4488ff};
        if(tool<2)for(int a=0;a<3;a++)for(int sign:new int[]{-1,1}){var center=handle(b,a,sign).subtract(camera);var direction=axis(a).mul(sign);var tangent=new Vector3d(direction).cross(Math.abs(direction.y)<.9?new Vector3d(0,1,0):new Vector3d(0,0,1)).normalize();var other=new Vector3d(direction).cross(tangent).normalize();var stem=center.add(-direction.x*.25,-direction.y*.25,-direction.z*.25);var tip=center.add(direction.x*.17,direction.y*.17,direction.z*.17);line(stack,lines,stem,tip,COLORS[tool]);for(int i=0;i<4;i++){double t=i*Math.PI/2;var ring=center.add(tangent.x*Math.cos(t)*.13+other.x*Math.sin(t)*.13,tangent.y*Math.cos(t)*.13+other.y*Math.sin(t)*.13,tangent.z*Math.cos(t)*.13+other.z*Math.sin(t)*.13);line(stack,lines,ring,tip,COLORS[tool]);}}
        else for(int a=0;a<3;a++)for(int i=0;i<96;i++)line(stack,lines,arc(b,a,i*Math.PI/48).subtract(camera),arc(b,a,(i+1)*Math.PI/48).subtract(camera),colors[a]);
        if(down&&handleAxis>=0){
            var f=focus();var rotation=f==null?new Quaterniond():new Quaterniond(f.rotation());var turn=new Quaterniond().rotationAxis(Math.toRadians(previewAmount),axis(handleAxis).x,axis(handleAxis).y,axis(handleAxis).z);
            for(var entity:mc.level.entitiesForRendering())if(entity instanceof PhysicsPartEntity part&&PARTS.contains(part.getUUID())){
                var position=new Vector3d(part.position().x,part.position().y,part.position().z);var size=new Vector3d(part.size());var q=new Quaterniond(part.rotation());
                if(tool==0)position.add(F3xMath.direction(handleAxis,F3xMath.Axes.values()[mode],q,rotation).mul(previewAmount*(BLOCKS.isEmpty()?.36:1)));
                if(tool==1){var resized=F3xMath.resize(new Vector3d(size).div(.36),new Vector3d(position).div(.36),q,handleAxis,handleSign,previewAmount*(BLOCKS.isEmpty()?1:1/.36),mode==1);size.set(resized.size()).mul(.36);position.set(resized.center()).mul(.36);}
                if(tool==2){if(mode==1)q.mul(new Quaterniond().rotationAxis(Math.toRadians(previewAmount),handleAxis==0?1:0,handleAxis==1?1:0,handleAxis==2?1:0));else{var center=gizmoCenter(b);position=F3xMath.orbit(position,new Vector3d(center.x,center.y,center.z),turn);q.premul(turn);}}
                stack.pushPose();stack.translate(position.x-camera.x,position.y-camera.y,position.z-camera.z);stack.mulPose(new Quaternionf(q));LevelRenderer.renderLineBox(stack,lines,-size.x/2,-size.y/2,-size.z/2,size.x/2,size.y/2,size.z/2,1,1,0,.7f);stack.popPose();
            }
            if(!BLOCKS.isEmpty()){AABB region=null;for(var pos:BLOCKS)region=region==null?new AABB(pos):region.minmax(new AABB(pos));AABB preview=region;if(tool==0){var d=axis(handleAxis).mul(previewAmount);preview=region.move(d.x,d.y,d.z);}else if(tool==1){double amount=previewAmount*(mode==1?1:.5);var d=axis(handleAxis);preview=region.inflate(Math.abs(d.x)*amount,Math.abs(d.y)*amount,Math.abs(d.z)*amount);if(mode==0)preview=preview.move(d.x*amount*handleSign,d.y*amount*handleSign,d.z*amount*handleSign);}if(tool==2){var center=mode==2?Vec3.atCenterOf(new ArrayList<>(BLOCKS).getLast()):b.getCenter();for(var pos:BLOCKS){var point=F3xMath.orbit(new Vector3d(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5),new Vector3d(center.x,center.y,center.z),turn);LevelRenderer.renderLineBox(stack,lines,new AABB(point.x-.5,point.y-.5,point.z-.5,point.x+.5,point.y+.5,point.z+.5).move(-camera.x,-camera.y,-camera.z),1,1,0,.7f);}}else LevelRenderer.renderLineBox(stack,lines,preview.move(-camera.x,-camera.y,-camera.z),1,1,0,.7f);}
        }
    }

    private static void line(com.mojang.blaze3d.vertex.PoseStack stack,com.mojang.blaze3d.vertex.VertexConsumer lines,Vec3 a,Vec3 b,int color){Vec3 normal=b.subtract(a).normalize();for(var p:new Vec3[]{a,b})lines.addVertex(stack.last(),(float)p.x,(float)p.y,(float)p.z).setColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,1).setNormal(stack.last(),(float)normal.x,(float)normal.y,(float)normal.z);}
}
