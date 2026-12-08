package com.roblocraft.client.ui.modern;

import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.ui.*;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class ModernBubbleChat {
    private ModernBubbleChat(){}
    public static int BACKGROUND=0xFAFAFA,TEXT=0x393B3D,TEXT_SIZE=16,MAX_BUBBLES=3;
    public static final int PADDING=8,RADIUS=12,SPACING=6,CARET_W=9,CARET_H=6,CARET_PAD=8,TEXT_MAX_W=300;
    public static double DURATION=15,MAX_DISTANCE=100,MINIMIZE_DISTANCE=40;
    public static final double BACKGROUND_ALPHA=.9,DISTANT_W=32,DISTANT_H=16;
    private static final class Bubble{final String text;final long born;long fade;List<net.minecraft.util.FormattedCharSequence> lines;int width,height;float top=Float.NaN;Bubble(String text){this.text=text;born=System.nanoTime();}}
    private static final Map<UUID,List<Bubble>> BUBBLES=new HashMap<>();
    private record Sight(long at,boolean hidden){}
    private static final Map<UUID,Sight> OCCLUSION=new HashMap<>();
    static void refresh(){
        var view=com.roblocraft.luau.client.ClientHost.chatView();
        if(view==null||!view.modern){BACKGROUND=0xFAFAFA;TEXT=0x393B3D;TEXT_SIZE=16;MAX_BUBBLES=3;DURATION=15;MAX_DISTANCE=100;MINIMIZE_DISTANCE=40;return;}
        BACKGROUND=view.bubbleBg;TEXT=view.bubbleTextColor;TEXT_SIZE=Math.clamp(view.bubbleText,8,48);MAX_BUBBLES=view.maxBubbles;
        DURATION=view.bubbleSeconds;MAX_DISTANCE=view.maxDistance;MINIMIZE_DISTANCE=view.minimizeDistance;
    }
    public static void add(UUID id,String text){
        refresh();var view=com.roblocraft.luau.client.ClientHost.chatView();if(view!=null&&view.modern&&!view.bubbles)return;
        if(text.startsWith("/"))return;if(text.length()>200)text=text.substring(0,200);
        var list=BUBBLES.computeIfAbsent(id,k->new ArrayList<>());list.add(new Bubble(text));
        while(list.size()>MAX_BUBBLES)list.removeFirst();
    }
    public static void clear(){BUBBLES.clear();OCCLUSION.clear();}
    private static void layout(Bubble b){
        if(b.lines!=null)return;var measured=ModernDraw.wrap(b.text,TEXT_SIZE,ModernDraw.CHAT,TEXT_MAX_W);
        int widest=0;for(var l:measured)widest=Math.max(widest,ModernDraw.width(l));b.width=widest+PADDING*4;b.height=Math.max(1,measured.size())*TEXT_SIZE+PADDING*2;
        b.lines=ModernDraw.wrap(b.text,TEXT_SIZE,ModernDraw.CHAT,b.width-PADDING*2);
    }
    private static float modelTop(net.minecraft.client.player.AbstractClientPlayer avatar,float partial){
        if(!com.roblocraft.RobloxServer.visual(avatar))return avatar.getBbHeight()/R6Rig.STUD;
        var definition=com.roblocraft.client.avatar.AvatarClient.definition(avatar);
        var pose=definition.isR15()?com.roblocraft.client.avatar.AvatarClient.poses15(avatar,partial):com.roblocraft.client.avatar.AvatarClient.poses(avatar,partial);
        var root=com.roblocraft.client.avatar.VanillaAvatarPose.root(avatar,partial);float top=-Float.MAX_VALUE;var corner=new org.joml.Vector3f();var identity=new org.joml.Matrix4f();
        for(var part:definition.parts()){
            if(part.index()>=pose.length||com.roblocraft.client.roblox.AvatarResources.skinned(part.mesh()))continue;
            float[] box=com.roblocraft.client.roblox.AvatarResources.meshBounds(part.mesh(),identity,-Float.MAX_VALUE);if(box==null)continue;
            var world=new org.joml.Matrix4f(root).mul(pose[part.index()]).mul(part.local());
            for(int c=0;c<8;c++){world.transformPosition(box[(c&1)*3],box[1+(c>>1&1)*3],box[2+(c>>2&1)*3],corner);top=Math.max(top,corner.y);}
        }
        return top==-Float.MAX_VALUE?avatar.getBbHeight()/R6Rig.STUD:top;
    }
    private static boolean occluded(UUID id,Vec3 centre,long now){
        var cached=OCCLUSION.get(id);if(cached!=null&&now-cached.at()<50_000_000L)return cached.hidden();
        var mc=Minecraft.getInstance();Vec3 camera=WorldProjection.camera();
        var hit=mc.level.clip(new ClipContext(camera,centre,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,mc.player));
        boolean hidden=hit.getType()!=HitResult.Type.MISS&&hit.getLocation().distanceTo(camera)<.98*camera.distanceTo(centre);
        OCCLUSION.put(id,new Sight(now,hidden));return hidden;
    }
    private static double pop(long born,long now){double t=(now-born)/1e9/.25;return t>=1?1:1-Math.pow(1-Math.clamp(t,0,1),3);}
    public static void render(GuiGraphics g){
        refresh();var view=com.roblocraft.luau.client.ClientHost.chatView();if(view!=null&&view.modern&&!view.bubbles)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.options.hideGui||mc.screen instanceof ModernMenu||!CoreGui.active()||!UiStyle.modern())return;
        long now=System.nanoTime();float partial=WorldProjection.partial();
        for(var entry:BUBBLES.entrySet()){
            var list=entry.getValue();
            list.removeIf(b->(now-b.born)/1e9>=DURATION+.3);
            if(list.isEmpty())continue;
            var player=mc.level.getPlayerByUUID(entry.getKey());if(!(player instanceof net.minecraft.client.player.AbstractClientPlayer avatar)||player.isInvisibleTo(mc.player))continue;
            var newest=list.getLast();if(Float.isNaN(newest.top))newest.top=modelTop(avatar,partial);
            Vec3 centre=avatar.getPosition(partial).add(0,newest.top*R6Rig.STUD,0);double distance=WorldProjection.camera().distanceTo(centre)/R6Rig.STUD;
            if(distance>=MAX_DISTANCE)continue;
            var p=WorldProjection.project(centre);
            if(p==null||occluded(entry.getKey(),centre,now))continue;
            if(distance<MINIMIZE_DISTANCE)near(g,list,p,now);else distant(g,list,p,now);
        }
        BUBBLES.values().removeIf(List::isEmpty);OCCLUSION.keySet().retainAll(BUBBLES.keySet());
    }
    private static float alphaOf(Bubble b,long now){double age=(now-b.born)/1e9;double in=pop(b.born,now);double out=age>DURATION?Math.clamp(1-(age-DURATION)/.3,0,1):1;return (float)(in*out);}
    private static void near(GuiGraphics g,List<Bubble> list,WorldProjection.Point p,long now){
        float ax=p.x(),bottom=p.y()-CARET_PAD;
        for(int i=list.size()-1;i>=0;i--){
            var b=list.get(i);layout(b);float a=alphaOf(b,now);double scale=.9+.1*pop(b.born,now);
            int w=(int)Math.round(b.width*scale),h=(int)Math.round(b.height*scale),top=Math.round(bottom)-h;float x=ModernDraw.snap(ax-w/2f);
            ModernDraw.roundRect(g,x,top,w,h,RADIUS,ModernDraw.alpha(BACKGROUND,BACKGROUND_ALPHA*a));
            if(i==list.size()-1)caret(g,ax,bottom-1,ModernDraw.alpha(BACKGROUND,BACKGROUND_ALPHA*a));
            int ty=top+PADDING+ModernDraw.chatDrop(TEXT_SIZE);int color=ModernDraw.alpha(TEXT,.9*a);
            for(var line:b.lines){ModernDraw.label(g,line,x+PADDING,ty,w-PADDING*2,TEXT_SIZE,TEXT_SIZE,color,XAlign.CENTER,YAlign.TOP);ty+=TEXT_SIZE;}
            bottom=top-SPACING;
        }
    }
    private static void distant(GuiGraphics g,List<Bubble> list,WorldProjection.Point p,long now){
        var b=list.getLast();float a=alphaOf(b,now);int w=(int)DISTANT_W+PADDING*2,h=(int)DISTANT_H+PADDING*2;int x=Math.round(p.x())-w/2,top=Math.round(p.y())-CARET_PAD-h;
        ModernDraw.roundRect(g,x,top,w,h,RADIUS,ModernDraw.alpha(BACKGROUND,BACKGROUND_ALPHA*a));
        caret(g,p.x(),p.y()-CARET_PAD-1,ModernDraw.alpha(BACKGROUND,BACKGROUND_ALPHA*a));
        for(int i=0;i<3;i++)ModernDraw.circle(g,x+w/2f-8+i*8,top+h/2f,2.5f,ModernDraw.alpha(TEXT,a));
    }
    private static void caret(GuiGraphics g,float cx,float top,int argb){
        g.flush();var m=g.pose().last().pose();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);com.mojang.blaze3d.systems.RenderSystem.enableBlend();com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();com.mojang.blaze3d.systems.RenderSystem.disableCull();com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        var buffer=com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        buffer.addVertex(m,cx-CARET_W/2f,top,0).setColor(argb);buffer.addVertex(m,cx,top+CARET_H,0).setColor(argb);buffer.addVertex(m,cx+CARET_W/2f,top,0).setColor(argb);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();com.mojang.blaze3d.systems.RenderSystem.enableCull();
    }
}
