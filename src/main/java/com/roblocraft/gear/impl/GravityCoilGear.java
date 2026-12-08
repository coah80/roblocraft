package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Matrix4f;

public final class GravityCoilGear extends GearBehavior {
    public GravityCoilGear() { super(GearKind.GRAVITY_COIL); }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f(-1,0,0,0, 0,1,0,0, 0,0,-1,0, 0,0,1,1); }
    @Override public void equipped(ServerPlayer player, GearServer.State state) { GearServer.sound(player.serverLevel(), player.position(), "gravity_coil_16619553", 1, 1); }
}
