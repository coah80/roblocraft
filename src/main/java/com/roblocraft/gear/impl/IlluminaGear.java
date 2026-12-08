package com.roblocraft.gear.impl;

import com.roblocraft.gear.GearKind;
import net.minecraft.server.level.ServerPlayer;

public final class IlluminaGear extends ClassicSwordGear {
    public IlluminaGear() { super(GearKind.ILLUMINA, 10, 20, 40, 4, -1.5f, 1.5, 1.4, 4, 80, -1, 15, 3.2); }

    @Override protected void hop(ServerPlayer player) {
        var velocity = player.getDeltaMovement();
        player.setDeltaMovement(velocity.x, velocity.y + .08, velocity.z);
        player.hurtMarked = true;
    }
}
