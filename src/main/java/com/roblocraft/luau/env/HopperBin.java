package com.roblocraft.luau.env;

public final class HopperBin extends BackpackItem {
    public boolean active;
    public String binType = "Script";

    HopperBin(RbxEnv env, ClassDesc cls) { super(env, cls); }
    @Override protected int memorySize() { return 704; }

    public void select(boolean value) {
        Player p = owner();
        if (value && p == null || value == active) return;
        if (value) BackpackItem.unequip(p, this);
        active = value;
        equippedPlayer = value ? p : null;
        changed("Active");
        env.host.toolEquipped(this, p, value);
        if (value) event("Selected").fire(mouse(p));
        else event("Deselected").fire();
        event("ReplicatedSelectedChanged").fire(value);
        if (env.client && !env.applying && p == env.localPlayer) env.host.toolAction(this, value ? ToolClasses.EQUIP : ToolClasses.UNEQUIP);
    }

    @Override public void setParent(Instance next) {
        if (parent != next && active) select(false);
        super.setParent(next);
    }

    @Override protected void copyPropertiesTo(Instance copy) {
        super.copyPropertiesTo(copy);
        HopperBin h = (HopperBin) copy; h.binType = binType; h.active = active;
    }
}
