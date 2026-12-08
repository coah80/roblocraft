package com.roblocraft.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.client.avatar.VertexLighting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * SelectedCharacterIndicator: the arrow over the selected character, AvatarContextArrow.rbxm (a 2 stud square pyramid in Color3 9,137,207) turned upside down so it points at the head,
 * 5 studs above the HumanoidRootPart and spinning once around Y every 4 seconds (Orientation tweened to 0,360,180, Linear, repeated).
 */
final class AvatarContextArrow {
    private static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/white.png");
    private static final float[] MESH=pyramid();
    private static final float R=9/255f,G=137/255f,B=207/255f;
    static void initialize(){WorldRenderEvents.AFTER_ENTITIES.register(AvatarContextArrow::render);}
    /** Eight triangles of the physics hull in the rbxm (apex up, 2 studs a side), flat normals, wound outward. */
    private static float[] pyramid(){
        float[][] corner={{1,-1,1},{-1,-1,1},{-1,-1,-1},{1,-1,-1}};float[] apex={0,1,0};float[][][] triangles={{apex,corner[1],corner[0]},{apex,corner[2],corner[1]},{apex,corner[3],corner[2]},{apex,corner[0],corner[3]},{corner[0],corner[1],corner[2]},{corner[0],corner[2],corner[3]}};
        float[] data=new float[triangles.length*24];int o=0;var centre=new Vector3f(0,-.25f,0);
        for(var triangle:triangles){
            Vector3f a=new Vector3f(triangle[0]),b=new Vector3f(triangle[1]),c=new Vector3f(triangle[2]);var normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
            var middle=new Vector3f(a).add(b).add(c).div(3).sub(centre);if(normal.dot(middle)<0){Vector3f swap=b;b=c;c=swap;normal.negate();}
            normal.normalize();
            for(var v:new Vector3f[]{a,b,c}){data[o++]=v.x;data[o++]=v.y;data[o++]=v.z;data[o++]=.5f;data[o++]=.5f;data[o++]=normal.x;data[o++]=normal.y;data[o++]=normal.z;}
        }
        return data;
    }
    private static void render(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext c){
        var uuid=AvatarContextMenu.selected();if(uuid==null)return;var mc=Minecraft.getInstance();
        if(!(mc.level.getPlayerByUUID(uuid) instanceof AbstractClientPlayer player)||!player.isAlive()||c.consumers()==null)return;
        float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);var camera=c.camera().getPosition();
        var position=player.getPosition(partial).add(0,(AvatarClient.rootHeight(player)+5)*R6Rig.STUD,0);
        float spin=(float)(Math.PI*2*((System.nanoTime()/1e9)%4)/4);
        PoseStack stack=c.matrixStack();if(stack==null)return;stack.pushPose();
        stack.translate(position.x-camera.x,position.y-camera.y,position.z-camera.z);stack.scale(R6Rig.STUD,R6Rig.STUD,R6Rig.STUD);stack.mulPose(new Quaternionf().rotateY(spin).rotateZ((float)Math.PI));
        int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(position));
        VertexLighting.mesh(MESH,WHITE,stack,c.consumers(),light,R,G,B,1);stack.popPose();
    }
}
