package com.roblocraft.gear.impl;

import org.joml.Matrix4f;
import org.joml.Vector3d;

public final class ToolGrip {
    private final Vector3d right = new Vector3d(), up = new Vector3d(), back = new Vector3d(), position = new Vector3d();

    public ToolGrip(double rx, double ry, double rz, double ux, double uy, double uz, double bx, double by, double bz, double x, double y, double z) {
        right.set(rx, ry, rz);
        up.set(ux, uy, uz);
        back.set(bx, by, bz);
        position.set(x, y, z);
    }

    public ToolGrip(ToolGrip other) {
        right.set(other.right);
        up.set(other.up);
        back.set(other.back);
        position.set(other.position);
    }

    private static Vector3d direction(double x, double y, double z) {
        var v = new Vector3d(x, y, z);
        double length = v.length();
        return length > 1e-12 ? v.div(length) : v.set(1, 0, 0);
    }

    private static Vector3d unit(Vector3d v) {
        double length = v.length();
        return length > 0 ? v.div(length) : v;
    }

    private void cleanUpZeroColumn() {
        if (right.lengthSquared() < 1e-6 || up.lengthSquared() < 1e-6 || back.lengthSquared() < 1e-6) {
            right.set(0, -1, 0);
            up.set(1, 0, 0);
            back.set(0, 0, -1);
        }
    }

    public ToolGrip pos(double x, double y, double z) {
        position.set(x, y, z);
        return this;
    }

    public ToolGrip forward(double x, double y, double z) {
        var oldUp = new Vector3d(up);
        var z2 = direction(x, y, z).negate();
        var x2 = unit(oldUp.cross(z2, new Vector3d()));
        var y2 = unit(z2.cross(x2, new Vector3d()));
        right.set(x2);
        up.set(y2);
        back.set(z2);
        cleanUpZeroColumn();
        return this;
    }

    public ToolGrip up(double x, double y, double z) {
        var oldRight = new Vector3d(right);
        var y2 = direction(x, y, z);
        var z2 = unit(oldRight.cross(y2, new Vector3d()));
        var x2 = unit(y2.cross(z2, new Vector3d()));
        right.set(x2);
        up.set(y2);
        back.set(z2);
        cleanUpZeroColumn();
        return this;
    }

    public ToolGrip right(double x, double y, double z) {
        var oldUp = new Vector3d(up);
        var x2 = direction(x, y, z);
        var z2 = unit(x2.cross(oldUp, new Vector3d()));
        var y2 = unit(z2.cross(x2, new Vector3d()));
        right.set(x2);
        up.set(y2);
        back.set(z2);
        cleanUpZeroColumn();
        return this;
    }

    public Matrix4f matrix() {
        return new Matrix4f(
                (float) right.x, (float) right.y, (float) right.z, 0,
                (float) up.x, (float) up.y, (float) up.z, 0,
                (float) back.x, (float) back.y, (float) back.z, 0,
                (float) position.x, (float) position.y, (float) position.z, 1);
    }
}
