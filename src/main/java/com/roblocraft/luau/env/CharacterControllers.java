package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxRaycastParams;
import com.roblocraft.luau.env.types.RbxRaycastResult;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.physics.RigidBox;
import com.roblocraft.physics.SolverLinks;
import java.util.ArrayList;
import java.util.IdentityHashMap;

public final class CharacterControllers {
    static final int CAP = 64;

    static final class State {
        final IdentityHashMap<Instance, SolverLinks.ControllerDrive> drives = new IdentityHashMap<>();
        final IdentityHashMap<SolverLinks.ControllerDrive, PhysicsWorld> driveWorld = new IdentityHashMap<>();
        final IdentityHashMap<Instance, double[]> npc = new IdentityHashMap<>();
        final IdentityHashMap<Instance, Instance> activeOf = new IdentityHashMap<>();
        final IdentityHashMap<Player, Boolean> held = new IdentityHashMap<>();
        final IdentityHashMap<Player, Boolean> nextHeld = new IdentityHashMap<>();
        final IdentityHashMap<Instance, SolverLinks.RigidLock> seats = new IdentityHashMap<>();
        final IdentityHashMap<Instance, BasePart> seatRoot = new IdentityHashMap<>();
        final IdentityHashMap<SolverLinks.RigidLock, PhysicsWorld> seatWorld = new IdentityHashMap<>();
    }

    static final class NpcHold implements com.roblocraft.humanoid.Humanoid.Mod {
        final double x, y, z, speed;
        NpcHold(double x, double y, double z, double speed) { this.x = x; this.y = y; this.z = z; this.speed = speed; }
        @Override public void beforeStep(com.roblocraft.humanoid.Humanoid humanoid) {
            humanoid.walkSpeed = speed;
            humanoid.walkDirection.set(x, y, z);
            humanoid.moveDirection.set(x, y, z);
        }
    }

    static final IdentityHashMap<RbxEnv, State> states = new IdentityHashMap<>();

    private CharacterControllers() {}

    public static void close(RbxEnv env) {
        State st = states.remove(env);
        if (st == null) return;
        for (Instance manager : new ArrayList<>(st.drives.keySet())) dropDrive(st, null, manager);
        for (Instance c : st.activeOf.values()) setActive(c, false);
        st.activeOf.clear();
        for (Player p : st.held.keySet()) if (p.host != null) p.host.controllerHold(false);
        st.held.clear();
        st.nextHeld.clear();
        st.npc.clear();
        for (Instance board : new ArrayList<>(st.seats.keySet())) dropSeat(st, null, board);
    }

    static State state(RbxEnv env) {
        return states.computeIfAbsent(env, k -> new State());
    }

    public static void install(RbxEnv env) {
        ClassDesc manager = env.cls("ControllerManager");
        if (manager != null) manager.property("ActiveController", "Instance", (e, s) -> {
            Object v = s.gen.get("ActiveController");
            return v instanceof Instance i ? i.userdata(e) : null;
        }, (e, s, v) -> {
            s.gen.put("ActiveController", v);
            s.changed("ActiveController");
        }, (e, p, v) -> {
            if (v == null) return null;
            Instance i = Instance.from(v);
            if (i == null || !i.isA("ControllerBase")) throw Conv.bad(e, p, "ControllerBase", v);
            return i;
        });
        ClassDesc controllers = env.cls("ControllerBase");
        if (controllers != null) {
            behavior(controllers, "MoveSpeedFactor", "float", 1.0, Conv.FLOAT);
            behavior(controllers, "BalanceRigidityEnabled", "bool", Boolean.FALSE, Conv.BOOL);
        }
        ClassDesc base = env.cls("SensorBase");
        if (base != null) base.method("Sense", (e, s, a) -> {
            refresh(s, true, s.isA("ControllerPartSensor") ? managerUp(s) : null);
            return 0;
        });
        ClassDesc fluid = env.cls("FluidForceSensor");
        if (fluid != null) fluid.method("EvaluateAsync", (e, s, a) -> {
            LuaVector lin = SpatialQueries.vec(a, 1);
            LuaVector ang = SpatialQueries.vec(a, 2);
            RbxCFrame cf = RbxCFrame.check(a.L, a.first + 2);
            if (!BasePart.finite(cf)) throw a.fail("Invalid CFrame");
            LuaVector[] out = fluidForces(s, lin, ang, cf);
            a.L.lua_pushvector(out[0].x, out[0].y, out[0].z);
            a.L.lua_pushvector(out[1].x, out[1].y, out[1].z);
            a.L.lua_pushvector(out[2].x, out[2].y, out[2].z);
            return 3;
        });
    }

