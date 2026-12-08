package com.roblocraft.roblox;

import com.roblocraft.client.avatar.R15Rig;
import java.io.*;
import java.util.*;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The dynamic head's facial rig: the mesh FACS block (ControlsToJointDriver) plus the bone skinning of the head mesh.
 * Evaluation follows the engine: the 50 FaceControls values become a pose vector (the mesh's controls, then the two and three control
 * correctives as products of their controls), each of the six joint matrices is blended linearly by that vector, and a joint's local
 * transform is the translation (tx, ty, tz) with the rotation Rz(rz) * Ry(ry) * Rx(rx) of the blended Euler angles (degrees).
 */
public final class FacsRig {
    /** FacsActionUnit, in enum order: the names of the FaceControls properties and of NumberPose curves in animations. */
    public static final String[] UNITS={"ChinRaiserUpperLip","ChinRaiser","FlatPucker","Funneler","LowerLipSuck","LipPresser","LipsTogether","MouthLeft","MouthRight","Pucker",
        "UpperLipSuck","LeftCheekPuff","LeftDimpler","LeftLipCornerDown","LeftLowerLipDepressor","LeftLipCornerPuller","LeftLipStretcher","LeftUpperLipRaiser","RightCheekPuff","RightDimpler",
        "RightLipCornerDown","RightLowerLipDepressor","RightLipCornerPuller","RightLipStretcher","RightUpperLipRaiser","JawDrop","JawLeft","JawRight","Corrugator","LeftBrowLowerer",
        "LeftOuterBrowRaiser","LeftNoseWrinkler","LeftInnerBrowRaiser","RightBrowLowerer","RightOuterBrowRaiser","RightInnerBrowRaiser","RightNoseWrinkler","EyesLookDown","EyesLookLeft","EyesLookUp",
        "EyesLookRight","LeftCheekRaiser","LeftEyeUpperLidRaiser","LeftEyeClosed","RightCheekRaiser","RightEyeUpperLidRaiser","RightEyeClosed","TongueDown","TongueOut","TongueUp"};
    private static final Map<String,Integer> UNIT_INDEX=new HashMap<>();
    private static final Map<String,String> SHORT=new HashMap<>();
    static {
        for(int i=0;i<UNITS.length;i++)UNIT_INDEX.put(UNITS[i],i);
        String[][] center={{"COR","Corrugator"},{"CR","ChinRaiser"},{"CRUL","ChinRaiserUpperLip"},{"ELD","EyesLookDown"},{"ELL","EyesLookLeft"},{"ELR","EyesLookRight"},{"ELU","EyesLookUp"},{"FN","Funneler"},{"FP","FlatPucker"},{"JD","JawDrop"},{"JL","JawLeft"},{"JR","JawRight"},
            {"LLS","LowerLipSuck"},{"LP","LipPresser"},{"LPT","LipsTogether"},{"ML","MouthLeft"},{"MR","MouthRight"},{"PK","Pucker"},{"TD","TongueDown"},{"TO","TongueOut"},{"TU","TongueUp"},{"ULS","UpperLipSuck"}};
        for(var e:center)SHORT.put("c_"+e[0],e[1]);
        String[][] side={{"BL","BrowLowerer"},{"CHP","CheekPuff"},{"CHR","CheekRaiser"},{"DM","Dimpler"},{"EC","EyeClosed"},{"EULR","EyeUpperLidRaiser"},{"IBR","InnerBrowRaiser"},{"LCD","LipCornerDown"},{"LCP","LipCornerPuller"},{"LLD","LowerLipDepressor"},{"LS","LipStretcher"},{"NW","NoseWrinkler"},{"OBR","OuterBrowRaiser"},{"ULR","UpperLipRaiser"}};
        for(var e:side){SHORT.put("l_"+e[0],"Left"+e[1]);SHORT.put("r_"+e[0],"Right"+e[1]);}
    }
    public static int unit(String name){return UNIT_INDEX.getOrDefault(name,-1);}

