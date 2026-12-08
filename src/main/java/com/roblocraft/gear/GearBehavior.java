package com.roblocraft.gear;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public abstract class GearBehavior {
    public final GearKind kind;
    protected GearBehavior(GearKind kind) { this.kind = kind; }
    public void register() {}
    public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) { return true; }
    public void key(ServerPlayer player, GearServer.State state, int key, boolean down) {}
    public boolean clicksWhileWaiting() { return false; }
    public void prepareActivate(ServerPlayer player, GearServer.State state, long now) {}
    public void tick(ServerPlayer player, GearServer.State state, boolean held) {}
    public boolean perInstanceCooldown(){return false;}
    public void levelTick(ServerLevel level) {}
    public void equipped(ServerPlayer player, GearServer.State state) {}
    public void unequipped(ServerPlayer player, GearServer.State state) {}
    public void reset(ServerPlayer player, GearServer.State state) {}
    public Matrix4f grip(boolean alt) { return null; }
}
