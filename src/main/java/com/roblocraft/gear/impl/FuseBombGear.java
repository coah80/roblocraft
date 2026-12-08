package com.roblocraft.gear.impl;

import com.roblocraft.client.avatar.AnimationLibrary;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class FuseBombGear extends GearBehavior {
    public FuseBombGear() { super(GearKind.FUSE_BOMB); }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f(0,0,1,0, 0,1,0,0, -1,0,0,0, -.5f,0,0,1); }
    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        if (!player.isAlive()) return false;
        Vec3 pos = handle(player);
        GearServer.sound(player.serverLevel(), pos, "fuse_bomb_11565378", 1, 1);
        GearServer.spawn(player, kind, pos, Vec3.ZERO, 0x901900);
        return true;
    }
    private Vec3 handle(ServerPlayer player) {
        var pose = R6Rig.pose(AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("toolnone")).sample(.2f));
        Vector3f v = new Matrix4f().rotateY((float) Math.toRadians(180 - player.getYRot())).scale(.36f).mul(R6Rig.grip(pose[GearServer.handSlot(player)==net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND?3:2])).mul(kind.grip(false).invert()).getTranslation(new Vector3f());
        return player.position().add(v.x, v.y, v.z);
    }
}