    /** Names of the driven joints (bones of the head mesh). */
    public final String[] joints;
    /** Per driven joint: bind CFrame in mesh space (x, y, z, then rotation rows). */
    public final float[][] bind;
    /** Per mesh control column: the FacsActionUnit it answers to, -1 when the name is not one of the 50. */
    private final int[] controlUnit;
    private final int controls,poses;
    private final int[][] pairs,triples;
    private final float[][] matrices;
    /** Per mesh vertex: up to four (driven joint index or -1, weight). Weight left on bones that FACS does not drive stays with the rigid head. */
    public final int[][] vertexJoints;
    public final float[][] vertexWeights;

    public FacsRig(String[] joints,float[][] bind,String[] controlNames,int poses,int[][] pairs,int[][] triples,float[][] matrices,int[][] vertexJoints,float[][] vertexWeights){
        this.joints=joints;this.bind=bind;this.controls=controlNames.length;this.poses=poses;this.pairs=pairs;this.triples=triples;this.matrices=matrices;this.vertexJoints=vertexJoints;this.vertexWeights=vertexWeights;
        controlUnit=new int[controls];
        for(int i=0;i<controls;i++){String full=SHORT.getOrDefault(controlNames[i],controlNames[i]);controlUnit[i]=UNIT_INDEX.getOrDefault(full,-1);}
        this.controlNames=controlNames;
    }
    private final String[] controlNames;

    /** Builds the rig of a mesh that carries FACS data and bone skinning; null when either is missing or no bone matches a driven joint. */
    public static FacsRig of(RbxMesh mesh){
        var facs=mesh.facs();var skin=mesh.skin();if(facs==null||skin==null)return null;
        int[] byBone=new int[skin.names().length];Arrays.fill(byBone,-1);float[][] bind=new float[facs.joints().length][];int matched=0;
        for(int j=0;j<facs.joints().length;j++)for(int b=0;b<skin.names().length;b++)if(skin.names()[b].equals(facs.joints()[j])){byBone[b]=j;bind[j]=skin.bind()[b];matched++;break;}
        if(matched==0)return null;
        for(int j=0;j<bind.length;j++)if(bind[j]==null)bind[j]=new float[]{0,0,0,1,0,0,0,1,0,0,0,1};
        int nv=mesh.vertices().length;int[][] joints=new int[nv][4];float[][] weights=new float[nv][4];
        for(int v=0;v<nv;v++)for(int k=0;k<4;k++){int bone=skin.bones()[v][k];joints[v][k]=bone>=0&&bone<byBone.length?byBone[bone]:-1;weights[v][k]=skin.weights()[v][k];}
        return new FacsRig(facs.joints(),bind,facs.controls(),facs.poses(),facs.pairs(),facs.triples(),facs.matrices(),joints,weights);
    }

    private final Matrix4f world=new Matrix4f(),local=new Matrix4f();
    private final Matrix3f rotation=new Matrix3f();
    /** Skin matrices (mesh space, driven joint posed minus its bind pose) for the 50 control values, written into {@code out} (one per driven joint). */
    public synchronized void skin(float[] unitValues,Matrix4f[] out){
        float[] w=new float[poses];
        for(int c=0;c<controls;c++){int u=controlUnit[c];if(u>=0)w[c]=Math.clamp(unitValues[u],0f,1f);}
        for(int i=0;i<pairs.length;i++)w[controls+i]=w[pairs[i][0]]*w[pairs[i][1]];
        for(int i=0;i<triples.length;i++)w[controls+pairs.length+i]=w[triples[i][0]]*w[triples[i][1]]*w[triples[i][2]];
        for(int j=0;j<joints.length;j++){
            float[] v=new float[6];
            for(int m=0;m<6;m++){float sum=0;int base=j*poses;float[] matrix=matrices[m];for(int p=0;p<poses;p++)if(w[p]!=0)sum+=matrix[base+p]*w[p];v[m]=sum;}
            float rx=(float)Math.toRadians(v[3]),ry=(float)Math.toRadians(v[4]),rz=(float)Math.toRadians(v[5]);
            local.identity().translation(v[0],v[1],v[2]).rotateZ(rz).rotateY(ry).rotateX(rx);
            var bindWorld=R15Rig.cframe(bind[j]);
            if(out[j]==null)out[j]=new Matrix4f();
            out[j].set(bindWorld).mul(local).mul(world.set(bindWorld).invert());
        }
    }
    /** True when every control is at zero, so the head can use its rest vertices. */
    public static boolean neutral(float[] unitValues){for(float v:unitValues)if(v>1e-4f)return false;return true;}

