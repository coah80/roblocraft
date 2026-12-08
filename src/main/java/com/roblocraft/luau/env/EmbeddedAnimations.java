package com.roblocraft.luau.env;

import com.roblocraft.client.avatar.*;
import com.roblocraft.luau.env.types.*;
import com.roblocraft.roblox.RbxModel;
import java.util.*;
import org.joml.*;
import java.lang.Math;

public final class EmbeddedAnimations {
    private EmbeddedAnimations() {}
    record Registered(RigClip clip,List<FxRuntime.Cue> cues,Instance sequence) {}
    public static final class State {
        final Map<String,Registered> sequences=new LinkedHashMap<>();
        final Set<Instance> posed=Collections.newSetFromMap(new WeakHashMap<>());
        int sequence;
    }
    static void register(RbxEnv env) {
        for(String[] methods:new String[][]{{"KeyframeSequence","Keyframe","AddKeyframe","RemoveKeyframe","GetKeyframes"},{"Keyframe","PoseBase","AddPose","RemovePose","GetPoses"},{"Pose","PoseBase","AddSubPose","RemoveSubPose","GetSubPoses"},{"Keyframe","KeyframeMarker","AddMarker","RemoveMarker","GetMarkers"}}) {
            ClassDesc c=env.cls(methods[0]);String kind=methods[1];
            c.method(methods[2],(e,s,a) -> { Instance i=a.instance(1);if(!i.isA(kind))throw a.fail("Unable to cast Instance to %s",kind);i.setParent(s);return 0; });
            c.method(methods[3],(e,s,a) -> { Instance i=a.instance(1);if(!i.isA(kind))throw a.fail("Unable to cast Instance to %s",kind);if(i.parent==s)i.setParent(null);return 0; });
            c.method(methods[4],(e,s,a) -> Classes.pushList(e,a,s.children.stream().filter(i -> i.isA(kind)).toList()));
        }
        Visuals.stored(env.cls("PoseBase"),"Weight","float",1.0,Conv.FLOAT,true);
        Visuals.stored(env.cls("PoseBase"),"EasingStyle","PoseEasingStyle",RbxEnumItem.get("PoseEasingStyle","Linear"),PartClasses.enumConv("PoseEasingStyle"),true);
        Visuals.stored(env.cls("PoseBase"),"EasingDirection","PoseEasingDirection",RbxEnumItem.get("PoseEasingDirection","In"),PartClasses.enumConv("PoseEasingDirection"),true);
        ClassDesc provider=env.cls("KeyframeSequenceProvider");
        for(String method:List.of("RegisterKeyframeSequence","RegisterActiveKeyframeSequence"))provider.method(method,(e,s,a) -> {
            Instance sequence=a.instance(1);if(!sequence.isA("KeyframeSequence"))throw a.fail("Unable to cast Instance to KeyframeSequence");
            State state=e.visuals.animations;if(state.sequences.size()>=128)throw a.fail("Animation memory limit exceeded");
            ArrayList<Instance> all=new ArrayList<>();sequence.descendants(all);if(all.size()>4096)throw a.fail("Animation pose limit exceeded");
            Instance copy=sequence.cloneInstance();if(copy==null)throw a.fail("KeyframeSequence is not Archivable");
            try {
                RigClip clip=RigClip.parse(node(copy),copy.name());List<FxRuntime.Cue> cues=cues(copy);
                if(new com.google.gson.Gson().toJson(clip.raw()).getBytes(java.nio.charset.StandardCharsets.UTF_8).length>500000){copy.destroy();throw a.fail("Animation pose limit exceeded");}
                String id="active://"+ ++state.sequence;state.sequences.put(id,new Registered(clip,cues,copy));e.pins.add(copy.userdata(e));return a.push(id);
            } catch(java.io.IOException ex) {copy.destroy();throw a.fail("Invalid KeyframeSequence");}
        });
        provider.method("GetKeyframeSequenceAsync",(e,s,a) -> { Registered sequence=e.visuals.animations.sequences.get(a.string(1));if(sequence==null)throw a.fail("Invalid animation id '<error: unknown AssetId protocol>': ");return a.pushInstance(sequence.sequence.cloneInstance()); });
        provider.alias("GetKeyframeSequence","GetKeyframeSequenceAsync").alias("GetKeyframeSequenceById","GetKeyframeSequenceAsync");
        ClassDesc bone=env.cls("Bone");
        Visuals.stored(bone,"_AnimatedTransform","CFrame",RbxCFrame.IDENTITY,PartClasses.CFRAME,false);
        bone.members.put("Transform",new ClassDesc.Property("Transform","CFrame",(e,s) -> ApiCompat.luaValue(s.gen.getOrDefault("Transform",s.gen.getOrDefault("_AnimatedTransform",RbxCFrame.IDENTITY))),(e,s,v) -> {s.gen.put("Transform",v);s.changed("Transform",false);},PartClasses.CFRAME,true,false));
        bone.readonly("TransformedCFrame","CFrame",(e,s) -> local((FxInstance)s).toLua());
        bone.readonly("TransformedWorldCFrame","CFrame",(e,s) -> world((FxInstance)s).toLua());
    }
    public static RbxCFrame local(FxInstance bone) {
        Object transform=Visuals.get(bone,"Transform");
        return bone.frame.mul(transform instanceof RbxCFrame t?t:RbxCFrame.IDENTITY);
    }
    public static RbxCFrame world(FxInstance bone) {
        Instance parent=bone.parent();RbxCFrame base=parent instanceof FxInstance f&&f.isA("Bone")?world(f):parent instanceof FxInstance f&&f.isA("Attachment")?f.worldFrame():parent instanceof BasePart b?b.cframe:RbxCFrame.IDENTITY;
        return base.mul(bone.isA("Bone")?local(bone):bone.frame);
    }
    static RbxModel.Node node(Instance instance) {
        RbxModel.Node node=new RbxModel.Node(instance.className());node.properties.put("Name",instance.name());
        for(String name:List.of("Loop","Priority","Time","CFrame","Value","Weight","EasingStyle","EasingDirection")) {
            Object value=Visuals.get(instance,name);
            if(value instanceof RbxEnumItem item)value=(double)item.value;
            if(value instanceof RbxCFrame f)value=new double[]{f.x,f.y,f.z,f.r00,f.r01,f.r02,f.r10,f.r11,f.r12,f.r20,f.r21,f.r22};
            if(value!=null)node.properties.put(name,value);
        }
        for(Instance child:instance.children){RbxModel.Node copy=node(child);copy.parent=node;node.children.add(copy);}
        return node;
    }
    static List<FxRuntime.Cue> cues(Instance sequence) {
        ArrayList<FxRuntime.Cue> cues=new ArrayList<>();
        for(Instance key:sequence.children)if(key.isA("Keyframe")) {
            double time=Visuals.number(key,"Time",0);cues.add(new FxRuntime.Cue(time,key.name(),"",false));
            for(Instance marker:key.children)if(marker.isA("KeyframeMarker"))cues.add(new FxRuntime.Cue(time,marker.name(),Visuals.text(marker,"Value"),true));
        }
        cues.sort(Comparator.comparingDouble(FxRuntime.Cue::time));return List.copyOf(cues);
    }
    static void load(FxInstance track) {
        Registered animation=track.env.visuals.animations.sequences.get(track.animation.text("AnimationId"));
        if(animation==null)return;
        track.embeddedClip=animation.clip;track.timeline(animation.clip.length,animation.cues);
        track.poseClip=animation.clip;
        track.set("Looped",animation.clip.loop);track.set("Priority",RbxEnumItem.byValue("AnimationPriority",animation.clip.priority<0?1000:animation.clip.priority));
    }
    private record Contribution(int priority,float weight,R6Rig.Pose pose) {}
    static void step(RbxEnv env) {
        Map<Instance,Map<String,List<Contribution>>> roots=new IdentityHashMap<>();
        for(FxInstance track:new ArrayList<>(env.fx.tracks)) {
            if(track.poseClip==null||track.animator==null||(!track.playing&&!track.stopping)||track.weight<=0)continue;
            Instance controller=track.animator.parent(),root=controller==null?null:controller.parent();if(root==null)continue;
            Map<String,List<Contribution>> names=roots.computeIfAbsent(root,k -> new HashMap<>());
            int priority=track.value("Priority") instanceof RbxEnumItem item?RigClip.priority(item.value):RigClip.CORE;
            for(var entry:track.poseClip.sample((float)track.time).entrySet())names.computeIfAbsent(entry.getKey(),k -> new ArrayList<>()).add(new Contribution(priority,(float)track.weight*entry.getValue().weight(),entry.getValue()));
        }
        Set<Instance> posed=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var entry:roots.entrySet()) {
            ArrayList<Instance> descendants=new ArrayList<>();entry.getKey().descendants(descendants);
            for(Instance i:descendants) {
                String name=i instanceof Joints.Motor6D m&&m.part1()!=null?m.part1().name():i.name();
                List<Contribution> list=entry.getValue().get(name);
                if(list==null)continue;
                RbxCFrame frame=blend(list);
                if(i instanceof FxInstance bone&&bone.isA("Bone")){bone.gen.remove("Transform");if(!frame.equals(bone.gen.put("_AnimatedTransform",frame))){bone.changed("_AnimatedTransform");bone.changed("Transform",false);}posed.add(bone);}
                if(i instanceof Joints.Motor6D joint){joint.setTransformFrame(frame);posed.add(joint);}
            }
            for(FxInstance track:new ArrayList<>(env.fx.tracks))if(track.poseClip!=null&&track.animator!=null&&track.animator.parent()!=null&&track.animator.parent().parent()==entry.getKey()&&track.playing)for(String control:track.poseClip.faceControls())for(Instance i:descendants)if(i.isA("FaceControls")&&i.cls.member(control) instanceof ClassDesc.Property p&&p.setter!=null){float value=track.poseClip.faceValue(control,(float)track.time);if(Float.isFinite(value))p.setter.set(env,i,(double)value);}
        }
        for(Instance i:env.visuals.animations.posed)if(!posed.contains(i)&&!i.destroyed){if(i instanceof Joints.Motor6D joint)joint.setTransformFrame(RbxCFrame.IDENTITY);else{i.gen.put("_AnimatedTransform",RbxCFrame.IDENTITY);i.changed("_AnimatedTransform");}}
        env.visuals.animations.posed.clear();env.visuals.animations.posed.addAll(posed);
    }
    static RbxCFrame blend(List<Contribution> list) {
        list.sort(Comparator.comparingInt(Contribution::priority).reversed());float remaining=1;Vector3f position=new Vector3f();Quaternionf rotation=new Quaternionf(0,0,0,0);
        for(int j=0;j<list.size()&&remaining>1e-6f;) {
            int end=j;float total=0;while(end<list.size()&&list.get(end).priority==list.get(j).priority){total+=Math.max(0,list.get(end).weight);end++;}
            float take=Math.min(remaining,total);if(total>0)for(int k=j;k<end;k++){Contribution c=list.get(k);float w=take*Math.max(0,c.weight)/total;position.fma(w,c.pose.offset());Quaternionf q=c.pose.rotation();float sign=rotation.dot(q)<0?-w:w;rotation.add(q.x*sign,q.y*sign,q.z*sign,q.w*sign);}
            remaining-=take;j=end;
        }
        if(remaining>0)rotation.w+=remaining;if(rotation.lengthSquared()<1e-10f)rotation.identity();else rotation.normalize();
        float[] m=new float[16];new Matrix4f().rotation(rotation).get(m);return new RbxCFrame(position.x,position.y,position.z,m[0],m[4],m[8],m[1],m[5],m[9],m[2],m[6],m[10]);
    }
}
