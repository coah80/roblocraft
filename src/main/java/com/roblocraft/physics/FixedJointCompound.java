package com.roblocraft.physics;

import java.util.List;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class FixedJointCompound {
    final RigidBox body;
    final RigidBox[] members;
    private final Vector3d[] offsets;
    private final Quaterniond[] rotations;
    private final Vector3d scratch=new Vector3d(),velocity=new Vector3d();
    private final Quaterniond inverseRotation=new Quaterniond(),turned=new Quaterniond();
    private final BodyStorage storage;
    private final double[] sent;
    private final long[] sentRevision;

    FixedJointCompound(List<RigidBox> parts,BodyStorage storage){
        this.storage=storage;
        members=parts.toArray(RigidBox[]::new);
        offsets=new Vector3d[members.length];rotations=new Quaterniond[members.length];
        sent=new double[members.length*7];sentRevision=new long[members.length];java.util.Arrays.fill(sentRevision,-1);
        double mass=0,radius=0;Vector3d center=new Vector3d(),momentum=new Vector3d(),angularMomentum=new Vector3d();
        boolean anchored=false,frozen=false;
        boolean allMassless=true;RigidBox largest=members[0];for(RigidBox p:members){if(!p.massless)allMassless=false;if(extent(p)>extent(largest))largest=p;}
        RigidBox root=allMassless?largest:null;
        for(RigidBox p:members){double m=p.massless&&p!=root?0:p.mass;mass+=m;center.fma(m,p.position);center.fma(m,p.orientation.transform(new Vector3d(p.massOffset)));momentum.fma(m,p.linearVelocity);anchored|=p.anchored;frozen|=p.frozen;}
        if(mass<1e-9)mass=1e-9;
        center.div(mass);
        Matrix3d inertia=new Matrix3d().zero(),tensor=new Matrix3d(),parallel=new Matrix3d();
        for(int i=0;i<members.length;i++){
            RigidBox p=members[i];Vector3d r=offsets[i]=new Vector3d(p.position).sub(center);
            rotations[i]=new Quaterniond(p.orientation);
            tensor.set(p.inverseInertiaWorld).invert();
            if(p.massless&&p!=root)tensor.zero();
            angularMomentum.add(tensor.transform(new Vector3d(p.angularVelocity)));
            angularMomentum.add(new Vector3d(r).cross(new Vector3d(p.linearVelocity).mul(p.massless&&p!=root?0:p.mass)));
            Vector3d arm=p.orientation.transform(new Vector3d(p.massOffset)).add(r);
            double x=arm.x,y=arm.y,z=arm.z,m=p.massless&&p!=root?0:p.mass;
            parallel.set(m*(y*y+z*z),-m*x*y,-m*x*z,-m*x*y,m*(x*x+z*z),-m*y*z,-m*x*z,-m*y*z,m*(x*x+y*y));
            inertia.add(tensor).add(parallel);radius=Math.max(radius,r.length()+p.radius);
        }
        body=new RigidBox(members[0].id,center,new Vector3d(1),members[0].material);
        body.mass=mass;body.inverseMass=1/mass;body.radius=radius;
        body.compoundInverseInertia=inertia.invert();body.inverseInertia.set(body.compoundInverseInertia.m00,body.compoundInverseInertia.m11,body.compoundInverseInertia.m22);
        body.anchored=anchored;body.frozen=frozen;body.solverIndex=members[0].solverIndex;
        storage.ensure(body.solverIndex+1);body.storage=storage;
        body.linearVelocity.set(momentum).div(mass);body.compoundInverseInertia.transform(angularMomentum,body.angularVelocity);
        if(anchored){body.linearVelocity.zero();body.angularVelocity.zero();}
        body.refresh();storage.read(body);
        for(RigidBox p:members)p.compound=this;
        publish();
    }

    private static double extent(RigidBox p){return Math.max(p.halfExtents.x,Math.max(p.halfExtents.y,p.halfExtents.z));}

    void wake(){body.wake();publish();}

    void moveMember(RigidBox member,Vector3d position,Quaterniond orientation){
        for(int i=0;i<members.length;i++)if(members[i]==member){
            body.orientation.set(orientation).mul(inverseRotation.set(rotations[i]).invert());
            body.orientation.transform(offsets[i],scratch);
            body.position.set(position).sub(scratch);
            body.refresh();
            if(body.anchored||body.frozen)body.sleep();else body.wake();
            publish();
            return;
        }
    }

    void placeMember(RigidBox member,Vector3d position,Quaterniond orientation){
        for(int i=0;i<members.length;i++)if(members[i]==member){
            inverseRotation.set(body.orientation).invert();
            offsets[i].set(position).sub(body.position);
            inverseRotation.transform(offsets[i]);
            rotations[i].set(inverseRotation).mul(orientation);
            publish();
            return;
        }
    }

    void prepare(){
        boolean anchored=false,frozen=false;
        for(int i=0;i<members.length;i++){anchored|=members[i].anchored;frozen|=members[i].frozen;}
        if(anchored)for(int i=0;i<members.length;i++)if(members[i].anchored){
            body.orientation.set(members[i].orientation).mul(inverseRotation.set(rotations[i]).invert());
            body.orientation.transform(offsets[i],scratch);body.position.set(members[i].position).sub(scratch);body.refresh();break;
        }
        if(body.anchored!=anchored){body.anchored=anchored;if(anchored)body.sleep();else body.wake();}
        body.frozen=frozen;storage.read(body);publish();
    }

    void forces(double h){if(body.invMass()>0)storage.forces(body,h);}
    void integrate(double h){if(body.invMass()>0)storage.integrate(body,h);publish();}
    void publish(){
        for(int i=0;i<members.length;i++){
            RigidBox p=members[i];body.orientation.transform(offsets[i],scratch);
            double x=body.position.x+scratch.x,y=body.position.y+scratch.y,z=body.position.z+scratch.z;
            turned.set(body.orientation).mul(rotations[i]);
            p.linearVelocity.set(body.linearVelocity).add(velocity.set(body.angularVelocity).cross(scratch));
            p.angularVelocity.set(body.angularVelocity);p.sleeping=body.sleeping;p.sleepTimer=body.sleepTimer;
            int o=i*7;
            if(sentRevision[i]==p.poseRevision&&sent[o]==x&&sent[o+1]==y&&sent[o+2]==z&&sent[o+3]==turned.x&&sent[o+4]==turned.y&&sent[o+5]==turned.z&&sent[o+6]==turned.w)continue;
            p.position.set(x,y,z);p.orientation.set(turned);
            p.refresh();
            sent[o]=x;sent[o+1]=y;sent[o+2]=z;sent[o+3]=turned.x;sent[o+4]=turned.y;sent[o+5]=turned.z;sent[o+6]=turned.w;sentRevision[i]=p.poseRevision;
        }
    }

    void detach(){publish();for(int i=0;i<members.length;i++){members[i].compound=null;if(members[i].storage!=null)members[i].storage.read(members[i]);}}
}
