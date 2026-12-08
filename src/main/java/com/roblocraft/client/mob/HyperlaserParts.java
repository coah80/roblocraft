package com.roblocraft.client.mob;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.VertexLighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class HyperlaserParts {
    public record Box(Matrix4f frame,Vector3f size) {}
    private static final Map<Integer,List<Box>> BOXES=new HashMap<>();
    private static final List<Box> PARTS=new ArrayList<>();
    private static int capturing=-1;
    public static List<Box> boxes(int entity){return BOXES.getOrDefault(entity,List.of());}
    public static void begin(int entity){capturing=VertexLighting.shadowPass()?-1:entity;PARTS.clear();}
    public static void part(PoseStack.Pose pose,List<ModelPart.Cube> cubes){
        if(capturing<0||cubes.isEmpty())return;
        var bounds=PartBounds.of(cubes);var matrix=pose.pose();var scale=matrix.getScale(new Vector3f());
        if(!scale.isFinite()||scale.x<1e-5||scale.y<1e-5||scale.z<1e-5)return;
        var center=new Vector3f((float)(bounds.minX()+bounds.maxX())/2,(float)(bounds.minY()+bounds.maxY())/2,(float)(bounds.minZ()+bounds.maxZ())/2);matrix.transformPosition(center);
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var frame=new Matrix4f().translation((float)(center.x+camera.x),(float)(center.y+camera.y),(float)(center.z+camera.z)).rotate(matrix.getUnnormalizedRotation(new Quaternionf()));
        var size=new Vector3f((float)(bounds.maxX()-bounds.minX())*scale.x,(float)(bounds.maxY()-bounds.minY())*scale.y,(float)(bounds.maxZ()-bounds.minZ())*scale.z);
        PARTS.add(new Box(frame,size));
    }
    public static void finish(){if(capturing>=0&&!PARTS.isEmpty())BOXES.put(capturing,List.copyOf(PARTS));capturing=-1;PARTS.clear();}
    public static void forget(int entity){BOXES.remove(entity);}
    public static void clear(){BOXES.clear();PARTS.clear();capturing=-1;}
}
