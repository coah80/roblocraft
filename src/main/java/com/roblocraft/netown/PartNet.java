package com.roblocraft.netown;

import org.joml.Quaternionf;

public final class PartNet {

    public long switchAfter;
    public long handoffAfter;

    public long holdUntil;

    public int manualOwner = -1;
    public long violationStart;
    public int violations;

    public double stamp;
    public long version;
    public double acceptedAt = Double.NaN;
    public boolean sleepingReported;

    public final PartSnapshotBuffer buffer = new PartSnapshotBuffer();

    public boolean owned;

    public boolean streamed;
    public int seenOwner = -1;
    private double ox, oy, oz;
    private final Quaternionf orot = new Quaternionf();
    private boolean offset;

    public void blend(double fromX, double fromY, double fromZ, Quaternionf fromRotation, double toX, double toY, double toZ, Quaternionf toRotation) {
        ox = fromX - toX; oy = fromY - toY; oz = fromZ - toZ;
        orot.set(fromRotation).mul(new Quaternionf(toRotation).conjugate());
        offset = ox * ox + oy * oy + oz * oz > 1e-10 || orot.w < .99999f;
    }

    public boolean blending() { return offset; }

    public void applyOffset(double[] position, Quaternionf rotation) {
        if (!offset) return;
        position[0] += ox; position[1] += oy; position[2] += oz;
        rotation.set(new Quaternionf(orot).mul(rotation));
        double keep = .84;
        ox *= keep; oy *= keep; oz *= keep;
        orot.slerp(new Quaternionf(), (float) (1 - keep));
        if (ox * ox + oy * oy + oz * oz < 1e-8 && orot.w > .999999f) { offset = false; ox = oy = oz = 0; orot.identity(); }
    }

    public void resetClient() { buffer.clear(); owned = false; streamed = false; seenOwner = -1; offset = false; }
}
