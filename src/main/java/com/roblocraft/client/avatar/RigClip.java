package com.roblocraft.client.avatar;

import com.roblocraft.roblox.RbxModel;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.IOException;
import java.util.*;

/** One animation clip (a KeyframeSequence or a CurveAnimation): per-joint pose tracks keyed by the part the joint moves. */
public final class RigClip {
    /** AnimationPriority, lowest first. Core (engine value 1000) is the lowest of all. */
    public static final int CORE=-1,IDLE=0,MOVEMENT=1,ACTION=2,ACTION2=3,ACTION3=4,ACTION4=5;
    private record Track(float[] times,float[] pos,float[] rot,byte[] style,byte[] direction,float[] weight) {}
    private final Map<String,Track> tracks;
    /** FACS control curves (FaceControls NumberPose keyframes), by FacsActionUnit name; empty for clips without a face track. */
    private Map<String,FaceTrack> face=Map.of();
    /** Joint tracks and FACS controls of a CurveAnimation, which are curves evaluated at any time instead of keyframes (a clip has either keyframe or curve data). */
    private Map<String,CurveAnimation.Track> curves=Map.of();
    private Map<String,CurveAnimation.FloatCurve> faceCurves=Map.of();
    private Set<String> partNames=Set.of(),faceNames=Set.of();
    private record FaceTrack(float[] times,float[] values,byte[] style,byte[] direction) {}
    public final String name;
    public final boolean loop;
    public final float length;
    public final int priority;
    private RigClip(String name,boolean loop,float length,int priority,Map<String,Track> tracks){this.name=name;this.loop=loop;this.length=length;this.priority=priority;this.tracks=tracks;partNames=tracks.keySet();}
    public Set<String> parts(){return partNames;}
    public RigClip rename(Map<String,String> names){
        Map<String,Track> next=new LinkedHashMap<>();tracks.forEach((part,track)->next.put(names.getOrDefault(part,part),track));
        var clip=new RigClip(name,loop,length,priority,next);clip.face=face;clip.faceNames=faceNames;clip.faceCurves=faceCurves;
        if(!curves.isEmpty()){Map<String,CurveAnimation.Track> renamed=new LinkedHashMap<>();curves.forEach((part,track)->renamed.put(names.getOrDefault(part,part),track));clip.curves=Collections.unmodifiableMap(renamed);clip.partNames=clip.curves.keySet();}
        return clip;
    }
    public boolean hasFace(){return !faceNames.isEmpty();}
    public boolean isEmpty(){return partNames.isEmpty()&&faceNames.isEmpty();}
    public Set<String> faceControls(){return faceNames;}
    /** The value of a FACS control curve at a time in seconds (clamped to its first and last key, eased like poses), or NaN when the clip does not animate that control. */
    public float faceValue(String control,float time){
        float t=wrap(time);var curve=faceCurves.get(control);
        if(curve!=null){float v=curve.at(t);return Float.isNaN(v)?v:Math.clamp(v,0f,1f);}
        var track=face.get(control);if(track==null)return Float.NaN;int n=track.times.length,hi=Arrays.binarySearch(track.times,t);
        if(hi<0)hi=-hi-1;else return track.values[hi];
        if(hi==0)return track.values[0];if(hi>=n)return track.values[n-1];
        int lo=hi-1;float span=track.times[hi]-track.times[lo],alpha=span<=0?1:(t-track.times[lo])/span;alpha=Easing.apply(track.style[hi],track.direction[hi],alpha);
        return track.values[lo]+(track.values[hi]-track.values[lo])*alpha;
    }
    public static int priority(long engineValue){return engineValue==1000?CORE:(int)Math.clamp(engineValue,IDLE,ACTION4);}

