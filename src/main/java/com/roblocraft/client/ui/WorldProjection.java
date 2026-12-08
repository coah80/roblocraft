package com.roblocraft.client.ui;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Projects world positions to the 2D UI space of {@link UiDraw}, so overhead names and bubbles can be drawn at a constant pixel size like Roblox's 2D adorns and BillboardGuis. */
public final class WorldProjection {
    private static final Matrix4f VIEW=new Matrix4f(),PROJECTION=new Matrix4f();
    private static Vec3 camera=Vec3.ZERO;
    private static org.joml.Vector3f up=new org.joml.Vector3f(0,1,0),back=new org.joml.Vector3f(0,0,1);
    private static boolean ready;
    private static float partial;
    /** x, y in UI units (y down), depth in blocks along the view axis, and how many UI units one block spans at that depth. */
    public record Point(float x,float y,float depth,float perBlock){}
    public static void initialize(){WorldRenderEvents.AFTER_ENTITIES.register(c->{VIEW.set(c.positionMatrix());PROJECTION.set(c.projectionMatrix());camera=c.camera().getPosition();partial=c.tickCounter().getGameTimeDeltaPartialTick(false);up=new org.joml.Vector3f(c.camera().getUpVector());back=new org.joml.Vector3f(c.camera().getLookVector()).negate();ready=true;});}
    public static Vec3 camera(){return camera;}
    /** Partial tick of the frame the matrices belong to. */
    public static float partial(){return partial;}
    /** Camera-space offsets: BillboardGui.StudsOffset is relative to the camera, +Z toward the viewer. */
    public static Vec3 cameraOffset(double upwards,double toward){return new Vec3(up.x*upwards+back.x*toward,up.y*upwards+back.y*toward,up.z*upwards+back.z*toward);}
    public static Point project(Vec3 world){
        if(!ready)return null;var mc=Minecraft.getInstance();
        var v=new Vector4f((float)(world.x-camera.x),(float)(world.y-camera.y),(float)(world.z-camera.z),1);v.mul(VIEW);float depth=-v.z;v.mul(PROJECTION);
        if(v.w<=0.01f||depth<=0)return null;
        float scale=UiConfig.scale(),ndcX=v.x/v.w,ndcY=v.y/v.w,w=mc.getWindow().getWidth(),h=mc.getWindow().getHeight();
        return new Point((ndcX*.5f+.5f)*w/scale,(1-(ndcY*.5f+.5f))*h/scale,depth,PROJECTION.m11()*h*.5f/depth/scale);
    }
}
