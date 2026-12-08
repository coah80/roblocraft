package com.roblocraft.client;

import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.roblox.AssetFailures;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class AssetNotice {
    private static final int QUIET_TICKS = 100;
    private static int seen, told, quiet;

    private AssetNotice() {}

    static void initialize() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> { AssetFailures.forgetRefused(); seen = told = quiet = 0; });
        ClientTickEvents.END_CLIENT_TICK.register(AssetNotice::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null) return;
        int now = AssetFailures.refused();
        if (now != seen) { seen = now; quiet = 0; return; }
        if (seen == told || ++quiet < QUIET_TICKS) return;
        told = seen;
        String text = UsernameClient.keyed()
            ? "Roblox refused " + seen + " assets of this place: not authorized, even with your Open Cloud API key."
            : "Roblox refused " + seen + " assets of this place: not authorized. Add an Open Cloud API key in Roblocraft settings to load them.";
        mc.player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GOLD), false);
    }
}