    public Map<String,R6Rig.Pose> sample(float time){
        Map<String,R6Rig.Pose> out=new HashMap<>();float t=wrap(time);
        for(var e:tracks.entrySet())out.put(e.getKey(),sample(e.getValue(),t));
        for(var e:curves.entrySet())out.put(e.getKey(),e.getValue().sample(t));
        return out;
    }
    public R6Rig.Pose sample(String part,float time){
        var track=tracks.get(part);if(track!=null)return sample(track,wrap(time));
        var curve=curves.get(part);return curve==null?null:curve.sample(wrap(time));
    }
    private float wrap(float time){return loop&&length>0?(time%length+length)%length:Math.clamp(time,0,length);}
    private static R6Rig.Pose sample(Track track,float t){
        int n=track.times.length,hi=Arrays.binarySearch(track.times,t);
        if(hi<0)hi=-hi-1;else if(hi<n-1&&track.times[hi]==t)return pose(track,hi);
        if(hi==0)return pose(track,0);
        if(hi>=n)return pose(track,n-1);
        int lo=hi-1;float span=track.times[hi]-track.times[lo];float alpha=span<=0?1:(t-track.times[lo])/span;
        alpha=Easing.apply(track.style[hi],track.direction[hi],alpha);
        var a=pose(track,lo);var b=pose(track,hi);
        return new R6Rig.Pose(new Vector3f(a.offset()).lerp(b.offset(),alpha),new Quaternionf(a.rotation()).slerp(b.rotation(),alpha),a.weight()+(b.weight()-a.weight())*alpha);
    }
    private static R6Rig.Pose pose(Track track,int i){return new R6Rig.Pose(new Vector3f(track.pos[i*3],track.pos[i*3+1],track.pos[i*3+2]),new Quaternionf(track.rot[i*4],track.rot[i*4+1],track.rot[i*4+2],track.rot[i*4+3]),track.weight[i]);}

    /** Builds a clip from already-sampled keyframes (used by fixtures and tests). */
    public static RigClip of(String name,boolean loop,int priority,float[] times,Map<String,R6Rig.Pose[]> poses){
        Map<String,Track> tracks=new LinkedHashMap<>();
        poses.forEach((part,list)->{int n=list.length;float[] pos=new float[n*3],rot=new float[n*4],weight=new float[n];
            for(int i=0;i<n;i++){pos[i*3]=list[i].offset().x;pos[i*3+1]=list[i].offset().y;pos[i*3+2]=list[i].offset().z;rot[i*4]=list[i].rotation().x;rot[i*4+1]=list[i].rotation().y;rot[i*4+2]=list[i].rotation().z;rot[i*4+3]=list[i].rotation().w;weight[i]=list[i].weight();}
            tracks.put(part,new Track(Arrays.copyOf(times,n),pos,rot,new byte[n],new byte[n],weight));});
        return new RigClip(name,loop,times.length==0?0:times[times.length-1],priority,tracks);
    }

    /** Builds a clip whose joints each have their own keyframe times (the R6 animation JSON keys only the joints a keyframe moves). */
    public static RigClip ofParts(String name,boolean loop,int priority,float length,Map<String,float[]> times,Map<String,R6Rig.Pose[]> poses){
        Map<String,Track> tracks=new LinkedHashMap<>();
        poses.forEach((part,list)->{int n=list.length;float[] pos=new float[n*3],rot=new float[n*4],weight=new float[n];
            for(int i=0;i<n;i++){pos[i*3]=list[i].offset().x;pos[i*3+1]=list[i].offset().y;pos[i*3+2]=list[i].offset().z;rot[i*4]=list[i].rotation().x;rot[i*4+1]=list[i].rotation().y;rot[i*4+2]=list[i].rotation().z;rot[i*4+3]=list[i].rotation().w;weight[i]=list[i].weight();}
            tracks.put(part,new Track(times.get(part),pos,rot,new byte[n],new byte[n],weight));});
        return new RigClip(name,loop,length,priority,tracks);
    }

