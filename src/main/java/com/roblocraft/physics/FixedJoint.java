package com.roblocraft.physics;

import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class FixedJoint {
    public final RigidBox first, second;
    public final Vector3d offset;
    public final Quaterniond rotation;
    int refs;

    FixedJoint(RigidBox first,RigidBox second){
        this.first=first;this.second=second;
        offset=first.orientation.transformInverse(new Vector3d(second.position).sub(first.position));
        rotation=new Quaterniond(first.orientation).invert().mul(second.orientation).normalize();
    }

    FixedJoint(RigidBox first,RigidBox second,Vector3d offset,Quaterniond rotation){
        if(!offset.isFinite()||!Double.isFinite(rotation.lengthSquared())||rotation.lengthSquared()<1e-12)throw new IllegalArgumentException("Finite joint transform required");
        this.first=first;this.second=second;this.offset=new Vector3d(offset);this.rotation=new Quaterniond(rotation).normalize();
    }

    boolean involves(RigidBox body){return first==body||second==body;}
}
