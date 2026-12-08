package com.roblocraft.luau.env;

import java.util.LinkedHashMap;

public final class NpcRig {
    public final Model model;
    public final BasePart root;
    public final BasePart torso;
    public final BasePart head;
    public final String rigType;
    public final LinkedHashMap<String, BasePart> parts = new LinkedHashMap<>();

    private NpcRig(Model model, BasePart root, BasePart torso, BasePart head, String rigType) {
        this.model = model;
        this.root = root;
        this.torso = torso;
        this.head = head;
        this.rigType = rigType;
    }

    public static BasePart part(Instance model, String name) {
        if (model == null) return null;
        Instance i = model.findFirstChild(name, false);
        return i instanceof BasePart b ? b : null;
    }

    public static NpcRig detect(Instance modelInstance) {
        if (!(modelInstance instanceof Model model)) return null;
        BasePart rootPart = part(model, "HumanoidRootPart");
        BasePart torso = part(model, "Torso");
        BasePart upper = part(model, "UpperTorso");
        BasePart lower = part(model, "LowerTorso");
        BasePart head = part(model, "Head");
        boolean r15 = upper != null || lower != null || part(model, "LeftUpperArm") != null || part(model, "RightUpperArm") != null
            || part(model, "LeftHand") != null || part(model, "RightHand") != null;
        if (!r15) {
            for (Instance c : model.children()) if (c instanceof BasePart b && (b.className().equals("MeshPart"))) { r15 = true; break; }
        }
        BasePart rigTorso = r15 ? (upper != null ? upper : lower != null ? lower : torso) : torso;
        BasePart root = rootPart != null ? rootPart : rigTorso;
        if (root == null || head == null && !r15 || rigTorso == null && !r15) {
            if (root == null) return null;
            if (!r15 && (torso == null || head == null)) return null;
            if (r15 && upper == null && lower == null && torso == null) return null;
        }
        NpcRig rig = new NpcRig(model, root, rigTorso, head, r15 ? "R15" : "R6");
        String[] r6 = {"HumanoidRootPart", "Torso", "Head", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
        String[] r15names = {"HumanoidRootPart", "UpperTorso", "LowerTorso", "Head", "RightUpperArm", "RightLowerArm", "RightHand",
            "LeftUpperArm", "LeftLowerArm", "LeftHand", "RightUpperLeg", "RightLowerLeg", "RightFoot",
            "LeftUpperLeg", "LeftLowerLeg", "LeftFoot"};
        for (String n : r15 ? r15names : r6) {
            BasePart p = part(model, n);
            if (p != null) rig.parts.put(n, p);
        }
        if (!r15 && rig.parts.size() < 3) return null;
        return rig;
    }


    public static java.util.ArrayList<BasePart> partsOf(Instance model) {
        java.util.ArrayList<BasePart> out = new java.util.ArrayList<>();
        if (model == null) return out;
        java.util.ArrayList<Instance> all = new java.util.ArrayList<>();
        model.descendants(all);
        for (Instance i : all) if (i instanceof BasePart b) out.add(b);
        return out;
    }

    public boolean valid() {
        return root != null && !root.destroyed() && model != null && !model.destroyed();
    }
}