    // ---- cache ----
    public void write(DataOutputStream out) throws IOException {
        out.writeInt(joints.length);for(int j=0;j<joints.length;j++){out.writeUTF(joints[j]);for(float f:bind[j])out.writeFloat(f);}
        out.writeInt(controls);for(String c:controlNames)out.writeUTF(c);
        out.writeInt(poses);out.writeInt(pairs.length);for(var p:pairs){out.writeShort(p[0]);out.writeShort(p[1]);}out.writeInt(triples.length);for(var t:triples){out.writeShort(t[0]);out.writeShort(t[1]);out.writeShort(t[2]);}
        for(var m:matrices)for(float f:m)out.writeFloat(f);
        out.writeInt(vertexJoints.length);for(int v=0;v<vertexJoints.length;v++)for(int k=0;k<4;k++){out.writeShort(vertexJoints[v][k]);out.writeFloat(vertexWeights[v][k]);}
    }
    /** Reads a rig written by {@link #write}; every count is bounded, every index checked against what it indexes and every float finite, since the data may come from another player. */
    public static FacsRig read(DataInputStream in) throws IOException {
        int nj=in.readInt();if(nj<0||nj>128)throw new IOException("Bad FACS cache");String[] joints=new String[nj];float[][] bind=new float[nj][12];
        for(int j=0;j<nj;j++){joints[j]=name(in);for(int i=0;i<12;i++)bind[j][i]=finite(in.readFloat());}
        int nc=in.readInt();if(nc<0||nc>128)throw new IOException("Bad FACS cache");String[] controls=new String[nc];for(int i=0;i<nc;i++)controls[i]=name(in);
        int poses=in.readInt(),np=in.readInt();if(poses<0||poses>1024||np<0||np>1024)throw new IOException("Bad FACS cache");int[][] pairs=new int[np][2];for(var p:pairs){p[0]=in.readUnsignedShort();p[1]=in.readUnsignedShort();if(p[0]>=poses||p[1]>=poses)throw new IOException("Bad FACS cache");}
        int nt=in.readInt();if(nt<0||nt>1024)throw new IOException("Bad FACS cache");int[][] triples=new int[nt][3];for(var t:triples){t[0]=in.readUnsignedShort();t[1]=in.readUnsignedShort();t[2]=in.readUnsignedShort();if(t[0]>=poses||t[1]>=poses||t[2]>=poses)throw new IOException("Bad FACS cache");}
        if(nc+np+nt>poses)throw new IOException("Bad FACS cache");
        float[][] matrices=new float[6][nj*poses];for(var m:matrices)for(int i=0;i<m.length;i++)m[i]=finite(in.readFloat());
        int nv=in.readInt();if(nv<0||nv>200000)throw new IOException("Bad FACS cache");int[][] vj=new int[nv][4];float[][] vw=new float[nv][4];
        for(int v=0;v<nv;v++)for(int k=0;k<4;k++){int id=in.readShort();if(id<-1||id>=nj)throw new IOException("Bad FACS cache");float w=in.readFloat();if(!(w>=0&&w<=1))throw new IOException("Bad FACS cache");vj[v][k]=id;vw[v][k]=w;}
        return new FacsRig(joints,bind,controls,poses,pairs,triples,matrices,vj,vw);
    }
    private static String name(DataInputStream in) throws IOException {String s=in.readUTF();if(s.length()>64)throw new IOException("Bad FACS cache");return s;}
    private static float finite(float f) throws IOException {if(!Float.isFinite(f)||Math.abs(f)>1e6f)throw new IOException("Bad FACS cache");return f;}
}
