package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.*;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.roblox.RbxCsg;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

public final class CsgCollision {
    private static final int MAX_BOXES = 768;
    private static final Map<String, List<RbxCsg.Hull>> PHYSICS = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<RbxCsg.Hull>> entry) { return size() > 256; }
    };
    private CsgCollision() {}

    public static void update(PhysicsPartEntity entity, BasePart part) {
        Vector3f size = entity.size();
        if (!part.canCollide || size.x <= 0 || size.y <= 0 || size.z <= 0) { entity.setMeshHulls(null); store(entity, List.of()); return; }
        String fidelity = Visuals.text(part, "CollisionFidelity");
        if (fidelity.isEmpty()) fidelity = "Default";
        if (fidelity.equals("Box")) { entity.setMeshHulls(null); store(entity, List.of(full(size))); return; }
        RbxCsg.Geometry collision = null;
        RbxCsg.Geometry render = null;
        List<RbxCsg.Hull> hulls = List.of();
        Object source = null;
        if (part instanceof CsgPart csg) {
            collision = csg.collision;
            render = csg.geometry;
            if (collision != null) hulls = collision.hulls();
        } else if (part instanceof NpcClasses.MeshPart) {
            hulls = stored(part);
            source = data(part);
        }
        if (source == null) source = hulls;
        List<float[]> boxes = List.of();
        float[] blocks = {size.x, size.y, size.z};
        double[] center = new double[3], scale = new double[3];
        boolean single = fidelity.equals("Hull");
        com.roblocraft.physics.ConvexShape[] shapes = null;
        if (part instanceof CsgPart csg && csg.collisionFrame(blocks, center, scale)) {
            if (!hulls.isEmpty()) { boxes = HullSlices.hulls(hulls, single, center, scale); shapes = HullSlices.shapes(source, hulls, single, center, scale); }
            else if (render != null && render != collision) boxes = HullSlices.mesh(render.mesh(), center, scale);
        }
        else if (!hulls.isEmpty()) { boxes = HullSlices.hulls(hulls, single, blocks); shapes = HullSlices.shapes(source, hulls, single, blocks); }
        else if (render != null && render != collision) boxes = HullSlices.mesh(render.mesh(), blocks);
        entity.setMeshHulls(shapes);
        if (boxes.size() > MAX_BOXES) boxes = boxes.subList(0, MAX_BOXES);
        if (boxes.isEmpty() && !entity.buildingView().contains("CsgBoxes")) return;
        store(entity, boxes);
    }

    private static float[] full(Vector3f size) {
        return new float[] {-size.x * .5f, -size.y * .5f, -size.z * .5f, size.x * .5f, size.y * .5f, size.z * .5f};
    }

    public static double volume(BasePart part) {
        double total = 0;
        for (RbxCsg.Hull hull : stored(part)) {
            double v = 0;
            for (int[] t : hull.faces()) {
                float[] a = hull.vertices()[t[0]], b = hull.vertices()[t[1]], c = hull.vertices()[t[2]];
                v += (a[0] * (b[1] * c[2] - b[2] * c[1]) - a[1] * (b[0] * c[2] - b[2] * c[0]) + a[2] * (b[0] * c[1] - b[1] * c[0])) / 6;
            }
            total += Math.abs(v);
        }
        return total;
    }

    private static String data(BasePart part) {
        String data = Visuals.text(part, "PhysicalConfigData");
        return data.isEmpty() ? Visuals.text(part, "PhysicsData") : data;
    }

    private static List<RbxCsg.Hull> stored(BasePart part) {
        String data = data(part);
        if (data.isEmpty() || !data.startsWith("CSGPHS")) return List.of();
        synchronized (PHYSICS) {
            List<RbxCsg.Hull> hulls = PHYSICS.get(data);
            if (hulls == null) {
                try {
                    hulls = RbxCsg.hulls(data.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
                } catch (java.io.IOException | RuntimeException ex) {
                    hulls = List.of();
                }
                PHYSICS.put(data, hulls);
            }
            return hulls;
        }
    }

    private static void store(PhysicsPartEntity entity, List<float[]> boxes) {
        int[] packed = new int[boxes.size() * 6];
        for (int i = 0; i < boxes.size(); i++) for (int j = 0; j < 6; j++) packed[i * 6 + j] = Float.floatToRawIntBits(boxes.get(i)[j]);
        CompoundTag tag = entity.building();
        if (packed.length == 0) tag.remove("CsgBoxes");
        else tag.putIntArray("CsgBoxes", packed);
        entity.setBuilding(tag);
    }

    public static List<float[]> localBoxes(PhysicsPartEntity entity) {
        CompoundTag building = entity.buildingView();
        if (!building.contains("CsgBoxes")) return List.of();
        ArrayList<float[]> out = new ArrayList<>();
        if (building.contains("CsgBoxes", Tag.TAG_INT_ARRAY)) {
            int[] packed = building.getIntArray("CsgBoxes");
            for (int i = 0; i + 6 <= packed.length; i += 6) {
                float[] box = new float[6];
                for (int j = 0; j < 6; j++) box[j] = Float.intBitsToFloat(packed[i + j]);
                keep(out, box);
            }
            return out;
        }
        ListTag boxes = building.getList("CsgBoxes", Tag.TAG_LIST);
        for (int i = 0; i < boxes.size(); i++) {
            ListTag b = boxes.getList(i);
            if (b.size() != 6) continue;
            float[] box = new float[6];
            for (int j = 0; j < 6; j++) box[j] = b.getFloat(j);
            keep(out, box);
        }
        return out;
    }

    private static void keep(List<float[]> out, float[] box) {
        for (float v : box) if (!Float.isFinite(v)) return;
        if (box[3] > box[0] && box[4] > box[1] && box[5] > box[2]) out.add(box);
    }

    public static List<AABB> slices(PhysicsPartEntity entity) {
        List<float[]> boxes = entity.localCollisionBoxes();
        if (boxes.isEmpty()) return null;
        ArrayList<AABB> out = new ArrayList<>(boxes.size());
        var rotation = entity.rotation();
        for (float[] b : boxes) {
            double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
            for (int corner = 0; corner < 8; corner++) {
                Vector3f p = new Vector3f((corner & 1) == 0 ? b[0] : b[3], (corner & 2) == 0 ? b[1] : b[4], (corner & 4) == 0 ? b[2] : b[5]).rotate(rotation);
                minX = Math.min(minX, p.x); minY = Math.min(minY, p.y); minZ = Math.min(minZ, p.z);
                maxX = Math.max(maxX, p.x); maxY = Math.max(maxY, p.y); maxZ = Math.max(maxZ, p.z);
            }
            out.add(new AABB(minX + entity.getX(), minY + entity.getY(), minZ + entity.getZ(), maxX + entity.getX(), maxY + entity.getY(), maxZ + entity.getZ()));
        }
        return out;
    }
}
