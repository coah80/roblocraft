package com.roblocraft.luau.mc;

import com.roblocraft.humanoid.HumanoidController;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.Humanoid;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.NpcClasses;
import com.roblocraft.luau.env.NpcRig;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.parts.PhysicsPartEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import net.minecraft.server.level.ServerLevel;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class NpcSim {
    static final double STUD = 0.36;
    static final double SLEEP_BLOCKS = 128;
    final McHost host;
    final ServerNpcWorld world;
    final IdentityHashMap<Humanoid, Body> bodies = new IdentityHashMap<>();
    final HashMap<Humanoid, Boolean> deadHandled = new HashMap<>();

    static final class Body {
        HumanoidController view;
        com.roblocraft.humanoid.Humanoid controller;
        ServerNpcWorld ownWorld;
        boolean placed;
        RbxCFrame lastWritten;
        String lastState = "Running";
        Instance model;
        boolean released;
        double rx, ry, rz;
        int ticksSinceRefresh;
        int downSince = -1;
    }

    NpcSim(McHost host) {
        this.host = host;
        this.world = new ServerNpcWorld(host.level);
    }

    ServerLevel level() { return host.level; }

    void close() {
        bodies.clear();
        deadHandled.clear();
    }

    void onDied(Humanoid h) {
        release(h, true);
    }

    private void anchorParts(java.util.List<BasePart> parts, boolean rig) {
        for (BasePart p : parts) {
            PhysicsPartEntity e = host.entities.get(p);
            if (e == null) continue;
            e.rigFrozen = rig;
            boolean want = rig || p.anchored;
            e.anchored = want;
            if (e.body != null) {
                e.body.anchored = want;
                if (!want) e.body.wake();
            }
        }
    }

    void releaseModel(Instance model) {
        if (model == null) return;
        for (BasePart p : NpcRig.partsOf(model)) {
            PhysicsPartEntity e = host.entities.get(p);
            if (e == null || !e.rigFrozen) continue;
            e.rigFrozen = false;
            e.anchored = p.anchored;
            if (e.body != null) {
                e.body.anchored = p.anchored;
                if (!p.anchored) e.body.wake();
            }
        }
    }

    private void release(Humanoid h, boolean died) {
        Body body = bodies.remove(h);
        Instance model = body != null && body.model != null ? body.model : h.parent();
        releaseModel(model);
        if (died) deadHandled.put(h, true);
    }

    int tickCount;
    final ArrayList<Humanoid> cachedNpcs = new ArrayList<>();
    final HashMap<Long, ArrayList<PhysicsPartEntity>> partGrid = new HashMap<>();
    final ArrayList<PhysicsPartEntity> bigParts = new ArrayList<>();
    int gridTick = -1;

    ArrayList<PhysicsPartEntity> nearParts(double bx, double bz) {
        if (gridTick != tickCount) {
            gridTick = tickCount;
            partGrid.clear();
            bigParts.clear();
            for (PhysicsPartEntity e : host.entities.values()) {
                var s = e.size();
                if (Math.max(s.x, Math.max(s.y, s.z)) > 24) {
                    bigParts.add(e);
                    continue;
                }
                var pp = e.position();
                long key = (long) Math.floor(pp.x / 8) << 32 | (long) Math.floor(pp.z / 8) & 0xffffffffL;
                partGrid.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
            }
        }
        ArrayList<PhysicsPartEntity> out = new ArrayList<>(bigParts);
        int c0 = (int) Math.floor((bx - 26) / 8), c1 = (int) Math.floor((bx + 26) / 8);
        int d0 = (int) Math.floor((bz - 26) / 8), d1 = (int) Math.floor((bz + 26) / 8);
        for (int cx = c0; cx <= c1; cx++) for (int cz = d0; cz <= d1; cz++) {
            var l = partGrid.get((long) cx << 32 | (long) cz & 0xffffffffL);
            if (l != null) out.addAll(l);
        }
        return out;
    }

    void step() {
        RbxEnv env = host.env;
        if (env == null) return;
        tickCount++;
        boolean scan = tickCount % 20 == 1;
        if (scan) {
            ArrayList<Instance> all = new ArrayList<>();
            env.workspace().descendants(all);
            cachedNpcs.clear();
            for (Instance i : all) {
                if (!(i instanceof Humanoid h) || h.player != null || h.destroyed()) continue;
                if (h.parent() == null || !h.inWorld()) continue;
                cachedNpcs.add(h);
            }
            HashSet<Humanoid> seen = new HashSet<>(cachedNpcs);
            for (Humanoid h : new ArrayList<>(bodies.keySet())) if (!seen.contains(h)) release(h, false);
            deadHandled.keySet().removeIf(h -> h.destroyed() || !seen.contains(h));
            customBodies(env);
        }
        for (Humanoid h : new ArrayList<>(cachedNpcs)) {
            if (h.destroyed() || h.parent() == null) continue;
            if (scan) h.rigDirty = true;
            stepOne(h);
        }
    }

    private void customBodies(RbxEnv env) {
        for (var player : env.players().players()) {
            Instance model = player.character();
            if (!com.roblocraft.luau.env.Players.customBody(model)) continue;
            Humanoid h = player.humanoid();
            if (h == null || h.dead || h.destroyed()) continue;
            NpcClasses.applyBodyColors(model);
            NpcClasses.ensureAccessories(env, model);
            ArrayList<BasePart> parts = NpcRig.partsOf(model);
            anchorParts(parts, true);
            java.util.UUID owner = player.host instanceof McPlayerHost own ? own.player.getUUID() : null;
            for (BasePart p : parts) {
                PhysicsPartEntity e = host.entities.get(p);
                if (e == null) continue;
                NpcDamage.BY_PART.put(e, h);
                NpcDamage.NAMES.put(e, p.name());
                if (owner != null && !owner.equals(e.avatarOwner())) e.setAvatarOwner(owner);
            }
        }
    }

    private void stepOne(Humanoid h) {
        boolean dirty = h.rigDirty;
        NpcRig rig = h.refreshRig();
        if (dirty) {
            NpcClasses.applyBodyColors(h.parent());
            NpcClasses.ensureAccessories(host.env, h.parent());
        }
        Body body = bodies.computeIfAbsent(h, k -> new Body());
        if (body.model != h.parent()) {
            if (body.model != null) releaseModel(body.model);
            body.model = h.parent();
            body.released = false;
        }
        if (rig == null || !rig.valid()) {
            if (!body.released) {
                body.released = true;
                releaseModel(body.model);
            }
            return;
        }
        body.released = false;
        BasePart root = rig.root;
        PhysicsPartEntity rootEntity = host.entities.get(root);
        ArrayList<BasePart> parts = NpcRig.partsOf(h.parent());
        for (BasePart p : parts) {
            PhysicsPartEntity e = host.entities.get(p);
            if (e != null) { NpcDamage.BY_PART.put(e, h); NpcDamage.NAMES.put(e, p.name()); }
        }
        if (h.dead) {
            if (!deadHandled.containsKey(h)) release(h, true);
            return;
        }
        deadHandled.remove(h);
        if (root.anchored) {
            releaseModel(body.model);
            body.placed = false;
            if (h.moveTarget != null && host.env.scheduler.gameTime() > h.moveDeadline) h.finishMove(false);
            return;
        }
        anchorParts(parts, true);
        double bx = root.cframe.x * STUD, by = root.cframe.y * STUD, bz = root.cframe.z * STUD;
        boolean near = false;
        for (var player : level().players()) {
            double dx = player.getX() - bx, dy = player.getY() - by, dz = player.getZ() - bz;
            if (dx * dx + dy * dy + dz * dz <= SLEEP_BLOCKS * SLEEP_BLOCKS) { near = true; break; }
        }
        if (!near) return;
        if (body.ownWorld == null) body.ownWorld = new ServerNpcWorld(level());
        if (body.view == null) {
            body.view = new HumanoidController(body.ownWorld);
            body.controller = body.view.humanoid();
        }
        com.roblocraft.humanoid.Humanoid c = body.controller;
        c.world = body.ownWorld;
        body.ownWorld.group = host.env.collisionGroups.id(root.collisionGroup);
        body.ownWorld.masks = host.env.collisionGroups.published;
        if (!body.placed) {
            HashSet<Integer> probeExclude = new HashSet<>();
            for (BasePart p : parts) {
                PhysicsPartEntity e = host.entities.get(p);
                if (e != null) probeExclude.add(e.getId());
            }
            body.ownWorld.refresh(bx, by, bz, probeExclude, nearParts(bx, bz));
            boolean supported = false;
            for (var box : body.ownWorld.boxes) {
                double top = box.cy + box.hy;
                if (Math.abs(box.cx - root.cframe.x) <= Math.max(3, box.hx + 1) && Math.abs(box.cz - root.cframe.z) <= Math.max(3, box.hz + 1)
                    && top <= root.cframe.y + 1 && top >= root.cframe.y - 12) { supported = true; break; }
            }
            if (!supported) return;
        }
        if (!body.placed) {
            c.spawn(new Vector3d(root.cframe.x, root.cframe.y, root.cframe.z), Math.PI - Math.atan2(root.cframe.r02, root.cframe.r22),
                new Vector3d());
            body.placed = true;
            body.lastWritten = root.cframe;
        } else if (body.lastWritten != null) {
            double dx = root.cframe.x - body.lastWritten.x, dy = root.cframe.y - body.lastWritten.y, dz = root.cframe.z - body.lastWritten.z;
            if (dx * dx + dy * dy + dz * dz > 4) {
                c.spawn(new Vector3d(root.cframe.x, root.cframe.y, root.cframe.z), Math.PI - Math.atan2(root.cframe.r02, root.cframe.r22),
                    new Vector3d());
                body.lastWritten = root.cframe;
            }
        }
        c.walkSpeed = h.walkSpeed;
        c.jumpPower = h.useJumpPower ? h.jumpPower : 50.0 * Math.sqrt(Math.max(0, h.jumpHeight) / 7.2);
        c.hipHeight = h.hipHeight;
        c.maxSlopeAngle = h.maxSlopeAngle;
        c.autorotate = h.autoRotate;
        c.platformStanding = h.platformStand;
        c.sit = h.sit;
        c.autoJump = true;
        c.autoJumpEnabled = h.autoJumpEnabled;
        c.body.gravity = WorldGravity.get(level());
        for (int s = 0; s < c.stateEnabled.length && s < 32; s++) {
            String name = stateName(s);
            if (name != null) c.stateEnabled[s] = h.stateEnabled(name);
        }
        c.hasNeck = rig.head != null;
        HashSet<Integer> exclude = new HashSet<>();
        for (BasePart p : parts) {
            PhysicsPartEntity e = host.entities.get(p);
            if (e != null) exclude.add(e.getId());
        }
        var rootPos = c.body.position(new Vector3d());
        double rbx = rootPos.x * STUD, rby = rootPos.y * STUD, rbz = rootPos.z * STUD;
        body.ticksSinceRefresh++;
        double rdx = rbx - body.rx, rdy = rby - body.ry, rdz = rbz - body.rz;
        if (body.ticksSinceRefresh >= 20 || rdx * rdx + rdy * rdy + rdz * rdz >= 4) {
            body.ownWorld.refresh(rbx, rby, rbz, exclude, nearParts(rbx, rbz));
            body.rx = rbx; body.ry = rby; body.rz = rbz;
            body.ticksSinceRefresh = 0;
        }
        if (h.seatPart != null && !h.seatPart.destroyed()) {
            BasePart seatPart = h.seatPart;
            float[] seatPos = seatPart.cframe.pointToWorld(0, com.roblocraft.luau.env.Seats.npcRise(seatPart, h), 0);
            c.hold(new Vector3d(seatPos[0], seatPos[1], seatPos[2]), Math.PI - Math.atan2(seatPart.cframe.r02, seatPart.cframe.r22));
            RbxCFrame seatCf = new RbxCFrame(seatPos[0], seatPos[1], seatPos[2], seatPart.cframe.r00, seatPart.cframe.r01, seatPart.cframe.r02, seatPart.cframe.r10, seatPart.cframe.r11, seatPart.cframe.r12, seatPart.cframe.r20, seatPart.cframe.r21, seatPart.cframe.r22);
            root.setCFrameInternal(seatCf, true);
            body.lastWritten = seatCf;
            host.env.host.partChanged(root, "CFrame");
            root.velocity = new LuaVector(0f, 0f, 0f);
            h.npcSetState("Seated");
            return;
        }
        LuaVector target = null;
        boolean moveTo = false;
        if (h.moveTarget != null) {
            target = h.moveTarget;
            moveTo = true;
        } else if (h.walkActive) {
            if (h.walkPart != null && !h.walkPart.destroyed()) h.walkPoint = h.walkPart.position();
            target = h.walkPoint;
        }
        double dirX = 0, dirZ = 0;
        if (h.seatPart != null) {
            c.walkDirection.set(0, 0, 0);
            c.moveDirection.set(0, 0, 0);
        } else if (target != null) {
            double dx = target.x - rootPos.x, dz = target.z - rootPos.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (moveTo && dist < 2) {
                h.finishMove(true);
                c.walkDirection.set(0, 0, 0);
                c.moveDirection.set(0, 0, 0);
            } else if (moveTo && host.env.scheduler.gameTime() > h.moveDeadline) {
                h.finishMove(false);
                c.walkDirection.set(0, 0, 0);
                c.moveDirection.set(0, 0, 0);
            } else if (!moveTo && dist < 2) {
                h.walkActive = false;
                c.walkDirection.set(0, 0, 0);
                c.moveDirection.set(0, 0, 0);
            } else if (dist > 1e-6) {
                dirX = dx / dist;
                dirZ = dz / dist;
                c.walkDirection.set(dirX, 0, dirZ);
                c.moveDirection.set(dirX, 0, dirZ);
                h.moveDirection = new LuaVector((float) dirX, 0f, (float) dirZ);
            }
        } else {
            LuaVector d = h.npcMoveDir;
            if (d != null && (d.x != 0 || d.y != 0 || d.z != 0)) {
                double len = Math.sqrt(d.x * d.x + d.z * d.z);
                if (len > 1e-6) {
                    c.walkDirection.set(d.x / len, d.y, d.z / len);
                    c.moveDirection.set(d.x / len, d.y, d.z / len);
                } else {
                    c.walkDirection.set(0, d.y, 0);
                    c.moveDirection.set(0, d.y, 0);
                }
                h.moveDirection = d;
            } else {
                c.walkDirection.set(0, 0, 0);
                c.moveDirection.set(0, 0, 0);
                if (h.moveDirection.x != 0 || h.moveDirection.z != 0) h.moveDirection = new LuaVector(0f, 0f, 0f);
            }
        }
        if (com.roblocraft.luau.env.CharacterControllers.takeNpc(h.parent(), c)) {
            h.moveDirection = new LuaVector((float) c.moveDirection.x, (float) c.moveDirection.y, (float) c.moveDirection.z);
        }
        if (h.jump || h.npcJumpQueued) {
            c.jumpInput = true;
            if (h.jump) { h.jump = false; h.changed("Jump"); }
            h.npcJumpQueued = false;
        } else c.jumpInput = false;
        c.tick(12);
        var pos = c.body.position(new Vector3d());
        var stateTypeNow = c.stateType();
        if (stateTypeNow == com.roblocraft.humanoid.StateType.FALLING_DWN || stateTypeNow == com.roblocraft.humanoid.StateType.GETTING_UP) {
            if (body.downSince < 0) body.downSince = tickCount;
            else if (tickCount - body.downSince > 50) {
                c.spawn(new Vector3d(pos.x, pos.y, pos.z), Math.PI - Math.atan2(root.cframe.r02, root.cframe.r22), new Vector3d());
                body.lastWritten = root.cframe;
                body.downSince = -1;
                pos = c.body.position(new Vector3d());
            }
        } else body.downSince = -1;
        var rot = c.body.rotation(new Quaterniond());
        RbxCFrame cf = RbxCFrame.fromQuaternion((float) pos.x, (float) pos.y, (float) pos.z, (float) rot.x, (float) rot.y, (float) rot.z, (float) rot.w);
        root.setCFrameInternal(cf, true);
        body.lastWritten = cf;
        host.env.host.partChanged(root, "CFrame");
        var vel = c.body.velocity(new Vector3d());
        root.velocity = new LuaVector((float) vel.x, (float) vel.y, (float) vel.z);
        String state = switch (c.stateType()) {
            case RUNNING, RUNNING_SLAVE, RUNNING_NO_PHYS, STRAFING_NO_PHYS -> "Running";
            case JUMPING -> "Jumping";
            case FREE_FALL, FLYING -> "Freefall";
            case LANDED -> "Landed";
            case CLIMBING -> "Climbing";
            case SWIMMING -> "Swimming";
            case SEATED -> "Seated";
            case PLATFORM_STANDING -> "PlatformStanding";
            case DEAD -> "Dead";
            case FALLING_DWN -> "FallingDown";
            case GETTING_UP -> "GettingUp";
            case RAGDOLL, PHYSICS -> "Ragdoll";
        };
        if (state.equals("Landed")) {
            h.npcSetState("Landed");
            h.npcSetState("Running");
        } else h.npcSetState(state);
        double speed = state.equals("Climbing") ? Math.abs(vel.y) : state.equals("Swimming") ? vel.length() : Math.hypot(vel.x, vel.z);
        if (speed < 0.1 && !state.equals("Climbing") && !state.equals("Swimming")) speed = 0;
        h.npcRunning(speed);
        int bx2 = (int) Math.floor(pos.x * STUD), by2 = (int) Math.floor(pos.y * STUD - 2), bz2 = (int) Math.floor(pos.z * STUD);
        h.npcFloor(host.terrainMaterial(bx2, by2, bz2));
        if (rootEntity != null && rootEntity.body != null) rootEntity.body.sleeping = false;
    }

    private static String stateName(int ordinal) {
        return switch (ordinal) {
            case 0 -> "FallingDown";
            case 1 -> "Ragdoll";
            case 2 -> "GettingUp";
            case 3 -> "Jumping";
            case 4 -> "Swimming";
            case 5 -> "Freefall";
            case 6 -> "Flying";
            case 7 -> "Landed";
            case 8 -> "Running";
            case 10 -> "RunningNoPhysics";
            case 11 -> "StrafingNoPhysics";
            case 12 -> "Climbing";
            case 13 -> "Seated";
            case 14 -> "PlatformStanding";
            case 15 -> "Dead";
            case 16 -> "Physics";
            default -> null;
        };
    }
}