    public record KeyJoint(String part,float[] times,float[] pos,float[] rot,byte[] style,byte[] direction,float[] weight) {}
    public record KeyFace(String control,float[] times,float[] values,byte[] style,byte[] direction) {}
    public record Curve(int[] ticks,byte[] mode,float[] value,float[] left,float[] right) {}
    public record CurveJoint(String part,Curve[] position,Curve[] euler,int order,Curve quat) {}
    public record CurveFace(String control,Curve curve) {}
    public record Raw(String name,boolean loop,float length,int priority,List<KeyJoint> keyJoints,List<KeyFace> keyFaces,List<CurveJoint> curveJoints,List<CurveFace> curveFaces) {}

    public Raw raw(){
        List<KeyJoint> keyJoints=new ArrayList<>();List<KeyFace> keyFaces=new ArrayList<>();List<CurveJoint> curveJoints=new ArrayList<>();List<CurveFace> curveFaces=new ArrayList<>();
        for(var e:tracks.entrySet()){var t=e.getValue();keyJoints.add(new KeyJoint(e.getKey(),t.times,t.pos,t.rot,t.style,t.direction,t.weight));}
        for(var e:face.entrySet()){var t=e.getValue();keyFaces.add(new KeyFace(e.getKey(),t.times,t.values,t.style,t.direction));}
        for(var e:curves.entrySet()){
            var t=e.getValue();Curve[] position=new Curve[3],euler=new Curve[3];
            for(int i=0;i<3;i++){position[i]=t.position()[i]==null?null:t.position()[i].raw();euler[i]=t.euler()[i]==null?null:t.euler()[i].raw();}
            curveJoints.add(new CurveJoint(e.getKey(),position,euler,t.order(),t.quat()==null?null:t.quat().raw()));
        }
        for(var e:faceCurves.entrySet())curveFaces.add(new CurveFace(e.getKey(),e.getValue().raw()));
        return new Raw(name,loop,length,priority,keyJoints,keyFaces,curveJoints,curveFaces);
    }

    public static RigClip fromRaw(Raw raw){
        if(!raw.curveJoints().isEmpty()||!raw.curveFaces().isEmpty()){
            Map<String,CurveAnimation.Track> curves=new LinkedHashMap<>();Map<String,CurveAnimation.FloatCurve> face=new LinkedHashMap<>();
            for(var j:raw.curveJoints()){
                var position=new CurveAnimation.FloatCurve[3];var euler=new CurveAnimation.FloatCurve[3];
                for(int i=0;i<3;i++){position[i]=j.position()[i]==null?null:CurveAnimation.FloatCurve.fromRaw(j.position()[i]);euler[i]=j.euler()[i]==null?null:CurveAnimation.FloatCurve.fromRaw(j.euler()[i]);}
                curves.put(j.part(),new CurveAnimation.Track(position,euler,j.order(),j.quat()==null?null:CurveAnimation.QuatCurve.fromRaw(j.quat())));
            }
            for(var f:raw.curveFaces())face.put(f.control(),CurveAnimation.FloatCurve.fromRaw(f.curve()));
            return ofCurves(raw.name(),raw.loop(),raw.length(),raw.priority(),curves,face);
        }
        Map<String,Track> tracks=new LinkedHashMap<>();
        for(var j:raw.keyJoints())tracks.put(j.part(),new Track(j.times(),j.pos(),j.rot(),j.style(),j.direction(),j.weight()));
        var clip=new RigClip(raw.name(),raw.loop(),raw.length(),raw.priority(),tracks);
        Map<String,FaceTrack> faceTracks=new LinkedHashMap<>();
        for(var f:raw.keyFaces())faceTracks.put(f.control(),new FaceTrack(f.times(),f.values(),f.style(),f.direction()));
        clip.face=faceTracks.isEmpty()?Map.of():Collections.unmodifiableMap(faceTracks);clip.faceNames=clip.face.keySet();
        return clip;
    }

