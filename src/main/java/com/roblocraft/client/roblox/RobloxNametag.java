package com.roblocraft.client.roblox;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.client.ui.WorldProjection;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import com.roblocraft.ui.UiMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Humanoid.cpp renderBillboard: a name and health bar drawn as 2D screen adorns above every other character, never above the local player.
 * Both show within 100 studs of the local head (Humanoid.NameDisplayDistance / HealthDisplayDistance defaults), fading over the last 10%.
 * The text is 24, 18 or 12 px depending on how far the camera is, and the bar is always drawn, full or not. The tag stays on a dead player's falling model (empty bar) until it is removed, and nothing draws past 100 studs from the camera.
 */
public final class RobloxNametag {
    private static final float DISPLAY_DISTANCE=100;
    /** Entity renderers no longer draw names; {@link #render(GuiGraphics)} does it in screen space. */
    public static void render(AbstractClientPlayer player,PoseStack stack,MultiBufferSource buffers,int light,float partial){}
    public static void render(LivingEntity entity,PoseStack stack,MultiBufferSource buffers,int light,float partial){}

    public static boolean visible(AbstractClientPlayer player){var mc=Minecraft.getInstance();return !mc.options.hideGui&&!player.isRemoved()&&!player.isInvisibleTo(mc.player)&&player!=mc.player&&studs(mc.player,player)<DISPLAY_DISTANCE;}
    private static double studs(AbstractClientPlayer local,Vec3 point){return local==null?0:local.getEyePosition().distanceTo(point)/R6Rig.STUD;}
    private static double studs(AbstractClientPlayer local,AbstractClientPlayer other){return studs(local,headAbove(other,1));}
    /** The head part's centre plus 1.5 studs straight up (Humanoid.cpp: aboveHead.y += 1.5). */
    private static Vec3 headAbove(AbstractClientPlayer player,float partial){
        if(!com.roblocraft.RobloxServer.visual(player))return player.getPosition(partial).add(0,player.getBbHeight()+.1,0);
        var root=com.roblocraft.client.avatar.VanillaAvatarPose.root(player,partial);Vector3f head=root.mul(AvatarClient.poses(player,partial)[0]).transformPosition(0,0,0,new Vector3f());
        return player.getPosition(partial).add(head.x*R6Rig.STUD,(head.y+1.5)*R6Rig.STUD,head.z*R6Rig.STUD);
    }
    /** The head centre alone, for bubbles. */
    public static Vec3 head(AbstractClientPlayer player,float partial){
        if(!com.roblocraft.RobloxServer.visual(player))return player.getEyePosition(partial);
        return headAbove(player,partial).subtract(0,1.5*R6Rig.STUD,0);
    }

    public static void render(GuiGraphics g){
        com.roblocraft.luau.client.NpcClient.renderNametags(g);
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.options.hideGui)return;float partial=WorldProjection.partial();
        for(var entity:com.roblocraft.client.ClientEntities.others()){
            if(entity instanceof AbstractClientPlayer player){if(player==mc.player||!visible(player))continue;
                label(g,RobloxNames.name(player.getUUID(),player.getGameProfile().getName()),headAbove(player,partial),player.getHealth(),player.getMaxHealth(),teamColor(player.getGameProfile().getName()),true);}
            else if(entity instanceof LivingEntity living&&!(entity instanceof net.minecraft.world.entity.player.Player)&&living.hasCustomName()&&living.isCustomNameVisible()&&living.isAlive()&&!living.isInvisibleTo(mc.player)){
                var above=living.getPosition(partial).add(0,living.getBbHeight()+.3,0);
                if(studs(mc.player,above)<DISPLAY_DISTANCE)label(g,living.getCustomName().getString(),above,living.getHealth(),living.getMaxHealth(),0xFFFFFF,living.getHealth()<living.getMaxHealth());
            }
        }
    }
    /** Teams.getTeamColorForHumanoid: the team colour when the character is on a coloured team, white otherwise. */
    private static int teamColor(String profileName){var mc=Minecraft.getInstance();var team=mc.level==null?null:mc.level.getScoreboard().getPlayersTeam(profileName);return team!=null&&team.getColor().getColor()!=null?team.getColor().getColor():0xFFFFFF;}
    private static void label(GuiGraphics g,String name,Vec3 above,float health,float max,int color,boolean bar){
        var mc=Minecraft.getInstance();var p=WorldProjection.project(above);if(p==null)return;
        double local=studs(mc.player,above),camera=WorldProjection.camera().distanceTo(above)/R6Rig.STUD;
        float alpha=local>.9*DISPLAY_DISTANCE?(float)Math.max((DISPLAY_DISTANCE-local)/(.1*DISPLAY_DISTANCE),0):1;if(alpha<=0)return;
        if(camera>DISPLAY_DISTANCE)return;
        int size=camera<20?24:camera<50?18:12,a=Math.round(alpha*255);
        double luminanceY=.25*(color>>16&255)/255.0+.21*(color>>8&255)/255.0+.0722*(color&255)/255.0,lightness=(116*Math.cbrt(luminanceY)-16)/100;
        int stroke=Math.round(a*.5f)<<24|(lightness>=.52?0x313131:0xE3E3E3);
        int x=Math.round(p.x()),y=Math.round(p.y());
        if(!name.isEmpty())UiDraw.stroked(g,name,x-200,y-2-size,400,size,size,a<<24|color,stroke,false,XAlign.CENTER,YAlign.BOTTOM);
        if(bar&&max>0)healthBar(g,x,y,size*4,Math.clamp(health/max,0,1),a);
    }
    /** Humanoid.cpp: a 2 px bar, 2 px of grey backdrop and a 1 px outline in the bar colour, all faded by the health alpha. */
    private static void healthBar(GuiGraphics g,int cx,int y,int width,float relative,int alpha){
        int tx=cx-width/2,ty=y+2,color=0xFF000000|UiMath.healthColor(relative),rgb=color&0xFFFFFF;int bar=alpha<<24|rgb;
        UiDraw.fill(g,tx,ty-3,tx+width,ty-2,bar);UiDraw.fill(g,tx,ty+4,tx+width,ty+5,bar);UiDraw.fill(g,tx-3,ty-2,tx,ty+4,bar);UiDraw.fill(g,tx+width,ty-2,tx+width+3,ty+4,bar);
        UiDraw.fill(g,tx,ty-2,tx+width,ty+4,Math.round(alpha*.5f)<<24|0x656464);UiDraw.fill(g,tx-2,ty-1,tx,ty+3,alpha<<24|0x646464);UiDraw.fill(g,tx+width,ty-1,tx+width+2,ty+3,alpha<<24|0x646464);
        UiDraw.fill(g,tx,ty,tx+Math.round(width*relative),ty+2,bar);
    }
}
