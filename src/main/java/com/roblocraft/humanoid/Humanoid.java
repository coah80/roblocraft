package com.roblocraft.humanoid;

import com.roblocraft.physics.HumanoidBody;
import com.roblocraft.physics.StaticBox;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** The 2016 Humanoid for the local player: properties, the walk-intent math, and the 60 Hz state machine over a kernel-rate force body (see HumanoidState). */
public final class Humanoid {
    public static final double STUD = HumanoidBody.S, AUTO_TURN_SPEED = 8, WORLD_DT = 1.0 / 240, UI_DT = 1.0 / 60;
    public static final int WORLD_STEPS_PER_UI_STEP = 4;
    public final HumanoidBody body = new HumanoidBody();
    public CharacterWorld world;
    HumanoidState state;
    public StateType previousStateType = StateType.RUNNING;
    public double walkSpeed = RobloxConstants.WALK_SPEED, percentWalkSpeed = 1, jumpPower = RobloxConstants.JUMP_POWER, maxSlopeAngle = 89, health = 100, walkAngleError;
    public int ragdollCriteria = 34;
    public double hipHeight;
    /** AutoJump is never set by anything on the PC client in this source tree (only the mobile AutoJumpEnabled property exists), so it stays false. */
    public boolean autoJump, autoJumpEnabled = true, autorotate = true, jump, sit, platformStanding, standKinematic, strafe, touchedHard, activatePhysics, cameraRelative, hasNeck = true;
    public final Vector3d walkDirection = new Vector3d(), moveDirection = new Vector3d(), activatePhysicsImpulse = new Vector3d(), lastFloorNormal = new Vector3d(0, 1, 0), cameraLook = new Vector3d(0, 0, -1);
    public boolean jumpInput;
    public int jumps;
    public final boolean[] stateEnabled = new boolean[StateType.ALL.length];
    int numContacts;
    /** One sample per 60 Hz step since the last drain, for the Animate and Sound scripts' event stream. */
    private final java.util.ArrayList<StateSample> samples = new java.util.ArrayList<>();
    public interface Mod {
        default void beforeStep(Humanoid humanoid) {}
        default void kernelForce(Humanoid humanoid) {}
        default void removed(Humanoid humanoid) {}
    }
    private final java.util.LinkedHashMap<String, Mod> mods = new java.util.LinkedHashMap<>();
    private Mod[] active = new Mod[0];
    public void setMod(String key, Mod mod) { var old = mods.put(key, mod); active = mods.values().toArray(new Mod[0]); if (old != null && old != mod) old.removed(this); }
    public void removeMod(String key) { var old = mods.remove(key); active = mods.values().toArray(new Mod[0]); if (old != null) old.removed(this); }
    private final HumanoidBody.ForceHook hook = b -> { if (state != null) state.onComputeForce(); for (var mod : active) mod.kernelForce(this); };

    public Humanoid(CharacterWorld world) {
        this.world = world;
        java.util.Arrays.fill(stateEnabled, true);
        state = HumanoidState.initial(this);
    }

    public StateType stateType() { return state.type(); }
    public boolean onFloor() { return state.floor != null; }
    public HumanoidState state() { return state; }
    public boolean stateTransitionEnabled(StateType type) { return stateEnabled[type.ordinal()]; }
    public void changeState(StateType type) { state.luaState = type; }
    public double steepSlopeAngle() { return Math.cos(maxSlopeAngle * Math.PI / 180); }
    public void setActivatePhysics(boolean value, Vector3d impulse) { activatePhysics = value; activatePhysicsImpulse.set(impulse); }

    // ---- heading helpers: 0 faces -Z and grows toward -X, as Math::getHeading ----
    public static double heading(double x, double z) { return Math.atan2(-x, -z); }
    public static double radWrap(double rad) { return rad >= -Math.PI && rad < Math.PI ? rad : rad - 2 * Math.PI * Math.floor((rad + Math.PI) / (2 * Math.PI)); }
    public double torsoHeading() { var look = body.axis(2, new Vector3d()); return heading(-look.x, -look.z); }

    /** Humanoid::calcDesiredWalkVelocity: linear goes to {@code linear}, the yaw rate to the returned value. */
    public double calcDesiredWalkVelocity(Vector3d linear) {
        var intended = new Vector3d(walkDirection);
        if (intended.lengthSquared() == 0) intended.set(moveDirection);
        else {
            if (!allow3d()) intended.y = 0;
            if (intended.lengthSquared() != 0) intended = safeDirection(intended);
        }
        linear.set(intended).mul(walkSpeed * percentWalkSpeed);
        double rotation = 0;
        if (autorotate) {
            if (cameraRelative) rotation = walkAngleError * AUTO_TURN_SPEED * .5;
            else if (linear.lengthSquared() != 0) rotation = AUTO_TURN_SPEED * radWrap(heading(linear.x, linear.z) - torsoHeading());
        }
        return rotation;
    }

    public boolean allow3d() { return state != null && state.type() == StateType.SWIMMING; }

    static Vector3d safeDirection(Vector3d v) { double m = v.length(); return m > 1e-12 ? new Vector3d(v).div(m) : new Vector3d(); }

