package com.roblocraft.client.avatar;

import com.roblocraft.roblox.RbxModel;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * CurveAnimation assets (modern UGC animation packs and emotes): a Folder tree named after the rig's joints, each folder holding a Vector3Curve "Position" and an
 * EulerRotationCurve or RotationCurve "Rotation", a "FaceControls" folder of FACS FloatCurves under the head, and MarkerCurves. Curves are decoded and evaluated like the engine's
 * ValueCurve (RobloxStudioBeta FloatCurve::GetValueAtTime 0x144f92b60, RotationCurve 0x144f62100, key lookup 0x145386ea0): key times are int32 ticks of 1/2400 s, every key
 * starts a Constant, Linear or Cubic segment, and cubic segments are Hermite with the start key's right tangent and the end key's left tangent (tangents are per second).
 */
final class CurveAnimation {
    static final float TICKS_PER_SECOND=2400;
    private static final int MAX_KEYS=200_000,MAX_FOLDERS=512;
    private static final int[][] ORDERS={{0,1,2},{0,2,1},{1,2,0},{1,0,2},{2,0,1},{2,1,0}};

    /** The tick of a time in seconds, rounded half away from zero like the engine's lookup. */
    private static int tick(float t){return (int)(t*TICKS_PER_SECOND+(t<0?-.5:.5));}

    /** Shared key timing: sorted ticks and the segment lookup. */
    private abstract static class Timed {
        final int[] ticks;final byte[] mode;
        Timed(int[] ticks,byte[] mode){this.ticks=ticks;this.mode=mode;}
        int size(){return ticks.length;}
        int last(){return ticks.length==0?0:ticks[ticks.length-1];}
        /** The key {@code hi} ending the segment that holds {@code t} (the one starting at {@code hi-1}): the first key after it, the last key for times past the end and the second for times before the start. */
        int segmentEnd(float t){
            int n=ticks.length,key=tick(t),idx=0,high=n;
            while(idx<high){int mid=(idx+high)>>>1;if(ticks[mid]>key)high=mid;else idx=mid+1;}
            return idx==n?n-1:Math.max(idx,1);
        }
        /** The segment length in seconds. */
        float span(int hi){return (ticks[hi]-ticks[hi-1])/TICKS_PER_SECOND;}
        /** The 0..1 position of {@code t} inside the segment ending at {@code hi}. */
        float fraction(int hi,float t){
            float length=span(hi);return length<=0?1:Math.clamp((t-ticks[hi-1]/TICKS_PER_SECOND)/length,0f,1f);
        }
    }

    /** FloatCurve: one number over time (a position axis, an Euler angle or a FACS control). */
    static final class FloatCurve extends Timed {
        private final float[] value,left,right;
        private FloatCurve(int[] ticks,byte[] mode,float[] value,float[] left,float[] right){super(ticks,mode);this.value=value;this.left=left;this.right=right;}
        RigClip.Curve raw(){return new RigClip.Curve(ticks,mode,value,left,right);}
        static FloatCurve fromRaw(RigClip.Curve c){return new FloatCurve(c.ticks(),c.mode(),c.value(),c.left(),c.right());}
        /** The curve's value at a time in seconds, NaN for a curve without keys. */
        float at(float t){
            int n=size();if(n==0)return Float.NaN;if(n==1)return value[0];
            int hi=segmentEnd(t),lo=hi-1;float f=fraction(hi,t);
            return switch(mode[lo]){
                case 0 -> f<1?value[lo]:value[hi];
                case 1 -> f*value[hi]+(1-f)*value[lo];
                default -> {
                    float f2=f*f,f3=f2*f,dt=span(hi);
                    yield (2*f3-3*f2+1)*value[lo]+(f3-2*f2+f)*dt*right[lo]+(3*f2-2*f3)*value[hi]+(f3-f2)*dt*left[hi];
                }
            };
        }
    }

