package com.roblocraft.client.avatar;

import com.google.gson.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** R15 humanoid rig: fixed part order, Motor6D joints derived from rig attachments, rest pose and animation posing. */
public final class R15Rig {
    public static final int HEAD=0,UPPER_TORSO=1,RIGHT_UPPER_ARM=2,LEFT_UPPER_ARM=3,RIGHT_UPPER_LEG=4,LEFT_UPPER_LEG=5,LOWER_TORSO=6,RIGHT_LOWER_ARM=7,RIGHT_HAND=8,LEFT_LOWER_ARM=9,LEFT_HAND=10,RIGHT_LOWER_LEG=11,RIGHT_FOOT=12,LEFT_LOWER_LEG=13,LEFT_FOOT=14,ROOT=15,PARTS=15;
    public static final String[] NAMES={"Head","UpperTorso","RightUpperArm","LeftUpperArm","RightUpperLeg","LeftUpperLeg","LowerTorso","RightLowerArm","RightHand","LeftLowerArm","LeftHand","RightLowerLeg","RightFoot","LeftLowerLeg","LeftFoot","HumanoidRootPart"};
    public static final String[] JOINTS={"Neck","Waist","RightShoulder","LeftShoulder","RightHip","LeftHip","Root","RightElbow","RightWrist","LeftElbow","LeftWrist","RightKnee","RightAnkle","LeftKnee","LeftAnkle"};
    public static final int[] PARENT={UPPER_TORSO,LOWER_TORSO,UPPER_TORSO,UPPER_TORSO,LOWER_TORSO,LOWER_TORSO,ROOT,RIGHT_UPPER_ARM,RIGHT_LOWER_ARM,LEFT_UPPER_ARM,LEFT_LOWER_ARM,RIGHT_UPPER_LEG,RIGHT_LOWER_LEG,LEFT_UPPER_LEG,LEFT_LOWER_LEG};
    /** Parents come before children. */
    public static final int[] ORDER={LOWER_TORSO,UPPER_TORSO,RIGHT_UPPER_LEG,LEFT_UPPER_LEG,HEAD,RIGHT_UPPER_ARM,LEFT_UPPER_ARM,RIGHT_LOWER_LEG,LEFT_LOWER_LEG,RIGHT_LOWER_ARM,LEFT_LOWER_ARM,RIGHT_FOOT,LEFT_FOOT,RIGHT_HAND,LEFT_HAND};
    public static final String[] LIMB={"torso","torso","rightarm","leftarm","rightleg","leftleg","torso","rightarm","rightarm","leftarm","leftarm","rightleg","rightleg","leftleg","leftleg"};
    private static final float[] IDENTITY_CFRAME={0,0,0,1,0,0,0,1,0,0,0,1};
    private static final Defaults DEFAULTS=defaults();
    public static final Layout DEFAULT=layout(new Override[PARTS],1,1,1,1);

    public static int index(String name){for(int i=0;i<NAMES.length;i++)if(NAMES[i].equals(name))return i;return -1;}
    public static String jointRigAttachment(int part){return part==ROOT?"":JOINTS[part]+"RigAttachment";}
    public static float[] defaultSize(int part){return DEFAULTS.sizes[part].clone();}
    public static Map<String,float[]> defaultAttachments(int part){var copy=new LinkedHashMap<String,float[]>();DEFAULTS.attachments[part].forEach((k,v)->copy.put(k,v.clone()));return copy;}
    public static long defaultMesh(int part){return DEFAULTS.meshIds[part];}
    public static float[] defaultInitialSize(int part){return DEFAULTS.initialSizes[part].clone();}
    public static Matrix4f cframe(float[] c){Matrix4f m=new Matrix4f();for(int r=0;r<3;r++)for(int k=0;k<3;k++)m.set(k,r,c[3+r*3+k]);return m.setTranslation(c[0],c[1],c[2]).assume(0);}
    public static float[] toCFrame(Matrix4f m){float[] c=new float[12];c[0]=m.m30();c[1]=m.m31();c[2]=m.m32();for(int r=0;r<3;r++)for(int k=0;k<3;k++)c[3+r*3+k]=m.get(k,r);return c;}

    /** A part replaced by an equipped body part package: its own size and attachments, in unscaled studs. */
    public record Override(float[] size,Map<String,float[]> attachments) {}
    private record Defaults(float[][] sizes,float[][] initialSizes,long[] meshIds,Map<String,float[]>[] attachments,float[][] c0,float[][] c1) {}

