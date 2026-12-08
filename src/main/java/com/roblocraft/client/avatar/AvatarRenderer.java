package com.roblocraft.client.avatar;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class AvatarRenderer {
    /** R15 parts that make up the arms: shown alone in first person. */
    private static final boolean[] R15_ARM=new boolean[R15Rig.PARTS];
    static {for(int i:new int[]{R15Rig.RIGHT_UPPER_ARM,R15Rig.RIGHT_LOWER_ARM,R15Rig.RIGHT_HAND,R15Rig.LEFT_UPPER_ARM,R15Rig.LEFT_LOWER_ARM,R15Rig.LEFT_HAND})R15_ARM[i]=true;}
    private static final List<String> R6_LIMBS=List.of("Head","Torso","Right Arm","Left Arm","Right Leg","Left Leg");
    private static float[] seenLimbs(AbstractClientPlayer player,boolean r15) {
        var env=com.roblocraft.luau.client.ClientHost.env();
        if(env==null||!env.placeWorld)return null;
        String name=player.getGameProfile().getName();
        for(var owner:env.players().players()) {
            if(!owner.name().equals(name))continue;
            com.roblocraft.luau.env.Instance model=owner.character();
            if(model==null)return null;
            float[] seen=null;
            for(com.roblocraft.luau.env.Instance child:model.children())if(child instanceof com.roblocraft.luau.env.BasePart part&&part.transparency>0) {
                int limb=r15?R15Rig.index(part.name()):R6_LIMBS.indexOf(part.name());
                if(limb<0||limb>=(r15?R15Rig.PARTS:R6_LIMBS.size()))continue;
                if(seen==null){seen=new float[r15?R15Rig.PARTS:R6_LIMBS.size()];Arrays.fill(seen,1f);}
                seen[limb]=Math.clamp(1-part.transparency,0f,1f);
            }
            return seen;
        }
        return null;
    }
    private static boolean allHidden(float[] seen) {for(float s:seen)if(s>.001f)return false;return true;}
    public static void render(AbstractClientPlayer player,float partial,PoseStack stack,MultiBufferSource buffers,int light,boolean itemsOnly) {
        if(!player.isAlive()||player.isInvisible()||com.roblocraft.luau.client.ClientHost.bodyHeight(player)>0)return;
        var mc=Minecraft.getInstance();boolean local=player==mc.player;
        boolean preview=AvatarClient.inventoryDraw();
        boolean firstPerson=local&&!preview&&RobloxCamera.INSTANCE.firstPerson()&&!VertexLighting.shadowPass();
        if(local&&!preview&&!VertexLighting.shadowPass())driveTransparency(mc,player,partial);
        float see=local&&!preview&&!VertexLighting.shadowPass()?1-localTransparency():1;
        float fade=com.roblocraft.client.gear.impl.HyperlaserGunClientGear.fade(player.getId(),partial);
        float alpha=see*fade;
        AvatarDefinition definition=AvatarClient.definition(player);boolean r15=definition.isR15();
        float[] seen=preview?null:seenLimbs(player,r15);boolean bodyHidden=seen!=null&&allHidden(seen);
        light=com.roblocraft.client.gear.impl.IlluminaClientGear.light(player,com.roblocraft.client.fx.AvatarEffects.light(definition,light));
        // After the accessory lights: AvatarEffects repacks the light and would drop the sun visibility that shade() stores in the high bits.
        com.roblocraft.client.lighting.RbxRender.refresh();light=com.roblocraft.client.lighting.RbxRender.shade(light,player.level(),player.getX(),player.getY()+1,player.getZ());
        com.roblocraft.client.lighting.RbxRender.linear(!preview&&com.roblocraft.luau.client.VisualLighting.placeMaterials());
        Matrix4f[] pose15=r15?AvatarClient.poses15(player,partial):null;
        Matrix4f[] pose=r15?definition.layout().compat(pose15):AvatarClient.poses(player,partial);
        if(AvatarClient.inventoryDraw())AvatarClient.aimHead(r15?pose15[R15Rig.HEAD]:pose[0],player,(r15?definition.layout().sizes[R15Rig.HEAD][1]:R6Rig.SIZES[0].y)*.5f);
        com.roblocraft.client.roblox.AvatarResources.faceValues=AvatarClient.faceValues(player);
        float yaw=AvatarClient.bodyYaw(player,partial);
        if(AvatarClient.flying(player)) yaw=AvatarClient.flyYaw(player,partial);
        if(local&&!VertexLighting.shadowPass())com.roblocraft.client.MpControl.facing(player,yaw,partial);
        boolean probing=com.roblocraft.client.SmoothAutotest.running();
        Matrix4f probeRoot=probing?new Matrix4f(stack.last().pose()):null;Matrix4f probeHeld=null;
        stack.pushPose();stack.scale(R6Rig.STUD,R6Rig.STUD,R6Rig.STUD);AvatarRenderer.multiply(stack,VanillaAvatarPose.root(player,partial));
        int brewColor=com.roblocraft.client.gear.impl.WitchesBrewClientGear.headColor(player.getId());
        float brewScale=com.roblocraft.client.gear.impl.WitchesBrewClientGear.headScale(player.getId());
        int tint=((com.roblocraft.gear.GearEffects)player).roblocraft$tint();
        if(!itemsOnly && !bodyHidden && (firstPerson || alpha>.001f)) {
            if(r15) {
                for(int i=0;i<R15Rig.PARTS;i++) {if(firstPerson&&!R15_ARM[i])continue;boolean head=i==R15Rig.HEAD;stack.pushPose();multiply(stack,pose15[i]);renderPart(definition,i,stack,buffers,light,alpha,tint,head?brewColor:-1,head?brewScale:1f,seen==null?alpha:alpha*seen[i]);stack.popPose();}
                if(!firstPerson)com.roblocraft.client.roblox.AvatarResources.renderSkinned(definition,pose15,stack,buffers,light,alpha,tint);
            } else
            for(int i=0;i<6;i++) {if(firstPerson&&i!=2&&i!=3)continue;boolean head=i==0;stack.pushPose();multiply(stack,pose[i]);renderPart(definition,i,stack,buffers,light,alpha,tint,head?brewColor:-1,head?brewScale:1f,seen==null?alpha:alpha*seen[i]);stack.popPose();}
        }
        for(boolean left:new boolean[]{false,true}) {
            var item=left?player.getOffhandItem():player.getMainHandItem();if(item.isEmpty()||item.getItem() instanceof com.roblocraft.luau.mc.LuauToolItem)continue;
            stack.pushPose();multiply(stack,r15?definition.layout().grip(pose15,left):R6Rig.grip(pose[left?3:2]));multiply(stack,item.getItem() instanceof com.roblocraft.gear.GearItem gear?AvatarClient.gearGrip(player,gear.kind,partial):HeldItemTransform.get(player,item,left,r15?Mth.clamp(definition.layout().height/R15Rig.DEFAULT.height,.55f,1.35f):1f));
            if(probing&&!left)probeHeld=new Matrix4f(stack.last().pose());
            if(item.getItem() instanceof com.roblocraft.gear.GearItem)com.roblocraft.client.gear.GearRenderer.held(item,player.getId(),stack,buffers,light);
            else mc.getItemRenderer().renderStatic(player,item,ItemDisplayContext.NONE,false,stack,buffers,player.level(),com.roblocraft.client.lighting.RbxRender.unshade(light),OverlayTexture.NO_OVERLAY,player.getId());
            stack.popPose();
        }
        com.roblocraft.client.roblox.AvatarResources.faceValues=null;
        if(probing)com.roblocraft.client.SmoothAutotest.capture(player,partial,probeRoot,pose,yaw,AvatarClient.flying(player)?AvatarClient.flyPitch(player,partial):0,probeHeld);
        stack.popPose();
        com.roblocraft.client.lighting.RbxRender.linear(false);
    }
    public static void multiply(PoseStack stack,Matrix4f matrix) {
        stack.mulPose(matrix);
    }
    static float localTransparency() {
        var env=com.roblocraft.luau.client.ClientHost.env();
        if(env!=null&&env.transparency.enabled())return (float)env.transparency.value();
        return RobloxCamera.INSTANCE.getLocalTransparency();
    }
    static void driveTransparency(Minecraft mc,AbstractClientPlayer player,float partial) {
        var env=com.roblocraft.luau.client.ClientHost.env();
        if(env==null)return;
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        double head=AvatarClient.cameraHeight(player);
        double x=player.getX(),y=player.getY()+head*R6Rig.STUD,z=player.getZ();
        double dx=eye.x-x,dy=eye.y-y,dz=eye.z-z;
        env.transparency.enable(true);
        env.transparency.update(Math.sqrt(dx*dx+dy*dy+dz*dz)/R6Rig.STUD,0);
    }
    public static void renderPart(AvatarDefinition definition,int index,PoseStack stack,MultiBufferSource buffers,int light,float alpha) {
        renderPart(definition,index,stack,buffers,light,alpha,0xffffff);
    }
    public static void renderPart(AvatarDefinition definition,int index,PoseStack stack,MultiBufferSource buffers,int light,float alpha,int tint) {
        renderPart(definition,index,stack,buffers,light,alpha,tint,-1,1f);
    }
    public static void renderPart(AvatarDefinition definition,int index,PoseStack stack,MultiBufferSource buffers,int light,float alpha,int tint,int replace,float meshScale) {
        renderPart(definition,index,stack,buffers,light,alpha,tint,replace,meshScale,alpha);
    }
    public static void renderPart(AvatarDefinition definition,int index,PoseStack stack,MultiBufferSource buffers,int light,float worn,int tint,int replace,float meshScale,float body) {
        boolean first=true;
        for(var part:definition.parts())if(part.index()==index) {
            float alpha=first?body:worn;first=false;
            if(alpha<=.001f&&alpha<worn)continue;
            stack.pushPose();multiply(stack,part.local());
            if(meshScale!=1f)stack.scale(meshScale,meshScale,meshScale);
            String mesh=part.mesh().equals("box")?"classic_"+index:part.mesh();
            if(com.roblocraft.client.roblox.AvatarResources.render(mesh,part,stack,buffers,light,alpha,tint,replace)){stack.popPose();continue;}
            int color=replace>=0?replace:part.color();
            float r=(color>>16&255)/255f,g=(color>>8&255)/255f,b=(color&255)/255f;
            r*=((tint>>16)&255)/255f;g*=((tint>>8)&255)/255f;b*=(tint&255)/255f;
            float[] vertices=ObjMesh.get(mesh).vertices();
            VertexLighting.mesh(vertices,ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/"+part.texture()),stack,buffers,light,r,g,b,alpha);
            stack.popPose();
        }
    }
}