    public static boolean takeNpc(Instance character, com.roblocraft.humanoid.Humanoid body) {
        if (character == null || body == null) return false;
        State st = states.get(character.env);
        double[] d = st == null ? null : st.npc.get(character);
        if (d == null) {
            body.removeMod("m5controller");
            return false;
        }
        double x = d[0], y = d[1], z = d[2], speed = d[3];
        int kind = (int) d[4];
        if (kind == 1 && d[5] > 0.5 && x == 0 && y == 0 && z == 0) {
            var vel = body.body.velocity(new org.joml.Vector3d());
            double sp = Math.hypot(vel.x, vel.z);
            if (sp > 0.05) { x = vel.x / sp; z = vel.z / sp; y = 0; speed = sp; }
        }
        body.walkSpeed = speed;
        body.walkDirection.set(x, y, z);
        body.moveDirection.set(x, y, z);
        if (kind == 3) body.changeState(com.roblocraft.humanoid.StateType.SWIMMING);
        else if (kind == 2) body.changeState(com.roblocraft.humanoid.StateType.CLIMBING);
        else if (kind == 1) body.changeState(com.roblocraft.humanoid.StateType.FREE_FALL);
        else body.changeState(com.roblocraft.humanoid.StateType.RUNNING);
        body.setMod("m5controller", new NpcHold(x, y, z, speed));
        return true;
    }

    static void step(Joints js) {
        State st = state(js.env);
        st.npc.clear();
        st.nextHeld.clear();
        PhysicsWorld world = js.world();
        ArrayList<Instance> found = new ArrayList<>(js.env.instancesOf("ControllerManager","ControllerPartSensor","BuoyancySensor","FluidForceSensor","SkateboardPlatform","Humanoid"));
        IdentityHashMap<Instance, Boolean> seen = new IdentityHashMap<>();
        IdentityHashMap<Instance, LuaVector> groundUp = new IdentityHashMap<>();
        int n = 0;
        for (Instance s : found) {
            if (!s.isA("ControllerManager") || s.destroyed() || s.env != js.env) continue;
            Instance g = inst(s, "GroundSensor");
            if (g != null) groundUp.put(g, vec(s, "UpDirection", 0, 1, 0));
        }
        for (Instance s : found) {
            if (s.destroyed() || s.env != js.env) continue;
            if (s.isA("ControllerPartSensor") || s.isA("BuoyancySensor") || s.isA("FluidForceSensor")) refresh(s, false, groundUp.get(s));
        }
        for (Instance s : found) {
            if (!s.isA("ControllerManager") || s.destroyed() || s.env != js.env) continue;
            seen.put(s, Boolean.TRUE);
            if (n >= CAP && !st.drives.containsKey(s)) continue;
            n++;
            drive(st, js, world, s);
        }
        ArrayList<Instance> drop = new ArrayList<>();
        for (Instance s : st.drives.keySet()) if (!seen.containsKey(s) || s.destroyed() || s.parent() == null) drop.add(s);
        for (Instance s : drop) dropDrive(st, world, s);
        skateboards(js, found);
        for (Player p : new ArrayList<>(st.held.keySet())) {
            if (!st.nextHeld.containsKey(p) && p.host != null) p.host.controllerHold(false);
        }
        st.held.clear();
        st.held.putAll(st.nextHeld);
        if (st.drives.isEmpty() && st.npc.isEmpty() && st.held.isEmpty() && st.seats.isEmpty()) states.remove(js.env, st);
    }

    static void dropDrive(State st, PhysicsWorld world, Instance manager) {
        SolverLinks.ControllerDrive link = st.drives.remove(manager);
        if (link == null) return;
        PhysicsWorld w = st.driveWorld.remove(link);
        if (w == null) w = world;
        if (w != null) w.removeLink(link);
        link.a = null;
        link.sa = null;
        setActive(st.activeOf.remove(manager), false);
    }

    static void unlink(State st, PhysicsWorld world, SolverLinks.ControllerDrive link) {
        PhysicsWorld w = st.driveWorld.remove(link);
        if (w == null) w = world;
        if (w != null) w.removeLink(link);
        link.a = null;
        link.sa = null;
    }

    static void setActive(Instance c, boolean on) {
        if (c == null || c.destroyed()) return;
        Object cur = c.gen.get("Active");
        if (cur instanceof Boolean b && b == on) return;
        c.gen.put("Active", on);
        c.changed("Active");
    }

