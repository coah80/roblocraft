package com.roblocraft.humanoid;

import static com.roblocraft.physics.HumanoidBody.*;

import com.roblocraft.physics.HumanoidBody;
import com.roblocraft.physics.StaticBox;
import org.joml.Vector3d;

/** HumanoidState and its subclasses, ported from App/humanoid/*.cpp: a 17-state machine that decides what the character wants, and per-state forces applied at kernel rate. */
public abstract class HumanoidState {
    static final double FALL_DELAY = .125, MAX_LINEAR_MOVE_FORCE = 143, MAX_LINEAR_GROUND_MOVE_FORCE = 500, RUNNING_K_MOVE_P = 1250, MAX_CLIMB_DISTANCE = 2.45, EPSILON = 1e-5;
    static final double[] MAX_MOVE = {1000, 10000, 1000}, MIN_MOVE = {-1000, 0, -1000}, MAX_SWIM = {10000, 1000, 10000}, MIN_SWIM = {-10000, -10000, -10000};
    static final double HIP_HEIGHT = .5 * SIZE[ROOT][1] + SIZE[LEFT_LEG][1];
    private static final Vector3d UNIT_Y = new Vector3d(0, 1, 0);
    private static final Vector3d UNINITIALIZED = new Vector3d(1e15, 1e15, 1e15);

    final Humanoid h;
    final HumanoidBody body;
    double timer, noTouchTimer, noFloorTimer;
    boolean finished, outOfWater, headClear = true, facingLadder, torsoHasBuoyancy;
    final StateType prior;
    StateType luaState;
    StaticBox floor;
    final Vector3d floorTouch = new Vector3d(UNINITIALIZED), floorNormal = new Vector3d(UNIT_Y), floorLocation = new Vector3d(UNINITIALIZED);
    int ladderCheck;
    final Vector3d lastForce = new Vector3d(), lastTorque = new Vector3d();
    private final Vector3d scratchA = new Vector3d(), scratchB = new Vector3d(), scratchC = new Vector3d();

    HumanoidState(Humanoid h, StateType prior) {
        this.h = h; this.body = h.body; this.prior = prior;
        h.jump = false; h.strafe = false;
    }

    public abstract StateType type();
    void onExit() {}
    void onComputeForceImpl() {}
    void onSimulatorStepImpl(double dt) {}
    void onStepImpl() {}
    boolean armsCollide() { return true; }
    boolean legsCollide() { return true; }
    double legLedge() { return 0; }
    boolean headCollide() { return true; }
    boolean torsoCollide() { return true; }
    boolean enableAutoJump() { return true; }
    int ladderCheckRate() { return 2; }
    /** The torso is out of the kernel and moved by hand (RUNNING_NO_PHYS). */
    boolean kinematic() { return false; }
    /** Minecraft owns the character's position (seat, fly). */
    public boolean kinematicHold() { return false; }

    // ---- factory and machine ----

    static HumanoidState initial(Humanoid h) { h.body.collides(ROOT, false); return create(StateType.RUNNING, StateType.RUNNING_NO_PHYS, h); }

    static HumanoidState create(StateType type, StateType old, Humanoid h) {
        return switch (type) {
            case FALLING_DWN -> new States.FallingDown(h, old);
            case RAGDOLL -> new States.Ragdoll(h, old);
            case GETTING_UP -> new States.GettingUp(h, old);
            case JUMPING -> new States.Jumping(h, old);
            case SWIMMING -> new States.Swimming(h, old);
            case FREE_FALL -> new States.Freefall(h, old);
            case FLYING -> new States.Flying(h, old);
            case LANDED -> new States.Landed(h, old);
            case RUNNING, RUNNING_SLAVE -> new States.Running(h, old);
            case RUNNING_NO_PHYS, STRAFING_NO_PHYS -> new States.MovingNoPhysics(h, old, type);
            case CLIMBING -> new States.Climbing(h, old);
            case SEATED -> new States.Seated(h, old);
            case PLATFORM_STANDING -> new States.PlatformStanding(h, old);
            case DEAD -> new States.Dead(h, old);
            case PHYSICS -> new States.Physics(h, old);
        };
    }

    static void changeState(Humanoid h, StateType type) {
        var old = h.state.type();
        if (type == old) return;
        h.previousStateType = old;
        if (type == StateType.JUMPING) h.jumps++;
        h.state.onExit();
        h.state = create(type, old, h);
    }

