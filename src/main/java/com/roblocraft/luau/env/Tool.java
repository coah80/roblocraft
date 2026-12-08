package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;

public final class Tool extends BackpackItem {
    public boolean canBeDropped = true, enabled = true, manualActivationOnly, requiresHandle = true;
    public String toolTip = "";
    public RbxCFrame grip = RbxCFrame.IDENTITY;
    public boolean activated;
    Instance rightGrip;
    public Humanoid npcHolder;

    @Override public boolean equipped() { return super.equipped() || npcHolder != null && !destroyed(); }

    public static Humanoid npcOf(Instance model) {
        if (!(model instanceof Model m) || m.characterPlayer != null) return null;
        for (Instance c : m.children()) if (c instanceof Humanoid h) return h;
        return null;
    }
    double pickupAfter;

    Tool(RbxEnv env, ClassDesc cls) { super(env, cls); }
    @Override protected int memorySize() { return 896; }

    @Override protected void onWorldChanged(boolean inWorld) {
        if (!inWorld) env.worldTools.remove(this);
        else if (env.worldTools.size() < 4096) env.worldTools.add(this);
        else if (!env.worldToolLimitWarned) { env.worldToolLimitWarned = true; env.output.warn("Workspace tool pickup limit (4096) reached", null); }
    }

    @Override protected void onDestroyed() { super.onDestroyed(); env.worldTools.remove(this); }

    public java.util.Map<BasePart,RbxCFrame> rigidFrames(){BasePart h=handle();return h==null?java.util.Map.of():env.joints.rigidFrames(h);}
    public BasePart handle() {
        Instance h = findFirstChild("Handle", false);
        return h instanceof BasePart b ? b : null;
    }

    @Override public void setParent(Instance next) {
        if (next == parent) return;
        if (parentLocked || next == this || next != null && next.isDescendantOf(this)) { super.setParent(next); return; }
        Player entering = next instanceof Model m ? m.characterPlayer : null;
        Humanoid enteringNpc = entering == null ? npcOf(next) : null;
        if (enteringNpc != null && !env.applying && requiresHandle && handle() == null) return;
        Humanoid leavingNpc = npcHolder;
        if (enteringNpc != null) {
            if (next instanceof Model m) for (Instance c : new java.util.ArrayList<>(m.children())) if (c instanceof Tool other && other != this && other.npcHolder == enteringNpc) other.setParent(env.workspace());
        }
        if (leavingNpc != null && leavingNpc != enteringNpc) {
            deactivate(false);
            npcHolder = null;
            if (rightGrip != null) { rightGrip.destroy(); rightGrip = null; }
            env.host.npcToolEquipped(this, leavingNpc, false);
            event("Unequipped").fire();
        }
        if (entering != null && !env.applying && requiresHandle && handle() == null) {
            Instance bag = entering.findFirstChild("Backpack", false);
            if (parent != bag) super.setParent(bag);
            return;
        }
        Player leaving = equippedPlayer;
        if (entering != null) BackpackItem.unequip(entering, this);
        if (leaving != null && leaving != entering) {
            deactivate(false);
            equippedPlayer = null;
            if (rightGrip != null) { rightGrip.destroy(); rightGrip = null; }
            env.host.toolEquipped(this, leaving, false);
            event("Unequipped").fire();
        }
        super.setParent(next);
        if (parent != next) return;
        if (entering != null && entering != leaving) {
            equippedPlayer = entering;
            if (!env.client || netId <= 0) makeGrip(entering);
            env.host.toolEquipped(this, entering, true);
            event("Equipped").fire(mouse(entering));
        }
        if (enteringNpc != null && enteringNpc != leavingNpc) {
            npcHolder = enteringNpc;
            if (!env.client || netId <= 0) makeGripNpc(enteringNpc);
            env.host.npcToolEquipped(this, enteringNpc, true);
            event("Equipped").fire();
        }
        if (env.client && !env.applying && owner() == env.localPlayer)
            env.host.toolAction(this, entering == null ? ToolClasses.UNEQUIP : ToolClasses.EQUIP);
    }

    public boolean activate(boolean input) {
        return activate(input, true);
    }

    public boolean activate(boolean input, boolean send) {
        if (!equipped() || !enabled || input && manualActivationOnly) return false;
        activated = true;
        if (send && !env.applying) env.host.toolAction(this, ToolClasses.ACTIVATE);
        event("Activated").fire();
        return true;
    }

