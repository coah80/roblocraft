package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.physics.RigidBox;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

final class ModelMethods {
    private ModelMethods() {}

    static ArrayList<BasePart> parts(Instance m) {
        ArrayList<Instance> all = new ArrayList<>();
        m.descendants(all);
        ArrayList<BasePart> out = new ArrayList<>();
        for (Instance i : all) if (i instanceof BasePart b) out.add(b);
        return out;
    }

    static RbxCFrame pivot(Model m) {
        if (m.primaryPart instanceof BasePart p && p.isDescendantOf(m)) return p.cframe.mul(p.pivotOffset);
        return worldPivot(m);
    }

    static RbxCFrame worldPivot(Model m) {
        if (m.worldPivot != null) return m.worldPivot;
        float[] box = bounds(m);
        if (box == null) return RbxCFrame.IDENTITY;
        return new RbxCFrame((box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2);
    }

    static float[] bounds(Instance m) {
        float[] b = null;
        for (BasePart p : parts(m)) b = include(b, p.bodyFrame(), p);
        return b;
    }

    private static float[] include(float[] b, RbxCFrame c, BasePart p) {
        float ex = Math.abs(c.r00) * p.sx / 2 + Math.abs(c.r01) * p.sy / 2 + Math.abs(c.r02) * p.sz / 2;
        float ey = Math.abs(c.r10) * p.sx / 2 + Math.abs(c.r11) * p.sy / 2 + Math.abs(c.r12) * p.sz / 2;
        float ez = Math.abs(c.r20) * p.sx / 2 + Math.abs(c.r21) * p.sy / 2 + Math.abs(c.r22) * p.sz / 2;
        if (b == null) return new float[] {c.x - ex, c.y - ey, c.z - ez, c.x + ex, c.y + ey, c.z + ez};
        b[0] = Math.min(b[0], c.x - ex);
        b[1] = Math.min(b[1], c.y - ey);
        b[2] = Math.min(b[2], c.z - ez);
        b[3] = Math.max(b[3], c.x + ex);
        b[4] = Math.max(b[4], c.y + ey);
        b[5] = Math.max(b[5], c.z + ez);
        return b;
    }

    private static float[] framed(Model m, RbxCFrame rotation) {
        RbxCFrame inverse = rotation.inverse();
        float[] b = null;
        for (BasePart p : parts(m)) b = include(b, inverse.mul(p.bodyFrame()), p);
        return b == null ? new float[6] : b;
    }

    private static void moveParts(RbxEnv e, ArrayList<BasePart> parts, RbxCFrame delta) {
        ArrayList<RbxCFrame> targets = new ArrayList<>(parts.size());
        for (BasePart p : parts) targets.add(delta.mul(p.cframe));
        IdentityHashMap<RigidBox, Boolean> seen = new IdentityHashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            BasePart p = parts.get(i);
            RigidBox body = e.joints.bodyOf(p), solver = body == null ? null : body.assemblyBody();
            if (solver != null && solver != body && seen.put(solver, true) != null) continue;
            p.setCFrameInternal(targets.get(i), false);
        }
    }

    private static void shiftPivots(Instance root, RbxCFrame delta) {
        ArrayList<Instance> all = new ArrayList<>();
        root.descendants(all);
        for (Instance i : all) if (i instanceof Model n && n.worldPivot != null) {
            n.worldPivot = delta.mul(n.worldPivot);
            n.changed("WorldPivotData");
        }
    }

    static void pivotTo(Model m, RbxCFrame target) {
        if (m.characterPlayer != null) {
            m.env.players().moveCharacter(m.characterPlayer, target);
            return;
        }
        RbxCFrame delta = target.mul(pivot(m).inverse());
        moveParts(m.env, parts(m), delta);
        shiftPivots(m, delta);
        m.worldPivot = target;
        m.changed("WorldPivotData");
    }

    static boolean mover(RbxEnv e, BasePart p) {
        return !p.inWorld() || e.joints.assembly(p).root == p;
    }

    private static float lift(RbxEnv e, ArrayList<BasePart> own, float dx, float dy, float dz) {
        Set<BasePart> mine = Collections.newSetFromMap(new IdentityHashMap<>());
        mine.addAll(own);
        float raise = 0;
        for (int pass = 0; pass < 32; pass++) {
            double best = 0;
            for (BasePart p : own) {
                if (!p.canCollide) continue;
                RbxCFrame body = p.bodyFrame();
                RbxCFrame c = body.withPosition(body.x + dx, body.y + dy + raise, body.z + dz);
                QueryGeometry.Shape full = new QueryGeometry.Shape(c, p.sx / 2.0, p.sy / 2.0, p.sz / 2.0, p.shape);
                QueryGeometry.Shape inner = new QueryGeometry.Shape(c, Math.max(.001, p.sx / 2.0 - .01), Math.max(.001, p.sy / 2.0 - .01), Math.max(.001, p.sz / 2.0 - .01), p.shape);
                for (BasePart other : e.queries.candidates(inner.bounds())) {
                    if (!other.canCollide || other instanceof Terrain || mine.contains(other)) continue;
                    QueryGeometry.Shape o = new QueryGeometry.Shape(other);
                    if (QueryGeometry.distance(inner, o).distance() > 0) continue;
                    best = Math.max(best, o.bounds()[4] - full.bounds()[1]);
                }
            }
            if (best <= 0) break;
            raise += (float) best;
        }
        return raise;
    }