    /** RotationCurve: a quaternion over time; Linear is slerp, Cubic slerps along a Hermite eased parameter, Constant steps. */
    static final class QuatCurve extends Timed {
        private final Quaternionf[] value;private final float[] left,right;
        private QuatCurve(int[] ticks,byte[] mode,Quaternionf[] value,float[] left,float[] right){super(ticks,mode);this.value=value;this.left=left;this.right=right;}
        RigClip.Curve raw(){
            float[] flat=new float[value.length*4];
            for(int i=0;i<value.length;i++){flat[i*4]=value[i].x;flat[i*4+1]=value[i].y;flat[i*4+2]=value[i].z;flat[i*4+3]=value[i].w;}
            return new RigClip.Curve(ticks,mode,flat,left,right);
        }
        static QuatCurve fromRaw(RigClip.Curve c){
            Quaternionf[] value=new Quaternionf[c.ticks().length];
            for(int i=0;i<value.length;i++)value[i]=new Quaternionf(c.value()[i*4],c.value()[i*4+1],c.value()[i*4+2],c.value()[i*4+3]);
            return new QuatCurve(c.ticks(),c.mode(),value,c.left(),c.right());
        }
        Quaternionf at(float t){
            int n=size();if(n==0)return new Quaternionf();if(n==1)return new Quaternionf(value[0]);
            int hi=segmentEnd(t),lo=hi-1;float f=fraction(hi,t);
            switch(mode[lo]){
                case 0: return new Quaternionf(f<1?value[lo]:value[hi]);
                case 1: return new Quaternionf(value[lo]).slerp(value[hi],f);
                default:
                    float f2=f*f,f3=f2*f,dt=span(hi);
                    return new Quaternionf(value[lo]).slerp(value[hi],(f3-2*f2+f)*dt*right[lo]+(3*f2-2*f3)+(f3-f2)*dt*left[hi]);
            }
        }
    }

    /** One joint's Position and Rotation curves (null channels stay at zero / identity). */
    record Track(FloatCurve[] position,FloatCurve[] euler,int order,QuatCurve quat) {
        R6Rig.Pose sample(float t){
            var offset=new Vector3f(axis(position[0],t),axis(position[1],t),axis(position[2],t));
            Quaternionf rotation;
            if(quat!=null)rotation=quat.at(t);
            else{
                rotation=new Quaternionf();var angles=new float[]{axis(euler[0],t),axis(euler[1],t),axis(euler[2],t)};
                for(int a:ORDERS[order])switch(a){case 0->rotation.rotateX(angles[0]);case 1->rotation.rotateY(angles[1]);default->rotation.rotateZ(angles[2]);}
            }
            return new R6Rig.Pose(offset,rotation.normalize(),1);
        }
        int last(){int last=quat==null?0:quat.last();for(var c:position)if(c!=null)last=Math.max(last,c.last());for(var c:euler)if(c!=null)last=Math.max(last,c.last());return last;}
        private static float axis(FloatCurve curve,float t){if(curve==null)return 0;float v=curve.at(t);return Float.isNaN(v)?0:v;}
    }

    // ---- ValuesAndTimes blobs ----
    private static ByteBuffer blob(Object value) throws IOException {
        if(!(value instanceof String s))throw new IOException("Invalid curve data: no ValuesAndTimes");
        return ByteBuffer.wrap(s.getBytes(StandardCharsets.ISO_8859_1)).order(ByteOrder.LITTLE_ENDIAN);
    }
    private static int count(ByteBuffer b) throws IOException {int n=b.getInt();if(n<0||n>MAX_KEYS)throw new IOException("Invalid curve key count");return n;}
    private static float finite(float v) throws IOException {if(!Float.isFinite(v))throw new IOException("Invalid curve value");return v;}
    private static float tangent(float v){return Float.isFinite(v)?v:0;}
    /** The timing block after the keys: version 1, a count equal to the key count, then int32 ticks. */
    private static int[] times(ByteBuffer b,int n) throws IOException {
        int version=b.getInt(),count=count(b);if(version!=1||count!=n)throw new IOException("Invalid curve timing data");
        int[] ticks=new int[n];for(int i=0;i<n;i++)ticks[i]=b.getInt();return ticks;
    }
    private static int[] order(int[] ticks){
        Integer[] index=new Integer[ticks.length];for(int i=0;i<index.length;i++)index[i]=i;
        Arrays.sort(index,Comparator.comparingInt(i->ticks[i]));int[] out=new int[index.length];for(int i=0;i<out.length;i++)out[i]=index[i];return out;
    }
    private static boolean sorted(int[] ticks){for(int i=1;i<ticks.length;i++)if(ticks[i]<ticks[i-1])return false;return true;}

