package com.roblocraft.physics;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FixedJointTest {
    private static final VoxelSource EMPTY=(x,y,z)->List.of();
    private static RigidBox box(int id,double x,double y){return new RigidBox(id,new Vector3d(x,y,.5),new Vector3d(1),Material.Plastic);}
    private static PhysicsWorld world(RigidBox... boxes){var w=new PhysicsWorld(EMPTY);for(var b:boxes)w.add(b);return w;}

    @Test void joiningPreservesLinearAndAngularMomentumWithFullTensor(){
        RigidBox a=box(1,-1,10),b=new RigidBox(2,new Vector3d(1,12,.5),new Vector3d(.5,1.5,2),Material.Metal);
        b.orientation.rotationXYZ(.4,.7,.2);b.refresh();a.linearVelocity.set(2,1,0);b.linearVelocity.set(-1,0,3);
        a.angularVelocity.set(1,2,3);b.angularVelocity.set(3,-1,2);
        double mass=a.mass+b.mass;Vector3d center=new Vector3d(a.position).mul(a.mass).fma(b.mass,b.position).div(mass);
        Vector3d linear=new Vector3d(a.linearVelocity).mul(a.mass).fma(b.mass,b.linearVelocity),angular=momentum(a,center).add(momentum(b,center));
        var w=world(a,b);w.weld(a,b);
        assertEquals(0,linear.distance(new Vector3d(a.linearVelocity).mul(a.mass).fma(b.mass,b.linearVelocity)),1e-10);
        assertEquals(0,angular.distance(momentum(a,center).add(momentum(b,center))),1e-9);
        assertEquals(0,a.angularVelocity.distance(b.angularVelocity),1e-12);
    }

    private static Vector3d momentum(RigidBox b,Vector3d center){
        Vector3d spin=new Matrix3d(b.inverseInertiaWorld).invert().transform(new Vector3d(b.angularVelocity));
        return spin.add(new Vector3d(b.position).sub(center).cross(new Vector3d(b.linearVelocity).mul(b.mass)));
    }

    @Test void impulseUsesTotalMassAndParallelAxisInertia(){
        RigidBox a=box(1,-1,10),b=box(2,1,10);var w=world(a,b);w.weld(a,b);
        double impulse=2*a.mass;w.applyImpulse(a,impulse,0,0,0,11,.5);
        assertEquals(1,(a.linearVelocity.x+b.linearVelocity.x)/2,1e-12);
        double expected=-impulse/(2*(5.0/18)*a.mass+2*a.mass);
        assertEquals(expected,a.angularVelocity.z,1e-12);assertEquals(expected,b.angularVelocity.z,1e-12);
        assertEquals(0,a.angularVelocity.x,1e-12);assertEquals(0,a.angularVelocity.y,1e-12);
    }

    @Test void overlapAndCyclesKeepOneRigidPose(){
        RigidBox a=box(1,0,100),b=box(2,.3,100),c=box(3,.6,100);var w=world(a,b,c);
        w.weld(a,b);w.weld(b,c);w.weld(c,a);assertEquals(3,w.fixedJoints().size());
        w.applyImpulse(c,0,0,c.mass,.6,101,.5);
        for(int i=0;i<200;i++)w.tick();
        assertEquals(.3,a.position.distance(b.position),1e-10);assertEquals(.6,a.position.distance(c.position),1e-10);
        assertTrue(a.orientation.equals(b.orientation,1e-12));assertTrue(a.orientation.equals(c.orientation,1e-12));
        Vector3d offset=new Quaterniond(a.orientation).transformInverse(new Vector3d(c.position).sub(a.position));assertEquals(0,offset.distance(new Vector3d(.6,0,0)),1e-10);
    }

    @Test void anchoredMemberPinsAndUnanchoringReleasesWholeAssembly(){
        RigidBox a=box(1,0,10),b=box(2,3,10);b.anchored=true;var w=world(a,b);w.weld(a,b);
        Vector3d before=new Vector3d(a.position);w.applyImpulse(a,1000,0,0,0,10,.5);
        for(int i=0;i<20;i++)w.tick();assertEquals(0,a.position.distance(before),1e-12);assertEquals(0,a.linearVelocity.length(),1e-12);
        b.anchored=false;w.tick();assertTrue(a.position.y<before.y);assertEquals(3,a.position.distance(b.position),1e-12);
        b.anchored=true;w.tick();double height=a.position.y;for(int i=0;i<20;i++)w.tick();assertEquals(height,a.position.y,1e-12);
    }

    @Test void memberGeometryContactsFloorAndSleepsAsAnAssembly(){
        VoxelSource floor=(x,y,z)->y==-1?List.of(new VoxelSource.Voxel(new Bounds(x,-1,z,x+1,0,z+1),Material.Slate)):List.of();
        var w=new PhysicsWorld(floor);RigidBox a=box(1,.5,3),b=box(2,2.5,4);w.add(a);w.add(b);w.weld(a,b);
        for(int i=0;i<200;i++)w.tick();
        assertTrue(a.bounds().minY()>-.04);assertTrue(b.bounds().minY()>-.04);
        assertEquals(Math.sqrt(5),a.position.distance(b.position),1e-9);assertTrue(a.sleeping&&b.sleeping);
    }

    @Test void breakingIncidentEdgesPreservesPointVelocityAndOtherEdges(){
        RigidBox a=box(1,-2,10),b=box(2,0,10),c=box(3,2,10);var w=world(a,b,c);w.weld(a,b);w.weld(b,c);
        w.applyImpulse(c,0,0,3*c.mass,2,10,.5);w.tick();
        Vector3d av=new Vector3d(a.linearVelocity),bv=new Vector3d(b.linearVelocity),cv=new Vector3d(c.linearVelocity),spin=new Vector3d(a.angularVelocity);
        w.breakJoints(a);assertEquals(1,w.fixedJoints().size());
        assertEquals(0,av.distance(a.linearVelocity),1e-12);assertEquals(0,bv.distance(b.linearVelocity),1e-10);assertEquals(0,cv.distance(c.linearVelocity),1e-10);assertEquals(0,spin.distance(a.angularVelocity),1e-12);
        w.remove(b);assertTrue(w.fixedJoints().isEmpty());w.tick();assertTrue(c.position.isFinite());
    }

    @Test void incompleteMemberFreezesAssemblyUntilItReturns(){
        RigidBox a=box(1,0,10),b=box(2,2,10);var w=world(a,b);w.weld(a,b);a.jointIncomplete=true;
        Vector3d before=new Vector3d(a.position);for(int i=0;i<20;i++)w.tick();assertEquals(0,a.position.distance(before),1e-12);
        a.jointIncomplete=false;w.tick();assertTrue(a.position.y<before.y);assertEquals(2,a.position.distance(b.position),1e-12);
    }

    @Test void savedRelativePoseReconstructsFromAnchoredMember(){
        RigidBox a=box(1,0,10),b=box(2,100,10);b.anchored=true;
        b.orientation.rotationY(Math.PI/2);b.refresh();var w=world(a,b);
        Quaterniond relative=new Quaterniond().rotationZ(.4);Vector3d offset=new Vector3d(2,1,0);
        w.weld(a,b,offset,relative);
        Quaterniond expected=new Quaterniond(b.orientation).mul(new Quaterniond(relative).invert());
        Vector3d expectedPosition=new Vector3d(b.position).sub(expected.transform(new Vector3d(offset)));
        assertTrue(a.orientation.equals(expected,1e-12));assertEquals(0,a.position.distance(expectedPosition),1e-12);
        for(int i=0;i<20;i++)w.tick();assertEquals(0,a.position.distance(expectedPosition),1e-12);assertEquals(100,b.position.x,1e-12);
    }

    @Test void warmedWeldedSteppingStaysWithinExistingAllocationBudget(){
        ThreadMXBean bean=(ThreadMXBean)ManagementFactory.getThreadMXBean();assertTrue(bean.isThreadAllocatedMemorySupported());bean.setThreadAllocatedMemoryEnabled(true);
        var w=new PhysicsWorld(EMPTY);RigidBox floor=new RigidBox(0,new Vector3d(20,-.5,.5),new Vector3d(50,1,4),Material.Slate);floor.anchored=true;w.add(floor);
        for(int i=0;i<16;i++){RigidBox a=box(i*2+1,i*2.5,.5),b=box(i*2+2,i*2.5+1,.5);w.add(a);w.add(b);w.weld(a,b);}
        for(int i=0;i<400;i++){wake(w);w.tick();}
        long caller=Thread.currentThread().threadId();long[] ids=java.util.Arrays.stream(bean.getAllThreadIds()).filter(id->{var info=bean.getThreadInfo(id);return id==caller||info!=null&&info.getThreadName().startsWith("Roblocraft-physics-");}).toArray();
        long before=allocated(bean,ids);for(int i=0;i<200;i++){wake(w);w.tick();}long bytes=allocated(bean,ids)-before;
        System.out.println("WELDED_ALLOCATION bytesPerStep="+bytes/200.0);
        assertTrue(bytes<1024L*200,"Welded steady-state bytes/step="+bytes/200.0);
    }
    private static void wake(PhysicsWorld w){List<RigidBox> bodies=w.bodies();for(int i=0;i<bodies.size();i++)if(!bodies.get(i).anchored)w.wake(bodies.get(i));}
    private static long allocated(ThreadMXBean bean,long[] ids){long result=0;for(int i=0;i<ids.length;i++)result+=bean.getThreadAllocatedBytes(ids[i]);return result;}
}
