package com.roblocraft.client.camera;

import static com.roblocraft.humanoid.RobloxConstants.*;
import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** 2016 PopperCam.Update: five rays from the focus back to the corners of a 0.5 stud near plane; the camera is pulled in by the largest cut-off. */
final class PopperCam {
    static final double NEAR = 0.5;
    /** (right, up) in near plane half extents: centre, top left, top right, bottom right, bottom left. */
    private static final int[][] CAST_SCREEN_SCALES = {{0, 0}, {-1, 1}, {1, 1}, {1, -1}, {-1, -1}};
    private PopperCam() {}

    /** The largest cut-off in studs for a camera placed {@code zoom} studs behind {@code focus} along the look vector of {@code camera}. */
    static double cutoff(Camera camera, Vec3 focus, double zoom, double fov, float partial) {
        double length = zoom - NEAR;
        if (length <= 0) return 0;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var window = mc.getWindow();
        Vec3 look = new Vec3(camera.getLookVector()), up = new Vec3(camera.getUpVector()), right = new Vec3(camera.getLeftVector()).scale(-1);
        double halfHeight = NEAR * Math.tan(Math.toRadians(fov) / 2) * STUD, halfWidth = halfHeight * window.getWidth() / Math.max(1, window.getHeight());
        Vec3 back = look.scale(-length * STUD);
        var parts = level.getEntitiesOfClass(PhysicsPartEntity.class, new AABB(focus, focus.add(back)).inflate(halfWidth + halfHeight + .5), PopperCam::solid);
        double largest = 0;
        boolean clipBlocks = !com.roblocraft.client.terrain.TerrainClient.hidesBlocks();
        for (var scale : CAST_SCREEN_SCALES) {
            Vec3 start = focus.add(right.scale(scale[0] * halfWidth)).add(up.scale(scale[1] * halfHeight)), end = start.add(back);
            double hit = length * STUD;
            if (clipBlocks) {
                var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
                if (block.getType() != HitResult.Type.MISS) hit = Math.min(hit, start.distanceTo(block.getLocation()));
            }
            for (var part : parts) hit = Math.min(hit, hit(part, partial, start, look.scale(-1), hit));
            largest = Math.max(largest, length - hit / STUD);
        }
        return largest;
    }

    /** PiercingCast skips parts that are Transparency > 0.95 or CanCollide false, and every player character (a dying one's pieces spawn on the camera, and their avatar tags sync a couple of ticks after they do). */
    private static boolean solid(PhysicsPartEntity part) {
        return !part.isRemoved() && part.tickCount >= 3 && part.avatarPart() < 0 && part.canCollide() && part.transparency() <= .95f && !RobloxCamera.INSTANCE.popperSkips(part.getId()) && !com.roblocraft.luau.client.ToolClient.ownPart(part.getId());
    }

    /** Distance along the ray to the part's oriented box (0 when the origin is inside it), or the limit when it isn't reached. */
    private static double hit(PhysicsPartEntity part, float partial, Vec3 origin, Vec3 direction, double limit) {
        Vec3 center = part.interpolatedPosition(partial);
        var inverse = new Quaternionf(part.interpolatedRotation(partial)).conjugate();
        var o = inverse.transform(new Vector3f((float)(origin.x - center.x), (float)(origin.y - center.y), (float)(origin.z - center.z)));
        var d = inverse.transform(new Vector3f((float)direction.x, (float)direction.y, (float)direction.z));
        var half = part.size().mul(.5f);
        double near = 0, far = limit;
        for (int i = 0; i < 3; i++) {
            double oa = o.get(i), da = d.get(i), h = half.get(i);
            if (Math.abs(da) < 1e-9) { if (Math.abs(oa) > h) return limit; continue; }
            double t1 = (-h - oa) / da, t2 = (h - oa) / da;
            near = Math.max(near, Math.min(t1, t2));
            far = Math.min(far, Math.max(t1, t2));
            if (near > far) return limit;
        }
        return near;
    }
}