    /** FloatCurve.ValuesAndTimes: versions 0 (int32 interpolation) and 1 or 2 (interpolation byte and flag byte), then value and both tangents per key. */
    static FloatCurve floatCurve(Object data) throws IOException {
        var b=blob(data);
        try{
            int version=b.getInt();if(version<0||version>2)throw new IOException("Invalid FloatCurve version");
            int n=count(b);byte[] mode=new byte[n];float[] value=new float[n],left=new float[n],right=new float[n];
            for(int i=0;i<n;i++){
                if(version==0)mode[i]=(byte)b.getInt();else{mode[i]=b.get();b.get();}
                value[i]=finite(b.getFloat());left[i]=tangent(b.getFloat());right[i]=tangent(b.getFloat());
            }
            int[] ticks=times(b,n);
            if(!sorted(ticks)){int[] o=order(ticks);ticks=pick(ticks,o);mode=pick(mode,o);value=pick(value,o);left=pick(left,o);right=pick(right,o);}
            return new FloatCurve(ticks,mode,value,left,right);
        }catch(BufferUnderflowException e){throw new IOException("Invalid FloatCurve data",e);}
    }

    /** RotationCurve.ValuesAndTimes: version 0 (int32 interpolation) or 1 (one byte, interpolation in its low two bits), then a quaternion and both tangents per key. */
    static QuatCurve quatCurve(Object data) throws IOException {
        var b=blob(data);
        try{
            int version=b.getInt();if(version<0||version>1)throw new IOException("Invalid RotationCurve version");
            int n=count(b);byte[] mode=new byte[n];Quaternionf[] value=new Quaternionf[n];float[] left=new float[n],right=new float[n];
            for(int i=0;i<n;i++){
                mode[i]=version==0?(byte)b.getInt():(byte)(b.get()&3);
                var q=new Quaternionf(finite(b.getFloat()),finite(b.getFloat()),finite(b.getFloat()),finite(b.getFloat()));
                float length=(float)Math.sqrt(q.x*q.x+q.y*q.y+q.z*q.z+q.w*q.w);value[i]=length>1e-6f?q.normalize():new Quaternionf();
                left[i]=tangent(b.getFloat());right[i]=tangent(b.getFloat());
            }
            int[] ticks=times(b,n);
            if(!sorted(ticks)){int[] o=order(ticks);ticks=pick(ticks,o);mode=pick(mode,o);value=pick(value,o);left=pick(left,o);right=pick(right,o);}
            return new QuatCurve(ticks,mode,value,left,right);
        }catch(BufferUnderflowException e){throw new IOException("Invalid RotationCurve data",e);}
    }

    /** MarkerCurve.ValuesAndTimes: version 2, a count, one NUL-terminated name per marker, then the timing block. Returns the tick of the last marker (0 without markers). */
    private static int markerEnd(Object data) throws IOException {
        var b=blob(data);
        try{
            if(b.getInt()!=2)throw new IOException("Invalid MarkerCurve version");
            int n=count(b);for(int i=0;i<n;i++)while(b.get()!=0);
            int[] ticks=times(b,n);return n==0?0:Arrays.stream(ticks).max().getAsInt();
        }catch(BufferUnderflowException e){throw new IOException("Invalid MarkerCurve data",e);}
    }

    private static int[] pick(int[] a,int[] o){int[] r=new int[o.length];for(int i=0;i<o.length;i++)r[i]=a[o[i]];return r;}
    private static byte[] pick(byte[] a,int[] o){byte[] r=new byte[o.length];for(int i=0;i<o.length;i++)r[i]=a[o[i]];return r;}
    private static float[] pick(float[] a,int[] o){float[] r=new float[o.length];for(int i=0;i<o.length;i++)r[i]=a[o[i]];return r;}
    private static Quaternionf[] pick(Quaternionf[] a,int[] o){Quaternionf[] r=new Quaternionf[o.length];for(int i=0;i<o.length;i++)r[i]=a[o[i]];return r;}