    @SuppressWarnings("unchecked")
    private static Defaults defaults() {
        try(var in=R15Rig.class.getResourceAsStream("/assets/roblocraft/avatar/r15/r15_rig.json")) {
            var root=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject();
            float[][] sizes=new float[16][],initial=new float[16][];long[] meshes=new long[16];Map<String,float[]>[] attachments=new Map[16];float[][] c0=new float[15][],c1=new float[15][];
            for(var element:root.getAsJsonArray("parts")){
                var o=element.getAsJsonObject();int part=index(o.get("name").getAsString());sizes[part]=floats(o.getAsJsonArray("size"));
                initial[part]=o.has("initialSize")?floats(o.getAsJsonArray("initialSize")):sizes[part];meshes[part]=o.has("meshId")?o.get("meshId").getAsLong():0;
                attachments[part]=new LinkedHashMap<>();for(var entry:o.getAsJsonObject("attachments").entrySet())attachments[part].put(entry.getKey(),floats(entry.getValue().getAsJsonArray()));
            }
            for(var element:root.getAsJsonArray("joints")){var o=element.getAsJsonObject();int child=index(o.get("child").getAsString());c0[child]=floats(o.getAsJsonArray("c0"));c1[child]=floats(o.getAsJsonArray("c1"));}
            return new Defaults(sizes,initial,meshes,attachments,c0,c1);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static float[] floats(JsonArray a){float[] out=new float[a.size()];for(int i=0;i<out.length;i++)out[i]=a.get(i).getAsFloat();return out;}

    /** Fully resolved, scaled geometry of one R15 avatar. All lengths in studs. */
    public static final class Layout {
        public final float[][] sizes=new float[16][];
        public final Map<String,float[]>[] attachments;
        public final float[][] c0=new float[15][],c1=new float[15][];
        public final float[][] scale=new float[16][];
        public final float rootHeight,height,headCenter,headTop,heightScale,headScale,hipHeight,cameraHeight;
        @SuppressWarnings("unchecked") private Layout(Override[] overrides,float[][] scales) {
            attachments=new Map[16];heightScale=scales[UPPER_TORSO][1];headScale=scales[HEAD][0];
            for(int p=0;p<16;p++){
                var o=p<overrides.length?overrides[p]:null;float[] s=scales[p].clone();scale[p]=s;
                float[] base=o!=null&&o.size()!=null?o.size():DEFAULTS.sizes[p];sizes[p]=new float[]{base[0]*s[0],base[1]*s[1],base[2]*s[2]};
                var map=new LinkedHashMap<String,float[]>();DEFAULTS.attachments[p].forEach((k,v)->map.put(k,v.clone()));
                if(o!=null&&o.attachments()!=null)o.attachments().forEach((k,v)->map.put(k,v.clone()));
                for(var v:map.values()){v[0]*=s[0];v[1]*=s[1];v[2]*=s[2];}
                attachments[p]=map;
            }
            for(int child=0;child<15;child++){
                int parent=PARENT[child];String name=jointRigAttachment(child);
                var a=attachments[parent].get(name);var b=attachments[child].get(name);
                if(a==null||b==null){a=scaled(DEFAULTS.c0[child],scale[parent]);b=scaled(DEFAULTS.c1[child],scale[child]);}
                c0[child]=a;c1[child]=b;
            }
            var root=c0[LOWER_TORSO].clone();root[1]=-sizes[ROOT][1]/2-(c0[LEFT_UPPER_LEG][1]-c1[LOWER_TORSO][1]);c0[LOWER_TORSO]=root;attachments[ROOT].put("RootRigAttachment",root.clone());
            // The avatar stands on its legs: an oversized hand or torso bundle part (banana, box, wings) must not decide where the ground is.
            var rest=pose(Map.of(),0);float low=Float.MAX_VALUE,high=-Float.MAX_VALUE;
            for(int p:new int[]{RIGHT_UPPER_LEG,LEFT_UPPER_LEG,RIGHT_LOWER_LEG,LEFT_LOWER_LEG,RIGHT_FOOT,LEFT_FOOT})low=Math.min(low,rest[p].m31()-sizes[p][1]/2);
            high=rest[HEAD].m31()+sizes[HEAD][1]/2;
            rootHeight=-low;height=high-low;headCenter=rest[HEAD].m31()-low;headTop=high-low;
            hipHeight=new Matrix4f(rest[LOWER_TORSO]).mul(cframe(c0[RIGHT_UPPER_LEG])).m31()-low;
            cameraHeight=rootHeight+1.5f+sizes[ROOT][1]/2-1;
        }
        private static float[] scaled(float[] cf,float[] s){float[] out=cf.clone();out[0]*=s[0];out[1]*=s[1];out[2]*=s[2];return out;}
        public Matrix4f attachment(int part,String name){var a=attachments[part].get(name);return a==null?null:cframe(a);}
        private Matrix4f[] restInverse;
        /** Inverse rest matrices (root at the origin): posed part matrix times this carries a rest-space vertex to the pose, the skin matrix of layered clothing. */
        public synchronized Matrix4f[] restInverse(){
            if(restInverse==null){var rest=pose(Map.of(),0);restInverse=new Matrix4f[PARTS];for(int i=0;i<PARTS;i++)restInverse[i]=new Matrix4f(rest[i]).invert();}
            return restInverse;
        }
        public Matrix4f joint0(int part){return cframe(c0[part]);}
        public Matrix4f joint1(int part){return cframe(c1[part]);}
        /** World matrices of all 16 parts (stud units, feet on y=0 when {@code root} is rootHeight). Animation poses are Motor6D transforms keyed by part name. */
        public Matrix4f[] pose(Map<String,R6Rig.Pose> animation){return pose(animation,rootHeight);}
        public Matrix4f[] pose(Map<String,R6Rig.Pose> animation,float root){
            Matrix4f[] out=new Matrix4f[16];out[ROOT]=new Matrix4f().translation(0,root,0);
            for(int child:ORDER){
                var pose=animation.get(NAMES[child]);Matrix4f transform=pose==null?new Matrix4f():new Matrix4f().translation(pose.offset()).rotate(pose.rotation());
                out[child]=R6Rig.motor(out[PARENT[child]],cframe(c0[child]),transform,cframe(c1[child]));
            }
            return out;
        }
        /** Matrix that tools are attached with: the hand's Grip attachment (arm bottom, forward-facing), the R15 equivalent of {@link R6Rig#grip}. */
        public Matrix4f grip(Matrix4f[] pose,boolean left){
            int hand=left?LEFT_HAND:RIGHT_HAND;var attachment=attachments[hand].get(left?"LeftGripAttachment":"RightGripAttachment");
            return attachment==null?new Matrix4f(pose[hand]).translate(0,-sizes[hand][1]/2,0).rotateX(-(float)Math.PI/2):new Matrix4f(pose[hand]).mul(cframe(attachment));
        }
        /** The six logical slots older code expects: head, torso, right arm, left arm, right leg, left leg. */
        public Matrix4f[] compat(Matrix4f[] pose){return new Matrix4f[]{pose[HEAD],pose[UPPER_TORSO],pose[RIGHT_UPPER_ARM],pose[LEFT_UPPER_ARM],pose[RIGHT_UPPER_LEG],pose[LEFT_UPPER_LEG]};}
        public JsonObject toJson(){
            var o=new JsonObject();var s=new JsonArray();for(var size:sizes)for(float v:size)s.add(v);o.add("sizes",s);
            var parts=new JsonArray();for(int p=0;p<16;p++){var m=new JsonObject();attachments[p].forEach((k,v)->{var a=new JsonArray();for(float f:v)a.add(f);m.add(k,a);});parts.add(m);}o.add("attachments",parts);
            var j0=new JsonArray();var j1=new JsonArray();for(int c=0;c<15;c++){var a=new JsonArray();for(float f:c0[c])a.add(f);j0.add(a);var b=new JsonArray();for(float f:c1[c])b.add(f);j1.add(b);}o.add("c0",j0);o.add("c1",j1);
            var sc=new JsonArray();for(var v:scale)for(float f:v)sc.add(f);o.add("scale",sc);
            return o;
        }
        public static Layout fromJson(JsonObject o){
            // Stored layouts keep scaled sizes/attachments verbatim; rebuilding through overrides with unit scale reproduces them.
            var sizes=o.getAsJsonArray("sizes");var parts=o.getAsJsonArray("attachments");var scale=o.getAsJsonArray("scale");Override[] overrides=new Override[16];
            for(int p=0;p<16;p++){
                float sx=scale.get(p*3).getAsFloat(),sy=scale.get(p*3+1).getAsFloat(),sz=scale.get(p*3+2).getAsFloat();
                float[] size={sizes.get(p*3).getAsFloat()/sx,sizes.get(p*3+1).getAsFloat()/sy,sizes.get(p*3+2).getAsFloat()/sz};
                var map=new LinkedHashMap<String,float[]>();for(var e:parts.get(p).getAsJsonObject().entrySet()){float[] f=floats(e.getValue().getAsJsonArray());f[0]/=sx;f[1]/=sy;f[2]/=sz;map.put(e.getKey(),f);}
                overrides[p]=new Override(size,map);
            }
            float[][] scales=new float[16][3];for(int p=0;p<16;p++)for(int k=0;k<3;k++)scales[p][k]=scale.get(p*3+k).getAsFloat();
            return new Layout(overrides,scales);
        }
    }
    public static Layout layout(Override[] overrides,float width,float height,float depth,float head){
        float[][] scales=new float[16][];for(int p=0;p<16;p++)scales[p]=p==HEAD?new float[]{head,head,head}:new float[]{width,height,depth};
        return new Layout(overrides,scales);
    }
    /** Per part scale vectors (the Rthro body type and proportion scaling gives every part its own). */
    public static Layout layout(Override[] overrides,float[][] scales){return new Layout(overrides,scales);}
}
