package com.roblocraft.client.gear.impl;

import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearKind;

public final class PizzaClientGear extends GearClientBehavior {
    public PizzaClientGear() { super(GearKind.PIZZA); }

    @Override public void initialize() { ConsumablePose.register(); }

    @Override public void disconnect() { ConsumablePose.clear(); }

    @Override public boolean altGrip(int playerId) { return ConsumablePose.drinking(playerId, kind); }
}
