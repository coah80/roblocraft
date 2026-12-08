package com.roblocraft.gear.impl;

import com.roblocraft.gear.GearKind;
import org.joml.Matrix4f;

public final class BloxyColaGear extends ConsumableDrinkGear {
    public BloxyColaGear() { super(GearKind.BLOXY_COLA, 5, 60, "bloxy_cola_10721950", .5f, "bloxy_cola_10722059", .5f); }

    @Override public Matrix4f grip(boolean alt) {
        return alt
                ? grip(1.5f, -.5f, .3f, 1, 0, 0, 0, 0.65103841f, -0.75904478f, 0, 0.75904478f, 0.65103841f)
                : grip(0.03f, 0, 0, 0.217036352f, 0, -0.976163507f, 0, 1, 0, 0.976163507f, 0, 0.217036352f);
    }
}