    // ---- the instance tree ----
    private static RbxModel.Node child(RbxModel.Node parent,String className,String name){
        for(var c:parent.children)if(c.className.equals(className)&&(name==null||c.name().equals(name)))return c;
        return null;
    }
    private static FloatCurve[] axes(RbxModel.Node curve) throws IOException {
        var out=new FloatCurve[3];if(curve==null)return out;
        String[] names={"X","Y","Z"};
        for(int i=0;i<3;i++){var c=child(curve,"FloatCurve",names[i]);if(c==null)continue;var f=floatCurve(c.properties.get("ValuesAndTimes"));if(f.size()>0)out[i]=f;}
        return out;
    }
    private static boolean any(FloatCurve[] curves){for(var c:curves)if(c!=null)return true;return false;}
    /** A folder's joint track, or null when it animates neither position nor rotation. */
    private static Track track(RbxModel.Node folder) throws IOException {
        var position=axes(child(folder,"Vector3Curve","Position"));
        FloatCurve[] euler=new FloatCurve[3];int order=0;QuatCurve quat=null;
        var rotation=child(folder,"EulerRotationCurve","Rotation");
        if(rotation!=null){euler=axes(rotation);if(rotation.properties.get("RotationOrder") instanceof Number n&&n.intValue()>=0&&n.intValue()<ORDERS.length)order=n.intValue();}
        else{
            var q=child(folder,"RotationCurve","Rotation");
            if(q!=null){var curve=quatCurve(q.properties.get("ValuesAndTimes"));if(curve.size()>0)quat=curve;}
        }
        if(!any(position)&&!any(euler)&&quat==null)return null;
        return new Track(position,euler,order,quat);
    }

    /** Builds the clip of a CurveAnimation node: joint tracks by folder name, FACS curves from the head's FaceControls folder, length from the last key or marker. */
    static RigClip parse(RbxModel.Node animation,String fallbackName) throws IOException {
        Map<String,Track> tracks=new LinkedHashMap<>();Map<String,FloatCurve> face=new LinkedHashMap<>();int end=0,folders=0;
        Deque<RbxModel.Node> stack=new ArrayDeque<>();
        for(int i=animation.children.size()-1;i>=0;i--){
            var c=animation.children.get(i);
            if(c.className.equals("MarkerCurve"))end=Math.max(end,markerEnd(c.properties.get("ValuesAndTimes")));
            else if(c.className.equals("Folder"))stack.push(c);
        }
        while(!stack.isEmpty()){
            var folder=stack.pop();if(++folders>MAX_FOLDERS)throw new IOException("Invalid CurveAnimation: too many folders");
            String name=folder.name();
            if(name.equals("FaceControls")){
                for(var c:folder.children)if(c.className.equals("FloatCurve")){var curve=floatCurve(c.properties.get("ValuesAndTimes"));if(curve.size()>0){face.putIfAbsent(c.name(),curve);end=Math.max(end,curve.last());}}
                continue;
            }
            var track=name.equals("HumanoidRootPart")?null:track(folder);
            if(track!=null&&tracks.putIfAbsent(name,track)==null)end=Math.max(end,track.last());
            for(int i=folder.children.size()-1;i>=0;i--){var c=folder.children.get(i);if(c.className.equals("Folder"))stack.push(c);}
        }
        if(tracks.isEmpty()&&face.isEmpty())throw new IOException("CurveAnimation has no curves");
        String name=Objects.toString(animation.properties.get("Name"),fallbackName);
        return RigClip.ofCurves(name==null||name.isEmpty()||name.equals("?")?fallbackName:name,Boolean.TRUE.equals(animation.properties.get("Loop")),end/TICKS_PER_SECOND,
            RigClip.priority(animation.properties.get("Priority") instanceof Number n?n.longValue():1000),tracks,face);
    }
}
