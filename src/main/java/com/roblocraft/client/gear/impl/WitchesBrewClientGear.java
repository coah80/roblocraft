package com.roblocraft.client.gear.impl;

import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.BrewHeadPayload;
import com.roblocraft.gear.GearKind;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import java.util.HashMap;
import java.util.Map;

public final class WitchesBrewClientGear extends GearClientBehavior {
    private static final Map<Integer, float[]> HEADS = new HashMap<>();
    private static boolean registered;

    public WitchesBrewClientGear() { super(GearKind.WITCHES_BREW); }

    public static int headColor(int player) {
        var head = HEADS.get(player);
        return head == null ? -1 : (int) head[0];
    }

    public static float headScale(int player) {
        var head = HEADS.get(player);
        return head == null ? 1f : head[1];
    }

    @Override public void initialize() {
        ConsumablePose.register();
        if (registered) return;
        registered = true;
        ClientPlayNetworking.registerGlobalReceiver(BrewHeadPayload.TYPE, (payload, context) -> {
            if (payload.color() < 0) HEADS.remove(payload.player());
            else HEADS.put(payload.player(), new float[]{payload.color(), payload.scale()});
        });
    }

    @Override public void disconnect() {
        ConsumablePose.clear();
        HEADS.clear();
    }

    @Override public boolean altGrip(int playerId) { return ConsumablePose.drinking(playerId, kind); }
}