    /** HumanoidState::simulate: floor and timers, one table transition, then the state's desired quantities. */
    static void simulate(Humanoid h, double dt) {
        var state = h.state;
        state.preStepSimulatorSide(dt);
        doSimulatorStateTable(h, dt);
        state = h.state;
        state.onSimulatorStepImpl(dt);
        state.onStepImpl();
        h.setActivatePhysics(false, new Vector3d());
    }

    private static void doSimulatorStateTable(Humanoid h, double dt) {
        var state = h.state;
        var old = state.type();
        if (state.luaState != null && old != state.luaState) {
            var to = state.luaState;
            changeState(h, to);
            h.state.preStepSimulatorSide(dt);
            return;
        }
        for (var e : EventType.ALL) {
            var next = StateTable.next(old, e);
            if (next != null && next != old && h.stateTransitionEnabled(next) && state.computeEvent(e)) {
                changeState(h, next);
                h.state.preStepSimulatorSide(dt);
                break;
            }
        }
    }

    boolean usesEvent(EventType e) { return StateTable.next(type(), e) != null; }
    boolean usesLadder() { return usesEvent(EventType.FACE_LDR) || usesEvent(EventType.AWAY_LDR); }
    boolean usesFloor() { return usesEvent(EventType.OFF_FLOOR) || usesEvent(EventType.ON_FLOOR) || usesEvent(EventType.OFF_FLOOR_GRACE); }

    void preStepSimulatorSide(double dt) {
        preStepFloor();
        timer -= dt; noTouchTimer += dt; noFloorTimer += dt;
        body.collides(LEFT_LEG, legsCollide()); body.collides(RIGHT_LEG, legsCollide()); body.collides(LEFT_ARM, armsCollide()); body.collides(RIGHT_ARM, armsCollide());
        body.collides(HEAD, headCollide()); body.collides(TORSO, torsoCollide());
        body.legLedge(legLedge());
        facingLadder = false;
        if (usesLadder()) {
            if (ladderCheck <= 0) { facingLadder = findLadder(); ladderCheck = ladderCheckRate(); }
            else ladderCheck--;
        }
        if (!facingLadder && h.autoJump && enableAutoJump()) {
            var walk = new Vector3d();
            h.calcDesiredWalkVelocity(walk);
            if (walk.lengthSquared() != 0) doAutoJump();
        }
    }

    void preStepFloor() {
        var old = floor;
        floor = null;
        floorTouch.set(UNINITIALIZED); floorNormal.set(UNIT_Y); floorLocation.set(UNINITIALIZED);
        if (usesFloor()) findFloor(old);
        if (floor != null) h.lastFloorNormal.set(floorNormal);
    }

    boolean computeEvent(EventType e) {
        return switch (e) {
            case HAS_BUOYANCY -> torsoHasBuoyancy;
            case NO_BUOYANCY -> !torsoHasBuoyancy;
            case NO_HEALTH -> h.health <= 0;
            case NO_NECK -> !h.hasNeck;
            case JUMP_CMD -> computeJumped();
            case SIT_CMD -> h.sit;
            case NO_SIT_CMD -> !h.sit;
            case PLATFORM_STAND_CMD -> h.platformStanding;
            case NO_PLATFORM_STAND_CMD -> !h.platformStanding;
            case TIPPED -> computeTilt() < .7 && !outOfWater;
            case UPRIGHT -> computeTilt() > .90;
            case FACE_LDR -> facingLadder;
            case AWAY_LDR -> !facingLadder;
            case STRAFE_CMD -> false;
            case NO_STRAFE_CMD -> !h.strafe;
            case ON_FLOOR -> floor != null && relativeMovementVelocity().y <= 0;
            case OFF_FLOOR -> floor == null;
            case OFF_FLOOR_GRACE -> noFloorTimer > FALL_DELAY;
            case TOUCHED -> computeTouched();
            case NEARLY_TOUCHED -> computeNearlyTouched();
            case TOUCHED_HARD -> h.touchedHard;
            case ACTIVATE_PHYSICS -> h.activatePhysics;
            case TIMER_UP -> timer <= 0;
            case NO_TOUCH_ONE_SECOND -> { computeTouched(); computeNearlyTouched(); yield noTouchTimer > 1 && !computeHasGyro(); }
            case FINISHED -> finished;
            case HAS_GYRO -> computeHasGyro();
        };
    }

    /** The only BodyMover-like objects in the mod's character are Kohl's fly and the like, which hand the body over before this state machine sees it. */
    boolean computeHasGyro() { return false; }

    double computeTilt() { return body.axis(1, scratchA).y; }

