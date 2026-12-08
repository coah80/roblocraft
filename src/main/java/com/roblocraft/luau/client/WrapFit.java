package com.roblocraft.luau.client;

import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.roblox.BuiltAvatar;
import com.roblocraft.roblox.PlaceWrap;
import com.roblocraft.roblox.RbxMesh;
import java.util.*;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class WrapFit {
    private WrapFit() {}

    private static final class State {
        String signature = "";
        boolean pending;
        long retryAt;
        long checkedTick = Long.MIN_VALUE;
        PlaceWrap.Solved solved;
        Matrix4f[] rest;
        Matrix4f[] restInv;
        BasePart[] parts;
        BasePart[] handles;
        float[][] bodyVertices;
        float[][] layerVertices;
        float[][] layerBones;
        int[] layerVersion;
    }

    private record Source(String mesh, float[] scale) {}
    private record TargetSource(Source render, String cage, float[] origin, float[] importOrigin, String hidden) {}
    private record LayerSource(String name, int order, Source render, String reference, String cage, float[] referenceOrigin, float[] cageOrigin, float[] importOrigin, float puffiness, float shrink, String attachment, String hidden) {}

    private static final WeakHashMap<Instance, State> STATES = new WeakHashMap<>();
    private static final long RETRY_NANOS = 10_000_000_000L;

    private static State solved(BasePart part, boolean layer) {
        Instance holder = part.parent();
        Instance model = layer ? holder.parent() : holder;
        if (model == null || !model.className().equals("Model")) return null;
        if (layer ? child(part, "WrapLayer") == null : child(part, "WrapTarget") == null) return null;
        State state = STATES.get(model);
        if (state == null) {
            if (child(model, "Humanoid") == null) return null;
            STATES.put(model, state = new State());
        }
        refresh(model, state);
        return state.solved == null ? null : state;
    }

    static boolean skinned(BasePart part) {
        if (part.children().isEmpty() || part.parent() == null || !part.parent().className().equals("Accessory")) return false;
        State state = solved(part, true);
        if (state == null) return false;
        for (int i = 0; i < state.handles.length; i++) if (state.handles[i] == part) return state.solved.layers()[i] != null && state.solved.weights()[i] != null;
        return false;
    }

    static int skinVersion(BasePart part) {
        if (part.children().isEmpty() || part.parent() == null || !part.parent().className().equals("Accessory")) return -1;
        Instance model = part.parent().parent();
        State state = model == null ? null : STATES.get(model);
        if (state == null || state.solved == null || state.layerVersion == null) return -1;
        for (int i = 0; i < state.handles.length; i++) if (state.handles[i] == part) return state.layerVersion[i];
        return -1;
    }

    static float[] bodyVertices(BasePart part) {
        if (part.children().isEmpty() || part.parent() == null || part.parent().className().equals("Accessory")) return null;
        State state = solved(part, false);
        if (state == null) return null;
        for (int p = 0; p < R15Rig.PARTS; p++) if (state.parts[p] == part) return state.bodyVertices[p];
        return null;
    }

    static boolean active(BasePart part) {
        if (part.children().isEmpty() || part.parent() == null) return false;
        boolean layer = part.parent().className().equals("Accessory");
        State state = solved(part, layer);
        if (state == null) return false;
        if (!layer) {
            for (int p = 0; p < R15Rig.PARTS; p++) if (state.parts[p] == part) return state.bodyVertices[p] != null;
            return false;
        }
        for (int i = 0; i < state.handles.length; i++) if (state.handles[i] == part) return true;
        return false;
    }

    static float[] vertices(BasePart part, float[] bounds) {
        if (part.children().isEmpty() || part.parent() == null) return null;
        boolean layer = part.parent().className().equals("Accessory");
        State state = solved(part, layer);
        if (state == null) return null;
        if (!layer) {
            for (int p = 0; p < R15Rig.PARTS; p++) if (state.parts[p] == part) return state.bodyVertices[p];
            return null;
        }
        for (int i = 0; i < state.handles.length; i++) if (state.handles[i] == part) return skinned(state, i, part, bounds);
        return null;
    }

    static boolean fitted(BasePart part) {
        Instance holder = part.parent(), model = holder == null ? null : holder.parent();
        State state = model == null ? null : STATES.get(model);
        if (state == null || state.solved == null) return false;
        for (int i = 0; i < state.handles.length; i++) if (state.handles[i] == part) return state.solved.layers()[i] != null;
        return false;
    }

    private static Instance child(Instance parent, String className) {
        for (Instance c : parent.children()) if (c.className().equals(className)) return c;
        return null;
    }

    private static void refresh(Instance model, State state) {
        if (state.pending || state.retryAt != 0 && System.nanoTime() - state.retryAt < 0) return;
        var level = Minecraft.getInstance().level;
        long tick = level == null ? Long.MIN_VALUE : level.getGameTime();
        if (tick != Long.MIN_VALUE && state.checkedTick == tick) return;
        state.checkedTick = tick;
        BasePart[] parts = new BasePart[R15Rig.PARTS];
        List<BasePart> handles = new ArrayList<>();
        StringBuilder sig = new StringBuilder();
        for (Instance c : model.children()) {
            if (c instanceof NpcClasses.MeshPart mp) {
                for (int p = 0; p < R15Rig.PARTS; p++) if (R15Rig.NAMES[p].equals(c.name())) { parts[p] = mp; break; }
            } else if (c.className().equals("Accessory") && c.findFirstChild("Handle", false) instanceof NpcClasses.MeshPart handle) {
                Instance wrap = child(handle, "WrapLayer");
                if (wrap != null && !Boolean.FALSE.equals(Visuals.get(wrap, "Enabled"))) handles.add(handle);
            }
        }
        if (handles.isEmpty()) { state.solved = null; state.signature = ""; return; }
        for (int p = 0; p < R15Rig.PARTS; p++) {
            BasePart b = parts[p];
            if (b == null) { sig.append("-;"); continue; }
            Instance target = child(b, "WrapTarget");
            sig.append(((NpcClasses.MeshPart) b).meshId).append(',').append(b.sx).append(',').append(b.sy).append(',').append(b.sz).append(',').append(target == null ? "" : NpcClasses.wrapState(ClientHost.env, target)).append(';');
        }
        for (BasePart h : handles) {
            Instance wrap = child(h, "WrapLayer");
            sig.append(((NpcClasses.MeshPart) h).meshId).append(',').append(h.sx).append(',').append(h.sy).append(',').append(h.sz).append(',').append(NpcClasses.wrapState(ClientHost.env, wrap)).append(',').append(Visuals.number(wrap, "Order", 0)).append(',').append(Visuals.number(wrap, "Puffiness", 0)).append(',').append(Visuals.number(wrap, "ShrinkFactor", 0)).append(';');
        }
        String signature = sig.toString();
        if (signature.equals(state.signature)) return;
        Matrix4f[] rest = rest(model, parts);
        if (rest == null) { state.retryAt = System.nanoTime() + RETRY_NANOS; return; }
        TargetSource[] targets = new TargetSource[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) {
            BasePart b = parts[p];
            Instance target = b == null ? null : child(b, "WrapTarget");
            if (target == null) continue;
            String[] data = NpcClasses.wrapState(ClientHost.env, target).split("\\|", -1);
            if (data.length < 6) continue;
            float[] origin = frame(data[3]), importOrigin = frame(data[5]);
            String cage = data[0];
            if (origin == null || importOrigin == null || cage.isBlank()) continue;
            targets[p] = new TargetSource(new Source(((NpcClasses.MeshPart) b).meshId, new float[] {(float) b.sx, (float) b.sy, (float) b.sz}), cage, origin, importOrigin, data[2]);
        }
        List<LayerSource> layers = new ArrayList<>();
        List<BasePart> kept = new ArrayList<>();
        for (BasePart h : handles) {
            Instance wrap = child(h, "WrapLayer");
            String[] data = NpcClasses.wrapState(ClientHost.env, wrap).split("\\|", -1);
            if (data.length < 6) continue;
            float[] reference = frame(data[4]), cage = frame(data[3]), importOrigin = frame(data[5]);
            String cageId = data[0], referenceId = data[1];
            Instance attachment = null;
            for (Instance c : h.children()) if (c.className().equals("Attachment")) { attachment = c; break; }
            if (reference == null || cage == null || importOrigin == null || cageId.isBlank() || referenceId.isBlank()) continue;
            layers.add(new LayerSource(h.parent().name(), (int) Visuals.number(wrap, "Order", 0), new Source(((NpcClasses.MeshPart) h).meshId, new float[] {(float) h.sx, (float) h.sy, (float) h.sz}), referenceId, cageId, reference, cage, importOrigin, (float) Visuals.number(wrap, "Puffiness", 0), (float) Visuals.number(wrap, "ShrinkFactor", 0), attachment == null ? "" : attachment.name(), data[2]));
            kept.add(h);
        }
        if (layers.isEmpty()) { state.signature = signature; state.solved = null; return; }
        BasePart[] handleArray = kept.toArray(BasePart[]::new);
        Fitted known = FITTED.get(signature);
        if (known != null) { adopt(state, signature, known, parts, handleArray); return; }
        state.pending = true;
        Thread.ofVirtual().start(() -> {
            PlaceWrap.Solved solved = null;
            int[] hidden = new int[2];
            try { solved = solve(layers, targets, rest, hidden); }
            catch (Exception | LinkageError e) { com.roblocraft.Roblocraft.LOGGER.warn("[Wrap] layered clothing on {} could not be fitted: {}", model.name(), e.toString()); }
            PlaceWrap.Solved result = solved;
            Minecraft.getInstance().execute(() -> {
                state.pending = false;
                if (result == null) { state.retryAt = System.nanoTime() + RETRY_NANOS; return; }
                float[][] bodies = new float[R15Rig.PARTS][];
                for (int p = 0; p < R15Rig.PARTS; p++) if (result.bodies()[p] != null) bodies[p] = NpcClient.buildMesh(result.bodies()[p]);
                Fitted made = new Fitted(result, rest, bodies);
                FITTED.put(signature, made);
                adopt(state, signature, made, parts, handleArray);
                int fitted = 0;
                for (RbxMesh m : result.layers()) if (m != null) fitted++;
                com.roblocraft.Roblocraft.LOGGER.info("[Wrap] {}: {} of {} layers fitted, hidden surface data {} of {}, notes {}", model.name(), fitted, handleArray.length, hidden[0], hidden[1], result.notes());
            });
        });
    }

    private record Fitted(PlaceWrap.Solved solved, Matrix4f[] rest, float[][] bodies) {}
    private static final int REMEMBERED = 8;
    private static final LinkedHashMap<String, Fitted> FITTED = new LinkedHashMap<>(REMEMBERED, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Fitted> eldest) { return size() > REMEMBERED; }
    };

    private static void adopt(State state, String signature, Fitted fitted, BasePart[] parts, BasePart[] handles) {
        state.signature = signature;
        state.rest = fitted.rest();
        Matrix4f[] restInv = new Matrix4f[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) restInv[p] = new Matrix4f(state.rest[p]).invert();
        state.restInv = restInv;
        state.parts = parts;
        state.handles = handles;
        state.bodyVertices = fitted.bodies();
        state.layerVertices = new float[handles.length][];
        state.layerBones = new float[handles.length][];
        state.layerVersion = new int[handles.length];
        state.solved = fitted.solved();
        for (BasePart h : handles) { var e = entity(h); if (e != null) e.dataVersion++; }
        for (BasePart p : parts) if (p != null) { var e = entity(p); if (e != null) e.dataVersion++; }
    }

    private static PlaceWrap.Solved solve(List<LayerSource> layers, TargetSource[] targets, Matrix4f[] rest, int[] hidden) throws Exception {
        List<String> issues = new ArrayList<>();
        Map<String, RbxMesh> meshes = new HashMap<>();
        PlaceWrap.Target[] bodies = new PlaceWrap.Target[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) {
            TargetSource t = targets[p];
            if (t == null) continue;
            RbxMesh render = mesh(meshes, t.render().mesh()), cage = mesh(meshes, t.cage());
            if (render == null || cage == null) continue;
            float[] scale = scale(t.render().scale(), render);
            bodies[p] = new PlaceWrap.Target(cage, t.origin(), t.importOrigin(), scale, render, scale, hidden(t.hidden(), R15Rig.NAMES[p], hidden, issues));
        }
        List<PlaceWrap.Layer> items = new ArrayList<>();
        for (LayerSource l : layers) {
            RbxMesh render = mesh(meshes, l.render().mesh()), reference = mesh(meshes, l.reference()), cage = mesh(meshes, l.cage());
            if (render == null || reference == null || cage == null) throw new java.io.IOException("missing mesh for " + l.name());
            items.add(new PlaceWrap.Layer(l.name(), l.order(), render, reference, cage, l.referenceOrigin(), l.cageOrigin(), l.importOrigin(), l.puffiness(), l.shrink(), l.attachment(), scale(l.render().scale(), render), hidden(l.hidden(), l.name(), hidden, issues)));
        }
        PlaceWrap.Solved solved = PlaceWrap.fit(items, bodies, rest);
        solved.notes().addAll(issues);
        return solved;
    }

    private static byte[] hidden(String content, String name, int[] count, List<String> issues) {
        if (content.isBlank()) return null;
        count[1]++;
        long id = com.roblocraft.luau.mc.FxAssets.id(com.roblocraft.roblox.ContentPaths.normalize(content));
        try {
            if (id <= 0) throw new java.io.IOException("no asset id in " + content);
            byte[] data = NpcClient.assets().model(id);
            if (data == null) throw new java.io.IOException("empty asset " + id);
            count[0]++;
            return data;
        } catch (Exception e) {
            issues.add("hidden surface data of " + name + " unavailable: " + e);
            return null;
        }
    }

    private static float[] scale(float[] size, RbxMesh mesh) {
        float[] bounds = NpcClient.meshBounds(mesh);
        return new float[] {size[0] / Math.max(1e-6f, bounds[0]), size[1] / Math.max(1e-6f, bounds[1]), size[2] / Math.max(1e-6f, bounds[2])};
    }

    private static RbxMesh mesh(Map<String, RbxMesh> cache, String content) throws Exception {
        String key = com.roblocraft.roblox.ContentPaths.normalize(content);
        if (cache.containsKey(key)) return cache.get(key);
        long id = com.roblocraft.luau.mc.FxAssets.id(key);
        RbxMesh mesh = id <= 0 ? null : RbxMesh.parse(NpcClient.assets().model(id));
        cache.put(key, mesh);
        return mesh;
    }

    private static float[] frame(String text) {
        String[] parts = text.split(",");
        if (parts.length != 12) return null;
        float[] out = new float[12];
        try { for (int i = 0; i < 12; i++) out[i] = Float.parseFloat(parts[i]); }
        catch (NumberFormatException e) { return null; }
        return out;
    }

    private static Matrix4f[] rest(Instance model, BasePart[] parts) {
        List<Instance> all = new ArrayList<>();
        model.descendants(all);
        IdentityHashMap<BasePart, RbxCFrame> placed = new IdentityHashMap<>();
        BasePart root = model.findFirstChild("HumanoidRootPart", false) instanceof BasePart b ? b : parts[R15Rig.LOWER_TORSO];
        if (root == null) return null;
        placed.put(root, RbxCFrame.IDENTITY);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Instance i : all) {
                if (!(i instanceof Joints.Joint j) || !i.className().equals("Motor6D") || j.part0() == null || j.part1() == null) continue;
                RbxCFrame from = placed.get(j.part0());
                if (from != null && !placed.containsKey(j.part1())) { placed.put(j.part1(), from.mul(j.c0Frame()).mul(j.c1Frame().inverse())); grew = true; }
                else if (from == null && placed.containsKey(j.part1()) && !placed.containsKey(j.part0())) { placed.put(j.part0(), placed.get(j.part1()).mul(j.c1Frame()).mul(j.c0Frame().inverse())); grew = true; }
            }
        }
        Matrix4f[] rest = new Matrix4f[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) {
            RbxCFrame f = parts[p] == null ? null : placed.get(parts[p]);
            if (f == null) { rest[p] = new Matrix4f(); continue; }
            rest[p] = SkinRender.matrix(f);
        }
        return rest;
    }

    private static final double STUD = .36;
    private static final org.joml.Vector3d CENTER = new org.joml.Vector3d();
    private static final org.joml.Quaternionf TURN = new org.joml.Quaternionf();

    private static com.roblocraft.parts.PhysicsPartEntity entity(BasePart part) {
        var level = Minecraft.getInstance().level;
        return level != null && part.replicatedEntity != 0 && level.getEntity(part.replicatedEntity) instanceof com.roblocraft.parts.PhysicsPartEntity e && !e.isRemoved() ? e : null;
    }

    private static boolean drawn(BasePart part) {
        var entity = entity(part);
        if (entity == null) return false;
        com.roblocraft.client.PhysicsPartRenderer.drawPose(entity, CENTER, TURN);
        return true;
    }

    private static RbxCFrame frame(BasePart part, double ox, double oy, double oz) {
        return part.fromBody(RbxCFrame.fromQuaternion((float) (CENTER.x / STUD - ox), (float) (CENTER.y / STUD - oy), (float) (CENTER.z / STUD - oz), TURN.x, TURN.y, TURN.z, TURN.w));
    }

    private static final Matrix4f[] SCRATCH_BONES = new Matrix4f[R15Rig.PARTS];
    private static final Matrix3f[] SCRATCH_NORMALS = new Matrix3f[R15Rig.PARTS];
    private static final float[] SCRATCH_MAT = new float[R15Rig.PARTS * 16];
    private static final Matrix4f SCRATCH_HANDLE = new Matrix4f(), SCRATCH_AT = new Matrix4f();
    private static final Vector3f SCRATCH_POS = new Vector3f(), SCRATCH_NORM = new Vector3f(), SCRATCH_TMP = new Vector3f();
    static {
        for (int i = 0; i < R15Rig.PARTS; i++) { SCRATCH_BONES[i] = new Matrix4f(); SCRATCH_NORMALS[i] = new Matrix3f(); }
    }

    private static Matrix4f setMatrix(Matrix4f dst, RbxCFrame f) {
        return dst.set(
            f.r00, f.r10, f.r20, 0,
            f.r01, f.r11, f.r21, 0,
            f.r02, f.r12, f.r22, 0,
            f.x, f.y, f.z, 1
        );
    }

    private static float[] skinned(State state, int index, BasePart handle, float[] bounds) {
        RbxMesh mesh = state.solved.layers()[index];
        BuiltAvatar.Weights weights = state.solved.weights()[index];
        if (mesh == null || weights == null) return null;
        RbxCFrame held = handle.cframe;
        for (Instance c : handle.children()) if (c instanceof Joints.Joint j && j.part1() == handle && j.part0() != null) { held = j.part0().cframe.mul(j.c0Frame()).mul(j.c1Frame().inverse()); break; }
        double ox = held.x, oy = held.y, oz = held.z;
        boolean drawn = drawn(handle);
        if (drawn) { ox = CENTER.x / STUD; oy = CENTER.y / STUD; oz = CENTER.z / STUD; }
        if (drawn) {
            setMatrix(SCRATCH_HANDLE, frame(handle, ox, oy, oz)).invert();
        } else {
            SCRATCH_HANDLE.set(
                held.r00, held.r10, held.r20, 0,
                held.r01, held.r11, held.r21, 0,
                held.r02, held.r12, held.r22, 0,
                0, 0, 0, 1
            ).invert();
        }
        SCRATCH_HANDLE.scaleLocal((float) (Math.max(1e-6f, bounds[0]) / handle.sx), (float) (Math.max(1e-6f, bounds[1]) / handle.sy), (float) (Math.max(1e-6f, bounds[2]) / handle.sz));
        float[] prev = state.layerBones[index];
        boolean same = prev != null && state.layerVertices[index] != null;
        for (int p = 0; p < R15Rig.PARTS; p++) {
            BasePart b = state.parts[p];
            Matrix4f bone = SCRATCH_BONES[p];
            if (b == null) {
                bone.set(SCRATCH_HANDLE);
            } else {
                if (drawn(b)) setMatrix(SCRATCH_AT, frame(b, ox, oy, oz));
                else SCRATCH_AT.set(
                    b.cframe.r00, b.cframe.r10, b.cframe.r20, 0,
                    b.cframe.r01, b.cframe.r11, b.cframe.r21, 0,
                    b.cframe.r02, b.cframe.r12, b.cframe.r22, 0,
                    (float) (b.cframe.x - ox), (float) (b.cframe.y - oy), (float) (b.cframe.z - oz), 1
                );
                bone.set(SCRATCH_HANDLE).mul(SCRATCH_AT).mul(state.restInv[p]);
            }
            int off = p * 16;
            bone.get(SCRATCH_MAT, off);
            if (same) {
                for (int k = 0; k < 16; k++) {
                    if (Math.abs(SCRATCH_MAT[off + k] - prev[off + k]) > 1e-4f) { same = false; break; }
                }
            }
        }
        if (same) return state.layerVertices[index];
        if (prev == null) state.layerBones[index] = prev = new float[R15Rig.PARTS * 16];
        System.arraycopy(SCRATCH_MAT, 0, prev, 0, SCRATCH_MAT.length);
        for (int p = 0; p < R15Rig.PARTS; p++) SCRATCH_NORMALS[p].set(SCRATCH_BONES[p]).invert().transpose();
        float[][] source = mesh.vertices();
        float[][] moved = new float[source.length][];
        Vector3f position = SCRATCH_POS, normal = SCRATCH_NORM, temp = SCRATCH_TMP;
        for (int i = 0; i < source.length; i++) {
            float[] v = source[i], out = v.clone();
            position.zero();
            normal.zero();
            float total = 0;
            for (int k = 0; k < 4; k++) {
                float w = weights.weights()[i][k];
                int p = weights.parts()[i][k];
                if (w <= 0 || p < 0 || p >= R15Rig.PARTS) continue;
                position.fma(w, SCRATCH_BONES[p].transformPosition(temp.set(v[0], v[1], v[2])));
                normal.fma(w, SCRATCH_NORMALS[p].transform(temp.set(v[3], v[4], v[5])));
                total += w;
            }
            if (total > 0) {
                position.div(total);
                if (normal.lengthSquared() > 1e-12f) normal.normalize();
                out[0] = position.x; out[1] = position.y; out[2] = position.z; out[3] = normal.x; out[4] = normal.y; out[5] = normal.z;
            }
            moved[i] = out;
        }
        state.layerVertices[index] = NpcClient.buildMesh(new RbxMesh(moved, mesh.faces()));
        state.layerVersion[index]++;
        return state.layerVertices[index];
    }
}
