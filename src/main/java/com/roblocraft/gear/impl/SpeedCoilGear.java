package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Matrix4f;

public final class SpeedCoilGear extends GearBehavior {
    public SpeedCoilGear() { super(GearKind.SPEED_COIL); }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f(-0.707106709f,0.707106829f,0,0, -0.707106829f,-0.707106709f,0,0, 0,0,1,0, 0,0,-1,1); }
    @Override public void equipped(ServerPlayer player, GearServer.State state) { GearServer.sound(player.serverLevel(), player.position(), "speed_coil_99173388", 1, 1); }
}
