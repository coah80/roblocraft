package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;

final class CharacterJoints {
    private CharacterJoints() {}

    static BasePart part(Model m, String name) {
        Instance i = m.findFirstChild(name, false);
        return i instanceof BasePart b ? b : null;
    }

    static void joint(RbxEnv env, Instance parent, String name, BasePart part0, BasePart part1, RbxCFrame c0, RbxCFrame c1) {
        if (part0 == null || part1 == null || parent == null) return;
        Instance existing = parent.findFirstChild(name, false);
        boolean made = !(existing instanceof Joints.Joint old && old.isA("Motor6D"));
        Joints.Joint j = made ? (Joints.Joint) env.create("Motor6D") : (Joints.Joint) existing;
        if (made && j instanceof Joints.Motor6D motor) motor.maxVelocity = 0.1;
        j.setName(name);
        j.part0 = part0;
        j.part1 = part1;
        j.c0 = c0;
        j.c1 = c1;
        j.dirty = true;
        j.setParent(parent);
    }

    record Slot(String part, String name, float x, float y, float z) {}

    static final Slot[] R6_ATTACHMENTS = {
        new Slot("Head", "HairAttachment", 0, 0.6f, 0), new Slot("Head", "HatAttachment", 0, 0.6f, 0), new Slot("Head", "FaceFrontAttachment", 0, 0, -0.6f),
        new Slot("Head", "FaceCenterAttachment", 0, 0, 0), new Slot("Torso", "NeckAttachment", 0, 1, 0), new Slot("Torso", "BodyFrontAttachment", 0, 0, -0.5f),
        new Slot("Torso", "BodyBackAttachment", 0, 0, 0.5f), new Slot("Torso", "LeftCollarAttachment", -1, 1, 0), new Slot("Torso", "RightCollarAttachment", 1, 1, 0),
        new Slot("Torso", "WaistFrontAttachment", 0, -1, -0.5f), new Slot("Torso", "WaistCenterAttachment", 0, -1, 0), new Slot("Torso", "WaistBackAttachment", 0, -1, 0.5f),
        new Slot("Left Arm", "LeftShoulderAttachment", 0, 1, 0), new Slot("Left Arm", "LeftGripAttachment", 0, -1, 0), new Slot("Right Arm", "RightShoulderAttachment", 0, 1, 0),
        new Slot("Right Arm", "RightGripAttachment", 0, -1, 0), new Slot("Left Leg", "LeftFootAttachment", 0, -1, 0), new Slot("Right Leg", "RightFootAttachment", 0, -1, 0),
        new Slot("HumanoidRootPart", "RootAttachment", 0, 0, 0)
    };

    static void attachments(RbxEnv env, Model m) {
        for (Slot s : R6_ATTACHMENTS) {
            BasePart part = part(m, s.part());
            if (part == null || part.findFirstChild(s.name(), false) != null) continue;
            FxInstance att = (FxInstance) env.create("Attachment");
            att.setName(s.name());
            att.frame = new RbxCFrame(s.x(), s.y(), s.z());
            att.setParent(part);
        }
    }

    static final RbxCFrame DOWN = new RbxCFrame(0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 1, 0);
    static final RbxCFrame DOWN_NEG = new RbxCFrame(0, 0, 0, -1, 0, 0, 0, 0, -1, 0, 1, 0);

    static void create(RbxEnv env, Model m, boolean r15) {
        BasePart root = part(m, "HumanoidRootPart"), torso = part(m, "Torso"), head = part(m, "Head");
        BasePart ra = part(m, "Right Arm"), la = part(m, "Left Arm"), rl = part(m, "Right Leg"), ll = part(m, "Left Leg");
        if (torso == null) return;
        if (r15) {
            joint(env, torso, "Root", root, torso, DOWN, DOWN);
            joint(env, head != null ? head : torso, "Neck", torso, head, new RbxCFrame(0, 1, 0, -1, 0, 0, 0, 0, 1, 0, 1, 0), new RbxCFrame(0, -0.5f, 0, -1, 0, 0, 0, 0, 1, 0, 1, 0));
            joint(env, torso, "RightShoulder", torso, ra, new RbxCFrame(1, 0.5f, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0), new RbxCFrame(-0.5f, 0.5f, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0));
            joint(env, torso, "LeftShoulder", torso, la, new RbxCFrame(-1, 0.5f, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0), new RbxCFrame(0.5f, 0.5f, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0));
            joint(env, torso, "RightHip", torso, rl, new RbxCFrame(1, -1, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0), new RbxCFrame(0.5f, 1, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0));
            joint(env, torso, "LeftHip", torso, ll, new RbxCFrame(-1, -1, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0), new RbxCFrame(-0.5f, 1, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0));
            return;
        }
        attachments(env, m);
        joint(env, root, "RootJoint", root, torso, DOWN, DOWN);
        joint(env, torso, "Neck", torso, head, new RbxCFrame(0, 1, 0, -1, 0, 0, 0, 0, 1, 0, 1, 0), new RbxCFrame(0, -0.5f, 0, -1, 0, 0, 0, 0, 1, 0, 1, 0));
        joint(env, torso, "Right Shoulder", torso, ra, new RbxCFrame(1, 0.5f, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0), new RbxCFrame(-0.5f, 0.5f, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0));
        joint(env, torso, "Left Shoulder", torso, la, new RbxCFrame(-1, 0.5f, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0), new RbxCFrame(0.5f, 0.5f, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0));
        joint(env, torso, "Right Hip", torso, rl, new RbxCFrame(1, -1, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0), new RbxCFrame(0.5f, 1, 0, 0, 0, 1, 0, 1, 0, -1, 0, 0));
        joint(env, torso, "Left Hip", torso, ll, new RbxCFrame(-1, -1, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0), new RbxCFrame(-0.5f, 1, 0, 0, 0, -1, 0, 1, 0, 1, 0, 0));
    }
}