    /** The camera heartbeat in mouse-lock and first person: snap the torso to face the camera (not while swimming) and report the heading error as the turn input. */
    public void setFirstPersonRotationalVelocity(Vector3d desiredLook, boolean on) {
        if (!on || !autorotate) { walkAngleError = 0; return; }
        double lookAngle = torsoHeading(), desired = heading(desiredLook.x, desiredLook.z), dl = radWrap(desired - lookAngle);
        if (state.type() != StateType.SWIMMING && !state.kinematicHold()) {
            var rotation = body.rotation(new Quaterniond()).premul(new Quaterniond().rotationY(dl));
            var root = body.position(new Vector3d());
            body.place(root, rotation, body.velocity(new Vector3d()), body.angularVelocity(new Vector3d()));
        }
        if (Math.abs(dl) < .1) dl = 0;
        walkAngleError = dl;
    }

    /** One client tick: 12 world steps of 1/240 s, the humanoid simulated every fourth (60 Hz), forces applied at kernel rate inside the world step. */
    public void tick(int worldSteps) {
        for (int w = 0; w < worldSteps; w++) {
            if (w % WORLD_STEPS_PER_UI_STEP == 0) {
                jump = jumpInput;
                for (var mod : active) mod.beforeStep(this);
                setFirstPersonRotationalVelocity(cameraLook, cameraRelative);
                HumanoidState.simulate(this, UI_DT);
                sample();
            }
            world.advance(w * WORLD_DT);
            if (!state.kinematic()) body.worldStep(world.statics(), world, hook);
            else body.sense(world);
            state.torsoHasBuoyancy = body.buoyant(HumanoidBody.TORSO);
        }
    }

    private void sample() {
        var rel = state.relativeMovementVelocity();
        var head = body.position(HumanoidBody.HEAD, new Vector3d());
        var headVelocity = body.velocityAtPoint(head.x, head.y, head.z, new Vector3d());
        if (samples.size() >= 256) samples.remove(0);
        samples.add(new StateSample(state.type(), (float) Math.hypot(rel.x, rel.z), (float) Math.abs(rel.y), (float) rel.length(), (float) headVelocity.y, moveDirection.lengthSquared() > 0 || walkDirection.lengthSquared() > 0));
    }

    /** The samples taken since the last call, oldest first. */
    public java.util.List<StateSample> drainSamples() {
        var out = new java.util.ArrayList<>(samples);
        samples.clear();
        return out;
    }

    /** Parks the assembly where Minecraft says the player is (seated, flying), with the given facing. */
    public void hold(Vector3d root, double yawRadians) {
        double heading = Math.PI - yawRadians;
        body.place(root, new Quaterniond().rotationY(heading), new Vector3d(), new Vector3d());
    }

    public void spawn(Vector3d root, double yawRadians, Vector3d velocity) {
        if (state != null) state.onExit();
        for (int part = 0; part < HumanoidBody.PARTS; part++) body.setFriction(part, com.roblocraft.physics.StaticBox.DEFAULT_FRICTION);
        body.place(root, new Quaterniond().rotationY(Math.PI - yawRadians), velocity, new Vector3d());
        state = HumanoidState.initial(this);
    }

    private final java.util.ArrayList<StaticBox> narrowed = new java.util.ArrayList<>();
    private java.util.List<StaticBox> scope;

    /** Until {@link #widen}, rays only test the boxes that reach into these bounds. */
    void narrow(double x0, double y0, double z0, double x1, double y1, double z1) {
        narrowed.clear();
        var statics = world.statics();
        for (int i = 0, count = statics.size(); i < count; i++) {
            var box = statics.get(i);
            if (box.maxX < x0 || box.minX > x1 || box.maxY < y0 || box.minY > y1 || box.maxZ < z0 || box.minZ > z1) continue;
            narrowed.add(box);
        }
        scope = narrowed;
    }

    void widen() { scope = null; }

    /** Casts a unit ray against the world; returns the nearest entry or null. */
    StaticBox ray(double ox, double oy, double oz, double dx, double dy, double dz, double max, Vector3d point, Vector3d normal) { return ray(ox, oy, oz, dx, dy, dz, max, point, normal, false); }

    StaticBox ray(double ox, double oy, double oz, double dx, double dy, double dz, double max, Vector3d point, Vector3d normal, boolean sensors) {
        StaticBox best = null;
        double bestT = max;
        double[] n = new double[3], bn = new double[3];
        var statics = scope != null ? scope : world.statics();
        double ex = ox + dx * max, ey = oy + dy * max, ez = oz + dz * max;
        double x0 = Math.min(ox, ex), x1 = Math.max(ox, ex), y0 = Math.min(oy, ey), y1 = Math.max(oy, ey), z0 = Math.min(oz, ez), z1 = Math.max(oz, ez);
        boolean bounded = x0 <= x1 && y0 <= y1 && z0 <= z1;
        for (int i = 0, count = statics.size(); i < count; i++) {
            var box = statics.get(i);
            if (bounded && (box.maxX < x0 || box.minX > x1 || box.maxY < y0 || box.minY > y1 || box.maxZ < z0 || box.minZ > z1)) continue;
            if (box.sensor && !sensors) continue;
            double t = box.ray(ox, oy, oz, dx, dy, dz, bestT, n);
            if (t > 0 && t <= bestT) { bestT = t; best = box; bn[0] = n[0]; bn[1] = n[1]; bn[2] = n[2]; }
        }
        if (best != null) { point.set(ox + dx * bestT, oy + dy * bestT, oz + dz * bestT); normal.set(bn[0], bn[1], bn[2]); }
        return best;
    }
}
