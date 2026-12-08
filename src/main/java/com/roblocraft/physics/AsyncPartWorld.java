package com.roblocraft.physics;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.concurrent.locks.LockSupport;
import org.joml.Vector3d;

public final class AsyncPartWorld implements AutoCloseable {
    private final PhysicsWorld source;
    private final InputVoxels voxels=new InputVoxels();
    private final PhysicsWorld simulation=new PhysicsWorld(voxels);
    private final Int2ObjectOpenHashMap<Entry> byId=new Int2ObjectOpenHashMap<>();
    private final ArrayList<Entry> entries=new ArrayList<>();
    private final Thread worker;
    private volatile long submitted,completed;
    private long published;
    private volatile boolean stopped;
    private volatile Throwable failure;
    private int generation;
    private long gameTime;

    private static final class InputVoxels implements VoxelSource {
        VoxelSource input;
        public java.util.List<Voxel> collisionBoxes(int x,int y,int z){return input.collisionBoxes(x,y,z);}
        public boolean loaded(double x,double z){return input.loaded(x,z);}
        public int shapeStamp(int x,int y,int z){return input.shapeStamp(x,y,z);}
        public long changeEpoch(){return input.changeEpoch();}
        public long revision(double x,double y,double z,double u,double v,double w){return input.revision(x,y,z,u,v,w);}
        public Fluid fluid(int x,int y,int z){return input.fluid(x,y,z);}
        public boolean fluidNear(double x,double y,double z,double u,double v,double w){return input.fluidNear(x,y,z,u,v,w);}
    }
    private static final class Entry {
        RigidBox original,body;
        final double[] before=new double[13];
        boolean sleeping;
        boolean anchored;
        int activationDelay;
        int seen;
        Entry(RigidBox original){this.original=original;body=new RigidBox(original.id,original.position,new Vector3d(original.halfExtents).mul(2),original.material);}
    }
    public AsyncPartWorld(PhysicsWorld source){
        this.source=source;
        simulation.pairFilter=(a,b)->!(a.crater&&b.crater&&gameTime-Math.max(a.born,b.born)<10);
        worker=new Thread(this::loop,"Roblocraft-world-step");worker.setDaemon(true);worker.start();
    }
    private void loop(){
        long seen=0;
        while(!stopped){
            long next=submitted;
            if(next==seen){LockSupport.park(this);continue;}
            try{simulation.tick();}catch(Throwable error){failure=error;}
            seen=next;completed=next;
        }
    }
    public boolean pending(){return submitted!=published;}
    public void idle(){if(pending())collect();simulation.alignIdle(source);}
    public void await(){long wanted=submitted;while(completed!=wanted)LockSupport.parkNanos(this,100_000);if(failure!=null)throw new IllegalStateException("Physics step failed",failure);}
    public void discardStep(){await();published=submitted;}
    public void collect(){
        long wanted=submitted;
        await();
        if(wanted==published)return;
        source.bodies();
        for(int i=0;i<entries.size();i++)publish(entries.get(i));
        source.adoptTiming(simulation);
        published=wanted;
    }
    public void submit(VoxelSource snapshot,long time){
        if(pending())throw new IllegalStateException("Uncollected physics step");
        prepare(snapshot,time);
        simulation.groupMasks=source.groupMasks;simulation.paced=source.paced;
        submitted++;LockSupport.unpark(worker);
    }
    public void synchronous(VoxelSource input,long time){
        if(pending())collect();
        prepare(input,time);simulation.tick();
        for(int i=0;i<entries.size();i++)publish(entries.get(i));
        source.adoptTiming(simulation);
    }
    private void prepare(VoxelSource input,long time){
        voxels.input=input;gameTime=time;generation++;
        var originals=source.bodies();
        for(int i=0;i<originals.size();i++){
            RigidBox original=originals.get(i);Entry e=byId.get(original.id);
            if(e!=null&&(e.original!=original||e.body.material!=original.material)){simulation.discard(e.body);entries.remove(e);byId.remove(original.id);e=null;}
            if(e==null){e=new Entry(original);copy(original,e.body);simulation.add(e.body);history(original,e.body);byId.put(original.id,e);entries.add(e);}
            else{
                boolean edited=!samePose(original,e.before)||original.sleeping!=e.sleeping;
                copy(original,e.body);
                history(original,e.body);
                if(edited){if(original.sleeping)simulation.settle(e.body);else e.body.wake();}
            }
            capture(e);e.seen=generation;
        }
        for(int i=entries.size()-1;i>=0;i--){var e=entries.get(i);if(e.seen!=generation){simulation.discard(e.body);byId.remove(e.original.id);entries.remove(i);}}
        source.copyExplosionState(simulation);
    }
    private static boolean samePose(RigidBox b,double[] a){return b.position.x==a[0]&&b.position.y==a[1]&&b.position.z==a[2]&&b.orientation.x==a[9]&&b.orientation.y==a[10]&&b.orientation.z==a[11]&&b.orientation.w==a[12];}
    private static void capture(Entry e){
        var b=e.original;var a=e.before;
        a[0]=b.position.x;a[1]=b.position.y;a[2]=b.position.z;a[3]=b.linearVelocity.x;a[4]=b.linearVelocity.y;a[5]=b.linearVelocity.z;a[6]=b.angularVelocity.x;a[7]=b.angularVelocity.y;a[8]=b.angularVelocity.z;a[9]=b.orientation.x;a[10]=b.orientation.y;a[11]=b.orientation.z;a[12]=b.orientation.w;e.sleeping=b.sleeping;e.anchored=b.anchored;e.activationDelay=b.activationDelay;
    }
    private static void copy(RigidBox a,RigidBox b){
        b.position.set(a.position);b.orientation.set(a.orientation);b.linearVelocity.set(a.linearVelocity);b.angularVelocity.set(a.angularVelocity);
        b.halfExtents.set(a.halfExtents);b.inverseInertia.set(a.inverseInertia);b.mass=a.mass;b.inverseMass=a.inverseMass;b.radius=a.radius;
        b.collisionGroup=a.collisionGroup;b.canCollide=a.canCollide;b.hulls=a.hulls;b.friction=a.friction;b.elasticity=a.elasticity;b.frictionWeight=a.frictionWeight;b.elasticityWeight=a.elasticityWeight;b.density=a.density;b.physical=a.physical;System.arraycopy(a.surface,0,b.surface,0,6);
        b.massless=a.massless;b.massOffset.set(a.massOffset);b.rootPriority=a.rootPriority;b.ball=a.ball;b.sleeping=a.sleeping;b.anchored=a.anchored;b.frozen=a.frozen;b.importPending=a.importPending;b.limitFrozen=a.limitFrozen;b.scriptJointIncomplete=a.scriptJointIncomplete;b.jointIncomplete=a.jointIncomplete;b.crater=a.crater;b.born=a.born;b.activationDelay=a.activationDelay;b.terrainRevision=a.terrainRevision;
        b.refresh();
    }
    private static void publish(Entry e){
        var a=e.original;var b=e.body;var old=e.before;
        if(a.storage==null||a.removing)return;
        if(!samePose(a,old)||a.anchored!=e.anchored)return;
        double vx=a.linearVelocity.x-old[3],vy=a.linearVelocity.y-old[4],vz=a.linearVelocity.z-old[5],wx=a.angularVelocity.x-old[6],wy=a.angularVelocity.y-old[7],wz=a.angularVelocity.z-old[8];
        boolean changedSleep=a.sleeping!=e.sleeping;
        boolean impulse=vx!=0||vy!=0||vz!=0||wx!=0||wy!=0||wz!=0;
        a.position.set(b.position);a.orientation.set(b.orientation);
        a.linearVelocity.set(b.linearVelocity.x+vx,b.linearVelocity.y+vy,b.linearVelocity.z+vz);a.angularVelocity.set(b.angularVelocity.x+wx,b.angularVelocity.y+wy,b.angularVelocity.z+wz);
        if(impulse){a.sleeping=false;a.storage.wake(a);}
        else if(!changedSleep){a.sleeping=b.sleeping;history(b,a);}
        a.frozen=b.frozen;a.deferred=b.deferred;if(a.activationDelay==e.activationDelay)a.activationDelay=b.activationDelay;a.terrainRevision=b.terrainRevision;a.refresh();
        capture(e);
    }
    private static void history(RigidBox from,RigidBox to){
        if(from.storage==null||to.storage==null)return;
        var a=from.storage;var b=to.storage;int x=from.solverIndex,y=to.solverIndex;
        System.arraycopy(a.history,x*105,b.history,y*105,105);b.historyCount[y]=a.historyCount[x];b.historyIndex[y]=a.historyIndex[x];b.historyTime[y]=a.historyTime[x];b.awakeSteps[y]=a.awakeSteps[x];b.deviation[y]=a.deviation[x];b.quiet[y]=a.quiet[x];
    }
    public void close(){collect();stopped=true;LockSupport.unpark(worker);simulation.close();}
}
