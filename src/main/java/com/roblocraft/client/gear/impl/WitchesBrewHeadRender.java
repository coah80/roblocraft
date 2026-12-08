package com.roblocraft.client.gear.impl;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;

public final class WitchesBrewHeadRender {
    private static final ThreadLocal<State> ACTIVE = new ThreadLocal<>();

    private WitchesBrewHeadRender() {}

    public static State active() { return ACTIVE.get(); }

    public static void render(PlayerModel<?> model, int player, Runnable draw) {
        State previous = ACTIVE.get();
        ACTIVE.set(new State(model.head, model.hat, WitchesBrewClientGear.headScale(player), WitchesBrewClientGear.headColor(player)));
        try {
            draw.run();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    public record State(ModelPart head, ModelPart hat, float scale, int color) {
        public boolean affects(ModelPart part) { return part == head || part == hat; }

        public int tint(int original) {
            if (color < 0) return original;
            int r = (original >> 16 & 255) * (color >> 16 & 255) / 255;
            int g = (original >> 8 & 255) * (color >> 8 & 255) / 255;
            int b = (original & 255) * (color & 255) / 255;
            return original & 0xff000000 | r << 16 | g << 8 | b;
        }
    }
}
