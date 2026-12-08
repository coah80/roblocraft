package com.roblocraft.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.gear.GearClientState;
import com.roblocraft.client.gear.GearClient;
import com.roblocraft.gear.GearItem;
import com.roblocraft.gear.GearKind;
import com.roblocraft.Roblocraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.*;
import org.lwjgl.system.MemoryStack;
import java.nio.*;
import java.util.*;

public final class RobloxCursors {
    private record Cursor(long handle,int width,int height,int hx,int hy){}
    private static final Map<String,Cursor> CURSORS=new HashMap<>();
    private static String current="";
    private static final Map<String,int[]> BASE=new HashMap<>();
    private static ResourceLocation custom(String name){return name.startsWith("asset:")?com.roblocraft.client.LuauFxClient.texture(name.substring(6)):name.startsWith("modern:")?com.roblocraft.client.ui.modern.ModernAssets.texture("Cursors/KeyboardMouse/"+name.substring(7)):null;}
    private static String modern(String name){if(!UiStyle.modern()||!(name.equals("ArrowCursor")||name.equals("ArrowFarCursor")))return name;return com.roblocraft.client.ui.modern.ModernAssets.cursorFile(name)!=null?"modern:"+name:name;}
    private static String toolCursor(){var mc=Minecraft.getInstance();var tool=com.roblocraft.luau.client.ToolClient.tool();if(tool==null)return null;var camera=com.roblocraft.client.camera.RobloxCamera.INSTANCE;if(CoreGui.overHud(CoreGui.uiX(camera.cursorX()),CoreGui.uiY(camera.cursorY())))return "ArrowCursor";String icon=com.roblocraft.roblox.ContentPaths.normalize(com.roblocraft.luau.client.ToolClient.icon());for(String known:new String[]{"ArrowCursor","ArrowFarCursor","GunCursor","GunWaitCursor","DragCursor","CloneCursor","CloneOverCursor","HammerCursor","HammerOverCursor","GrabRotateCursor"})if(icon.equalsIgnoreCase("rbxasset://textures/"+known+".png"))return known;if(!icon.isEmpty()&&com.roblocraft.client.LuauFxClient.texture(icon)!=null)return "asset:"+icon;return tool.enabled?"GunCursor":"GunWaitCursor";}
    public static boolean debugCapture;
    private static boolean cachedHover;
    private static double cachedX=Double.NaN,cachedY=Double.NaN;
    private static Object cachedScreen;
    private static int cachedGuiRev=-1;
    private static long cachedAt;
    private static boolean hoverButtonCached(Minecraft mc){
        var camera=com.roblocraft.client.camera.RobloxCamera.INSTANCE;
        double mx=camera.cursorX(),my=camera.cursorY();
        var env=com.roblocraft.luau.client.ClientHost.env();
        int rev=env==null?-1:env.guiRevision;
        long now=System.nanoTime();
        if(mx==cachedX&&my==cachedY&&mc.screen==cachedScreen&&rev==cachedGuiRev&&now-cachedAt<100_000_000L)return cachedHover;
        cachedX=mx;cachedY=my;cachedScreen=mc.screen;cachedGuiRev=rev;cachedAt=now;
        boolean hover=false;
        try{hover=GuiInput.hoverButton();}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui hover check failed",ex);}
        return cachedHover=hover;
    }
    public static String kind(){var mc=Minecraft.getInstance();if(com.roblocraft.client.F3xClient.active())return com.roblocraft.client.F3xClient.dragging()?"DragCursor":"ArrowCursor";if(mc.screen!=null)return mc.screen instanceof RobloxScreen?"ArrowCursor":"standard";if(hoverButtonCached(mc))return "ArrowCursor";var env=com.roblocraft.luau.client.ClientHost.env();String interact=env==null?null:env.interactions.cursor();if(interact!=null){interact=com.roblocraft.roblox.ContentPaths.normalize(interact);if(interact.isEmpty())return "GrabCursor";for(String known:new String[]{"ArrowCursor","DragCursor","GrabCursor","GrabRotateCursor"})if(interact.equalsIgnoreCase("rbxasset://textures/"+known+".png"))return known;if(com.roblocraft.client.LuauFxClient.texture(interact)!=null)return "asset:"+interact;return "GrabCursor";}String tool=toolCursor();if(tool!=null)return tool;var k=mc.player!=null&&mc.player.getMainHandItem().getItem() instanceof GearItem item&&item.kind==GearKind.MOVE?GearClient.moveCursor():GearClientState.cursorKind();if(k==GearClientState.CursorKind.ARROW){if(com.roblocraft.client.camera.RobloxCamera.INSTANCE.shiftLocked())return "MouseLockedCursor";var camera=com.roblocraft.client.camera.RobloxCamera.INSTANCE;return CoreGui.overHud(CoreGui.uiX(camera.cursorX()),CoreGui.uiY(camera.cursorY()))?"ArrowCursor":"ArrowFarCursor";}return switch(k){case ARROW_READY->"ArrowCursor";case ARROW_FAR->"ArrowFarCursor";case GUN->"GunCursor";case GUN_WAIT->"GunWaitCursor";case DRAG->"DragCursor";case GRAB_ROTATE->"GrabRotateCursor";case CLONE->"CloneCursor";case CLONE_OVER->"CloneOverCursor";case HAMMER->"HammerCursor";case HAMMER_OVER->"HammerOverCursor";default->"ArrowCursor";};}
    public static void update(){var mc=Minecraft.getInstance();String name=CoreGui.active()&&mc.level!=null?modern(kind()):"standard";var window=mc.getWindow();double s=factor(),k=s*window.getScreenWidth()/Math.max(1.0,window.getWidth());String key=name.equals("standard")?name:name+"@"+Math.round(k*1000);if(key.equals(current))return;Cursor cursor=name.equals("standard")?null:CURSORS.computeIfAbsent(key,x->create(name,k,s));if(cursor!=null||name.equals("standard"))current=key;GLFW.glfwSetCursor(window.getWindow(),cursor==null?0:cursor.handle);}
    private static int fit(double value){return Math.clamp(Math.round(value),8,256);}
    public static double factor(){var window=Minecraft.getInstance().getWindow();return OsCursorSize.factor(window.getWindow(),window.getScreenWidth(),window.getWidth());}
    private static Cursor create(String name,double k,double s){
        if(name.startsWith("modern:")){
            var file=com.roblocraft.client.ui.modern.ModernAssets.cursorFile(name.substring(7));
            if(file==null)return null;
            try(var input=java.nio.file.Files.newInputStream(file);var image=NativeImage.read(input);var stack=MemoryStack.stackPush()){
                int w=image.getWidth(),h=image.getHeight(),dw=fit(w*k),dh=fit(h*k);BASE.put(name,new int[]{w,h});
                ByteBuffer pixels=org.lwjgl.system.MemoryUtil.memAlloc(dw*dh*4);
                try{for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){int c=sample(image,w,h,x,y,(double)w/dw,(double)h/dh);pixels.put((byte)c).put((byte)(c>>8)).put((byte)(c>>16)).put((byte)(c>>24));}pixels.flip();return new Cursor(GLFW.glfwCreateCursor(GLFWImage.malloc(stack).width(dw).height(dh).pixels(pixels),dw/2,dh/2),w,h,w/2,h/2);}finally{org.lwjgl.system.MemoryUtil.memFree(pixels);}
            }catch(Exception e){Roblocraft.LOGGER.warn("Could not create cursor {}",name,e);return null;}
        }
        if(name.startsWith("asset:")){
            var texture=custom(name);var raw=texture==null?null:Minecraft.getInstance().getTextureManager().getTexture(texture);
            if(raw instanceof net.minecraft.client.renderer.texture.DynamicTexture dynamic&&dynamic.getPixels()!=null){
                NativeImage image=dynamic.getPixels();int w=image.getWidth(),h=image.getHeight(),dw=fit(w*k),dh=fit(h*k);BASE.put(name,new int[]{w,h});
                ByteBuffer pixels=org.lwjgl.system.MemoryUtil.memAlloc(dw*dh*4);
                try(var stack=MemoryStack.stackPush()){
                    for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){int c=sample(image,w,h,x,y,(double)w/dw,(double)h/dh);pixels.put((byte)c).put((byte)(c>>8)).put((byte)(c>>16)).put((byte)(c>>24));}
                    pixels.flip();return new Cursor(GLFW.glfwCreateCursor(GLFWImage.malloc(stack).width(dw).height(dh).pixels(pixels),dw/2,dh/2),w,h,w/2,h/2);
                }finally{org.lwjgl.system.MemoryUtil.memFree(pixels);}
            }
            return null;
        }
        try(var input=Minecraft.getInstance().getResourceManager().open(id(name));var image=NativeImage.read(input);var stack=MemoryStack.stackPush()){
            int w=image.getWidth(),h=image.getHeight(),dw=fit(w*k),dh=fit(h*k);
            BASE.put(name,new int[]{w,h});
            Roblocraft.LOGGER.info("[Cursor] {} {}x{} -> {}x{} ({}, factor {}, window/framebuffer {}x{} / {}x{})",name,w,h,dw,dh,OsCursorSize.describe(),Math.round(s*1000)/1000.0,Minecraft.getInstance().getWindow().getScreenWidth(),Minecraft.getInstance().getWindow().getScreenHeight(),Minecraft.getInstance().getWindow().getWidth(),Minecraft.getInstance().getWindow().getHeight());
            ByteBuffer pixels=org.lwjgl.system.MemoryUtil.memAlloc(dw*dh*4);try{
                for(int y=0;y<dh;y++)for(int x=0;x<dw;x++){int c=sample(image,w,h,x,y,(double)w/dw,(double)h/dh);pixels.put((byte)c).put((byte)(c>>8)).put((byte)(c>>16)).put((byte)(c>>24));}
                pixels.flip();
                var glfw=GLFWImage.malloc(stack).width(dw).height(dh).pixels(pixels);long handle=GLFW.glfwCreateCursor(glfw,dw/2,dh/2);return new Cursor(handle,w,h,w/2,h/2);}finally{org.lwjgl.system.MemoryUtil.memFree(pixels);}
        }catch(Exception e){Roblocraft.LOGGER.warn("Could not create cursor {}",name,e);return new Cursor(0,64,64,32,32);}
    }
    private static int sample(NativeImage image,int w,int h,int dx,int dy,double stepX,double stepY){
        if(stepX==1&&stepY==1)return image.getPixelRGBA(dx,dy);
        double x0=dx*stepX,x1=(dx+1)*stepX,y0=dy*stepY,y1=(dy+1)*stepY;
        if(stepX<1||stepY<1){double cx=(x0+x1)/2-.5,cy=(y0+y1)/2-.5;int ix=(int)Math.floor(cx),iy=(int)Math.floor(cy);double fx=cx-ix,fy=cy-iy;double a=0,r=0,g=0,b=0;
            for(int j=0;j<2;j++)for(int i=0;i<2;i++){double wt=(i==0?1-fx:fx)*(j==0?1-fy:fy);int c=image.getPixelRGBA(Math.clamp(ix+i,0,w-1),Math.clamp(iy+j,0,h-1));double pa=(c>>>24)/255.0*wt;a+=pa;r+=(c&255)*pa;g+=((c>>8)&255)*pa;b+=((c>>16)&255)*pa;}
            return pack(a,r,g,b);}
        double a=0,r=0,g=0,b=0,total=0;
        for(int y=(int)Math.floor(y0);y<Math.min(h,(int)Math.ceil(y1));y++)for(int x=(int)Math.floor(x0);x<Math.min(w,(int)Math.ceil(x1));x++){
            double wt=(Math.min(x+1,x1)-Math.max(x,x0))*(Math.min(y+1,y1)-Math.max(y,y0));if(wt<=0)continue;int c=image.getPixelRGBA(x,y);double pa=(c>>>24)/255.0*wt;a+=pa;r+=(c&255)*pa;g+=((c>>8)&255)*pa;b+=((c>>16)&255)*pa;total+=wt;}
        return total<=0?0:pack(a/total,r/total,g/total,b/total);
    }
    private static int pack(double a,double r,double g,double b){if(a<=1e-6)return 0;return (Math.clamp((int)Math.round(a*255),0,255)<<24)|(Math.clamp((int)Math.round(b/a),0,255)<<16)|(Math.clamp((int)Math.round(g/a),0,255)<<8)|Math.clamp((int)Math.round(r/a),0,255);}
    private static ResourceLocation id(String name){if(name.startsWith("asset:")||name.startsWith("modern:"))return custom(name);return ResourceLocation.fromNamespaceAndPath("roblocraft","textures/cursors/"+name.toLowerCase()+".png");}
    public static void draw(GuiGraphics g){var mc=Minecraft.getInstance();if(!CoreGui.active()||mc.options.hideGui||(!mc.mouseHandler.isMouseGrabbed()&&!debugCapture)||mc.screen!=null)return;String name=modern(kind());if(name.equals("standard"))return;if(name.startsWith("modern:")&&custom(name)==null)return;int[] size=BASE.getOrDefault(name,new int[]{64,64});var camera=com.roblocraft.client.camera.RobloxCamera.INSTANCE;int x=(int)(camera.cursorX()*mc.getWindow().getWidth()/mc.getWindow().getScreenWidth()/UiConfig.scale()),y=(int)(camera.cursorY()*mc.getWindow().getHeight()/mc.getWindow().getScreenHeight()/UiConfig.scale());float drawn=(float)(factor()/UiConfig.scale());RenderSystem.enableBlend();g.flush();RenderSystem.disableDepthTest();g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(drawn,drawn,1);g.blit(id(name),-size[0]/2,-size[1]/2,size[0],size[1],0,0,size[0],size[1],size[0],size[1]);g.pose().popPose();RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
    public static void close(){for(var c:CURSORS.values())if(c.handle!=0)GLFW.glfwDestroyCursor(c.handle);CURSORS.clear();current="";}
}
