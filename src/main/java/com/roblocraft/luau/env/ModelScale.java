package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxNumberRange;
import com.roblocraft.luau.env.types.RbxNumberSequence;
import com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint;
import com.roblocraft.luau.env.types.RbxUDim2;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ModelScale {
    private ModelScale() {}

    private static final String SLIDING = "LowerLimit:1 UpperLimit:1 Size:1 Speed:1 TargetPosition:1 Velocity:1 ServoMaxForce:3 MotorMaxForce:3";
    private static final Map<String, String> POWERS = Map.ofEntries(
        Map.entry("SpringConstraint", "FreeLength:1 Radius:1 Thickness:1 MinLength:1 MaxLength:1 Stiffness:2 Damping:2.5 MaxForce:3"),
        Map.entry("RodConstraint", "Length:1 Thickness:1"),
        Map.entry("RopeConstraint", "Length:1 Thickness:1"),
        Map.entry("PrismaticConstraint", SLIDING),
        Map.entry("CylindricalConstraint", SLIDING + " MotorMaxTorque:3 ServoMaxTorque:3"),
        Map.entry("HingeConstraint", "Radius:1 MotorMaxTorque:3 ServoMaxTorque:3"),
        Map.entry("BallSocketConstraint", "Radius:1"),
        Map.entry("UniversalConstraint", "Radius:1"),
        Map.entry("AlignPosition", "MaxForce:3 MaxVelocity:1"),
        Map.entry("AlignOrientation", "MaxTorque:3"),
        Map.entry("LinearVelocity", "VectorVelocity:1 LineVelocity:1 MaxForce:3"),
        Map.entry("AngularVelocity", "MaxTorque:3"),
        Map.entry("VectorForce", "Force:3"),
        Map.entry("Torque", "Torque:3"),
        Map.entry("LineForce", "Magnitude:1 MaxForce:3"),
        Map.entry("TorsionSpringConstraint", "Stiffness:2 Damping:2.5 MaxTorque:3 Radius:1"),
        Map.entry("ParticleEmitter", "Size:1 Speed:1 Acceleration:1"),
        Map.entry("Beam", "Width0:1 Width1:1 CurveSize0:1 CurveSize1:1"),
        Map.entry("Trail", "MaxLength:1 MinLength:1"),
        Map.entry("Fire", "Size:1 Heat:1"),
        Map.entry("Smoke", "Size:1 RiseVelocity:1"),
        Map.entry("Sound", "RollOffMinDistance:1 RollOffMaxDistance:1"),
        Map.entry("Texture", "StudsPerTileU:1 StudsPerTileV:1 OffsetStudsU:1 OffsetStudsV:1"),
        Map.entry("BillboardGui", "Size:1 StudsOffset:1 StudsOffsetWorldSpace:1 MaxDistance:1"),
        Map.entry("SurfaceGui", "PixelsPerStud:-1"),
        Map.entry("ProximityPrompt", "MaxActivationDistance:1"),
        Map.entry("ClickDetector", "MaxActivationDistance:1"),
        Map.entry("Humanoid", "HipHeight:1 WalkSpeed:1 JumpHeight:1 CameraOffset:1 JumpPower:0.5"),
        Map.entry("BodyVelocity", "Velocity:1 MaxForce:3 P:2"),
        Map.entry("BodyPosition", "MaxForce:3 P:2 D:2.5"),
        Map.entry("BodyGyro", "MaxTorque:3 P:2 D:2.5"),
        Map.entry("BodyAngularVelocity", "MaxTorque:3 P:2"),
        Map.entry("BodyForce", "Force:3"),
        Map.entry("BodyThrust", "Force:3 Location:1"),
        Map.entry("Explosion", "BlastRadius:1 BlastPressure:2"),
        Map.entry("Tool", "Grip:1"),
        Map.entry("VehicleSeat", "MaxSpeed:1 Torque:3"),
        Map.entry("DragDetector", "MaxDragTranslation:1 MinDragTranslation:1"));

    static int scaleTo(RbxEnv e, Instance s, Args a) {
        double target = a.number(1);
        if (!(target > 0)) throw a.fail("Only positive non-zero scale values are allowed.");
        Model m = (Model) s;
        double f = target / m.scale;
        if (f != 1 && (m.characterPlayer == null || Players.customBody(m))) apply(e, m, ModelMethods.pivot(m), f);
        m.scale = target;
        m.changed("ScaleFactor");
        return 0;
    }

    private static void apply(RbxEnv e, Model root, RbxCFrame pivot, double f) {
        float k = (float) f;
        ArrayList<Instance> all = new ArrayList<>();
        root.descendants(all);
        Set<Instance> inside = Collections.newSetFromMap(new IdentityHashMap<>());
        inside.addAll(all);
        for (Instance i : all) {
            if (i instanceof BasePart p) part(p, pivot, k);
            else if (i instanceof Model n) {
                n.scale *= f;
                if (n.worldPivot != null) n.worldPivot = about(pivot, n.worldPivot, k);
                n.changed("ScaleFactor");
                n.changed("WorldPivotData");
            } else if (i instanceof Joints.Joint j) j.scaleOffsets(k);
            else if (i instanceof Joints.WeldConstraint w) { if (inside.contains(w.part0) && inside.contains(w.part1)) w.scale(k); }
            else if (i instanceof Joints.Mesh m) mesh(m, k);
            else if (i instanceof FxInstance fx && fx.isA("Attachment")) FxClasses.frame(fx, fx.frame.withPosition(fx.frame.x * k, fx.frame.y * k, fx.frame.z * k));
            properties(e, i, f);
        }
        for (Instance i : all) if (i instanceof BasePart p) {
            var list = e.joints.byPart.get(p);
            if (list != null) for (Joints.Link l : new ArrayList<>(list)) if (!inside.contains(l) && l.part0() == p && inside.contains(l.part1())) {
                if (l instanceof Joints.Joint j) j.scaleOffsets(k);
                else if (l instanceof Joints.WeldConstraint w) w.scale(k);
            }
        }
    }

    private static RbxCFrame about(RbxCFrame pivot, RbxCFrame c, float k) {
        RbxCFrame local = pivot.inverse().mul(c);
        return pivot.mul(local.withPosition(local.x * k, local.y * k, local.z * k));
    }

    private static void part(BasePart p, RbxCFrame pivot, float k) {
        if (p.characterOwner != null) return;
        p.movingAlone = true;
        try { p.setCFrameInternal(about(pivot, p.cframe, k), false); } finally { p.movingAlone = false; }
        p.pivotOffset = p.pivotOffset.withPosition(p.pivotOffset.x * k, p.pivotOffset.y * k, p.pivotOffset.z * k);
        p.setSize(p.sx * k, p.sy * k, p.sz * k);
    }

    private static void mesh(Joints.Mesh m, float k) {
        m.offset = new LuaVector(m.offset.x * k, m.offset.y * k, m.offset.z * k);
        m.changed("Offset");
        if (m.meshType.equals("FileMesh")) {
            m.scale = new LuaVector(m.scale.x * k, m.scale.y * k, m.scale.z * k);
            m.changed("Scale");
        }
    }

    private static void properties(RbxEnv e, Instance i, double f) {
        String spec = POWERS.get(i.className());
        if (spec == null) return;
        for (String entry : spec.split(" ")) {
            int colon = entry.indexOf(':');
            String name = entry.substring(0, colon);
            double k = Math.pow(f, Double.parseDouble(entry.substring(colon + 1)));
            if (i.cls.member(name) instanceof ClassDesc.Property p && p.getter != null) MetaFile.assign(e, i, p, scaled(p.getter.get(e, i), k));
        }
    }

    private static Object scaled(Object value, double k) {
        if (value instanceof Number n) return n.doubleValue() * k;
        if (value instanceof LuaVector v) return new LuaVector((float) (v.x * k), (float) (v.y * k), (float) (v.z * k));
        RbxCFrame cf = RbxCFrame.from(value);
        if (cf != null) return cf.withPosition((float) (cf.x * k), (float) (cf.y * k), (float) (cf.z * k)).toLua();
        RbxNumberRange range = RbxNumberRange.from(value);
        if (range != null) return new RbxNumberRange((float) (range.min * k), (float) (range.max * k)).toLua();
        RbxNumberSequence sequence = RbxNumberSequence.from(value);
        if (sequence != null) {
            List<RbxNumberSequenceKeypoint> points = sequence.keypoints();
            RbxNumberSequenceKeypoint[] out = new RbxNumberSequenceKeypoint[points.size()];
            for (int i = 0; i < out.length; i++) { var p = points.get(i); out[i] = new RbxNumberSequenceKeypoint(p.time, (float) (p.value * k), (float) (p.envelope * k)); }
            return new RbxNumberSequence(out).toLua();
        }
        RbxUDim2 udim = RbxUDim2.from(value);
        if (udim != null) return new RbxUDim2((float) (udim.x.scale * k), udim.x.offset, (float) (udim.y.scale * k), udim.y.offset).toLua();
        return value;
    }
}
