package com.roblocraft.gear.impl;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Matrix4f;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class WitchesBrewGear extends ConsumableDrinkGear {
    private static final float GROW = 1.05f;
    private final Map<UUID, Brew> brews = new HashMap<>();

    public WitchesBrewGear() { super(GearKind.WITCHES_BREW, 0, 60, "witches_brew_10721950", .5f, "witches_brew_10722059", .5f); }

    @Override public Matrix4f grip(boolean alt) {
        return alt
                ? grip(1.5f, -.5f, .3f, 1, 0, 0, 0, 0.65103841f, -0.75904478f, 0, 0.75904478f, 0.65103841f)
                : grip(0.03f, 0, 0, 0.217036352f, 0, -0.976163507f, 0, 1, 0, 0.976163507f, 0, 0.217036352f);
    }

    @Override public void register() {
        super.register();
        BrewHeadPayload.register();
    }

    @Override protected void sipped(ServerPlayer player) {
        if (brews.containsKey(player.getUUID()) || !player.isAlive()) return;
        Brew brew = new Brew();
        brew.color = GearServer.randomColor(player.serverLevel());
        brew.scale = GROW;
        brew.steps = 1;
        brew.phase = 0;
        brew.wait = player.serverLevel().getGameTime() + 2;
        brews.put(player.getUUID(), brew);
        BrewHeadPayload.send(player, brew.color, brew.scale);
        Roblocraft.LOGGER.info("[Consumable] witches_brew start color={} scale={}", Integer.toHexString(brew.color), brew.scale);
    }

    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        super.tick(player, state, held);
        Brew brew = brews.get(player.getUUID());
        if (brew == null) return;
        long now = player.serverLevel().getGameTime();
        if (now < brew.wait) return;
        if (brew.phase == 0) {
            if (brew.steps < 10) {
                brew.scale *= GROW;
                brew.steps++;
                brew.wait = now + 2;
                BrewHeadPayload.send(player, brew.color, brew.scale);
                Roblocraft.LOGGER.info("[Consumable] witches_brew grow step={} scale={}", brew.steps, brew.scale);
            } else {
                brew.phase = 1;
                brew.wait = now + 240;
                Roblocraft.LOGGER.info("[Consumable] witches_brew hold scale={}", brew.scale);
            }
        } else if (brew.phase == 1) {
            brew.phase = 2;
            brew.steps = 1;
            brew.scale /= GROW;
            brew.wait = now + 2;
            BrewHeadPayload.send(player, brew.color, brew.scale);
            Roblocraft.LOGGER.info("[Consumable] witches_brew shrink step={} scale={}", brew.steps, brew.scale);
        } else if (brew.steps < 10) {
            brew.scale /= GROW;
            brew.steps++;
            brew.wait = now + 2;
            BrewHeadPayload.send(player, brew.color, brew.scale);
            Roblocraft.LOGGER.info("[Consumable] witches_brew shrink step={} scale={}", brew.steps, brew.scale);
        } else {
            brews.remove(player.getUUID());
            BrewHeadPayload.send(player, -1, 1);
            Roblocraft.LOGGER.info("[Consumable] witches_brew restored");
        }
    }

    @Override public void reset(ServerPlayer player, GearServer.State state) {
        super.reset(player, state);
        if (brews.remove(player.getUUID()) != null) {
            BrewHeadPayload.send(player, -1, 1);
            Roblocraft.LOGGER.info("[Consumable] witches_brew cleared");
        }
    }

    private static final class Brew {
        int color, phase, steps;
        float scale;
        long wait;
    }
}
