package com.roblocraft.avatar;

import com.roblocraft.client.avatar.*;
import org.joml.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.io.StringReader;
import static org.junit.jupiter.api.Assertions.*;

public class AvatarTest {
    @Test void avatarPayloadRoundTripsFlyFlagAndPitch() {
        var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY);
        try {
            var original=new AvatarStatePayload(UUID.randomUUID(),com.roblocraft.humanoid.HumanoidController.State.PlatformStanding.ordinal(),100,0,0,100,35,0,"",new float[96],true,-60);
            AvatarStatePayload.CODEC.encode(buffer,original);var decoded=AvatarStatePayload.CODEC.decode(buffer);
            assertTrue(decoded.flying());assertEquals(-60,decoded.pitch());assertEquals(35,decoded.yaw());assertEquals(original.player(),decoded.player());assertEquals(original.state(),decoded.state());assertArrayEquals(original.poses(),decoded.poses());
        } finally { buffer.release(); }
    }
    @Test void platformStandingStopsKeyframesAndSwaysLimbs() {
        var a=new AvatarAnimator(1);a.update(com.roblocraft.humanoid.HumanoidController.State.Running,16,false,.05f);
        Map<String,R6Rig.Pose> pose=Map.of();for(int i=0;i<10;i++)pose=a.update(com.roblocraft.humanoid.HumanoidController.State.PlatformStanding,100,false,.05f);
        assertEquals(4,pose.size());assertFalse(pose.containsKey("Torso"));assertFalse(pose.containsKey("Head"));
        var expected=new Quaternionf().rotationX(.1f*(float)java.lang.Math.sin(.55));
        assertTrue(expected.equals(pose.get("Right Arm").rotation(),1e-6f));
        assertTrue(new Quaternionf(expected).conjugate().equals(pose.get("Right Leg").rotation(),1e-6f));
    }
    @Test void classicFallbackHasSixPartsAndDefaultFace() {
        assertEquals(0,AvatarDefinition.CLASSIC.id());assertEquals(6,AvatarDefinition.CLASSIC.parts().size());
        var head=AvatarDefinition.CLASSIC.parts().getFirst();assertEquals("r6_head",head.mesh());assertEquals("face_classic.png",head.texture());
    }
    @Test void restRigHasExpectedCentersAndFeet() {
        var pose=R6Rig.pose(Map.of());
        for(int i=0;i<6;i++)assertTrue(pose[i].getTranslation(new Vector3f()).equals(new Vector3f(R6Rig.CENTERS[i]).add(0,3,0),1e-5f));
        assertEquals(0,pose[4].transformPosition(new Vector3f(0,-1,0)).y,1e-5);
    }
    @Test void motorsPreserveJointPivots() {
        Matrix4f parent=new Matrix4f().translation(0,3,0);
        for(int i:new int[]{0,2,3,4,5}){
            Matrix4f child=R6Rig.motor(parent,R6Rig.c0(i),new Matrix4f().rotateZ(.7f),R6Rig.c1(i));
            Vector3f a=parent.mul(R6Rig.c0(i),new Matrix4f()).getTranslation(new Vector3f());
            Vector3f b=child.mul(R6Rig.c1(i),new Matrix4f()).getTranslation(new Vector3f());assertTrue(a.equals(b,1e-5f));
        }
    }
    @Test void toolnoneHoldsRightHandForward() {
        var pose=R6Rig.pose(AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("toolnone")).sample(.2f));
        var grip=R6Rig.grip(pose[2]).getTranslation(new Vector3f());assertTrue(grip.z<-.8);assertTrue(grip.y>3);
    }
    @Test void interpolationUsesShortestQuaternionPathAndOffsets() {
        var a=R6Rig.Pose.fromMinecraft(0,0,(float)java.lang.Math.toRadians(170),new Vector3f(),1);
        var b=R6Rig.Pose.fromMinecraft(0,0,(float)java.lang.Math.toRadians(-170),new Vector3f(2,0,0),1);
        var p=R6Rig.Pose.interpolate(a,b,.5f);assertEquals(-1,p.offset().x,1e-5);assertEquals(-1,p.rotation().transform(new Vector3f(1,0,0)).x,1e-5);
    }
    @Test void animationMidpointAndLoopSampling() {
        var clip=AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("walk"));var first=clip.frames().get(0);var second=clip.frames().get(1);
        float t=(first.time()+second.time())/2;var p=clip.sample(t).get("Right Arm");var expected=R6Rig.Pose.interpolate(first.parts().get("Right Arm"),second.parts().get("Right Arm"),.5f);
        assertTrue(p.rotation().equals(expected.rotation(),1e-5f));assertTrue(clip.sample(t+clip.length()).get("Right Arm").rotation().equals(p.rotation(),1e-5f));
    }
    @Test void soundFormulasMatch2016() {
        assertEquals(2,SoundRules.running(16));assertEquals(2,SoundRules.climbing(11));assertEquals(0,SoundRules.landing(50));assertEquals(1,SoundRules.landing(160));assertEquals(.5f,SoundRules.splash(175));assertEquals(0,SoundRules.falling(.3f));assertEquals(.7f,SoundRules.falling(1),1e-6);
    }
    @Test void objTriangulatesNegativeIndicesAndFlipsV() throws Exception {
        var mesh=ObjMesh.parse(new StringReader("v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0 .2\nvn 0 0 1\nf -4/1/1 -3/1/1 -2/1/1 -1/1/1\n"));assertEquals(48,mesh.vertices().length);assertEquals(.8f,mesh.vertices()[4]);
    }
    @Test void classicMeshesHaveUsableNormals() {
        for(var part:AvatarDefinition.CLASSIC.parts()) {
            float[] v=ObjMesh.get(part.mesh().equals("box")?"classic_"+part.index():part.mesh()).vertices();
            for(int i=0;i<v.length;i+=8)assertTrue(v[i+5]*v[i+5]+v[i+6]*v[i+6]+v[i+7]*v[i+7]>.9f,part.mesh());
        }
    }
}
