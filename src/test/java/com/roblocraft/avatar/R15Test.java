package com.roblocraft.avatar;

import com.roblocraft.client.avatar.*;
import com.roblocraft.humanoid.HumanoidController.State;
import com.roblocraft.roblox.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

public class R15Test {
    @TempDir Path temp;

    private static AnimationSets.ClipSource source(Map<Long,RigClip> clips,Set<Long> failed) {
        return new AnimationSets.ClipSource() {
            public RigClip clip(long id){return failed.contains(id)?null:clips.get(id);}
            public boolean failed(long id){return failed.contains(id);}
        };
    }
    /** A looping clip holding one joint at a constant Z rotation. */
    private static RigClip hold(String part,float angle,int priority) {
        var pose=new R6Rig.Pose(new Vector3f(),new Quaternionf().rotationZ(angle),1);
        return RigClip.of("hold-"+part,true,priority,new float[]{0,1},Map.of(part,new R6Rig.Pose[]{pose,pose}));
    }
    private static float angle(Map<String,R6Rig.Pose> pose,String part){return pose.get(part).rotation().getEulerAnglesXYZ(new Vector3f()).z;}

    @Test void fixtureAvatarBuildsScaledR15RigWithEquippedPartJoints() throws Exception {
        try(var fixture=new AvatarFixture(temp)) {
            var pipeline=new AvatarPipeline(new AvatarHttp(fixture.uri()),new AvatarCache(temp),"");
            var built=pipeline.load(2001,true);var r15=built.r15();
            assertNotNull(r15);assertEquals("FULL",built.tier());
            // Head, 14 body parts and the hat accessory; every R15 part is present exactly once.
            assertEquals(R15Rig.PARTS+1,built.pieces().size());
            var bodyParts=built.pieces().subList(0,R15Rig.PARTS).stream().map(BuiltAvatar.Piece::part).sorted().toList();
            assertEquals(java.util.stream.IntStream.range(0,R15Rig.PARTS).boxed().toList(),bodyParts);
            var layout=r15.layout();
            // The equipped right arm replaced the default right upper arm: its size and shoulder/elbow attachments drive the joints, scaled by width 0.9, height 1.05 and depth 1.
            assertArrayEquals(new float[]{1.2f*.9f,1.4f*1.05f,1.2f},layout.sizes[R15Rig.RIGHT_UPPER_ARM],1e-5f);
            var shoulder0=layout.joint0(R15Rig.RIGHT_UPPER_ARM).getTranslation(new Vector3f());var shoulder1=layout.joint1(R15Rig.RIGHT_UPPER_ARM).getTranslation(new Vector3f());
            assertEquals(1.0f*.9f,shoulder0.x,1e-4f);assertEquals(.563017f*1.05f,shoulder0.y,1e-4f);
            assertEquals(.3f*.9f,shoulder1.x,1e-4f);assertEquals(.6f*1.05f,shoulder1.y,1e-4f);
            // Untouched parts keep Roblox's default joints, only scaled.
            assertEquals(-1.0f*.9f,layout.joint0(R15Rig.LEFT_UPPER_ARM).getTranslation(new Vector3f()).x,1e-4f);
            assertEquals(1.05f,layout.heightScale,1e-6f);
            assertTrue(layout.height>R15Rig.DEFAULT.height&&layout.height<R15Rig.DEFAULT.height*1.06f,String.valueOf(layout.height));
            // The hat is welded to the head through its HatAttachment.
            var hat=built.pieces().get(built.pieces().size()-1);assertEquals(R15Rig.HEAD,hat.part());
            assertEquals(.6f,hat.local().transformPosition(new Vector3f()).y,.2f);
        }
    }