    static void drive(State st, Joints js, PhysicsWorld world, Instance manager) {
        BasePart root = part(manager, "RootPart");
        Instance active = inst(manager, "ActiveController");
        boolean live = root != null && !root.destroyed() && active != null && !active.destroyed() && active.isA("ControllerBase") && manager.parent() != null;
        if (!live) {
            dropDrive(st, world, manager);
            return;
        }
        LuaVector move = vec(manager, "MovingDirection", 0, 0, 0);
        LuaVector face = vec(manager, "FacingDirection", 0, 0, 1);
        LuaVector up = vec(manager, "UpDirection", 0, 1, 0);
        double[] axis = upAxis(up);
        boolean flat = axis[0] == 0 && axis[2] == 0 && axis[1] > 0;
        double speed = num(manager, "BaseMoveSpeed", 16) * num(active, "MoveSpeedFactor", 1);
        double turn = num(manager, "BaseTurnSpeed", 8) * num(active, "TurnSpeedFactor", 1);
        String mode = active.className();
        Instance groundSensor = inst(manager, "GroundSensor");
        Instance climbSensor = inst(manager, "ClimbSensor");
        boolean grounded = groundSensor != null && inst(groundSensor, "SensedPart") != null;
        boolean ladder = climbSensor != null && inst(climbSensor, "SensedPart") != null;
        boolean water = wet(root);
        double floorY = Double.NaN;
        if (grounded) {
            Object hit = groundSensor.gen.get("HitFrame");
            if (hit instanceof RbxCFrame cf) floorY = flat ? cf.y : cf.x * axis[0] + cf.y * axis[1] + cf.z * axis[2];
        }
        double vx = move.x, vy = move.y, vz = move.z;
        double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len > 1) { vx /= len; vy /= len; vz /= len; }
        if ("GroundController".equals(mode)) {
            if (flat) {
                vy = 0;
                if (floorY == floorY) {
                    double offset = num(active, "GroundOffset", 1);
                    double err = floorY + offset - root.cframe.y;
                    if (Math.abs(err) > 0.2) vy = Math.max(-1, Math.min(1, err));
                }
            } else {
                double along = vx * axis[0] + vy * axis[1] + vz * axis[2];
                vx -= along * axis[0];
                vy -= along * axis[1];
                vz -= along * axis[2];
            }
        } else if ("ClimbController".equals(mode)) {
            if (!ladder) { vx = 0; vy = 0; vz = 0; }
        } else if ("SwimController".equals(mode)) {
            if (!water) vy = Math.min(vy, 0);
        }
        Instance was = st.activeOf.get(manager);
        if (was != active) {
            setActive(was, false);
            setActive(active, true);
            st.activeOf.put(manager, active);
        }
        SolverLinks.ControllerDrive link = st.drives.get(manager);
        if (link == null) {
            link = new SolverLinks.ControllerDrive();
            st.drives.put(manager, link);
        }
        boolean groundMode = "GroundController".equals(mode);
        boolean climbMode = "ClimbController".equals(mode);
        boolean swimMode = "SwimController".equals(mode);
        boolean airMode = "AirController".equals(mode);
        link.move[0] = vx;
        link.move[1] = vy;
        link.move[2] = vz;
        link.face[0] = face.x;
        link.face[1] = face.y;
        link.face[2] = face.z;
        link.up[0] = up.x;
        link.up[1] = up.y;
        link.up[2] = up.z;
        link.speed = speed;
        link.turn = turn;
        link.ground = groundMode;
        link.climb = climbMode;
        link.swim = swimMode;
        link.air = airMode;
        link.ladder = ladder;
        link.floorY = floorY;
        link.groundOffset = num(active, "GroundOffset", 1);
        link.standForce = num(active, "StandForce", 10000);
        link.standSpeed = num(active, "StandSpeed", 100);
        link.accelTime = num(active, "AccelerationTime", 0);
        link.decelTime = num(active, "DecelerationTime", 0);
        link.friction = num(active, "Friction", 2);
        link.frictionWeight = num(active, "FrictionWeight", 1);
        link.balanceSpeed = num(active, "BalanceSpeed", 100);
        link.balanceTorque = num(active, "BalanceMaxTorque", 10000);
        link.balanceRigid = flag(active, "BalanceRigidityEnabled", false);
        link.turnTorque = airMode ? num(active, "TurnMaxTorque", 10000) : link.balanceTorque;
        link.maxForce = groundMode ? link.standForce : num(active, "MoveMaxForce", climbMode ? 10000 : 1000);
        link.maintainLinear = airMode && flag(active, "MaintainLinearMomentum", true);
        link.maintainAngular = airMode && flag(active, "MaintainAngularMomentum", true);
        link.pitchTorque = num(active, "PitchMaxTorque", 10000);
        link.rollTorque = num(active, "RollMaxTorque", 10000);
        link.pitchFactor = num(active, "PitchSpeedFactor", 1);
        link.rollFactor = num(active, "RollSpeedFactor", 1);
        if (airMode) {
            LuaVector impulse = vec(active, "LinearImpulse", 0, 0, 0);
            if (impulse.x != 0 || impulse.y != 0 || impulse.z != 0) {
                link.kick[0] += impulse.x;
                link.kick[1] += impulse.y;
                link.kick[2] += impulse.z;
                active.gen.put("LinearImpulse", new LuaVector(0, 0, 0));
                active.changed("LinearImpulse");
            }
        }
        Instance model = characterOf(root);
        Player player = model == null ? null : js.env.players().fromCharacter(model);
        if (player != null && player.host != null) {
            unlink(st, world, link);
            player.host.controllerHold(true);
            st.nextHeld.put(player, Boolean.TRUE);
            boolean coast = airMode && link.maintainLinear && vx == 0 && vy == 0 && vz == 0;
            if (!coast) link.approach(vx * speed, vy * speed, vz * speed, 1.0 / 60, swimMode || airMode || (climbMode && ladder));
            Movers.MoveState mover = js.moverState(player);
            if (!coast) {
                mover.velocity = true;
                mover.vx = link.rampX;
                mover.vy = groundMode ? player.host.verticalSpeed() : link.rampY;
                mover.vz = link.rampZ;
            }
            double fh = Math.hypot(face.x, face.z);
            if (fh > 1e-4 && turn > 0) {
                double yaw = Math.atan2(-face.x, -face.z);
                mover.gyro = true;
                mover.gx = 0;
                mover.gy = Math.sin(yaw * 0.5);
                mover.gz = 0;
                mover.gw = Math.cos(yaw * 0.5);
            }
            return;
        }
        if (model != null && model.findFirstChild("Humanoid", false) != null) {
            unlink(st, world, link);
            int kind = swimMode && water ? 3 : climbMode && ladder ? 2 : airMode ? 1 : 0;
            double grip = groundMode ? Math.min(1, Math.max(0, link.friction * link.frictionWeight / 2)) : 1;
            boolean coast = airMode && link.maintainLinear && vx == 0 && vy == 0 && vz == 0;
            if (!coast) link.approach(vx * grip * speed, vy * speed, vz * grip * speed, 1.0 / 60, swimMode || airMode || (climbMode && ladder));
            if (coast) st.npc.put(model, new double[] {0, 0, 0, 0, kind, 1});
            else {
                double cmd = Math.hypot(link.rampX, Math.hypot(link.rampY, link.rampZ));
                double inv = cmd < 1e-4 ? 0 : 1 / cmd;
                st.npc.put(model, new double[] {link.rampX * inv, link.rampY * inv, link.rampZ * inv, cmd, kind, 0});
            }
            return;
        }
        if (world == null || !js.budget()) {
            dropDrive(st, world, manager);
            return;
        }
        RigidBox body = js.bodyOf(root);
        if (body == null) {
            dropDrive(st, world, manager);
            return;
        }
        link.a = body;
        link.bind();
        PhysicsWorld old = st.driveWorld.get(link);
        if (old != null && old != world) old.removeLink(link);
        world.addLink(link);
        st.driveWorld.put(link, world);
        body.wake();
    }

    static void refresh(Instance sensor, boolean force, LuaVector groundUp) {
        if (sensor == null || sensor.destroyed()) return;
        if (!force && manual(sensor)) return;
        if (sensor.isA("ControllerPartSensor")) sensePart(sensor, groundUp);
        else if (sensor.isA("BuoyancySensor")) buoyancy(sensor);
        else if (sensor.isA("FluidForceSensor")) fluidNow(sensor);
    }

    static boolean manual(Instance sensor) {
        return "Manual".equals(enumName(sensor, "UpdateType", "OnRead"));
    }

    static void sensePart(Instance sensor, LuaVector groundUp) {
        BasePart root = sensor.parent() instanceof BasePart b ? b : null;
        if (root == null || root.destroyed()) return;
        double dist = num(sensor, "SearchDistance", 0);
        String mode = enumName(sensor, "SensorMode", "Floor");
        boolean ladder = mode.endsWith("Ladder");
        if (dist <= 0) {
            miss(sensor);
            return;
        }
        RbxCFrame cf = root.cframe;
        LuaVector origin = cf.position();
        LuaVector dir;
        if (ladder) {
            double mid = (num(sensor, "LadderSearchHeight", 6) - 2 * num(sensor, "LadderSearchOffset", 5)) * 0.5;
            LuaVector up = cf.upVector();
            LuaVector look = cf.lookVector();
            origin = new LuaVector(origin.x + up.x * (float) mid, origin.y + up.y * (float) mid, origin.z + up.z * (float) mid);
            dir = new LuaVector(look.x * (float) dist, look.y * (float) dist, look.z * (float) dist);
        } else {
            double[] axis = groundUp == null ? new double[] {0, 1, 0} : upAxis(groundUp);
            dir = new LuaVector((float) (-axis[0] * dist), (float) (-axis[1] * dist), (float) (-axis[2] * dist));
        }
        var hit = castExcluding(root, origin, dir);
        if (hit == null) {
            miss(sensor);
            return;
        }
        Instance part = Instance.from(hit.instance());
        put(sensor, "SensedPart", part);
        put(sensor, "SensedMaterial", RbxEnumItem.get("Material", hit.material() == null ? "Plastic" : hit.material()));
        put(sensor, "HitNormal", hit.normal());
        put(sensor, "HitFrame", PartClasses.withPosition(RbxCFrame.IDENTITY, hit.position().x, hit.position().y, hit.position().z));
    }

    static void miss(Instance sensor) {
        put(sensor, "SensedPart", null);
        put(sensor, "SensedMaterial", RbxEnumItem.get("Material", "Air"));
        put(sensor, "HitNormal", new LuaVector(0, 1, 0));
        put(sensor, "HitFrame", RbxCFrame.IDENTITY);
    }

    static RbxRaycastResult castExcluding(BasePart root, LuaVector origin, LuaVector dir) {
        RbxRaycastParams params = new RbxRaycastParams(true);
        exclude(root.env, params, castExclude(root));
        return root.env.queries.cast(QueryGeometry.point(origin), dir, params, root, 15000);
    }

    static void exclude(RbxEnv env, RbxRaycastParams params, Instance target) {
        if (target == null) return;
        LuaState L = env.L;
        int top = L.lua_gettop();
        try {
            params.push(L);
            L.lua_createtable(1, 0);
            L.pushvalueRaw(target.userdata(env));
            L.lua_rawseti(-2, 1);
            L.lua_setfield(-2, "FilterDescendantsInstances");
        } finally {
            L.lua_settop(top);
        }
    }

    static Instance castExclude(BasePart root) {
        Instance character = characterOf(root);
        if (character != null && !blockedAncestor(character)) return character;
        Instance p = root.parent();
        while (p != null && !blockedAncestor(p)) {
            if (p.isA("Model")) return p;
            p = p.parent();
        }
        return root;
    }

    static boolean blockedAncestor(Instance i) {
        if (i instanceof Workspace || i.isA("Workspace")) return true;
        Instance parent = i.parent();
        return parent != null && "DataModel".equals(parent.className());
    }

    static LuaVector managerUp(Instance sensor) {
        ArrayList<Instance> found = new ArrayList<>();
        sensor.env.descendants(found);
        for (Instance s : found) {
            if (!s.isA("ControllerManager") || s.destroyed()) continue;
            if (inst(s, "GroundSensor") == sensor) return vec(s, "UpDirection", 0, 1, 0);
        }
        return null;
    }

    static double[] upAxis(LuaVector up) {
        double l = Math.hypot(up.x, Math.hypot(up.y, up.z));
        if (l < 1e-8) return new double[] {0, 1, 0};
        return new double[] {up.x / l, up.y / l, up.z / l};
    }

    static void buoyancy(Instance sensor) {
        BasePart part = sensor.parent() instanceof BasePart b ? b : null;
        if (part == null) return;
        RbxCFrame cf = part.cframe;
        float hx = part.sx * 0.5f, hy = part.sy * 0.5f, hz = part.sz * 0.5f;
        int wet = 0, total = 0;
        double top = -1e9;
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < 9; i++) {
            float lx = i == 8 ? 0 : (i & 1) == 0 ? -hx : hx;
            float ly = i == 8 ? 0 : (i & 2) == 0 ? -hy : hy;
            float lz = i == 8 ? 0 : (i & 4) == 0 ? -hz : hz;
            float[] p = cf.pointToWorld(lx, ly, lz);
            total++;
            if (p[1] > top) top = p[1];
            if (!waterAt(part.env, p[0], p[1], p[2], part)) continue;
            wet++;
            cx += p[0];
            cy += p[1];
            cz += p[2];
        }
        boolean touch = wet > 0;
        boolean full = wet == total && wet > 0 && waterAbove(part.env, cf.x, top, cf.z);
        put(sensor, "TouchingSurface", touch);
        put(sensor, "FullySubmerged", full);
    }

    static boolean waterAbove(RbxEnv env, double x, double top, double z) {
        double stud = com.roblocraft.humanoid.Humanoid.STUD;
        int bx = (int) Math.floor(x * stud), by = (int) Math.floor(top * stud) + 1, bz = (int) Math.floor(z * stud);
        return "Water".equals(env.host.terrainMaterial(bx, by, bz)) || waterPart(env, x, top + 1.0 / stud, z, null);
    }

    static boolean waterAt(RbxEnv env, double x, double y, double z, BasePart ignore) {
        double stud = com.roblocraft.humanoid.Humanoid.STUD;
        int bx = (int) Math.floor(x * stud), by = (int) Math.floor(y * stud), bz = (int) Math.floor(z * stud);
        if ("Water".equals(env.host.terrainMaterial(bx, by, bz))) return true;
        return waterPart(env, x, y, z, ignore);
    }

    static boolean waterPart(RbxEnv env, double x, double y, double z, BasePart ignore) {
        var hits = env.queries.overlap(QueryGeometry.point(new LuaVector((float) x, (float) y, (float) z)), null, ignore, false, false);
        for (Instance i : hits) if (i instanceof BasePart p && "Water".equals(p.material)) return true;
        return false;
    }

    static void fluidNow(Instance sensor) {
        BasePart part = sensor.parent() instanceof BasePart b ? b : null;
        if (part == null) return;
        fluidForces(sensor, part.velocity, part.angularVelocity, part.cframe);
    }

    static LuaVector[] fluidForces(Instance sensor, LuaVector lin, LuaVector ang, RbxCFrame cf) {
        BasePart part = sensor.parent() instanceof BasePart b ? b : null;
        float hx = part == null ? 0.5f : part.sx * 0.5f, hy = part == null ? 0.5f : part.sy * 0.5f, hz = part == null ? 0.5f : part.sz * 0.5f;
        int wet = 0, total = 0;
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < 9; i++) {
            float lx = i == 8 ? 0 : (i & 1) == 0 ? -hx : hx;
            float ly = i == 8 ? 0 : (i & 2) == 0 ? -hy : hy;
            float lz = i == 8 ? 0 : (i & 4) == 0 ? -hz : hz;
            float[] p = cf.pointToWorld(lx, ly, lz);
            total++;
            if (part != null && !waterAt(part.env, p[0], p[1], p[2], part)) continue;
            if (part == null && !waterAt(sensor.env, p[0], p[1], p[2], null)) continue;
            wet++;
            cx += p[0];
            cy += p[1];
            cz += p[2];
        }
        double sub = total == 0 ? 0 : wet / (double) total;
        double volume = Math.max(0.1, (hx * 2) * (hy * 2) * (hz * 2));
        Instance ws = sensor.env.workspace();
        double g = ws instanceof Workspace w ? w.gravity : 196.2;
        double buoy = sub * volume * g * (1.0 / com.roblocraft.physics.HumanoidBody.SPECIFIC_GRAVITY - 1.0);
        double drag = com.roblocraft.physics.HumanoidBody.WATER_VISCOSITY * sub * volume;
        LuaVector force = finiteVec((float) (-drag * lin.x), (float) (buoy - drag * lin.y), (float) (-drag * lin.z));
        LuaVector torque = finiteVec((float) (-drag * ang.x), (float) (-drag * ang.y), (float) (-drag * ang.z));
        LuaVector center = wet == 0 ? new LuaVector(cf.x, cf.y, cf.z) : new LuaVector((float) (cx / wet), (float) (cy / wet), (float) (cz / wet));
        put(sensor, "Force", force);
        put(sensor, "Torque", torque);
        put(sensor, "CenterOfPressure", center);
        return new LuaVector[] {force, torque, center};
    }

    static LuaVector finiteVec(float x, float y, float z) {
        return new LuaVector(finiteF(x), finiteF(y), finiteF(z));
    }

    static float finiteF(float v) {
        if (v != v || v == Float.POSITIVE_INFINITY || v == Float.NEGATIVE_INFINITY) return 0;
        if (v > 1e8f) return 1e8f;
        if (v < -1e8f) return -1e8f;
        return v;
    }

    static boolean wet(BasePart root) {
        ArrayList<Instance> near = new ArrayList<>();
        near.addAll(root.children());
        if (root.parent() != null) near.addAll(root.parent().children());
        for (Instance s : near) {
            if (!s.isA("BuoyancySensor") || s.destroyed()) continue;
            if (Boolean.TRUE.equals(s.gen.get("FullySubmerged")) || Boolean.TRUE.equals(s.gen.get("TouchingSurface"))) return true;
        }
        return waterAt(root.env, root.cframe.x, root.cframe.y, root.cframe.z, root);
    }

    static void put(Instance s, String name, Object v) {
        if (same(s.gen.get(name), v)) return;
        s.gen.put(name, v);
        s.changed(name);
    }

    static boolean same(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof LuaVector x && b instanceof LuaVector y) return x.x == y.x && x.y == y.y && x.z == y.z;
        if (a instanceof RbxCFrame x && b instanceof RbxCFrame y) return x.equals(y);
        if (a instanceof RbxEnumItem x && b instanceof RbxEnumItem y) return x.name.equals(y.name);
        return a.equals(b);
    }

    static String enumName(Instance s, String name, String missing) {
        Object v = s.gen.containsKey(name) ? s.gen.get(name) : null;
        if (v == null) {
            Object member = s.cls.member(name);
            if (member instanceof ClassDesc.Property p && p.getter != null) v = p.getter.get(s.env, s);
        }
        RbxEnumItem item = v instanceof RbxEnumItem e ? e : RbxEnumItem.from(v);
        return item == null ? missing : item.name;
    }

    static void behavior(ClassDesc c, String name, String type, Object missing, ClassDesc.Converter conv) {
        c.property(name, type, (e, s) -> {
            if (s.gen.containsKey(name)) {
                Object v = s.gen.get(name);
                if (v != null) return v;
            }
            return missing;
        }, (e, s, v) -> {
            s.gen.put(name, v);
            s.changed(name);
        }, conv);
    }

    static void skateboards(Joints js, ArrayList<Instance> found) {
        State st = state(js.env);
        IdentityHashMap<Instance, Boolean> liveBoards = new IdentityHashMap<>();
        for (Instance board : found) {
            if (!board.isA("SkateboardPlatform") || board.destroyed() || !(board instanceof BasePart part)) continue;
            liveBoards.put(board, Boolean.TRUE);
            Instance rider = inst(board, "ControllingHumanoid");
            if (rider != null && (rider.destroyed() || !aboard(part, rider))) rider = null;
            if (rider == null) rider = rider(found, part);
            Instance prev = inst(board, "ControllingHumanoid");
            if (prev != rider) {
                if (prev != null) {
                    RbxSignal off = board.eventIfExists("Unequipped");
                    if (off != null) off.fire(prev.userdata(board.env));
                }
                put(board, "ControllingHumanoid", rider);
                if (rider != null) {
                    RbxSignal on = board.eventIfExists("Equipped");
                    if (on != null) on.fire(rider.userdata(board.env));
                }
            }
            if (rider == null) {
                dropSeat(st, js, board);
                continue;
            }
            BasePart root = humanoidRoot(rider);
            if (root != null) holdSeat(st, js, part, root);
            Instance ctrl = inst(board, "Controller");
            if (ctrl == null || ctrl.destroyed() || !ctrl.isA("SkateboardController")) {
                ctrl = board.env.create("SkateboardController");
                if (ctrl == null) continue;
                Instance svc = board.env.service("ControllerService");
                if (svc != null) ctrl.setParent(svc);
                put(board, "Controller", ctrl);
            }
            int steer = clampAxis(num(board, "Steer", 0));
            int throttle = clampAxis(num(board, "Throttle", 0));
            if (steer == 0 && throttle == 0) {
                LuaVector move = vec(rider, "MoveDirection", 0, 0, 0);
                LuaVector look = part.cframe.lookVector();
                LuaVector right = part.cframe.rightVector();
                double fwd = move.x * look.x + move.z * look.z;
                double side = move.x * right.x + move.z * right.z;
                throttle = fwd > 0.2 ? 1 : fwd < -0.2 ? -1 : 0;
                steer = side > 0.2 ? 1 : side < -0.2 ? -1 : 0;
            }
            double oldS = num(ctrl, "Steer", 0), oldT = num(ctrl, "Throttle", 0);
            put(ctrl, "Steer", (double) steer);
            put(ctrl, "Throttle", (double) throttle);
            RbxSignal axis = ctrl.eventIfExists("AxisChanged");
            if (axis != null && oldS != steer) axis.fire("Steer");
            if (axis != null && oldT != throttle) axis.fire("Throttle");
            if ((oldS != 0 || oldT != 0) != (steer != 0 || throttle != 0)) {
                RbxSignal moved = board.eventIfExists("MoveStateChanged");
                if (moved != null) moved.fire(steer != 0 || throttle != 0);
            }
            double speed = num(rider, "WalkSpeed", com.roblocraft.humanoid.RobloxConstants.WALK_SPEED);
            roll(js, part, root, steer, throttle, speed);
        }
        ArrayList<Instance> gone = new ArrayList<>();
        for (Instance board : st.seats.keySet()) if (!liveBoards.containsKey(board) || board.destroyed()) gone.add(board);
        for (Instance board : gone) dropSeat(st, js, board);
    }

    static void holdSeat(State st, Joints js, BasePart board, BasePart root) {
        PhysicsWorld world = js.world();
        RigidBox a = js.bodyOf(board);
        RigidBox b = js.bodyOf(root);
        if (world == null || a == null || b == null || a == b) return;
        if (!js.budget()) {
            dropSeat(st, js, board);
            return;
        }
        SolverLinks.RigidLock link = st.seats.get(board);
        boolean retarget = link == null || st.seatRoot.get(board) != root || link.a != a || link.b != b
            || link.sa != a.solverBody() || link.sb != b.solverBody();
        if (link == null) {
            link = new SolverLinks.RigidLock();
            st.seats.put(board, link);
        }
        link.a = a;
        link.b = b;
        if (retarget) {
            pose(link, root.cframe, true);
            pose(link, root.cframe, false);
            link.bind();
            st.seatRoot.put(board, root);
        }
        PhysicsWorld old = st.seatWorld.get(link);
        if (old != null && old != world) old.removeLink(link);
        world.addLink(link);
        st.seatWorld.put(link, world);
        a.wake();
        b.wake();
    }

    static void dropSeat(State st, Joints js, Instance board) {
        st.seatRoot.remove(board);
        SolverLinks.RigidLock link = st.seats.remove(board);
        if (link == null) return;
        PhysicsWorld w = st.seatWorld.remove(link);
        if (w == null && js != null) w = js.world();
        if (w != null) w.removeLink(link);
        link.a = null;
        link.b = null;
        link.sa = null;
        link.sb = null;
    }

    static void pose(SolverLinks.Link link, RbxCFrame w, boolean first) {
        double[] pos = first ? link.wa : link.wb;
        double[] x = first ? link.xwa : link.xwb;
        double[] y = first ? link.ywa : link.ywb;
        double[] z = first ? link.zwa : link.zwb;
        pos[0] = w.x;
        pos[1] = w.y;
        pos[2] = w.z;
        x[0] = w.r00; x[1] = w.r10; x[2] = w.r20;
        y[0] = w.r01; y[1] = w.r11; y[2] = w.r21;
        z[0] = w.r02; z[1] = w.r12; z[2] = w.r22;
    }

    static int clampAxis(double v) {
        if (v > 0.5) return 1;
        if (v < -0.5) return -1;
        return 0;
    }

    static void roll(Joints js, BasePart part, BasePart rider, int steer, int throttle, double speed) {
        LuaVector look = part.cframe.lookVector();
        LuaVector right = part.cframe.rightVector();
        double stud = com.roblocraft.humanoid.Humanoid.STUD;
        RigidBox body = js.bodyOf(part);
        double vx, vz;
        if (body != null) {
            vx = body.linearVelocity.x / stud;
            vz = body.linearVelocity.z / stud;
        } else {
            vx = part.velocity.x;
            vz = part.velocity.z;
        }
        double side = vx * right.x + vz * right.z;
        if (flag(part, "StickyWheels", true)) side = 0;
        double fwd = throttle * speed;
        vx = look.x * fwd + right.x * side;
        vz = look.z * fwd + right.z * side;
        double yaw = steer * com.roblocraft.humanoid.Humanoid.AUTO_TURN_SPEED;
        part.velocity = new LuaVector((float) vx, part.velocity.y, (float) vz);
        part.angularVelocity = new LuaVector(part.angularVelocity.x, (float) yaw, part.angularVelocity.z);
        if (body != null) {
            body.linearVelocity.x = vx * stud;
            body.linearVelocity.z = vz * stud;
            body.angularVelocity.y = yaw;
            body.wake();
        }
        if (rider == null) return;
        rider.velocity = new LuaVector((float) vx, rider.velocity.y, (float) vz);
        rider.angularVelocity = new LuaVector(rider.angularVelocity.x, (float) yaw, rider.angularVelocity.z);
        RigidBox carried = js.bodyOf(rider);
        if (carried == null) return;
        carried.linearVelocity.x = vx * stud;
        carried.linearVelocity.z = vz * stud;
        carried.angularVelocity.y = yaw;
        carried.wake();
    }

    static Instance rider(ArrayList<Instance> found, BasePart part) {
        for (Instance h : found) {
            if (!h.isA("Humanoid") || h.destroyed()) continue;
            if (aboard(part, h)) return h;
        }
        return null;
    }

    static boolean aboard(BasePart part, Instance humanoid) {
        BasePart root = humanoidRoot(humanoid);
        if (root == null) return false;
        float[] local = part.cframe.pointToObject(root.cframe.x, root.cframe.y, root.cframe.z);
        return Math.abs(local[0]) <= part.sx * 0.5f + 1 && Math.abs(local[2]) <= part.sz * 0.5f + 1 && local[1] >= 0 && local[1] <= part.sy * 0.5f + 6;
    }

    static BasePart humanoidRoot(Instance humanoid) {
        Instance model = humanoid.parent();
        if (model == null) return null;
        Instance named = model.findFirstChild("HumanoidRootPart", false);
        if (named instanceof BasePart p) return p;
        if (model instanceof Model m && m.primaryPart instanceof BasePart p) return p;
        return null;
    }

    static Instance characterOf(BasePart root) {
        Instance m = root.parent();
        while (m != null) {
            if (m.findFirstChild("Humanoid", false) != null) return m;
            m = m.parent();
        }
        return null;
    }

    static BasePart part(Instance s, String name) {
        Object v = s.gen.get(name);
        return v instanceof BasePart p ? p : null;
    }

    static Instance inst(Instance s, String name) {
        Object v = s.gen.get(name);
        return v instanceof Instance i ? i : null;
    }

    static boolean flag(Instance s, String name, boolean missing) {
        if (s.gen.containsKey(name)) {
            Object v = s.gen.get(name);
            return v instanceof Boolean b ? b : missing;
        }
        Object member = s.cls.member(name);
        if (member instanceof ClassDesc.Property p && p.getter != null) {
            Object v = p.getter.get(s.env, s);
            if (v instanceof Boolean b) return b;
        }
        return missing;
    }

    static double num(Instance s, String name, double missing) {
        if (s.gen.containsKey(name)) {
            Object v = s.gen.get(name);
            return v instanceof Number n ? n.doubleValue() : missing;
        }
        Object member = s.cls.member(name);
        if (member instanceof ClassDesc.Property p && p.getter != null) {
            Object v = p.getter.get(s.env, s);
            if (v instanceof Number n) return n.doubleValue();
        }
        return missing;
    }

    static LuaVector vec(Instance s, String name, float x, float y, float z) {
        if (s.gen.containsKey(name)) {
            Object v = s.gen.get(name);
            if (v instanceof LuaVector lv) return lv;
        }
        Object member = s.cls.member(name);
        if (member instanceof ClassDesc.Property p && p.getter != null) {
            Object v = p.getter.get(s.env, s);
            if (v instanceof LuaVector lv) return lv;
        }
        return new LuaVector(x, y, z);
    }
}
