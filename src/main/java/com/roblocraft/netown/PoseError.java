package com.roblocraft.netown;

import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class PoseError {
    private PoseError() {}
    private static final ThreadLocal<Vector3d[]> SCRATCH = ThreadLocal.withInitial(() -> new Vector3d[]{new Vector3d(), new Vector3d()});

    public static double sumDeltaAxis(Quaterniond a, Quaterniond b) {
        Vector3d[] s = SCRATCH.get();
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            s[0].set(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0);
            s[1].set(s[0]);
            a.transform(s[0]);
            b.transform(s[1]);
            sum += Math.abs(s[0].x - s[1].x) + Math.abs(s[0].y - s[1].y) + Math.abs(s[0].z - s[1].z);
        }
        return sum;
    }

    public static double error(double deltaX, double deltaY, double deltaZ, double rotationDelta, double radiusStuds, double focusDistanceSq) {
        double biggest = Math.max(NetOwn.MIN_SIZE, Math.min(NetOwn.MAX_SIZE, 2 * radiusStuds));
        double distance = Math.max(NetOwn.MIN_DISTANCE, Math.min(NetOwn.MAX_DISTANCE, focusDistanceSq - radiusStuds * radiusStuds));
        double positional = Math.abs(deltaX) + Math.abs(deltaY) + Math.abs(deltaZ);
        double rotational = rotationDelta * radiusStuds * .2;
        return biggest * biggest * (rotational + positional) / distance;
    }
}