    @Test void classicClothingLandsOnR15LimbsThroughTheSharedAtlas() throws Exception {
        try(var fixture=new AvatarFixture(temp)) {
            var built=new AvatarPipeline(new AvatarHttp(fixture.uri()),new AvatarCache(temp),"").load(2001,true);
            // Fixture shirt is flat 0xff336699 and pants flat 0xff885522: the front of the upper torso is shirt, the front of the upper leg is pants.
            assertEquals(0xff336699,frontColor(built,R15Rig.UPPER_TORSO));
            assertEquals(0xff885522,frontColor(built,R15Rig.LEFT_UPPER_LEG));
        }
    }
    /** Colour at the UV of the first front-facing (-Z normal) triangle corner centroid of a part. */
    private static int frontColor(BuiltAvatar built,int part) {
        for(var piece:built.pieces()){
            if(piece.part()!=part||piece.mesh()==null)continue;
            var v=piece.mesh().vertices();
            for(var face:piece.mesh().faces()){
                if(v[face[0]][5]>-.9f||v[face[1]][5]>-.9f||v[face[2]][5]>-.9f)continue;
                float u=(v[face[0]][6]+v[face[1]][6]+v[face[2]][6])/3,w=(v[face[0]][7]+v[face[1]][7]+v[face[2]][7])/3;
                return piece.texture().getRGB(Math.clamp((int)(u*piece.texture().getWidth()),0,piece.texture().getWidth()-1),Math.clamp((int)(w*piece.texture().getHeight()),0,piece.texture().getHeight()-1));
            }
        }
        throw new AssertionError("no front triangle on part "+part);
    }

    @Test void r15BuildsCacheSeparatelyFromR6AndShareOneAtlas() throws Exception {
        try(var fixture=new AvatarFixture(temp)) {
            var cache=new AvatarCache(temp);var pipeline=new AvatarPipeline(new AvatarHttp(fixture.uri()),cache,"");
            var built=pipeline.load(2001,true);
            long now=System.currentTimeMillis();
            var again=cache.cached(2001,false,AvatarCache.TTL,now,true);
            assertNotNull(again);assertTrue(again.isR15());assertEquals(built.pieces().size(),again.pieces().size());
            assertArrayEquals(built.r15().layout().c1[R15Rig.RIGHT_UPPER_ARM],again.r15().layout().c1[R15Rig.RIGHT_UPPER_ARM],1e-5f);
            assertEquals(built.r15().animations().get("idle"),again.r15().animations().get("idle"));
            assertEquals(built.r15().emotes(),again.r15().emotes());
            // The five body limbs share one atlas image, so the GPU gets one texture instead of fifteen.
            var atlas=again.pieces().stream().filter(p->p.part()==R15Rig.UPPER_TORSO).findFirst().orElseThrow().texture();
            assertSame(atlas,again.pieces().stream().filter(p->p.part()==R15Rig.LEFT_FOOT).findFirst().orElseThrow().texture());
            // The R6 request for the same user must not be answered with the R15 build.
            assertNull(cache.cached(2001,false,AvatarCache.TTL,now,false));
        }
    }

    @Test void restPoseStandsOnGroundAndJointsKeepTheirPivots() {
        var layout=R15Rig.DEFAULT;var rest=layout.pose(Map.of());
        float lowest=Float.MAX_VALUE;for(int p=0;p<R15Rig.PARTS;p++)lowest=Math.min(lowest,rest[p].m31()-layout.sizes[p][1]/2);
        assertEquals(0,lowest,1e-4f);
        assertEquals(5f,layout.height,.1f);
        var turn=new R6Rig.Pose(new Vector3f(),new Quaternionf().rotationZ(.9f),1);
        var moved=layout.pose(Map.of("LeftUpperArm",turn,"RightLowerLeg",turn,"Head",turn));
        for(int child:new int[]{R15Rig.LEFT_UPPER_ARM,R15Rig.RIGHT_LOWER_LEG,R15Rig.HEAD}){
            var a=new Matrix4f(moved[R15Rig.PARENT[child]]).mul(layout.joint0(child)).getTranslation(new Vector3f());
            var b=new Matrix4f(moved[child]).mul(layout.joint1(child)).getTranslation(new Vector3f());
            assertTrue(a.equals(b,1e-4f),R15Rig.NAMES[child]);
        }
    }

