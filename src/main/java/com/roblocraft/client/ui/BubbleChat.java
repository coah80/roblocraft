package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.roblox.RobloxNametag;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * CoreScripts/BubbleChat.lua. Bubbles are BillboardGuis, so they keep a constant pixel size and stack upward from the head: a 400x250 billboard whose
 * visible half holds the newest bubbles. Within 65 studs they show the text, from 65 to 100 a small "..." bubble, beyond that nothing.
 */
public final class BubbleChat {
    private static final class Bubble{
        final String text;final long born;final double lifetime;long fade;
        java.util.List<net.minecraft.util.FormattedCharSequence> lines;int width,height;
        double shown=Double.NaN,from,target;long moved;
        Bubble(String text,double lifetime){this.text=text;born=System.nanoTime();this.lifetime=lifetime;}
    }
    private static final Map<UUID,List<Bubble>> BUBBLES=new HashMap<>();
    private static final int LINE_HEIGHT=34,TAIL_HEIGHT=14,WIDTH_PADDING=30,BILLBOARD_WIDTH=400,BILLBOARD_HEIGHT=250;
    private static final double NEAR=65,MAX=100,FADE_SPEED=1.5,TWEEN=.1;
    /** TextLabel's default TextColor3 is BrickColor "Black" (27,42,53), which BubbleChat.lua never overrides. */
    private static final int TEXT=0x1B2A35;
    /** Billboard-centre line-of-sight cache, so each speaker casts at most one ray every 50 ms. */
    private record Sight(long at,boolean hidden){}
    private static final Map<UUID,Sight> OCCLUSION=new HashMap<>();
    /** SanitizeChatLine: Lua string.len/sub count UTF-8 bytes, so anything over 124 bytes is cut to 127 (backed off to a code point boundary). Commands are never bubbled. */
    public static void add(UUID id,String text){
        var view=com.roblocraft.luau.client.ClientHost.chatView();if(view!=null&&view.modern&&!view.bubbles)return;
        if(text.startsWith("/"))return;var mc=Minecraft.getInstance();boolean self=mc.player!=null&&mc.player.getUUID().equals(id);
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);String safe=text;
        if(bytes.length>124){int cut=Math.min(127,bytes.length);while(cut>0&&cut<bytes.length&&(bytes[cut]&0xC0)==0x80)cut--;safe=new String(bytes,0,cut,StandardCharsets.UTF_8);}
        var list=BUBBLES.computeIfAbsent(id,k->new ArrayList<>());list.add(new Bubble(safe,UiMath.bubbleLifetime(safe.getBytes(StandardCharsets.UTF_8).length,self)));
        if(view!=null&&view.modern)while(list.size()>view.maxBubbles)list.removeFirst();
    }
    public static void clear(){BUBBLES.clear();OCCLUSION.clear();}
    public static void initialize(){WorldProjection.initialize();}

    private static double bounceOut(double t){t=Math.clamp(t,0,1);if(t<1/2.75)return 7.5625*t*t;if(t<2/2.75){t-=1.5/2.75;return 7.5625*t*t+.75;}if(t<2.5/2.75){t-=2.25/2.75;return 7.5625*t*t+.9375;}t-=2.625/2.75;return 7.5625*t*t+.984375;}
    /** GuiObject.cpp Elastic Out for the 0.1 s tween (DFFlag::ElasticEasingUseTwoPi off): period 0.3 T, so 1 + 2^(-10 t) sin((t T - 0.075 T) (pi/2) / (0.3 T)) with T = 0.1. */
    private static double elasticOut(double t){return t<=0?0:t>=1?1:1+Math.pow(2,-10*t)*Math.sin(5.235988*t-.3926991);}

    /** DestroyBubble: only the oldest bubble ever fades, once its own lifetime is up; it fades at 1.5 per second, then the next one may start. */
    private static void update(List<Bubble> list,long now){
        while(!list.isEmpty()){var front=list.getFirst();if(front.fade==0&&(now-front.born)/1e9>=front.lifetime)front.fade=now;if(front.fade!=0&&(now-front.fade)/1e9*FADE_SPEED>=1)list.removeFirst();else break;}
    }
    private static void layout(Bubble b){
        if(b.lines!=null)return;var font=Minecraft.getInstance().font;b.lines=font.split(UiDraw.text(b.text,24,false),BILLBOARD_WIDTH);
        int widest=0;for(var line:b.lines)widest=Math.max(widest,font.width(line));b.width=(int)Math.round(Math.max((widest+WIDTH_PADDING)/(double)BILLBOARD_WIDTH,.1)*BILLBOARD_WIDTH);b.height=Math.max(1,b.lines.size())*LINE_HEIGHT;
    }
    /** BillboardGui.AlwaysOnTop is false, so the bubbles are depth-tested quads: hide a speaker's bubbles while a visible block sits between the camera and the billboard centre. */
    private static boolean occluded(UUID id,Vec3 centre,long now){
        var cached=OCCLUSION.get(id);if(cached!=null&&now-cached.at()<50_000_000L)return cached.hidden();
        var mc=Minecraft.getInstance();Vec3 camera=WorldProjection.camera();
        var hit=mc.level.clip(new ClipContext(camera,centre,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,mc.player));
        boolean hidden=hit.getType()!=HitResult.Type.MISS&&hit.getLocation().distanceTo(camera)<.98*camera.distanceTo(centre);
        OCCLUSION.put(id,new Sight(now,hidden));return hidden;
    }
    /** GuiLayerCollector culls only objects that miss the 400x250 billboard viewport; anything touching it is drawn whole. */
    private static boolean overlaps(int x,int y,int w,int h,float ax,float ay){return x<ax+BILLBOARD_WIDTH/2f&&x+w>ax-BILLBOARD_WIDTH/2f&&y<ay+BILLBOARD_HEIGHT/2f&&y+h>ay-BILLBOARD_HEIGHT/2f;}
    /** The 9-slice of an ImageLabel: corners keep their texture size but shrink to half the box when it is smaller than their sum. */
    private static void slice(GuiGraphics g,int x,int y,int w,int h,float alpha){
        if(w<=0||h<=0)return;int l=Math.min(5,w/2),r=Math.min(5,w-w/2),t=Math.min(5,h/2),b=Math.min(5,h-h/2);
        int[] xs={0,5,15,20},dx={x,x+l,x+w-r,x+w},dy={y,y+t,y+h-b,y+h};
        g.flush();RenderSystem.setShaderColor(1,1,1,alpha);RenderSystem.disableDepthTest();RenderSystem.enableBlend();
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)if(dx[i+1]>dx[i]&&dy[j+1]>dy[j])g.blit(UiDraw.texture("dialog_white"),dx[i],dy[j],dx[i+1]-dx[i],dy[j+1]-dy[j],xs[i],xs[j],xs[i+1]-xs[i],xs[j+1]-xs[j],20,20);
        RenderSystem.disableBlend();RenderSystem.enableDepthTest();RenderSystem.setShaderColor(1,1,1,1);
    }

    public static void render(GuiGraphics g){
        var view=com.roblocraft.luau.client.ClientHost.chatView();if(view!=null&&view.modern&&!view.bubbles)return;
        double max=view!=null&&view.modern?view.maxDistance:MAX,nearLimit=view!=null&&view.modern?view.minimizeDistance:NEAR;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.options.hideGui||mc.screen instanceof RobloxMenu||!CoreGui.active())return;
        long now=System.nanoTime();float partial=WorldProjection.partial();
        for(var entry:BUBBLES.entrySet()){
            var list=entry.getValue();update(list,now);if(list.isEmpty())continue;
            var player=mc.level.getPlayerByUUID(entry.getKey());if(!(player instanceof net.minecraft.client.player.AbstractClientPlayer avatar)||player.isInvisibleTo(mc.player))continue;
            boolean self=player==mc.player;Vec3 head=RobloxNametag.head(avatar,partial);double distance=WorldProjection.camera().distanceTo(head)/R6Rig.STUD;
            if(distance>=max)continue;boolean near=distance<nearLimit;
            Vec3 offset=WorldProjection.cameraOffset(near?(self?1.5:2.5):3,self?2:0).scale(R6Rig.STUD);
            Vec3 centre=head.add(offset);var p=WorldProjection.project(centre);if(p==null||occluded(entry.getKey(),centre,now))continue;
            if(near)near(g,list,p,now);else distant(g,p);
        }
        BUBBLES.values().removeIf(List::isEmpty);OCCLUSION.keySet().retainAll(BUBBLES.keySet());
    }
    /**
     * The distant LOD: one "..." bubble, 4 studs wide and 3 tall, with a tail half its width. The TextScaled "..." fits the (W-30) x H label like
     * TypesetterBitmap.drawScaledImpl: laid out at 48 px, shrunk by the smaller axis ratio, faded when even the smallest font still overflows.
     */
    private static void distant(GuiGraphics g,WorldProjection.Point p){
        float stud=p.perBlock()*R6Rig.STUD;int w=Math.round(4*stud),h=Math.round(3*stud),x=Math.round(p.x())-w/2,y=Math.round(p.y())-40;if(w<1||h<1)return;
        UiDraw.nine(g,"dialog_white",x,y,w,h,20,20,5,5,5,5);UiDraw.image(g,"dialog_tail",x+w/4,y+h,w/2,w/4,20,8);
        int boxW=w-WIDTH_PADDING,w48=UiDraw.width("...",48,false);if(boxW<1)return;
        int size=Math.clamp(Math.round(48*(float)Math.min(1,Math.min(boxW/(double)w48,h/48.0))),9,48);double drawn=w48*size/48.0;float fade=drawn>boxW?(float)Math.clamp((boxW/drawn-.75)*6,0,1):1;if(fade<=0)return;
        UiDraw.flatText(g,UiDraw.text("...",size,false).getVisualOrderText(),x+WIDTH_PADDING/2,y,boxW,h,size,Math.round(255*fade)<<24|TEXT,XAlign.CENTER,YAlign.CENTER);
    }
    private static void near(GuiGraphics g,List<Bubble> list,WorldProjection.Point p,long now){
        float ax=p.x(),ay=p.y();int stack=0;
        for(int i=list.size()-1;i>=0;i--){var b=list.get(i);layout(b);boolean newest=i==list.size()-1;
            if(Double.isNaN(b.shown)){b.shown=b.from=b.target=stack;}
            if(b.target!=stack){b.from=b.shown;b.target=stack;b.moved=now;}
            b.shown=b.from+(b.target-b.from)*bounceOut((now-b.moved)/1e9/TWEEN);
            double pop=elasticOut((now-b.born)/1e9/TWEEN),fadeProgress=b.fade==0?0:(now-b.fade)/1e9*FADE_SPEED;float alpha=(float)Math.clamp(1-fadeProgress,0,1);
            int w=(int)Math.round(b.width*pop),h=(int)Math.round(b.height*pop),x=Math.round(ax)-w/2,bottom=Math.round(ay-(float)b.shown),top=bottom-h;
            if(overlaps(x,top,w,h,ax,ay))slice(g,x,top,w,h,alpha);
            if(newest&&overlaps(Math.round(ax)-14,bottom,30,TAIL_HEIGHT,ax,ay))UiDraw.image(g,"dialog_tail",Math.round(ax)-14,bottom,30,TAIL_HEIGHT,20,8,alpha);
            if((now-b.born)/1e9>=TWEEN&&overlaps(x+WIDTH_PADDING/2,top,w-WIDTH_PADDING,h,ax,ay)){
                int a=(int)Math.round(255*(newest?alpha:b.fade==0?.5:Math.max(0,.5-fadeProgress)));
                if(a>3){int ty=top+(b.height-b.lines.size()*24)/2;for(var line:b.lines){UiDraw.flatText(g,line,x+WIDTH_PADDING/2,ty,w-WIDTH_PADDING,24,24,a<<24|TEXT,XAlign.CENTER,YAlign.TOP);ty+=24;}}
            }
            stack+=b.height+TAIL_HEIGHT;
        }
    }
}
