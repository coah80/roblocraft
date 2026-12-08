package com.roblocraft.client.avatar;

import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.Map;

public final class R6Rig {
    public static final float STUD = .36f;
    public static final String[] PARTS = {"Head", "Torso", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
    public static final Vector3f[] CENTERS = {new Vector3f(0,1.5f,0), new Vector3f(), new Vector3f(1.5f,0,0), new Vector3f(-1.5f,0,0), new Vector3f(.5f,-2,0), new Vector3f(-.5f,-2,0)};
    public static final Vector3f[] SIZES = {new Vector3f(2,1,1), new Vector3f(2,2,1), new Vector3f(1,2,1), new Vector3f(1,2,1), new Vector3f(1,2,1), new Vector3f(1,2,1)};
    private static final Vector3f[] PIVOTS = {new Vector3f(0,1,0), new Vector3f(), new Vector3f(1,.5f,0), new Vector3f(-1,.5f,0), new Vector3f(1,-1,0), new Vector3f(-1,-1,0)};
    public record Pose(Vector3f offset, Quaternionf rotation, float weight) {
        public static final Pose IDENTITY = new Pose(new Vector3f(), new Quaternionf(), 1);
        public static Pose interpolate(Pose a, Pose b, float t) {
            return new Pose(new Vector3f(a.offset).lerp(b.offset,t),new Quaternionf(a.rotation).slerp(b.rotation,t),a.weight+(b.weight-a.weight)*t);
        }
        public static Pose fromMinecraft(float x, float y, float z, Vector3f offset, float weight) {
            Quaternionf q = new Quaternionf().rotationZYX(z,y,x);
            q.set(-q.x,-q.y,q.z,q.w);
            return new Pose(new Vector3f(-offset.x,-offset.y,offset.z),q,weight);
        }
    }
    public static Matrix4f motor(Matrix4f parent, Matrix4f c0, Matrix4f transform, Matrix4f c1) {
        return new Matrix4f(parent).mul(c0).mul(transform).mul(new Matrix4f(c1).invert());
    }
    public static Matrix4f c0(int part) { return joint(part,PIVOTS[part]); }
    public static Matrix4f c1(int part) { return joint(part,new Vector3f(PIVOTS[part]).sub(CENTERS[part])); }
    private static Matrix4f joint(int part, Vector3f position) {
        Matrix4f m = new Matrix4f().translation(position);
        if (part == 0 || part == 1) m.mul(new Matrix4f(-1,0,0,0, 0,0,1,0, 0,1,0,0, 0,0,0,1));
        else m.rotateY(part == 2 || part == 4 ? (float)Math.PI/2 : -(float)Math.PI/2);
        return m;
    }
    public static Matrix4f[] pose(Map<String,Pose> animation) {
        Matrix4f[] out = new Matrix4f[6];
        out[1] = animated(1,new Matrix4f().translation(0,3,0),animation.getOrDefault("Torso",Pose.IDENTITY));
        for (int i=0;i<6;i++) if (i != 1) out[i] = animated(i,out[1],animation.getOrDefault(PARTS[i],Pose.IDENTITY));
        return out;
    }
    private static Matrix4f animated(int i, Matrix4f parent, Pose pose) {
        Matrix4f basis = c0(i);
        Matrix4f rotated = new Matrix4f().translation(pose.offset).rotate(pose.rotation);
        Matrix4f rotationBasis = new Matrix4f(basis).setTranslation(0,0,0);
        Matrix4f transform = new Matrix4f(rotationBasis).invert().mul(rotated).mul(rotationBasis);
        return motor(parent,basis,transform,c1(i));
    }
    public static Matrix4f grip(Matrix4f arm) {
        return new Matrix4f(arm).translate(0,-1,0).rotateX(-(float)Math.PI/2);
    }
}
