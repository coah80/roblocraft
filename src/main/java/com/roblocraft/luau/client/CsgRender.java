package com.roblocraft.luau.client;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.*;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.env.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

public final class CsgRender {
    private static final float STUDS_PER_TILE = 8f;
    private static final java.util.WeakHashMap<Object,float[]> POSITIONS = new java.util.WeakHashMap<>();
    private CsgRender() {}
    static float[] positions(CsgPart part) {
        return POSITIONS.computeIfAbsent(part.geometry,key -> {
            var mesh = part.geometry.mesh();
            int[][] faces = mesh.faces();
            float[] out = new float[faces.length*9];
            int at = 0;
            for (int[] face : faces) for (int index : face) { float[] v = mesh.vertices()[index]; out[at++] = v[0]; out[at++] = v[1]; out[at++] = v[2]; }
            return out;
        });
    }
    public static boolean draw(CsgPart part,PoseStack stack,MultiBufferSource buffers,int light) {
        var geometry = part.geometry;
        if (geometry == null) return false;
        float alpha = 1 - part.transparency;
        if (alpha <= .003f) return true;
        float[] scale = part.drawScale(part.bounds()), center = part.shapeCenter();
        stack.pushPose();
        if (center != null) stack.translate(-.36f*center[0],-.36f*center[1],-.36f*center[2]);
        stack.scale(.36f*scale[0],.36f*scale[1],.36f*scale[2]);
        var maps = RbxRender.materialMaps();
        ResourceLocation texture = maps != null ? maps.color : ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/white.png");
        RbxRender.refresh();
        try { RbxRender.material(com.roblocraft.physics.Material.valueOf(part.material)); } catch (IllegalArgumentException ex) { RbxRender.resetMaterial(); }
        var out = RbxRender.lit() ? RbxRender.buffer(buffers,RbxRender.partType(texture,alpha < 1,VertexFormat.Mode.TRIANGLES,part.reflectance)) : buffers.getBuffer(AvatarRenderType.smooth(texture,alpha,false));
        boolean tint = Visuals.bool(part,"UsePartColor",false) || geometry.colors() == null;
        boolean flat = Visuals.number(part,"SmoothingAngle",0) <= 0;
        var mesh = geometry.mesh();
        long seed = maps != null && maps.shifted ? System.identityHashCode(part) : 0;
        float shiftU = com.roblocraft.client.PartMaterials.shiftU(seed), shiftV = com.roblocraft.client.PartMaterials.shiftV(seed);
        for (int[] face : mesh.faces()) {
            float[] a = mesh.vertices()[face[0]], b = mesh.vertices()[face[1]], c = mesh.vertices()[face[2]];
            float nx=(b[1]-a[1])*(c[2]-a[2])-(b[2]-a[2])*(c[1]-a[1]),ny=(b[2]-a[2])*(c[0]-a[0])-(b[0]-a[0])*(c[2]-a[2]),nz=(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]);
            float length=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);if(length>1e-6f){nx/=length;ny/=length;nz/=length;}
            float ax=Math.abs(nx),ay=Math.abs(ny),az=Math.abs(nz);
            boolean facesX=ax>=ay&&ax>=az,facesY=!facesX&&ay>=az;
            for (int index : face) {
                float[] v = mesh.vertices()[index], color = tint ? null : geometry.colors()[index];
                float tileX=v[0]*scale[0]/STUDS_PER_TILE,tileY=v[1]*scale[1]/STUDS_PER_TILE,tileZ=v[2]*scale[2]/STUDS_PER_TILE;
                float mapU=facesX?(nx>=0?-tileZ:tileZ):facesY||nz<0?-tileX:tileX,mapV=facesY?(ny>=0?-tileZ:tileZ):-tileY;
                VertexLighting.vertex(out,stack.last(),v[0],v[1],v[2],maps!=null?mapU+shiftU:v[6],maps!=null?mapV+shiftV:1-v[7],flat?nx:v[3],flat?ny:v[4],flat?nz:v[5],tint?part.color.r:color[0],tint?part.color.g:color[1],tint?part.color.b:color[2],alpha*(color==null?1:color[3]),light,false);
            }
        }
        RbxRender.resetMaterial(); stack.popPose(); return true;
    }
}
