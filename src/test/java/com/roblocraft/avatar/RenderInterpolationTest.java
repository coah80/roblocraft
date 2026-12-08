package com.roblocraft.avatar;

import com.roblocraft.client.avatar.*;
import org.joml.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

public class RenderInterpolationTest {
    @Test void angleWrapUsesShortPathInBothDirections(){
        assertEquals(180,RenderInterpolation.angle(170,-170,.5f),1e-6);
        assertEquals(-180,RenderInterpolation.angle(-170,170,.5f),1e-6);
        assertEquals(175,RenderInterpolation.angle(170,-170,.25f),1e-6);
    }
    @Test void tickSnapshotsKeepThePriorValue(){
        var angle=new RenderInterpolation.TickAngle();angle.tick(30);assertEquals(30,angle.sample(.4f));
        angle.tick(60);assertEquals(30,angle.sample(0));assertEquals(45,angle.sample(.5f));assertEquals(60,angle.sample(1));
        angle.tick(90);assertEquals(60,angle.sample(0));
    }
    @Test void remoteAnglesInterpolateOverPacketInterval(){
        var angle=new RenderInterpolation.TickAngle();angle.approach(170);angle.approach(-170);
        assertEquals(170,angle.sample(0));assertEquals(175,angle.sample(.5f));assertEquals(180,angle.sample(1));
        angle.approach(-170);assertEquals(180,angle.sample(0));assertEquals(182.5f,angle.sample(.5f));assertEquals(185,angle.sample(1));
        angle.approach(-150);assertEquals(185,angle.sample(0));assertEquals(197.5f,angle.sample(1));
    }
    @Test void gripInterpolationPreservesRigidRotation(){
        var a=com.roblocraft.gear.GearKind.SWORD.grip(false).invert();var b=com.roblocraft.gear.GearKind.SWORD.grip(true).invert();
        var mid=RenderInterpolation.transform(a,b,.5f);
        assertTrue(RenderInterpolation.transform(a,b,0).equals(a,1e-5f));assertTrue(RenderInterpolation.transform(a,b,1).equals(b,1e-5f));
        assertEquals(1,mid.determinant(),1e-5);assertFalse(mid.equals(a,1e-5f));assertFalse(mid.equals(b,1e-5f));
    }
    @Test void poseInterpolationDoesNotMutateTickEndpoints(){
        var a=new R6Rig.Pose(new Vector3f(0,2,0),new Quaternionf().rotationY((float)java.lang.Math.toRadians(170)),.2f);
        var b=new R6Rig.Pose(new Vector3f(4,6,0),new Quaternionf().rotationY((float)java.lang.Math.toRadians(-170)),.8f);
        var mid=R6Rig.Pose.interpolate(a,b,.5f);assertEquals(new Vector3f(2,4,0),mid.offset());assertEquals(.5f,mid.weight(),1e-6);
        assertEquals(-1,mid.rotation().transform(new Vector3f(1,0,0)).x,1e-5);assertEquals(new Vector3f(0,2,0),a.offset());assertEquals(new Vector3f(4,6,0),b.offset());
    }
    @Test void sparseAnimationChannelsDoNotPulseAtOtherJointsKeyframes(){
        var p=new R6Rig.Pose(new Vector3f(0,1,0),new Quaternionf(),1);
        var clip=new AnimationLibrary.Clip(true,1,List.of(new AnimationLibrary.Frame(0,Map.of("Torso",p,"Right Arm",R6Rig.Pose.IDENTITY)),new AnimationLibrary.Frame(.5f,Map.of("Right Arm",p)),new AnimationLibrary.Frame(1,Map.of("Right Arm",R6Rig.Pose.IDENTITY))));
        for(float t:new float[]{0,.25f,.5f,.75f,.99f})assertEquals(new Vector3f(0,1,0),clip.sample(t).get("Torso").offset());
        assertEquals(.5f,clip.sample(.25f).get("Right Arm").offset().y,1e-6);
    }
    @Test void corpsePacketsBetweenTicksCannotChangeTheRenderedEndpoints(){
        var pose=new com.roblocraft.parts.PartRenderPose();var first=new net.minecraft.world.phys.Vec3(0,2,0);var next=new net.minecraft.world.phys.Vec3(6,4,0);
        pose.receive(first,new Quaternionf());pose.tick();pose.receive(next,new Quaternionf().rotationY((float)java.lang.Math.PI));
        assertEquals(first,pose.position(.5f));pose.tick();assertEquals(first,pose.position(0));assertEquals(next,pose.position(1));assertEquals(new net.minecraft.world.phys.Vec3(3,3,0),pose.position(.5f));
        assertEquals(1,pose.rotation(.5f).lengthSquared(),1e-6);pose.tick();assertEquals(next,pose.position(.5f));
    }
}
