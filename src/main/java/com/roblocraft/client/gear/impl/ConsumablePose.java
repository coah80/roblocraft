package com.roblocraft.client.gear.impl;

import com.roblocraft.gear.ConsumablePosePayload;
import com.roblocraft.gear.GearKind;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import java.util.HashMap;
import java.util.Map;

public final class ConsumablePose {
    private static final Map<Integer, java.util.Set<Integer>> DRINKING = new HashMap<>();
    private static boolean registered;

    private ConsumablePose() {}

    public static void register() {
        if (registered) return;
        registered = true;
        ClientPlayNetworking.registerGlobalReceiver(ConsumablePosePayload.TYPE, (payload, context) -> {
            var kinds = DRINKING.computeIfAbsent(payload.player(), id -> new java.util.HashSet<>());
            if (payload.drinking()) kinds.add(payload.gear()); else kinds.remove(payload.gear());
            if (kinds.isEmpty()) DRINKING.remove(payload.player());
        });
    }

    public static boolean drinking(int player, GearKind kind) {
        var state = DRINKING.get(player);
        return state != null && state.contains(kind.ordinal());
    }

    public static void clear() { DRINKING.clear(); }
}
