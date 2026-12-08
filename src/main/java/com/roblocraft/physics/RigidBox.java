package com.roblocraft.physics;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class RigidBox {
    boolean discardHistory;
    long poseRevision;
    public final int id;
    public int collisionGroup;
    public boolean canCollide = true;
    public ConvexShape[] hulls;
    RigidBox[] pieces;
    RigidBox pieceOf;
    int pieceIndex = -1;
    ConvexShape[] piecesFrom;
    double[] pieceBounds, pieceLoose;
    boolean[] piecePosed;
    long pieceUsed;
    PieceTree pieceTree;
    final double[] piecePose = new double[7];
    ConvexShape hull;
    double[] hullV, hullN, hullD;
    final double[] hullC = new double[3];
    public final Vector3d halfExtents,
            position,
            linearVelocity = new Vector3d(),
            angularVelocity = new Vector3d();
    public final Quaterniond orientation = new Quaterniond();
    public final Vector3d inverseInertia;
    public final Vector3d massOffset = new Vector3d();
    public final Matrix3d inverseInertiaWorld = new Matrix3d();
    public final Vector3d[] axes = {new Vector3d(), new Vector3d(), new Vector3d()};
    public final Material material;
    public double mass, inverseMass, radius;
    public double friction = KernelConstants.PART_FRICTION, elasticity = KernelConstants.PART_ELASTICITY;
    public double frictionWeight = 1, elasticityWeight = 1, density = Double.NaN;
    public boolean physical;
    public final byte[] surface = {1, 2, 0, 0, 0, 0};
    public boolean ball;
    public boolean massless;
    public int rootPriority;
    FixedJointCompound compound;
    Matrix3d compoundInverseInertia;
    public boolean sleeping, anchored, frozen, deferred;
    public boolean jointIncomplete;
    public boolean crater;
    public long born;
    public int activationDelay;
    public double sleepTimer;
    long terrainRevision;
    int fluidTick;
    boolean fluidNear;
    int island;
    int velocityRevision;
    boolean removing;
    boolean unloaded;
    double loadX = Double.NaN, loadY, loadZ, gapEpoch;
    public long poseRevision() { return poseRevision; }
    /** Live narrowphase manifolds this body belongs to; a pair with none cannot have a cached feature to update. */
    int liveManifolds;
    int solverIndex;
    BodyStorage storage;
    PhysicsWorld owner;
    public boolean limitFrozen;
    public boolean importPending;
    public boolean scriptJointIncomplete;
    private void ensureCompounds(){if(owner!=null)owner.ensureCompounds(this);}
    double[] detachedHistory;
    int historyCount,historyIndex;
    double historyTime;
    boolean quietHistory;
    private final Matrix3d rotationScratch = new Matrix3d(), transposeScratch = new Matrix3d();
    private final Quaterniond angularScratch = new Quaterniond();
    private final Vector3d impulseScratch=new Vector3d(),torqueScratch=new Vector3d();
    private final Quaterniond inertiaRotation = new Quaterniond(0,0,0,0);
    private final Vector3d inertiaDiagonal = new Vector3d();

    public RigidBox(int id, Vector3d position, Vector3d size, Material material) {
        if (!size.isFinite() || size.x <= 0 || size.y <= 0 || size.z <= 0)
            throw new IllegalArgumentException("Positive finite box size required");
        this.id = id;
        this.position = new Vector3d(position);
        halfExtents = new Vector3d(size).mul(.5);
        this.material = material;
        mass = size.x * size.y * size.z / (.36 * .36 * .36);
        inverseMass = 1 / mass;
        inverseInertia =
                new Vector3d(
                        1 / moment(mass, size.x, size.y, size.z),
                        1 / moment(mass, size.y, size.z, size.x),
                        1 / moment(mass, size.z, size.x, size.y));
        radius = halfExtents.length();
        refresh();
    }

    public void setPhysical(double mass, double density, double friction, double elasticity, double frictionWeight, double elasticityWeight) {
        inverseInertia.mul(this.mass / mass);
        this.mass = mass;
        inverseMass = 1 / mass;
        this.density = density;
        this.friction = friction;
        this.elasticity = elasticity;
        this.frictionWeight = frictionWeight;
        this.elasticityWeight = elasticityWeight;
        physical = true;
        refresh();
        if (storage != null && compound == null) storage.read(this);
    }

    public void asBall() {
        ball = true;
        double half = Math.min(halfExtents.x, Math.min(halfExtents.y, halfExtents.z)), r = half / KernelConstants.STUD;
        mass = 4.0 / 3.0 * Math.PI * r * r * r;
        inverseMass = 1 / mass;
        double inertia = 2.0 / 5.0 * mass * half * half;
        inverseInertia.set(1 / inertia);
        radius = half;
        refresh();
    }

    public static double moment(double m, double x, double y, double z) {
        double area = 2 * (x * y + y * z + z * x);
        return m
                / (2 * area)
                * (y * y * y * z / 3
                        + y * z * z * z / 3
                        + x * y * z * z
                        + x * y * y * y / 3
                        + x * y * y * z
                        + x * z * z * z / 3);
    }

    public void refresh() {
        ensureCompounds();
        poseRevision++;
        orientation.normalize();
        orientation.transform(axes[0].set(1, 0, 0));
        orientation.transform(axes[1].set(0, 1, 0));
        orientation.transform(axes[2].set(0, 0, 1));
        if(compoundInverseInertia==null&&orientation.equals(inertiaRotation)&&inverseInertia.equals(inertiaDiagonal)){if(storage!=null&&compound==null)storage.readPose(this);return;}
        inertiaRotation.set(orientation);inertiaDiagonal.set(inverseInertia);
        Matrix3d r = rotationScratch.rotation(orientation);
        if(compoundInverseInertia==null)inverseInertiaWorld.set(r).scale(inverseInertia).mul(transposeScratch.set(r).transpose());
        else inverseInertiaWorld.set(r).mul(compoundInverseInertia).mul(transposeScratch.set(r).transpose());
        if(storage!=null&&compound==null)storage.readPose(this);
    }

    public Bounds bounds() {
        double x = 0, y = 0, z = 0;
        for (int i = 0; i < 3; i++) {
            double h = halfExtents.get(i);
            x += Math.abs(axes[i].x) * h;
            y += Math.abs(axes[i].y) * h;
            z += Math.abs(axes[i].z) * h;
        }
        return new Bounds(
                position.x - x,
                position.y - y,
                position.z - z,
                position.x + x,
                position.y + y,
                position.z + z);
    }

    public void writeBounds(double[] lo,double[] hi) {
        double x=0,y=0,z=0;
        for(int i=0;i<3;i++){double h=halfExtents.get(i);x+=Math.abs(axes[i].x)*h;y+=Math.abs(axes[i].y)*h;z+=Math.abs(axes[i].z)*h;}
        lo[0]=position.x-x;lo[1]=position.y-y;lo[2]=position.z-z;
        hi[0]=position.x+x;hi[1]=position.y+y;hi[2]=position.z+z;
    }

    double invMass() {
        ensureCompounds();
        if(compound!=null)return compound.body.invMass();
        return sleeping || anchored || frozen ? 0 : inverseMass;
    }

    public RigidBox solverBody(){ensureCompounds();return compound==null?this:compound.body;}

    public RigidBox assemblyBody(){return solverBody();}
    public RigidBox[] assemblyMembers(){ensureCompounds();return compound==null?null:compound.members;}
    public boolean inCompound(){return compound!=null;}

    public FixedJointCompound assembly(){ensureCompounds();return compound;}

    public boolean isCompoundRoot(){ensureCompounds();return compound!=null&&compound.members[0]==this;}

    public int solverIndex(){return solverIndex;}

    public int liveContacts(){return liveManifolds;}

    public void placeAlone(Vector3d position,Quaterniond orientation){
        ensureCompounds();
        if(compound!=null)compound.placeMember(this,position,orientation);
        else{this.position.set(position);this.orientation.set(orientation);refresh();wake();}
    }

    public void moveAssembly(Vector3d position,Quaterniond orientation){
        ensureCompounds();
        if(compound!=null)compound.moveMember(this,position,orientation);
        else{this.position.set(position);this.orientation.set(orientation);refresh();wake();}
    }

    public void wake() {
        ensureCompounds();
        if(compound!=null){compound.wake();return;}
        if (!anchored) {
            sleeping = false;
            sleepTimer = 0;
            historyCount = 0;
            historyTime = 0;
            quietHistory = false;
            if(storage!=null)storage.wake(this);
        }
    }

    boolean updateSleepHistory(double dt){return storage!=null&&storage.sleepHistory(this,dt);}

    public void sleep() {
        ensureCompounds();
        if(compound!=null){compound.body.sleep();compound.publish();return;}
        sleeping = true;
        velocityRevision++;
        linearVelocity.zero();
        angularVelocity.zero();
        if(storage!=null)storage.readVelocity(this);
    }

    public void impulse(Vector3d impulse,Vector3d point){impulse(impulse.x,impulse.y,impulse.z,point.x,point.y,point.z);}
    public void impulse(double x,double y,double z,double px,double py,double pz){
        ensureCompounds();
        if(compound!=null){compound.body.impulse(x,y,z,px,py,pz);compound.publish();return;}
        if(anchored||frozen&&!deferred)return;wake();velocityRevision++;
        impulseScratch.set(x,y,z);linearVelocity.fma(inverseMass,impulseScratch);
        torqueScratch.set(px,py,pz).sub(position).cross(impulseScratch);inverseInertiaWorld.transform(torqueScratch);angularVelocity.add(torqueScratch);
        if(storage!=null)storage.readVelocity(this);
    }

    /** Angular impulse (world frame, Body::accumulateRotationalImpulse): angularVelocity += inverseInertiaWorld * L. */
    public void angularImpulse(Vector3d impulse){
        ensureCompounds();
        if(compound!=null){compound.body.angularImpulse(impulse);compound.publish();return;}
        if(anchored||frozen&&!deferred)return;wake();velocityRevision++;refresh();
        angularVelocity.add(inverseInertiaWorld.transform(torqueScratch.set(impulse)));
        if(storage!=null)storage.readVelocity(this);
    }

    void rotate(Vector3d angular, double dt) {
        double speed = angular.length();
        if (speed > 1e-12)
            orientation.premul(
                    angularScratch
                            .rotationAxis(
                                    speed * dt,
                                    angular.x / speed,
                                    angular.y / speed,
                                    angular.z / speed));
        refresh();
    }
}