    @Test void equippedAnimationWinsAndMissingOrBrokenSlotsFallBackToRobloxDefaults() {
        long owned=900,idleDefault=AnimationSets.DEFAULTS.get("idle").getFirst().id(),fallDefault=AnimationSets.DEFAULTS.get("fall").getFirst().id();
        Map<Long,RigClip> clips=new HashMap<>();clips.put(owned,hold("RightUpperArm",1f,RigClip.CORE));clips.put(idleDefault,hold("RightUpperArm",.25f,RigClip.CORE));clips.put(fallDefault,hold("RightUpperArm",2f,RigClip.CORE));
        var package_=Map.of("idle",List.of(new AnimationSets.Entry(owned,1)));
        var animator=new R15Animator(1,package_,source(clips,Set.of()),1);
        Map<String,R6Rig.Pose> pose=Map.of();for(int i=0;i<10;i++)pose=animator.update(State.Running,0,false,.05f);
        assertEquals("idle",animator.slot());assertEquals(1f,angle(pose,"RightUpperArm"),1e-3f);
        // The package owns no fall slot, so Roblox's default fall plays.
        for(int i=0;i<10;i++)pose=animator.update(State.Freefall,0,false,.05f);
        assertEquals("fall",animator.slot());assertEquals(2f,angle(pose,"RightUpperArm"),1e-3f);
        // A package whose animation cannot load (denied, or an R6 animation) falls back to the default for that slot instead of freezing.
        var broken=new R15Animator(1,package_,source(clips,Set.of(owned)),1);
        for(int i=0;i<10;i++)pose=broken.update(State.Running,0,false,.05f);
        assertEquals(.25f,angle(pose,"RightUpperArm"),1e-3f);
    }

    @Test void toolPoseOverridesMainTrackOnItsJointsOnlyAndRunBlendFollowsSpeed() {
        Map<Long,RigClip> clips=new HashMap<>();
        long walk=AnimationSets.DEFAULTS.get("walk").getFirst().id(),run=AnimationSets.DEFAULTS.get("run").getFirst().id(),tool=AnimationSets.DEFAULTS.get("toolnone").getFirst().id();
        var walkPose=new R6Rig.Pose(new Vector3f(),new Quaternionf().rotationZ(.2f),1);
        clips.put(walk,RigClip.of("walk",true,RigClip.CORE,new float[]{0,1},Map.of("RightUpperArm",new R6Rig.Pose[]{walkPose,walkPose},"LeftUpperArm",new R6Rig.Pose[]{walkPose,walkPose})));
        var runPose=new R6Rig.Pose(new Vector3f(),new Quaternionf().rotationZ(.8f),1);
        clips.put(run,RigClip.of("run",true,RigClip.CORE,new float[]{0,1},Map.of("RightUpperArm",new R6Rig.Pose[]{runPose,runPose},"LeftUpperArm",new R6Rig.Pose[]{runPose,runPose})));
        clips.put(tool,hold("RightUpperArm",1.5f,RigClip.IDLE));
        var animator=new R15Animator(1,Map.of(),source(clips,Set.of()),1);
        Map<String,R6Rig.Pose> pose=Map.of();
        for(int i=0;i<40;i++)pose=animator.update(State.Running,16,false,.05f);
        assertEquals(.8f,angle(pose,"LeftUpperArm"),.02f);   // full run at walk speed 16
        for(int i=0;i<40;i++)pose=animator.update(State.Running,16,true,.05f);
        assertEquals(1.5f,angle(pose,"RightUpperArm"),.02f);  // held tool pose wins on the arm it animates
        assertEquals(.8f,angle(pose,"LeftUpperArm"),.02f);    // and leaves the other arm to the run cycle
        var slow=new R15Animator(1,Map.of(),source(clips,Set.of()),1);
        for(int i=0;i<40;i++)pose=slow.update(State.Running,3,false,.05f);
        assertEquals(.2f,angle(pose,"LeftUpperArm"),.02f);    // slow movement is the walk cycle
    }

    @Test void emoteWheelUsesEquippedEmotesBySlotAndStaysEmptyOtherwise() {
        var equipped=List.of(new R15Data.Emote(3,402,"Fixture Wave"),new R15Data.Emote(1,401,"Fixture Bow"),new R15Data.Emote(9,5,"Off wheel"));
        var slots=EmoteWheel.slots(equipped);
        assertEquals(8,slots.size());
        assertEquals("asset:401",slots.get(0).key());assertEquals("asset:402",slots.get(2).key());
        assertTrue(slots.get(1).empty());assertTrue(slots.get(7).empty());
        var none=EmoteWheel.slots(List.of());
        assertTrue(none.stream().allMatch(EmoteWheel.Slot::empty));
    }

