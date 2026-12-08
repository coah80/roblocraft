package com.roblocraft.client.roblox;

import com.roblocraft.client.avatar.*;
import com.roblocraft.humanoid.HumanoidController;
import com.roblocraft.roblox.R15Data;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;
import java.util.Map;

/**
 * The 3D avatar of the settings screen, drawn running in place inside a rectangle of UI units: it looks toward the cursor and turns when dragged.
 * The settings preview and the inspect menu share it; the figure scales to fit the rectangle (the settings well is 220 x 285 px) and stands centred in it.
 */
public final class AvatarPreview {
    private final AvatarAnimator animator=new AvatarAnimator(16);
    private R15Animator r15Animator;
    private R15Data source;
    private long lastFrame=System.nanoTime();
    private float rotation;
    private boolean dragging;

    /** Pushes the avatar into the rectangle; callers draw the well and labels, and clip with a scissor when the rectangle is not the whole screen. */
    public void draw(GuiGraphics g,AvatarDefinition definition,int x,int y,int w,int h,int mx,int my){
        long now=System.nanoTime();float dt=Math.min(.1f,(now-lastFrame)/1e9f);lastFrame=now;
        boolean r15=definition.isR15();R15Animator animation=null;
        if(r15){if(r15Animator==null||source!=definition.r15()){source=definition.r15();r15Animator=new R15Animator(16,source==null?Map.of():source.animations(),AnimationStore.INSTANCE,definition.layout().heightScale);}animation=r15Animator;}
        var poses=r15?null:R6Rig.pose(animator.update(HumanoidController.State.Running,0,false,dt));
        var poses15=r15?definition.layout().pose(animation.update(HumanoidController.State.Running,0,false,dt)):null;
        float k=Math.min(h/285f,w/220f),scale=(r15?36:43)*k,top=(h-285*k)/2;
        var stack=g.pose();stack.pushPose();stack.translate(x+w/2f,y+top+285*k-18*k,200);stack.scale(scale,-scale,scale);
        stack.mulPose(new Quaternionf().rotationX(Math.clamp((float)Math.atan((my-y-h/2f)/500),-.25f,.25f)).rotateY((float)Math.PI+rotation+Math.clamp((float)Math.atan((mx-x-w/2f)/350),-.6f,.6f)));
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        VertexLighting.preview=true;
        try{var buffers=Minecraft.getInstance().renderBuffers().bufferSource();int count=r15?R15Rig.PARTS:6;for(int i=0;i<count;i++){stack.pushPose();AvatarRenderer.multiply(stack,r15?poses15[i]:poses[i]);AvatarRenderer.renderPart(definition,i,stack,buffers,15728880,1);stack.popPose();}buffers.endBatch();}
        finally{VertexLighting.preview=false;stack.popPose();com.mojang.blaze3d.platform.Lighting.setupFor3DItems();}
    }
    /** Starts a drag when the press lands inside the rectangle. */
    public boolean press(double mx,double my,int x,int y,int w,int h){if(mx>=x&&mx<x+w&&my>=y&&my<y+h){dragging=true;return true;}return false;}
    public boolean drag(double dx){if(!dragging)return false;rotation+=(float)dx*.015f;return true;}
    public void release(){dragging=false;}
    /** Turns the figure on its own, for idle spinning. */
    public void spin(float radians){rotation+=radians;}
    public boolean dragging(){return dragging;}
}
