package com.roblocraft.client.avatar;

import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class RenderInterpolation {
    public static float angle(float previous,float current,float partial){return Mth.rotLerp(partial,previous,current);}
    public static Matrix4f transform(Matrix4f previous,Matrix4f current,float partial){
        var position=previous.getTranslation(new Vector3f()).lerp(current.getTranslation(new Vector3f()),partial);
        var rotation=previous.getUnnormalizedRotation(new Quaternionf()).slerp(current.getUnnormalizedRotation(new Quaternionf()),partial);
        return new Matrix4f().translationRotate(position,rotation);
    }
    public static final class TickAngle {
        private float previous,current;
        private boolean initialized;
        public void tick(float value){previous=initialized?current:value;current=value;initialized=true;}
        public void approach(float target){tick(initialized?angle(current,target,.5f):target);}
        public float sample(float partial){return angle(previous,current,partial);}
    }
}