    static RigClip ofCurves(String name,boolean loop,float length,int priority,Map<String,CurveAnimation.Track> curves,Map<String,CurveAnimation.FloatCurve> face){
        var clip=new RigClip(name,loop,length,priority,Map.of());
        clip.curves=Collections.unmodifiableMap(curves);clip.faceCurves=Collections.unmodifiableMap(face);
        clip.partNames=clip.curves.keySet();clip.faceNames=clip.faceCurves.keySet();
        return clip;
    }

    public RigClip mapParts(java.util.function.Function<String,String> names){
        Map<String,Track> next=new LinkedHashMap<>();
        tracks.forEach((part,track)->{String mapped=names.apply(part);if(mapped!=null&&!mapped.isEmpty())next.put(mapped,track);});
        Map<String,CurveAnimation.Track> nextCurves=new LinkedHashMap<>();
        curves.forEach((part,track)->{String mapped=names.apply(part);if(mapped!=null&&!mapped.isEmpty())nextCurves.put(mapped,track);});
        if(next.isEmpty()&&nextCurves.isEmpty())return null;
        var clip=new RigClip(name,loop,length,priority,next);
        clip.face=face;clip.faceNames=faceNames;clip.faceCurves=faceCurves;
        if(!nextCurves.isEmpty()){clip.curves=Collections.unmodifiableMap(nextCurves);if(next.isEmpty())clip.partNames=clip.curves.keySet();}
        return clip;
    }

    public static RigClip parse(byte[] data,String fallbackName) throws IOException {
        var nodes=RbxModel.all(RbxModel.parse(data));
        var curveAnimation=nodes.stream().filter(n->n.className.equals("CurveAnimation")).findFirst();
        if(curveAnimation.isPresent()&&nodes.stream().noneMatch(n->n.className.equals("KeyframeSequence")))return CurveAnimation.parse(curveAnimation.get(),fallbackName);
        RbxModel.Node sequence=nodes.stream().filter(n->n.className.equals("KeyframeSequence")).findFirst().orElseThrow(()->new IOException("Not a KeyframeSequence"));
        return parse(sequence,fallbackName);
    }
    public static RigClip parse(RbxModel.Node sequence,String fallbackName) throws IOException {
        List<RbxModel.Node> keyframes=new ArrayList<>(sequence.children.stream().filter(n->n.className.equals("Keyframe")).toList());
        keyframes.sort(Comparator.comparingDouble(n->number(n.properties.get("Time"),0)));
        Map<String,List<float[]>> raw=new LinkedHashMap<>(),rawFace=new LinkedHashMap<>();float length=0;
        for(var keyframe:keyframes){
            float time=(float)number(keyframe.properties.get("Time"),0);length=Math.max(length,time);
            Deque<RbxModel.Node> stack=new ArrayDeque<>(keyframe.children);
            while(!stack.isEmpty()){
                var node=stack.pop();stack.addAll(node.children);
                if(node.className.equals("NumberPose")&&node.properties.get("Value") instanceof Number value&&node.parent!=null&&node.parent.name().equals("FaceControls")){
                    rawFace.computeIfAbsent(node.name(),k->new ArrayList<>()).add(new float[]{time,value.floatValue(),(float)number(node.properties.get("EasingStyle"),0),(float)number(node.properties.get("EasingDirection"),0)});
                    continue;
                }
                if(!node.className.equals("Pose")||!(node.properties.get("CFrame") instanceof double[] cf)||cf.length<12)continue;
                String part=node.name();if(part.equals("HumanoidRootPart"))continue;
                float[] row=new float[12];
                var rotation=new Matrix3f();for(int r=0;r<3;r++)for(int c=0;c<3;c++)rotation.set(c,r,(float)cf[3+r*3+c]);
                var q=new Quaternionf().setFromUnnormalized(rotation).normalize();
                row[0]=time;row[1]=(float)cf[0];row[2]=(float)cf[1];row[3]=(float)cf[2];row[4]=q.x;row[5]=q.y;row[6]=q.z;row[7]=q.w;
                row[8]=(float)number(node.properties.get("EasingStyle"),0);row[9]=(float)number(node.properties.get("EasingDirection"),0);row[10]=(float)number(node.properties.get("Weight"),1);
                raw.computeIfAbsent(part,k->new ArrayList<>()).add(row);
            }
        }
        // An authored empty sequence is valid ("Empty Default Mood" is how a mood asks for no face); keyframes without any pose are not.
        if(raw.isEmpty()&&rawFace.isEmpty()&&!keyframes.isEmpty())throw new IOException("KeyframeSequence has no poses");
        Map<String,Track> tracks=new LinkedHashMap<>();
        raw.forEach((part,rows)->{int n=rows.size();float[] times=new float[n],pos=new float[n*3],rot=new float[n*4],weight=new float[n];byte[] style=new byte[n],direction=new byte[n];
            for(int i=0;i<n;i++){var row=rows.get(i);times[i]=row[0];System.arraycopy(row,1,pos,i*3,3);System.arraycopy(row,4,rot,i*4,4);style[i]=(byte)row[8];direction[i]=(byte)row[9];weight[i]=row[10];}
            tracks.put(part,new Track(times,pos,rot,style,direction,weight));});
        String name=Objects.toString(sequence.properties.get("Name"),fallbackName);
        var clip=new RigClip(name==null||name.isEmpty()||name.equals("?")?fallbackName:name,Boolean.TRUE.equals(sequence.properties.get("Loop")),length,priority((long)number(sequence.properties.get("Priority"),1000)),tracks);
        Map<String,FaceTrack> faceTracks=new LinkedHashMap<>();
        rawFace.forEach((control,rows)->{int n=rows.size();float[] times=new float[n],values=new float[n];byte[] style=new byte[n],direction=new byte[n];for(int i=0;i<n;i++){var row=rows.get(i);times[i]=row[0];values[i]=Math.clamp(row[1],0f,1f);style[i]=(byte)row[2];direction[i]=(byte)row[3];}faceTracks.put(control,new FaceTrack(times,values,style,direction));});
        clip.face=faceTracks.isEmpty()?Map.of():Collections.unmodifiableMap(faceTracks);clip.faceNames=clip.face.keySet();
        return clip;
    }
    private static double number(Object value,double fallback){return value instanceof Number n?n.doubleValue():fallback;}

