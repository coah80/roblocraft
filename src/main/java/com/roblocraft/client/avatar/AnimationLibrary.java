package com.roblocraft.client.avatar;

import com.google.gson.*;
import org.joml.Vector3f;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class AnimationLibrary {
    public record Frame(float time, Map<String,R6Rig.Pose> parts) {}
    public record Clip(boolean loop, float length, List<Frame> frames) {
        public Map<String,R6Rig.Pose> sample(float time) {
            float t = loop ? Math.max(0,time)%length : Math.clamp(time,0,length);
            Map<String,R6Rig.Pose> out=new HashMap<>();
            Set<String> keys=new HashSet<>();for(Frame f:frames)keys.addAll(f.parts.keySet());
            for(String key:keys){
                Frame a=null,b=null;
                for(Frame f:frames)if(f.parts.containsKey(key)){
                    if(a==null)a=f;
                    if(f.time<=t)a=f;
                    if(f.time>=t){b=f;break;}
                }
                if(b==null)b=a;
                float alpha=b.time==a.time?0:Math.clamp((t-a.time)/(b.time-a.time),0,1);
                out.put(key,R6Rig.Pose.interpolate(a.parts.get(key),b.parts.get(key),alpha));
            }
            return out;
        }
    }
    public static final Map<String,Clip> CLIPS=load();
    /** The same clips as the Animator's tracks play them: joints keyed by name, with the asset's priority (R6 tool swings are Idle, the rest Core). */
    public static final Map<String,RigClip> TRACKS=tracks();
    private static Map<String,RigClip> tracks() {
        try(var in=AnimationLibrary.class.getResourceAsStream("/assets/roblocraft/animations/r6.json")) {
            JsonObject root=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String,RigClip> out=new LinkedHashMap<>();
            root.entrySet().forEach(e->{
                JsonObject c=e.getValue().getAsJsonObject();Map<String,List<Float>> times=new LinkedHashMap<>();Map<String,List<R6Rig.Pose>> poses=new LinkedHashMap<>();
                for(JsonElement k:c.getAsJsonArray("keyframes")) {
                    JsonObject f=k.getAsJsonObject();float time=f.get("time").getAsFloat();
                    f.getAsJsonObject("parts").entrySet().forEach(p->{
                        JsonObject v=p.getValue().getAsJsonObject();JsonArray o=v.getAsJsonArray("offsetStuds");
                        times.computeIfAbsent(p.getKey(),x->new ArrayList<>()).add(time);
                        poses.computeIfAbsent(p.getKey(),x->new ArrayList<>()).add(R6Rig.Pose.fromMinecraft(v.get("xRot").getAsFloat(),v.get("yRot").getAsFloat(),v.get("zRot").getAsFloat(),new Vector3f(o.get(0).getAsFloat(),o.get(1).getAsFloat(),o.get(2).getAsFloat()),v.get("weight").getAsFloat()));
                    });
                }
                Map<String,float[]> t=new LinkedHashMap<>();Map<String,R6Rig.Pose[]> p=new LinkedHashMap<>();
                times.forEach((part,list)->{float[] a=new float[list.size()];for(int i=0;i<a.length;i++)a[i]=list.get(i);t.put(part,a);p.put(part,poses.get(part).toArray(new R6Rig.Pose[0]));});
                int priority=switch(c.has("priority")?c.get("priority").getAsString():"Core"){case "Idle"->RigClip.IDLE;case "Movement"->RigClip.MOVEMENT;case "Action"->RigClip.ACTION;default->RigClip.CORE;};
                out.put(e.getKey(),RigClip.ofParts(e.getKey(),c.get("loop").getAsBoolean(),priority,c.get("length").getAsFloat(),t,p));
            });return Collections.unmodifiableMap(out);
        } catch(IOException e) {throw new UncheckedIOException(e);}
    }
    private static Map<String,Clip> load() {
        try(var in=AnimationLibrary.class.getResourceAsStream("/assets/roblocraft/animations/r6.json")) {
            JsonObject root=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String,Clip> out=new LinkedHashMap<>();
            root.entrySet().forEach(e->{
                JsonObject c=e.getValue().getAsJsonObject();List<Frame> frames=new ArrayList<>();
                for(JsonElement k:c.getAsJsonArray("keyframes")) {
                    JsonObject f=k.getAsJsonObject();Map<String,R6Rig.Pose> parts=new HashMap<>();
                    f.getAsJsonObject("parts").entrySet().forEach(p->{
                        JsonObject v=p.getValue().getAsJsonObject();JsonArray o=v.getAsJsonArray("offsetStuds");
                        parts.put(p.getKey(),R6Rig.Pose.fromMinecraft(v.get("xRot").getAsFloat(),v.get("yRot").getAsFloat(),v.get("zRot").getAsFloat(),new Vector3f(o.get(0).getAsFloat(),o.get(1).getAsFloat(),o.get(2).getAsFloat()),v.get("weight").getAsFloat()));
                    });frames.add(new Frame(f.get("time").getAsFloat(),Map.copyOf(parts)));
                }
                out.put(e.getKey(),new Clip(c.get("loop").getAsBoolean(),c.get("length").getAsFloat(),List.copyOf(frames)));
            });return Collections.unmodifiableMap(out);
        } catch(IOException e) {throw new UncheckedIOException(e);}
    }
    public static String resolve(String name) {
        if(CLIPS.containsKey(name)) return name;
        String suffix=switch(name) {
            case "idle", "idle_a"->"idle_a_180435571";case "idle_b"->"idle_b_180435792";
            case "walk", "run"->"walk_180426354";case "fall"->"fall_180436148";case "climb"->"climb_180436334";
            case "dance1"->"dance1_182435998";case "dance2"->"dance2_182436842";case "dance3"->"dance3_182436935";
            case "toolnone"->"toolnone_182393478";default->null;
        };
        return suffix!=null?suffix:CLIPS.keySet().stream().filter(k->k.startsWith(name+"_")).findFirst().orElse(null);
    }
}
