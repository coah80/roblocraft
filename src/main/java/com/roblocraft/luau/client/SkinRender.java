package com.roblocraft.luau.client;

import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.roblox.RbxMesh;
import java.util.*;
import org.joml.*;
import java.lang.Math;

public final class SkinRender {
    private SkinRender() {}
    private static final class Cached { RbxMesh mesh;String pose;float[] vertices;float[][] working; }
    private static final WeakHashMap<BasePart,Cached> CACHE=new WeakHashMap<>();
    public static float[] deform(BasePart part,RbxMesh mesh,float[] bounds) {
        if(mesh==null||mesh.skin()==null)return null;
        ArrayList<Instance> all=new ArrayList<>();part.descendants(all);Map<String,FxInstance> bones=new HashMap<>();
        for(Instance i:all)if(i instanceof FxInstance f&&f.isA("Bone"))bones.put(f.name(),f);
        if(bones.isEmpty())return null;
        RbxMesh.Skin skin=mesh.skin();Matrix4f[] matrices=new Matrix4f[skin.names().length];
        Matrix4f inversePart=matrix(part.cframe).invert(),scale=new Matrix4f().scaling(part.sx/Math.max(1e-6f,bounds[0]),part.sy/Math.max(1e-6f,bounds[1]),part.sz/Math.max(1e-6f,bounds[2])),inverseScale=new Matrix4f(scale).invert();
        StringBuilder signature=new StringBuilder().append(part.sx).append('|').append(part.sy).append('|').append(part.sz);
        for(int j=0;j<matrices.length;j++) {
            FxInstance bone=bones.get(skin.names()[j]);
            if(bone==null){matrices[j]=new Matrix4f();continue;}
            RbxCFrame world=EmbeddedAnimations.world(bone);Matrix4f current=new Matrix4f(inversePart).mul(matrix(world));
            float[] m=new float[16];current.get(m);for(float v:m)signature.append(',').append(v);
            float[] bind=skin.bind()[j];RbxCFrame rest=new RbxCFrame(bind[0],bind[1],bind[2],bind[3],bind[4],bind[5],bind[6],bind[7],bind[8],bind[9],bind[10],bind[11]);
            matrices[j]=new Matrix4f(inverseScale).mul(current).mul(matrix(rest).invert());
        }
        Cached cached=CACHE.computeIfAbsent(part,k -> new Cached());String pose=signature.toString();
        if(cached.mesh==mesh&&pose.equals(cached.pose))return cached.vertices;
        if(cached.mesh!=mesh){cached.working=new float[mesh.vertices().length][9];int count=0;for(int[] f:mesh.faces())count+=Math.max(0,f.length-2)*24;cached.vertices=new float[count];}
        float[][] vertices=cached.working;Matrix3f[] normals=new Matrix3f[matrices.length];for(int j=0;j<normals.length;j++)normals[j]=new Matrix3f(matrices[j]).invert().transpose();
        Vector3f position=new Vector3f(),normal=new Vector3f(),temp=new Vector3f();
        for(int j=0;j<vertices.length;j++) {
            float[] source=mesh.vertices()[j],out=vertices[j];System.arraycopy(source,0,out,0,9);position.zero();normal.zero();float total=0;
            for(int k=0;k<4;k++) {
                int bone=skin.bones()[j][k];float weight=skin.weights()[j][k];if(weight<=0||bone<0||bone>=matrices.length)continue;
                Matrix4f transform=matrices[bone];position.fma(weight,transform.transformPosition(temp.set(source[0],source[1],source[2])));normal.fma(weight,normals[bone].transform(temp.set(source[3],source[4],source[5])));total+=weight;
            }
            if(total>0){position.div(total);if(normal.lengthSquared()>1e-12f)normal.normalize();out[0]=position.x;out[1]=position.y;out[2]=position.z;out[3]=normal.x;out[4]=normal.y;out[5]=normal.z;}
            vertices[j]=out;
        }
        int at=0;for(int[] face:mesh.faces())for(int j=1;j+1<face.length;j++)for(int index:new int[]{face[0],face[j],face[j+1]}){float[] v=vertices[index];cached.vertices[at++]=v[0];cached.vertices[at++]=v[1];cached.vertices[at++]=v[2];cached.vertices[at++]=v[6];cached.vertices[at++]=v[7];cached.vertices[at++]=v[3];cached.vertices[at++]=v[4];cached.vertices[at++]=v[5];}
        cached.mesh=mesh;cached.pose=pose;return cached.vertices;
    }
    static Matrix4f matrix(RbxCFrame f) { return new Matrix4f(f.r00,f.r10,f.r20,0,f.r01,f.r11,f.r21,0,f.r02,f.r12,f.r22,0,f.x,f.y,f.z,1); }
}
