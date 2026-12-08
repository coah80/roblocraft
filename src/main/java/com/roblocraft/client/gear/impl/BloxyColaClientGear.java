package com.roblocraft.client.gear.impl;

import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearKind;

public final class BloxyColaClientGear extends GearClientBehavior {
    public BloxyColaClientGear() { super(GearKind.BLOXY_COLA); }

    @Override public void initialize() { ConsumablePose.register(); }

    @Override public void disconnect() { ConsumablePose.clear(); }

    @Override public boolean altGrip(int playerId) { return ConsumablePose.drinking(playerId, kind); }
}