    @Test void emotesPlayOneShotThenReturnToIdleAndLoopsKeepGoing() {
        long idle=AnimationSets.DEFAULTS.get("idle").getFirst().id(),wave=AnimationSets.DEFAULTS.get("wave").getFirst().id(),dance=AnimationSets.DEFAULTS.get("dance").getFirst().id();
        Map<Long,RigClip> clips=new HashMap<>();clips.put(idle,hold("Head",.1f,RigClip.CORE));
        var once=new R6Rig.Pose(new Vector3f(),new Quaternionf().rotationZ(1f),1);
        clips.put(wave,RigClip.of("wave",false,RigClip.CORE,new float[]{0,.5f},Map.of("Head",new R6Rig.Pose[]{once,once})));
        clips.put(dance,hold("Head",2f,RigClip.CORE));clips.put(AnimationSets.DEFAULTS.get("walk").getFirst().id(),hold("Head",.3f,RigClip.CORE));clips.put(AnimationSets.DEFAULTS.get("run").getFirst().id(),hold("Head",.4f,RigClip.CORE));
        var animator=new R15Animator(7,Map.of(),source(clips,Set.of()),1);
        for(int i=0;i<6;i++)animator.update(State.Running,0,false,.05f);
        assertTrue(animator.playEmote(animator.emoteKey("wave")));
        for(int i=0;i<4;i++)animator.update(State.Running,0,false,.05f);
        assertTrue(animator.emoting());assertEquals("wave",animator.slot());
        for(int i=0;i<20;i++)animator.update(State.Running,0,false,.05f);
        assertFalse(animator.emoting());assertEquals("idle",animator.slot());
        assertTrue(animator.playEmote("dance#0"));
        for(int i=0;i<60;i++)animator.update(State.Running,0,false,.05f);
        assertEquals("dance",animator.slot());   // looping dances play until the player moves
        animator.update(State.Running,16,false,.05f);
        assertEquals("walk",animator.slot());assertFalse(animator.emoting());
        assertNull(animator.emoteKey("backflip"));
    }

    @Test void keyframeSequenceKeepsEasingPriorityAndLoopFlag() throws Exception {
        String xml="<roblox><Item class='KeyframeSequence'><Properties><string name='Name'>seq</string><bool name='Loop'>false</bool><token name='Priority'>1000</token></Properties>"
            +keyframe(0,0,0)+keyframe(1,2,3)+"</Item></roblox>";
        var clip=RigClip.parse(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8),"fallback");
        assertFalse(clip.loop);assertEquals(1,clip.length,1e-6);assertEquals(RigClip.CORE,clip.priority);
        // Constant easing on the arriving key holds the first pose until the second key.
        assertEquals(0,angleOf(clip.sample("Head",.99f)),1e-3f);assertEquals(3,angleOf(clip.sample("Head",1f)),1e-3f);
        assertEquals(3,angleOf(clip.sample("Head",2.5f)),1e-3f);   // a finished one-shot holds its last pose
    }
    private static String keyframe(int time,int style,double angle) {
        return "<Item class='Keyframe'><Properties><float name='Time'>"+time+"</float></Properties><Item class='Pose'><Properties><string name='Name'>Head</string><CoordinateFrame name='CFrame'><X>0</X><Y>0</Y><Z>0</Z><R00>"+Math.cos(angle)+"</R00><R01>"+-Math.sin(angle)+"</R01><R02>0</R02><R10>"+Math.sin(angle)+"</R10><R11>"+Math.cos(angle)+"</R11><R12>0</R12><R20>0</R20><R21>0</R21><R22>1</R22></CoordinateFrame><token name='EasingStyle'>"+(style==0?0:1)+"</token><token name='EasingDirection'>0</token><float name='Weight'>1</float></Properties></Item></Item>";
    }
    private static float angleOf(R6Rig.Pose pose){return pose.rotation().getEulerAnglesXYZ(new Vector3f()).z;}

    @Test void rigChoiceAndHeightSurviveThePayloadCodec() {
        var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
        try {
            var original=new UsernamePayload(UUID.randomUUID(),"FixtureR15",2001,1,5.25f);
            UsernamePayload.CODEC.encode(buffer,original);var decoded=UsernamePayload.CODEC.decode(buffer);
            assertEquals(original,decoded);assertEquals(1,decoded.rig());assertEquals(5.25f,decoded.height());
            // Old three-argument callers stay on R6.
            assertEquals(0,new UsernamePayload(UUID.randomUUID(),"x",1).rig());
        } finally {buffer.release();}
    }
}
