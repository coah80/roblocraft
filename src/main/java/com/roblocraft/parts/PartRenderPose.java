package com.roblocraft.parts;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

public final class PartRenderPose {
    private Vec3 previous=Vec3.ZERO,current=Vec3.ZERO,pending=Vec3.ZERO;
    private Quaternionf previousRotation=new Quaternionf(),currentRotation=new Quaternionf(),pendingRotation=new Quaternionf();
    private boolean initialized;
    public void receive(Vec3 position,Quaternionf rotation){
        pending=position;pendingRotation=new Quaternionf(rotation);
        if(!initialized){previous=current=pending;previousRotation=new Quaternionf(rotation);currentRotation=new Quaternionf(rotation);initialized=true;}
    }
    public void tick(){previous=current;current=pending;previousRotation=currentRotation;currentRotation=new Quaternionf(pendingRotation);}
    public boolean initialized(){return initialized;}
    public Vec3 position(float partial){return previous.lerp(current,partial);}
    public org.joml.Vector3d position(float partial,org.joml.Vector3d out){return out.set(net.minecraft.util.Mth.lerp(partial,previous.x,current.x),net.minecraft.util.Mth.lerp(partial,previous.y,current.y),net.minecraft.util.Mth.lerp(partial,previous.z,current.z));}
    public Quaternionf rotation(float partial,Quaternionf out){return out.set(previousRotation).slerp(currentRotation,partial);}
    public Quaternionf rotation(float partial){return new Quaternionf(previousRotation).slerp(currentRotation,partial);}
}
