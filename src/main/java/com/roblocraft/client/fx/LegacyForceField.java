package com.roblocraft.client.fx;

import com.roblocraft.client.avatar.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.*;

final class LegacyForceField {
    static void render(AbstractClientPlayer player,Matrix4f torso,WorldRenderContext c){
        if(player==net.minecraft.client.Minecraft.getInstance().player&&com.roblocraft.client.camera.RobloxCamera.INSTANCE.getLocalTransparency()>=.99f)return;
        int cycle=(int)(c.world().getGameTime()*3+c.tickCounter().getGameTimeDeltaPartialTick(false)*3)%60,invert=(cycle+30)%60;
        float percent=(cycle<30?cycle:60-cycle)/30f,invertPercent=(invert<30?invert:60-invert)/60f;
        float radius=R6Rig.SIZES[1].length()*.36f;
        sphere(torso,radius,0,.2f*.8f,.8f*.8f,percent*.6f*.8f,c);
        sphere(torso,radius*1.1f,0,invertPercent*.8f,(1-invertPercent)*.8f,invertPercent*.45f*.8f,c);
    }
    private static void sphere(Matrix4f frame,float radius,float r,float g,float b,float a,WorldRenderContext c){
        var s=c.matrixStack();if(s==null||c.consumers()==null)return;var camera=c.camera().getPosition();
        s.pushPose();s.translate(-camera.x,-camera.y,-camera.z);s.mulPose(frame);s.scale(radius,radius,radius);
        var out=c.consumers().getBuffer(net.minecraft.client.renderer.RenderType.entityTranslucent(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","textures/fx/white.png")));
        var vertices=ObjMesh.get("gear/sphere").vertices();
        for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<4;corner++) {
            int i=at+java.lang.Math.min(corner,2)*8;
            out.addVertex(s.last(),vertices[i],vertices[i+1],vertices[i+2]).setColor(r,g,b,a).setUv(vertices[i+3],vertices[i+4]).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(s.last(),vertices[i+5],vertices[i+6],vertices[i+7]);
        }
        s.popPose();
    }
}