    public void deactivate(boolean send) {
        if (!activated) return;
        activated = false;
        if (send && !env.applying) env.host.toolAction(this, ToolClasses.DEACTIVATE);
        event("Deactivated").fire();
    }

    public boolean drop() {
        if (!equipped() || !canBeDropped) return false;
        Player p = equippedPlayer;
        pickupAfter = env.scheduler.gameTime + 0.5;
        BasePart h = handle();
        setParent(env.workspace());
        if (h != null) {
            h.anchored = false;
            h.env.touches.refresh(h);
            h.env.host.partChanged(h, "Anchored");
            h.changed("Anchored");
        }
        if (p != null) env.host.toolDropped(this, p);
        return true;
    }

    public void setGrip(RbxCFrame value) {
        if (!BasePart.finite(value)) return;
        RbxCFrame old = grip;
        if (old.x==value.x&&old.y==value.y&&old.z==value.z&&old.r00==value.r00&&old.r01==value.r01&&old.r02==value.r02&&old.r10==value.r10&&old.r11==value.r11&&old.r12==value.r12&&old.r20==value.r20&&old.r21==value.r21&&old.r22==value.r22) return;
        grip = value;
        if (rightGrip != null) assign(rightGrip, "C1", value);
        changed("Grip");
        if (old.x!=value.x||old.y!=value.y||old.z!=value.z) changed("GripPos");
        if (old.r02!=value.r02||old.r12!=value.r12||old.r22!=value.r22) changed("GripForward");
        if (old.r00!=value.r00||old.r10!=value.r10||old.r20!=value.r20) changed("GripRight");
        if (old.r01!=value.r01||old.r11!=value.r11||old.r21!=value.r21) changed("GripUp");
    }

    void makeGrip(Player p) {
        ClassDesc weld = env.cls("Weld");
        BasePart h = handle();
        if (weld == null || weld.factory == null || h == null || p.character == null) return;
        Instance arm = p.character.findFirstChild("RightHand", false);
        if (!(arm instanceof BasePart)) arm = p.character.findFirstChild("Right Arm", false);
        if (!(arm instanceof BasePart)) return;
        rightGrip = env.create("Weld");
        rightGrip.setName("RightGrip");
        assign(rightGrip, "Part0", arm); assign(rightGrip, "Part1", h);
        assign(rightGrip, "C0", gripFrame(arm, p.characterLayout));
        assign(rightGrip, "C1", grip);
        rightGrip.setParent(arm);
    }

    private static RbxCFrame gripFrame(Instance arm, com.roblocraft.client.avatar.R15Rig.Layout layout) {
        if (arm.findFirstChild("RightGripAttachment", false) instanceof FxInstance attachment && attachment.isA("Attachment")) return attachment.frame;
        var matrix = layout == null || !"RightHand".equals(arm.name()) ? null : layout.attachment(com.roblocraft.client.avatar.R15Rig.RIGHT_HAND, "RightGripAttachment");
        return matrix == null ? new RbxCFrame(0,-1,0,1,0,0,0,0,1,0,-1,0) : HumanoidDescriptions.frame(com.roblocraft.client.avatar.R15Rig.toCFrame(matrix));
    }

    void makeGripNpc(Humanoid humanoid) {
        ClassDesc weld = env.cls("Weld");
        BasePart h = handle();
        if (weld == null || weld.factory == null || h == null || !(humanoid.parent instanceof Model m)) return;
        Instance arm = m.findFirstChild("RightHand", false);
        if (!(arm instanceof BasePart)) arm = m.findFirstChild("Right Arm", false);
        if (!(arm instanceof BasePart)) return;
        if (rightGrip != null) { rightGrip.destroy(); rightGrip = null; }
        rightGrip = env.create("Weld");
        rightGrip.setName("RightGrip");
        assign(rightGrip, "Part0", arm); assign(rightGrip, "Part1", h);
        assign(rightGrip, "C0", gripFrame(arm, null));
        assign(rightGrip, "C1", grip);
        rightGrip.setParent(arm);
    }

    static void assign(Instance i, String property, Object value) {
        if (i.cls.member(property) instanceof ClassDesc.Property p && p.setter != null) p.setter.set(i.env, i, value);
    }

    @Override protected void copyPropertiesTo(Instance copy) {
        super.copyPropertiesTo(copy);
        Tool t = (Tool) copy;
        t.canBeDropped = canBeDropped; t.enabled = enabled; t.manualActivationOnly = manualActivationOnly;
        t.requiresHandle = requiresHandle; t.toolTip = toolTip; t.grip = grip;
    }
}
