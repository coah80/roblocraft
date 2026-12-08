package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearKind;
import com.roblocraft.humanoid.Humanoid;
import com.roblocraft.physics.HumanoidBody;
import net.minecraft.client.Minecraft;

public final class GravityCoilClientGear extends GearClientBehavior {
    private static final Humanoid.Mod LIFT = new Humanoid.Mod() {
        @Override public void kernelForce(Humanoid humanoid) { humanoid.body.forceAtCenter(0, HumanoidBody.MASS_TOTAL * 196.2 * .75, 0); }
    };
    private boolean on;
    public GravityCoilClientGear() { super(GearKind.GRAVITY_COIL); }
    @Override public void tick(Minecraft mc, boolean held) {
        var player = mc.player;
        if (player == null) return;
        var state = RobloxPlayerState.INSTANCE;
        if (held && RobloxServer.serverPresent() && RobloxServer.enabled(player) && state.controls(player)) { state.getController().humanoid().setMod("gravity_coil", LIFT); on = true; }
        else if (on) { state.getController().humanoid().removeMod("gravity_coil"); on = false; }
    }
    @Override public void disconnect() {
        if (!on) return;
        on = false;
        var player = Minecraft.getInstance().player;
        if (player != null && RobloxPlayerState.INSTANCE.controls(player)) RobloxPlayerState.INSTANCE.getController().humanoid().removeMod("gravity_coil");
    }
}
