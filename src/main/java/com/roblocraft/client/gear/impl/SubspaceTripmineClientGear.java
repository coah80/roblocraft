package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.client.gear.GearClientState;
import com.roblocraft.client.gear.RangedGearRenderer;
import com.roblocraft.gear.GearKind;
import net.minecraft.client.Minecraft;

public final class SubspaceTripmineClientGear extends GearClientBehavior {
    private static boolean renderers;
    public SubspaceTripmineClientGear() { super(GearKind.SUBSPACE_TRIPMINE); }
    @Override public void initialize() {
        if (renderers) return;
        renderers = true;
        RangedGearRenderer.initialize();
    }
    @Override public GearClientState.CursorKind cursor() {
        if (!RobloxServer.serverPresent()) return GearClientState.CursorKind.ARROW;
        return GearClientState.enabled(kind) ? GearClientState.CursorKind.ARROW : GearClientState.CursorKind.ARROW_FAR;
    }
    @Override public boolean renderHeld(net.minecraft.world.item.ItemStack item, int player, com.mojang.blaze3d.vertex.PoseStack stack, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        return RobloxServer.serverPresent() && !com.roblocraft.client.gear.GearClient.mcMode(player) && !GearClientState.enabled(kind, player);
    }
    @Override public void tick(Minecraft mc, boolean held) {}
}
