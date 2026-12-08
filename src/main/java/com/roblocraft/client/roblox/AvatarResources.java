package com.roblocraft.client.roblox;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.avatar.*;
import com.roblocraft.roblox.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

public final class AvatarResources implements AutoCloseable {
    /** The dynamic head's face skinning: per triangle corner four driven joint indices (-1 stays on the rigid head) and weights, plus the skin matrices of the last pose. */
    private static final class Face {
        final FacsRig rig;final int[] joints;final float[] weights;final Matrix4f[] skin;float[] last;
        Face(FacsRig rig,int[] joints,float[] weights){this.rig=rig;this.joints=joints;this.weights=weights;skin=new Matrix4f[rig.joints.length];}
    }
    /** Skinned meshes carry, per triangle corner, four R15 part indices and weights; their vertices are in rest rig space. */
    private record Mesh(float[] vertices,ResourceLocation texture,int[] skinParts,float[] skinWeights,float[] scratch,Face face,Look look,boolean cull,int anchor) {
        Mesh(float[] vertices,ResourceLocation texture,Look look,boolean cull){this(vertices,texture,null,null,null,null,look,cull,-1);}
    }
    private static final Map<String,Mesh> MESHES=new HashMap<>();
    private static int serial;
    /** FACS control values the head being drawn is posed with, or null for the neutral face. Set by the renderer around one avatar's parts. */
    public static float[] faceValues;
    public final AvatarDefinition definition;
    private final List<String> names=new ArrayList<>();
    private final List<ResourceLocation> textures=new ArrayList<>();
    public AvatarResources(BuiltAvatar avatar) {
        List<AvatarDefinition.Part> parts=new ArrayList<>();int generation=++serial;
        try {
            var uploaded=new IdentityHashMap<java.awt.image.BufferedImage,ResourceLocation>();
            for(int i=0;i<avatar.pieces().size();i++) {
                var piece=avatar.pieces().get(i);String name="runtime/"+generation+"/"+i;
                var image=piece.texture();var surface=piece.surface();ResourceLocation texture=uploaded.get(image);
                boolean maps=surface.normal()!=null||surface.specular()!=null;
                if(texture==null||!avatar.isR15()||maps) {
                    var nativeImage=nativeImage(image);
                    texture=ResourceLocation.fromNamespaceAndPath("roblocraft",name);
                    Minecraft.getInstance().getTextureManager().register(texture,maps?new AvatarTexture(nativeImage,surface.normal()==null?null:nativeImage(surface.normal()),surface.specular()==null?null:nativeImage(surface.specular())):new DynamicTexture(nativeImage));
                    textures.add(texture);uploaded.put(image,texture);
                    long visible=0,semi=0;for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int a=image.getRGB(x,y)>>>24;if(a>0){visible++;if(a<255)semi++;}}AvatarRenderType.alpha(texture,visible==0?0f:(float)semi/visible);
                }
                ResourceLocation glow=null;
                if(surface.glow()!=null){glow=ResourceLocation.fromNamespaceAndPath("roblocraft",name+"/glow");Minecraft.getInstance().getTextureManager().register(glow,new DynamicTexture(nativeImage(surface.glow())));textures.add(glow);}
                var look=surface.plain()?Look.NONE:new Look(surface.transparency(),surface.reflectance(),surface.neon(),surface.gloss(),surface.metalness(),glow);
                float[] data=piece.mesh()==null?ObjMesh.get(piece.stock()).vertices():vertices(piece.mesh());
                Mesh mesh=piece.skin()!=null&&piece.mesh()!=null?skinned(piece,data,texture,look):piece.face()!=null&&piece.mesh()!=null?faced(piece,data,texture,look):new Mesh(data,texture,look,piece.mesh()!=null);
                MESHES.put(name,mesh);names.add(name);
                parts.add(new AvatarDefinition.Part(piece.part(),name,name,piece.color(),piece.local()));
            }
            List<AvatarDefinition.Effect> effects=new ArrayList<>();
            for(int i=0;i<avatar.effects().size();i++){
                var e=avatar.effects().get(i);ResourceLocation fx=null;
                if(e.texture()!=null){fx=ResourceLocation.fromNamespaceAndPath("roblocraft","runtime/"+generation+"/fx"+i);boolean additive=e.props().has("LightEmission")&&e.props().get("LightEmission").getAsFloat()>.3f;
                var fxImage=nativeImage(e.texture());
                // Additive particles ignore texture alpha (the blend adds the color), so the color is premultiplied by it.
                if(additive)for(int y=0;y<fxImage.getHeight();y++)for(int x=0;x<fxImage.getWidth();x++){int px=fxImage.getPixelRGBA(x,y);int a=px>>>24;fxImage.setPixelRGBA(x,y,a<<24|((px>>16&255)*a/255)<<16|((px>>8&255)*a/255)<<8|((px&255)*a/255));}
                Minecraft.getInstance().getTextureManager().register(fx,new DynamicTexture(fxImage));textures.add(fx);}
                effects.add(new AvatarDefinition.Effect(e.part(),e.local(),e.kind(),e.props(),fx));
            }
            definition=new AvatarDefinition((int)avatar.userId(),List.copyOf(parts),avatar.r15(),List.copyOf(effects));
        }catch(RuntimeException e){close();throw e;}
    }
    /** ARGB to the byte order NativeImage keeps its pixels in. */
    private static NativeImage nativeImage(java.awt.image.BufferedImage image){
        var out=new NativeImage(image.getWidth(),image.getHeight(),false);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int argb=image.getRGB(x,y);out.setPixelRGBA(x,y,(argb&0xff00ff00)|(argb>>16&255)|(argb&255)<<16);}
        return out;
    }
    /** Triangle corner data (position, uv, normal). Vertices without a file normal (Draco meshes carry none) get smooth normals: angle weighted over the faces that share the position and lie within a crease angle, so seams stay closed and hard edges stay hard. */
    private static float[] vertices(RbxMesh mesh) {
        float[][] source=mesh.vertices();int[][] faces=mesh.faces();boolean[] missing=new boolean[source.length];boolean any=false;
        for(int i=0;i<source.length;i++){var v=source[i];if(v[3]*v[3]+v[4]*v[4]+v[5]*v[5]<1e-12f){missing[i]=true;any=true;}}
        Vector3f[] faceNormal=new Vector3f[faces.length];Map<Long,List<int[]>> welded=new HashMap<>();
        if(any){
            for(int f=0;f<faces.length;f++){
                float[] a=source[faces[f][0]],b=source[faces[f][1]],c=source[faces[f][2]];
                faceNormal[f]=new Vector3f(b[0]-a[0],b[1]-a[1],b[2]-a[2]).cross(c[0]-a[0],c[1]-a[1],c[2]-a[2]);
                for(int k=0;k<3;k++)if(missing[faces[f][k]]){var v=source[faces[f][k]];welded.computeIfAbsent(weld(v),x->new ArrayList<>()).add(new int[]{f,k});}
            }
        }
        float[] data=new float[faces.length*24];int o=0;var n=new Vector3f();
        for(int f=0;f<faces.length;f++)for(int k=0;k<3;k++){
            int index=faces[f][k];var v=source[index];n.set(v[3],v[4],v[5]);
            if(missing[index])n.set(smooth(source,faces,faceNormal,welded.get(weld(v)),f));
            if(n.lengthSquared()<1e-12f)n.set(0,1,0);else n.normalize();
            data[o++]=v[0];data[o++]=v[1];data[o++]=v[2];data[o++]=v[6];data[o++]=v[7];data[o++]=n.x;data[o++]=n.y;data[o++]=n.z;
        }
        return data;
    }
    private static long weld(float[] v){return ((long)Math.round(v[0]*2000)&0x1fffff)<<42|((long)Math.round(v[1]*2000)&0x1fffff)<<21|(long)Math.round(v[2]*2000)&0x1fffff;}
    private static final float CREASE=(float)Math.cos(Math.toRadians(62));
    private static Vector3f smooth(float[][] source,int[][] faces,Vector3f[] faceNormal,List<int[]> around,int face) {
        var sum=new Vector3f();var own=new Vector3f(faceNormal[face]);if(own.lengthSquared()<1e-18f)return sum;own.normalize();
        if(around==null)return own;
        var other=new Vector3f();
        for(var corner:around){
            var g=faceNormal[corner[0]];float length=g.length();if(length<1e-9f)continue;other.set(g).div(length);if(other.dot(own)<CREASE)continue;
            // Corner angle at this vertex of that face.
            var f=faces[corner[0]];float[] p=source[f[corner[1]]],q=source[f[(corner[1]+1)%3]],r=source[f[(corner[1]+2)%3]];
            Vector3f e1=new Vector3f(q[0]-p[0],q[1]-p[1],q[2]-p[2]).normalize(),e2=new Vector3f(r[0]-p[0],r[1]-p[1],r[2]-p[2]).normalize();
            float angle=(float)Math.acos(Math.clamp(e1.dot(e2),-1f,1f));sum.add(other.x*angle,other.y*angle,other.z*angle);
        }
        return sum.lengthSquared()<1e-12f?own:sum;
    }
    private static Mesh skinned(BuiltAvatar.Piece piece,float[] data,ResourceLocation texture,Look look) {
        var faces=piece.mesh().faces();int[] parts=new int[faces.length*12];float[] weights=new float[faces.length*12];int o=0;
        for(var face:faces)for(int index:face){for(int k=0;k<4;k++){parts[o]=piece.skin().parts()[index][k];weights[o++]=piece.skin().weights()[index][k];}}
        return new Mesh(data,texture,parts,weights,new float[data.length],null,look,true,anchor(parts,weights));
    }
    private static int anchor(int[] parts,float[] weights){
        float[] total=new float[R15Rig.PARTS];float all=0;
        for(int i=0;i<parts.length;i++)if(weights[i]>0&&parts[i]>=0&&parts[i]<R15Rig.PARTS){total[parts[i]]+=weights[i];all+=weights[i];}
        int torso=total[R15Rig.UPPER_TORSO]>=total[R15Rig.LOWER_TORSO]?R15Rig.UPPER_TORSO:R15Rig.LOWER_TORSO;
        if(total[torso]>=.05f*all)return torso;
        int best=0;for(int i=1;i<total.length;i++)if(total[i]>total[best])best=i;
        return best;
    }
    /** The dynamic head: per corner joints and weights for the FACS skin. */
    private static Mesh faced(BuiltAvatar.Piece piece,float[] data,ResourceLocation texture,Look look) {
        var faces=piece.mesh().faces();var rig=piece.face();int[] joints=new int[faces.length*12];float[] weights=new float[faces.length*12];int o=0;
        for(var face:faces)for(int index:face){for(int k=0;k<4;k++){joints[o]=rig.vertexJoints[index][k];weights[o++]=rig.vertexWeights[index][k];}}
        return new Mesh(data,texture,null,null,new float[data.length],new Face(rig,joints,weights),look,true,-1);
    }
    /** The head vertices posed by the current face values: every corner is blended between the skin matrices of the joints it is weighted to. */
    private static float[] posed(Mesh mesh,float[] values) {
        var face=mesh.face();
        if(face.last!=null&&Arrays.equals(face.last,values))return mesh.scratch();
        face.rig.skin(values,face.skin);
        float[] src=mesh.vertices(),dst=mesh.scratch();var v=new Vector3f();var n=new Vector3f();
        for(int c=0,count=src.length/8;c<count;c++){
            int i=c*8,k=c*4;float px=0,py=0,pz=0,nx=0,ny=0,nz=0;
            for(int j=0;j<4;j++){
                float w=face.weights[k+j];if(w<=0)continue;int joint=face.joints[k+j];
                if(joint<0||face.skin[joint]==null){px+=w*src[i];py+=w*src[i+1];pz+=w*src[i+2];nx+=w*src[i+5];ny+=w*src[i+6];nz+=w*src[i+7];continue;}
                var m=face.skin[joint];m.transformPosition(src[i],src[i+1],src[i+2],v);px+=w*v.x;py+=w*v.y;pz+=w*v.z;m.transformDirection(src[i+5],src[i+6],src[i+7],n);nx+=w*n.x;ny+=w*n.y;nz+=w*n.z;
            }
            float len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);if(len<1e-6f){nx=src[i+5];ny=src[i+6];nz=src[i+7];len=1;}
            dst[i]=px;dst[i+1]=py;dst[i+2]=pz;dst[i+3]=src[i+3];dst[i+4]=src[i+4];dst[i+5]=nx/len;dst[i+6]=ny/len;dst[i+7]=nz/len;
        }
        face.last=values.clone();return dst;
    }
    /** Bounds of a registered or stock mesh after {@code local}, as min x, y, z then max x, y, z; vertices below {@code floorY} are ignored (null when nothing is left). Self View frames the head and its hats with it. */
    public static float[] meshBounds(String name,Matrix4f local,float floorY){
        Mesh mesh=MESHES.get(name);float[] data=mesh!=null?mesh.vertices():ObjMesh.get(name.equals("box")?"classic_0":name).vertices();
        float[] out={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};var v=new Vector3f();boolean any=false;
        for(int i=0;i+2<data.length;i+=8){local.transformPosition(data[i],data[i+1],data[i+2],v);if(v.y<floorY)continue;any=true;out[0]=Math.min(out[0],v.x);out[1]=Math.min(out[1],v.y);out[2]=Math.min(out[2],v.z);out[3]=Math.max(out[3],v.x);out[4]=Math.max(out[4],v.y);out[5]=Math.max(out[5],v.z);}
        return any?out:null;
    }
    public static boolean skinned(String name){Mesh mesh=MESHES.get(name);return mesh!=null&&mesh.skinParts()!=null;}
    /** Layered clothing: every vertex is blended between the posed R15 parts it is weighted to. */
    public static void renderSkinned(AvatarDefinition definition,org.joml.Matrix4f[] pose,PoseStack stack,MultiBufferSource buffers,int light,float alpha,int tint) {
        org.joml.Matrix4f[] skin=null;var inverse=definition.layout().restInverse();var v=new Vector3f();var n=new Vector3f();
        for(var part:definition.parts()){
            if(part.index()!=BuiltAvatar.SKINNED)continue;Mesh mesh=MESHES.get(part.mesh());if(mesh==null||mesh.skinParts()==null)continue;
            if(skin==null){skin=new org.joml.Matrix4f[R15Rig.PARTS];for(int i=0;i<R15Rig.PARTS;i++)skin[i]=new org.joml.Matrix4f(pose[i]).mul(inverse[i]);}
            float[] src=mesh.vertices(),dst=mesh.scratch();
            for(int c=0,count=src.length/8;c<count;c++){
                int i=c*8,k=c*4;float px=0,py=0,pz=0,nx=0,ny=0,nz=0;
                for(int j=0;j<4;j++){float w=mesh.skinWeights()[k+j];if(w<=0)continue;var m=skin[mesh.skinParts()[k+j]];
                    m.transformPosition(src[i],src[i+1],src[i+2],v);px+=w*v.x;py+=w*v.y;pz+=w*v.z;m.transformDirection(src[i+5],src[i+6],src[i+7],n);nx+=w*n.x;ny+=w*n.y;nz+=w*n.z;}
                float len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);if(len<1e-6f){nx=0;ny=1;nz=0;len=1;}
                dst[i]=px;dst[i+1]=py;dst[i+2]=pz;dst[i+3]=src[i+3];dst[i+4]=src[i+4];dst[i+5]=nx/len;dst[i+6]=ny/len;dst[i+7]=nz/len;
            }
            int color=part.color();float r=(color>>16&255)/255f*(tint>>16&255)/255f,g=(color>>8&255)/255f*(tint>>8&255)/255f,b=(color&255)/255f*(tint&255)/255f;
            VertexLighting.cullBack=mesh.cull();
            try {VertexLighting.mesh(dst,mesh.texture(),stack,buffers,light,r,g,b,alpha,mesh.look());}
            finally {VertexLighting.cullBack=false;}
        }
    }
    public static void renderClothing(AvatarDefinition definition,int index,PoseStack stack,MultiBufferSource buffers,int light) {
        for(var part:definition.parts()){
            if(part.index()!=BuiltAvatar.SKINNED)continue;Mesh mesh=MESHES.get(part.mesh());if(mesh==null||mesh.anchor()!=index)continue;
            int color=part.color();
            stack.pushPose();stack.mulPose(definition.layout().restInverse()[index]);
            VertexLighting.cullBack=mesh.cull();
            try {VertexLighting.mesh(mesh.vertices(),mesh.texture(),stack,buffers,light,(color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,1,mesh.look());}
            finally {VertexLighting.cullBack=false;stack.popPose();}
        }
    }
    public static boolean render(String name,AvatarDefinition.Part part,PoseStack stack,MultiBufferSource buffers,int light,float alpha,int tint) {
        return render(name,part,stack,buffers,light,alpha,tint,-1);
    }
    public static boolean render(String name,AvatarDefinition.Part part,PoseStack stack,MultiBufferSource buffers,int light,float alpha,int tint,int replace) {
        Mesh mesh=MESHES.get(name);if(mesh==null)return false;
        int color=replace>=0?replace:part.color();float r=(color>>16&255)/255f*(tint>>16&255)/255f,g=(color>>8&255)/255f*(tint>>8&255)/255f,b=(color&255)/255f*(tint&255)/255f;
        float[] vertices=mesh.vertices();
        if(mesh.face()!=null&&faceValues!=null&&!FacsRig.neutral(faceValues))vertices=posed(mesh,faceValues);
        VertexLighting.cullBack=mesh.cull();
        try {VertexLighting.mesh(vertices,mesh.texture(),stack,buffers,light,r,g,b,alpha,mesh.look());}
        finally {VertexLighting.cullBack=false;}
        return true;
    }

    @Override public void close(){for(String name:names)MESHES.remove(name);for(var texture:textures){Minecraft.getInstance().getTextureManager().release(texture);AvatarRenderType.forget(texture);}names.clear();textures.clear();}
}