    /** PoseEasingStyle/PoseEasingDirection. */
    static final class Easing {
        static float apply(int style,int direction,float t){
            t=Math.clamp(t,0,1);
            return switch(style){
                case 1 -> t>=1?1:0;
                case 2 -> direct(Easing::elastic,direction,t);
                case 3,5 -> direct(x->x*x*x,direction,t);
                case 4 -> direct(Easing::bounce,direction,t);
                default -> t;
            };
        }
        private interface Curve {float at(float t);}
        /** {@code in} is the curve itself; out and in-out mirror it. */
        private static float direct(Curve in,int direction,float t){
            return switch(direction){
                case 1 -> 1-in.at(1-t);
                case 2 -> t<.5f?in.at(t*2)/2:1-in.at((1-t)*2)/2;
                default -> in.at(t);
            };
        }
        private static float elastic(float t){if(t<=0||t>=1)return t;float c=(float)(2*Math.PI/3);return (float)(-Math.pow(2,10*t-10)*Math.sin((t*10-10.75)*c));}
        private static float bounce(float t){return 1-bounceOut(1-t);}
        private static float bounceOut(float t){
            float n=7.5625f,d=2.75f;
            if(t<1/d)return n*t*t;
            if(t<2/d){t-=1.5f/d;return n*t*t+.75f;}
            if(t<2.5f/d){t-=2.25f/d;return n*t*t+.9375f;}
            t-=2.625f/d;return n*t*t+.984375f;
        }
    }
}