    double computeFloorTilt() {
        if (floor != null) return floorNormal.y;
        return h.lastFloorNormal.y;
    }

    boolean computeJumped() {
        return (computeFloorTilt() > h.steepSlopeAngle() || (type() != StateType.RUNNING && type() != StateType.RUNNING_NO_PHYS)) && h.jump && h.jumpPower > 0;
    }

    boolean computeTouched() {
        var statics = h.world.statics();
        if (body.touching(TORSO, statics) || body.touching(HEAD, statics)) { noTouchTimer = 0; return true; }
        return false;
    }

    boolean computeNearlyTouched() {
        int near = body.nearCount(TORSO, h.world.statics());
        boolean more = near > h.numContacts;
        h.numContacts = near;
        if (more) { noTouchTimer = 0; return true; }
        return false;
    }

    /** Ragdoll entrance: a fast object hit the torso while the human is slow along that contact normal. */
    boolean computeHitByHighImpactObject() { return body.highImpact(TORSO, h.ragdollCriteria); }

    Vector3d relativeMovementVelocity() {
        var v = body.velocity(new Vector3d());
        return v.sub(floorPointVelocity(new Vector3d()));
    }

    Vector3d floorPointVelocity(Vector3d out) {
        if (floor == null) return out.zero();
        return out.set(floor.vx, floor.vy, floor.vz);
    }

    // ---- floor, altitude, ladder ----

    double hipHeight() { return HIP_HEIGHT+h.hipHeight; }
    double desiredAltitude() { return floorLocation.y + hipHeight(); }