    static void register(RbxEnv env, ClassDesc model) {
        model.method("GetBoundingBox", (e, s, a) -> {
            RbxCFrame rotation = pivot((Model) s).rotation();
            float[] b = framed((Model) s, rotation);
            a.L.pushvalueRaw(rotation.mul(new RbxCFrame((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2)).toLua());
            a.L.lua_pushvector(b[3] - b[0], b[4] - b[1], b[5] - b[2]);
            return 2;
        }).method("GetExtentsSize", (e, s, a) -> {
            float[] b = framed((Model) s, pivot((Model) s).rotation());
            a.L.lua_pushvector(b[3] - b[0], b[4] - b[1], b[5] - b[2]);
            return 1;
        }).method("GetModelSize", (e, s, a) -> {
            float[] b = framed((Model) s, pivot((Model) s).rotation());
            a.L.lua_pushvector(b[3] - b[0], b[4] - b[1], b[5] - b[2]);
            return 1;
        }).method("GetModelCFrame", (e, s, a) -> {
            float[] b = bounds(s);
            return a.push((b == null ? RbxCFrame.IDENTITY : new RbxCFrame((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2)).toLua());
        }).method("MoveTo", (e, s, a) -> {
            Object v = a.required(1);
            RbxCFrame frame = RbxCFrame.from(v);
            if (frame != null) { pivotTo((Model) s, frame); return 0; }
            if (!(v instanceof LuaVector pos)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
            Model m = (Model) s;
            if (m.characterPlayer != null) {
                e.players().moveCharacter(m.characterPlayer, pos);
                return 0;
            }
            if (!m.inWorld()) return 0;
            RbxCFrame current = pivot(m);
            ArrayList<BasePart> own = parts(m);
            float dx = pos.x - current.x, dy = pos.y - current.y, dz = pos.z - current.z;
            dy += lift(e, own, dx, dy, dz);
            RbxCFrame delta = new RbxCFrame(dx, dy, dz);
            moveParts(e, own, delta);
            shiftPivots(m, delta);
            m.worldPivot = worldPivot(m).add(new LuaVector(dx, dy, dz));
            m.changed("WorldPivotData");
            return 0;
        }).method("TranslateBy", (e, s, a) -> {
            Object v = a.required(1);
            if (!(v instanceof LuaVector d)) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
            Model m = (Model) s;
            if (m.characterPlayer != null) {
                e.players().moveCharacter(m.characterPlayer, pivot(m).add(d));
                return 0;
            }
            ArrayList<BasePart> list = parts(m);
            ArrayList<RbxCFrame> targets = new ArrayList<>(list.size());
            for (BasePart p : list) targets.add(p.cframe.add(d));
            for (int i = 0; i < list.size(); i++) if (mover(e, list.get(i))) list.get(i).setCFrame(targets.get(i));
            return 0;
        }).method("SetPrimaryPartCFrame", (e, s, a) -> {
            Model m = (Model) s;
            if (!(m.primaryPart instanceof BasePart p)) throw a.fail("Model:SetPrimaryPartCFrame() failed because no PrimaryPart has been set, or the PrimaryPart no longer exists. Please set Model.PrimaryPart before using this.");
            RbxCFrame c = RbxCFrame.check(a.L, 2);
            if (m.characterPlayer != null) {
                e.players().moveCharacter(m.characterPlayer, c);
                return 0;
            }
            RbxCFrame delta = c.mul(p.cframe.inverse());
            moveParts(e, parts(m), delta);
            shiftPivots(m, delta);
            m.worldPivot = pivot(m);
            m.changed("WorldPivotData");
            return 0;
        }).method("GetPrimaryPartCFrame", (e, s, a) -> {
            Model m = (Model) s;
            if (!(m.primaryPart instanceof BasePart p)) throw a.fail("Model:GetPrimaryPartCFrame() failed because no PrimaryPart has been set, or the PrimaryPart no longer exists. Please set Model.PrimaryPart before using this.");
            return a.push(p.cframe.toLua());
        }).method("BreakJoints", (e, s, a) -> {
            e.joints.breakJoints(s);
            java.util.ArrayList<Instance> parts = new java.util.ArrayList<>();
            s.descendants(parts);
            for (Instance i : parts) if (i instanceof BasePart bp) e.host.partChanged(bp, "BreakJoints");
            return 0;
        }).method("MakeJoints", (e, s, a) -> {
            e.joints.makeJoints(s);
            return 0;
        }).method("GetScale", (e, s, a) -> a.push(((Model) s).scale))
          .method("ScaleTo", ModelScale::scaleTo);
        model.alias("moveTo", "MoveTo");
    }
}
