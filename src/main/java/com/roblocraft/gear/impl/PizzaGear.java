package com.roblocraft.gear.impl;

import com.roblocraft.gear.GearKind;
import org.joml.Matrix4f;

public final class PizzaGear extends ConsumableDrinkGear {
    public PizzaGear() { super(GearKind.PIZZA, 1.6, 16, "pizza_22593428", 1, "pizza_22593942", 1); }

    @Override public Matrix4f grip(boolean alt) {
        return alt
                ? grip(.3f, -.8f, 1.55f, 0, 0, 1, 0.099503719f, 0.99503719f, 0, -0.99503719f, 0.099503719f, 0)
                : grip(.55f, -.1f, -.1f, -0.14898f, 0, -0.98884f, 0, 1, 0, 0.98884f, 0, -0.14898f);
    }
}
