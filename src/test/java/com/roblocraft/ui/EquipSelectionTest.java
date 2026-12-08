package com.roblocraft.ui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EquipSelectionTest {
    @Test void sameSlotToggles() {
        var equipped=new EquipSelection(3,false);
        assertEquals(new EquipSelection(3,true),equipped.select(3));
        assertEquals(equipped,equipped.select(3).select(3));
    }
    @Test void otherSlotEquips() {
        assertEquals(new EquipSelection(5,false),new EquipSelection(3,false).select(5));
        assertEquals(new EquipSelection(5,false),new EquipSelection(3,true).select(5));
    }
    @Test void slotPacketAndRespawnClear() {
        assertFalse(new EquipSelection(3,true).clear().unequipped());
        assertFalse(new EquipSelection(0,false).unequipped());
    }
    @Test void rejectsInvalidSlot() {
        assertThrows(IllegalArgumentException.class,()->new EquipSelection(0,false).select(9));
    }
}
