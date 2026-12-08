package com.roblocraft.gear.impl;

import com.roblocraft.client.avatar.AnimationLibrary;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.gear.GearKind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class GearHandles {
    private GearHandles() {}
    static Matrix4f hand(ServerPlayer player, GearKind kind) {
        var pose = R6Rig.pose(AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("toolnone")).sample(.2f));
        return new Matrix4f().translation((float) player.getX(), (float) player.getY(), (float) player.getZ())
                .rotateY((float) Math.toRadians(180 - player.getYRot())).scale(.36f).mul(R6Rig.grip(pose[com.roblocraft.gear.GearServer.handSlot(player)==net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND?3:2])).mul(kind.grip(false).invert());
    }
    static Vec3 point(Matrix4f hand, float x, float y, float z) {
        Vector3f v = hand.transformPosition(new Vector3f(x, y, z));
        return new Vec3(v.x, v.y, v.z);
    }
}
