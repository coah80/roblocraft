package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

final class NpcFallback {
    private NpcFallback() {}

    static void step(RbxEnv env) {
        if (env.host.physicsWorld() != null) return;
        for (Instance i : env.instancesOf("Humanoid")) {
            if (!(i instanceof Humanoid h) || h.player != null || h.destroyed() || !h.inWorld()) continue;
            stepOne(env, h);
        }
    }

    private static void stepOne(RbxEnv env, Humanoid h) {
        if (h.parent() instanceof Model m) {
            h.rigDirty = true;
            for (Instance c : m.children()) if (c instanceof BasePart || c instanceof Joints.Link || c instanceof NpcClasses.BodyColors) h.rigDirty = true;
        }
        NpcRig rig = h.refreshRig();
        NpcClasses.applyBodyColors(h.parent());
        NpcClasses.ensureAccessories(env, h.parent());
        if (rig == null || h.dead) return;
        BasePart root = rig.root;
        if (root.anchored) {
            if (h.moveTarget != null && env.scheduler.gameTime() > h.moveDeadline) h.finishMove(false);
            return;
        }
        if (h.sit) {
            h.npcSetState("Seated");
            return;
        }
        if (h.platformStand) {
            h.npcSetState("PlatformStanding");
            return;
        }
        LuaVector target = null;
        boolean moveTo = false;
        if (h.moveTarget != null) {
            target = h.moveTarget;
            moveTo = true;
            double dx = target.x - root.cframe.x, dz = target.z - root.cframe.z;
            if (Math.sqrt(dx * dx + dz * dz) < 2) {
                h.finishMove(true);
                return;
            }
            if (env.scheduler.gameTime() > h.moveDeadline) {
                h.finishMove(false);
                return;
            }
        } else if (h.walkActive) {
            if (h.walkPart != null && !h.walkPart.destroyed()) h.walkPoint = h.walkPart.position();
            target = h.walkPoint;
            if (target != null) {
                double dx = target.x - root.cframe.x, dz = target.z - root.cframe.z;
                if (Math.sqrt(dx * dx + dz * dz) < 2) {
                    h.walkActive = false;
                    h.npcMoveDir = new LuaVector(0f, 0f, 0f);
                    h.moveDirection = h.npcMoveDir;
                    return;
                }
            }
        }
        LuaVector dir = h.npcMoveDir;
        double speed = 0;
        if (target != null) {
            double dx = target.x - root.cframe.x, dz = target.z - root.cframe.z;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len > 1e-6) dir = new LuaVector((float) (dx / len), 0f, (float) (dz / len));
        }
        if (dir != null && (dir.x != 0 || dir.z != 0)) {
            speed = h.walkSpeed;
            double step = speed * Scheduler.FRAME;
            float nx = root.cframe.x + dir.x * (float) step;
            float nz = root.cframe.z + dir.z * (float) step;
            float yaw = (float) Math.atan2(-dir.x, -dir.z);
            RbxCFrame next = h.autoRotate
                ? new RbxCFrame(nx, root.cframe.y, nz, (float) Math.cos(yaw), 0f, (float) Math.sin(yaw), 0f, 1f, 0f, -(float) Math.sin(yaw), 0f, (float) Math.cos(yaw))
                : PartClasses.withPosition(root.cframe, nx, root.cframe.y, nz);
            root.setCFrameInternal(next, true);
            h.moveDirection = dir;
            h.npcSetState("Running");
        } else if (!h.state.equals("Dead")) {
            h.npcSetState("Running");
        }
        h.npcRunning(speed);
        if (h.jump || h.npcJumpQueued) {
            h.jump = false;
            h.npcJumpQueued = false;
            h.changed("Jump");
            h.npcSetState("Jumping");
        }
    }
}
