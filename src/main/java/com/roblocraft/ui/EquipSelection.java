package com.roblocraft.ui;

public record EquipSelection(int slot, boolean unequipped) {
    public EquipSelection select(int next) {
        if (next < 0 || next >= 9) throw new IllegalArgumentException("slot");
        return new EquipSelection(next, next == slot && !unequipped);
    }
    public EquipSelection clear() { return new EquipSelection(slot, false); }
}