    void findFloor(StaticBox oldFloor) {
        var root = body.position(new Vector3d());
        double hx = .4 * SIZE[ROOT][0], hy = .4 * SIZE[ROOT][1], hz = .4 * SIZE[ROOT][2];
        double maxDistance = 1;
        double hysteresis = oldFloor != null ? 1.5 : 1.1;
        double vertical = Math.abs(body.velocity(scratchB).y);
        if (vertical > 100) hysteresis += vertical / 100;
        maxDistance += hysteresis * SIZE[LEFT_LEG][1] + Math.max(0,h.hipHeight);
        var accumulate = new Vector3d();
        int count = 0;
        double[] zOffset = {0, 1, -1, 2, -2};
        double reach = hx + hy + 2 * hz + .1;
        h.narrow(root.x - reach, root.y - reach - maxDistance, root.z - reach, root.x + reach, root.y + reach, root.z + reach);
        try {
            for (int z = 0; z <= 4; z++) {
                boolean update = zOffset[z] < 2 && zOffset[z] > -2;
                count += floorRay(root, 0, -hy, zOffset[z] * hz, maxDistance, update, accumulate);
            }
            if (floor == null) for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) count += floorRay(root, x * hx, -hy, z * hz, maxDistance, true, accumulate);
        } finally { h.widen(); }
        if (floor != null) { floorLocation.set(accumulate).div(count); noFloorTimer = 0; }
    }

    private int floorRay(Vector3d root, double ox, double oy, double oz, double maxDistance, boolean update, Vector3d accumulate) {
        var origin = body.axis(0, new Vector3d()).mul(ox).fma(oy, body.axis(1, new Vector3d())).fma(oz, body.axis(2, new Vector3d())).add(root);
        var point = new Vector3d(); var normal = new Vector3d();
        var hit = h.ray(origin.x, origin.y, origin.z, 0, -1, 0, maxDistance, point, normal);
        if (hit == null) return 0;
        accumulate.add(point);
        if (update && floor == null) { floor = hit; floorTouch.set(point); floorNormal.set(normal); }
        return 1;
    }

    /** Jumping::findCeiling: five upward rays from the torso base, as far as head plus one and a half torsos. */
    boolean findCeiling() {
        var root = body.position(new Vector3d());
        double hx = .4 * SIZE[ROOT][0], hy = .4 * SIZE[ROOT][1], hz = .4 * SIZE[ROOT][2], max = SIZE[HEAD][1] + SIZE[ROOT][1] * 1.5;
        var point = new Vector3d(); var normal = new Vector3d();
        if (ceilingRay(root, 0, -hy, 0, max, point, normal)) return true;
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) if (ceilingRay(root, x * hx, -hy, z * hz, max, point, normal)) return true;
        return false;
    }

    private boolean ceilingRay(Vector3d root, double ox, double oy, double oz, double max, Vector3d point, Vector3d normal) {
        var origin = body.axis(0, new Vector3d()).mul(ox).fma(oy, body.axis(1, new Vector3d())).fma(oz, body.axis(2, new Vector3d())).add(root);
        return h.ray(origin.x, origin.y, origin.z, 0, 1, 0, max, point, normal) != null;
    }

    /** Ladder lattice constants (R6): hip height 3 gives scale 1. */
    static final double LOW_LADDER_SEARCH = 2.7, SEARCH_DEPTH = .7, LADDER_SEARCH_DISTANCE = SEARCH_DEPTH * 1.5, SAMPLE_SPACING = 1.0 / 7;

    boolean findLadder() {
        if (!h.stateTransitionEnabled(StateType.CLIMBING)) return false;
        var root = body.position(new Vector3d());
        var look = body.axis(2, new Vector3d()).negate();
        double radius = .5 * LADDER_SEARCH_DISTANCE;
        double cx = root.x + look.x * LADDER_SEARCH_DISTANCE * .5, cy = root.y + look.y * LADDER_SEARCH_DISTANCE * .5, cz = root.z + look.z * LADDER_SEARCH_DISTANCE * .5;
        boolean any = false;
        var statics = h.world.statics();
        for (int i = 0; i < statics.size() && !any; i++) any = statics.get(i).overlaps(cx - radius, cy - LOW_LADDER_SEARCH, cz - radius, cx + radius, cy, cz + radius);
        if (!any) return false;
        double firstSpace = 0, firstStep = 0, secondStep = -1;
        boolean lookForSpace = true, lookForStep = false;
        double heightScale = hipHeight() / 3, spacing = SAMPLE_SPACING * heightScale;
        int topRay = (int) (LOW_LADDER_SEARCH / spacing) + 10;
        var point = new Vector3d(); var normal = new Vector3d();
        for (int i = 1; i < topRay; i++) {
            double distanceFromBottom = i * spacing;
            double ox = root.x, oy = root.y - LOW_LADDER_SEARCH + distanceFromBottom, oz = root.z;
            var hit = h.ray(ox, oy, oz, look.x, look.y, look.z, LADDER_SEARCH_DISTANCE, point, normal, true);
            if (hit != null && hit.truss) return true;
            double mag = hit == null ? Double.POSITIVE_INFINITY : Math.sqrt((point.x - ox) * (point.x - ox) + (point.y - oy) * (point.y - oy) + (point.z - oz) * (point.z - oz));
            if (hit != null && mag < SEARCH_DEPTH) {
                if (lookForSpace) { firstSpace = distanceFromBottom; lookForSpace = false; lookForStep = true; }
                else if (!lookForStep && secondStep < 0) secondStep = distanceFromBottom;
            } else if (lookForStep) { firstStep = distanceFromBottom - firstSpace; lookForStep = false; }
        }
        return firstSpace < MAX_CLIMB_DISTANCE * heightScale && firstStep > 0 && firstStep < MAX_CLIMB_DISTANCE * heightScale && (secondStep >= 0 || firstSpace > MAX_CLIMB_DISTANCE * heightScale / 5);
    }

    void doAutoJump() {
        if (!h.autoJumpEnabled) return;
        var root = body.position(new Vector3d());
        var look = body.axis(2, new Vector3d()).negate();
        var point = new Vector3d(); var normal = new Vector3d();
        double low = root.y - SIZE[ROOT][1] / 2, high = root.y + 7 - SIZE[ROOT][1];
        var hitLow = h.ray(root.x, low, root.z, look.x, look.y, look.z, 1.5, point, normal);
        var hitHigh = h.ray(root.x, high, root.z, look.x, look.y, look.z, 1.5, point, normal);
        if (hitLow != null && hitHigh == null) h.jump = true;
    }

    // ---- shared force pieces ----

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Rotates a world vector into the root part's frame (columns are its axes). */
    Vector3d toRoot(Vector3d v, Vector3d out) {
        var x = body.axis(0, new Vector3d()); var y = body.axis(1, new Vector3d()); var z = body.axis(2, new Vector3d());
        return out.set(x.dot(v), y.dot(v), z.dot(v));
    }

    Vector3d toWorld(Vector3d v, Vector3d out) {
        var x = body.axis(0, new Vector3d()); var y = body.axis(1, new Vector3d()); var z = body.axis(2, new Vector3d());
        return out.set(x).mul(v.x).fma(v.y, y).fma(v.z, z);
    }

    void onComputeForce() {
        body.branchForce(lastForce);
        toRoot(body.branchTorque(scratchC), lastTorque);
        onComputeForceImpl();
    }
}
