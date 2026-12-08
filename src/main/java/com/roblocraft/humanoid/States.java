package com.roblocraft.humanoid;

import static com.roblocraft.physics.HumanoidBody.*;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/** The concrete 2016 humanoid states. Each overrides only what its C++ class overrides. */
final class States {
    private States() {}
    static final double LEG_LEDGE = .9;

    /** Balancing: an upright PD on the root, read from the torso, torque cached for int(20 - |t|/12000) kernel steps. */
    abstract static class Balancing extends HumanoidState {
        double kP = 2250, kD = 50;
        int tick = -1;
        final Vector3d lastBalanceTorque = new Vector3d();
        Balancing(Humanoid h, StateType prior) { super(h, prior); }
        Balancing(Humanoid h, StateType prior, double kP, double kD) { super(h, prior); this.kP = kP; this.kD = kD; }

        @Override void onComputeForceImpl() {
            if (tick > 0) { tick--; body.torque(lastBalanceTorque.x, lastBalanceTorque.y, lastBalanceTorque.z); return; }
            var yAxis = body.axis(1, new Vector3d());
            var tiltWorld = new Vector3d(0, 1, 0).cross(yAxis);
            var angularWorld = body.angularVelocity(new Vector3d());
            var externalWorld = body.branchTorque(new Vector3d());
            var tiltRoot = toRoot(tiltWorld, new Vector3d()); var angularRoot = toRoot(angularWorld, new Vector3d()); var externalRoot = toRoot(externalWorld, new Vector3d());
            var control = BRANCH_I.transform(tiltRoot, new Vector3d()).mul(-kP);
            var torque = new Vector3d(externalRoot).add(control);
            var inertia = BRANCH_IV3;
            if (Math.abs(control.x - externalRoot.x) < 4000 * inertia.x) torque.x = control.x;
            if (Math.abs(control.z - externalRoot.z) < 4000 * inertia.z) torque.z = control.z;
            torque.sub(kD * inertia.x * angularRoot.x, kD * inertia.y * angularRoot.y, kD * inertia.z * angularRoot.z);
            var added = toWorld(torque, new Vector3d()).sub(externalWorld);
            body.torque(added.x, added.y, added.z);
            lastBalanceTorque.set(added);
            tick = (int) (20 - added.length() / 12000);
        }
    }

    abstract static class RunningBase extends Balancing {
        final Vector3d floorVelocity = new Vector3d(), desiredLinear = new Vector3d();
        double floorRotation, desiredRotation, desiredAltitude = Double.POSITIVE_INFINITY;
        RunningBase(Humanoid h, StateType prior) {
            super(h, prior);
            var impulse = h.activatePhysicsImpulse;
            if (impulse.lengthSquared() != 0) { body.impulse(impulse.x, impulse.y, impulse.z); h.setActivatePhysics(false, new Vector3d()); }
        }
        RunningBase(Humanoid h, StateType prior, double kP, double kD) { super(h, prior, kP, kD); }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }

        @Override void onComputeForceImpl() {
            super.onComputeForceImpl();
            var rootV = body.velocity(new Vector3d());
            double inertiaY = BRANCH_IV3.y;
            double torqueY = clamp(7500 * inertiaY * (floorRotation + desiredRotation - body.angularVelocity(new Vector3d()).y), -1e5, 1e5);
            body.torque(0, torqueY, 0);
            double mass = MASS_TOTAL;
            boolean solidFloor = true;
            if (floor != null && !floor.anchored) {
                double floorMass = floor.mass;
                if (floorMass < MASS_TOTAL) { mass = floorMass; solidFloor = false; }
            }
            var force = body.branchForce(new Vector3d());
            if (floor != null && desiredAltitude < Double.POSITIVE_INFINITY) {
                double yAccel = 30000 * (desiredAltitude - body.y()) - 1100 * (rootV.y - floorVelocity.y);
                if (yAccel > 0) {
                    double current = force.y / MASS_TOTAL;
                    if (yAccel > current && headClear) {
                        double delta = solidFloor ? clamp(mass * (yAccel - current), -1e7, 1e7) : clamp(mass * Math.min(yAccel - current, MAX_MOVE[1]), -1e5, 1e5);
                        body.forceAtCenter(0, delta, 0);
                        force.y += delta;
                    }
                }
            }
            var desiredWorld = new Vector3d(floorVelocity).add(desiredLinear);
            var currentVelocity = body.branchVelocity(new Vector3d());
            var currentAccel = new Vector3d(force).div(MASS_TOTAL);
            var desiredAccel = new Vector3d(desiredWorld).sub(currentVelocity).mul(RUNNING_K_MOVE_P);
            if (desiredLinear.y <= 0 && !facingLadder) desiredAccel.y = currentAccel.y;
            var delta = new Vector3d(desiredAccel).sub(currentAccel);
            if (!facingLadder) delta.y = clamp(delta.y, MIN_MOVE[1], MAX_MOVE[1]);
            double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z), max = floor != null ? MAX_LINEAR_GROUND_MOVE_FORCE : MAX_LINEAR_MOVE_FORCE;
            if (horizontal > max) { delta.x *= max / horizontal; delta.z *= max / horizontal; }
            var deltaForce = delta.mul(mass);
            if (floor != null) {
                double kFric = floor.friction;
                if (kFric < .3) { kFric *= kFric; deltaForce.x *= kFric; deltaForce.z *= kFric; }
            }
            body.forceAtCenter(deltaForce.x, deltaForce.y, deltaForce.z);
        }

        @Override void onSimulatorStepImpl(double dt) {
            desiredAltitude = floor != null ? desiredAltitude() : Double.POSITIVE_INFINITY;
            floorPointVelocity(floorVelocity);
            floorRotation = 0;
            if (floor != null || type() == StateType.CLIMBING || h.previousStateType == StateType.CLIMBING) desiredRotation = h.calcDesiredWalkVelocity(desiredLinear);
            if (facingLadder) {
                var forward = body.axis(2, new Vector3d()).negate();
                forward.y = 0;
                forward = forward.lengthSquared() > 0 ? forward.normalize() : forward;
                double moveDir = 1;
                double dot = desiredLinear.lengthSquared() > 0 ? forward.dot(new Vector3d(desiredLinear).normalize()) : 0;
                if (dot < -.2) moveDir = -1;
                if (moveDir > 0 || floor == null) {
                    double speed = desiredLinear.length();
                    desiredLinear.y = speed < .1 ? .01 * moveDir : .7 * speed * moveDir;
                    desiredLinear.x = 0; desiredLinear.z = 0;
                    desiredRotation = 0;
                }
            }
            if (floor != null) slide(desiredLinear);
        }

        void slide(Vector3d linear) {
            double dot = floorNormal.y;
            if (dot < h.steepSlopeAngle()) {
                var downhill = new Vector3d(0, 1, 0).fma(-dot, floorNormal).negate();
                if (downhill.length() > EPSILON) {
                    downhill.normalize();
                    var onto = new Vector3d(linear).fma(-linear.dot(floorNormal), floorNormal);
                    linear.set(onto).fma(h.walkSpeed, downhill).fma(-onto.dot(downhill), downhill);
                }
            }
        }
    }

    static final class Running extends RunningBase {
        Running(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.RUNNING; }
        @Override void onComputeForceImpl() {
            if (h.touchedHard) return;
            double criteria = h.ragdollCriteria * 6000.0;
            if ((lastForce.lengthSquared() > criteria * criteria || lastTorque.lengthSquared() > criteria * criteria) && computeHitByHighImpactObject()) { h.touchedHard = true; return; }
            super.onComputeForceImpl();
        }
    }

    static final class Landed extends RunningBase {
        Landed(Humanoid h, StateType prior) { super(h, prior, 7500, 50); timer = .05; }
        @Override public StateType type() { return StateType.LANDED; }
    }

    static final class Climbing extends RunningBase {
        Climbing(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.CLIMBING; }
        @Override int ladderCheckRate() { return 0; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Freefall extends Balancing {
        final Vector3d initialLinear = new Vector3d(), desiredLinear = new Vector3d();
        double desiredRotation, headFriction, torsoFriction;
        Freefall(Humanoid h, StateType prior) {
            super(h, prior, 5000, 50);
            headFriction = body.friction(HEAD); torsoFriction = body.friction(TORSO);
            body.setFriction(HEAD, 0); body.setFriction(TORSO, 0);
        }
        @Override void onExit() { if (headFriction > 0) body.setFriction(HEAD, headFriction); if (torsoFriction > 0) body.setFriction(TORSO, torsoFriction); }
        @Override public StateType type() { return StateType.FREE_FALL; }
        @Override int ladderCheckRate() { return 0; }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return true; }
        @Override double legLedge() { return LEG_LEDGE; }
        @Override boolean enableAutoJump() { return false; }

        @Override void onSimulatorStepImpl(double dt) {
            var walk = new Vector3d();
            double rotation = h.calcDesiredWalkVelocity(walk);
            desiredLinear.set(walk).add(initialLinear);
            desiredRotation = rotation;
            if (desiredLinear.length() < .1) { desiredLinear.zero(); desiredRotation = 0; }
            else if (walk.length() > .1) {
                double angleError = Humanoid.radWrap(Humanoid.heading(desiredLinear.x, desiredLinear.z) - h.torsoHeading());
                if (!h.cameraRelative && h.autorotate) desiredRotation = Math.abs(angleError) > .2 ? 6 * Math.signum(angleError) : .25 * 6 * Math.signum(angleError) * Math.abs(angleError);
            }
            initialLinear.mul(1 - .05 * dt / (1.0 / 30));
        }

        @Override void onComputeForceImpl() {
            super.onComputeForceImpl();
            double torqueMax = BRANCH_IV3.y * 20000 * 6;
            double torqueY = 7500 * BRANCH_IV3.y * (desiredRotation - body.angularVelocity(new Vector3d()).y);
            torqueY -= body.branchTorque(new Vector3d()).y;
            body.torque(0, clamp(torqueY, -torqueMax, torqueMax), 0);
            var accel = new Vector3d(desiredLinear).sub(body.branchVelocity(new Vector3d())).mul(RUNNING_K_MOVE_P);
            accel.y = clamp(accel.y, MIN_MOVE[1], MAX_MOVE[1]);
            double horizontal = Math.sqrt(accel.x * accel.x + accel.z * accel.z);
            if (horizontal > MAX_LINEAR_MOVE_FORCE) { accel.x *= MAX_LINEAR_MOVE_FORCE / horizontal; accel.z *= MAX_LINEAR_MOVE_FORCE / horizontal; }
            body.forceAtCenter(accel.x * MASS_TOTAL, 0, accel.z * MASS_TOTAL);
        }
    }

    static class Flying extends Balancing {
        Flying(Humanoid h, StateType prior) { super(h, prior, 5000, 50); }
        @Override public StateType type() { return StateType.FLYING; }
        @Override void onComputeForceImpl() {}
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Jumping extends Flying {
        final Vector3d jumpDir = new Vector3d(0, 1, 0);
        Jumping(Humanoid h, StateType prior) {
            super(h, prior);
            if (prior == StateType.SWIMMING) outOfWater = true;
            else if (prior == StateType.CLIMBING) {
                var look = body.axis(2, new Vector3d()).negate();
                look.y = 0;
                if (look.lengthSquared() > 0) look.normalize();
                jumpDir.sub(look).normalize();
            }
            timer = .5;
        }
        @Override public StateType type() { return StateType.JUMPING; }
        @Override boolean torsoCollide() { return !outOfWater; }
        @Override boolean legsCollide() { return !outOfWater; }
        @Override double legLedge() { return LEG_LEDGE; }
        @Override boolean enableAutoJump() { return false; }

        @Override void onComputeForceImpl() {
            if (finished) return;
            double jumpVelocity = body.velocity(new Vector3d()).dot(jumpDir);
            double yAccel = 500 * (h.jumpPower - jumpVelocity);
            if (yAccel <= 0) finished = true;
            else if (findCeiling()) finished = true;
            else if (floor != null) {
                double mass = Math.min(MASS_TOTAL, floor.mass);
                double newForceY = mass * yAccel, current = body.branchForce(new Vector3d()).y;
                if (newForceY > current) body.forceAtCenter(jumpDir.x * newForceY, jumpDir.y * newForceY, jumpDir.z * newForceY);
            } else {
                double newForceY = MASS_TOTAL * yAccel;
                body.forceAtCenter(jumpDir.x * newForceY, jumpDir.y * newForceY, jumpDir.z * newForceY);
            }
        }
    }

    static final class GettingUp extends Balancing {
        GettingUp(Humanoid h, StateType prior) { super(h, prior, 5000, 300); }
        @Override public StateType type() { return StateType.GETTING_UP; }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Swimming extends HumanoidState {
        final Vector3d initialLinear = new Vector3d(), desiredLinear = new Vector3d();
        Swimming(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.SWIMMING; }
        @Override boolean enableAutoJump() { return false; }

        @Override void onComputeForceImpl() {
            double pitch, roll = 1000;
            var desired = new Vector3d(desiredLinear);
            double magnitude = desired.length();
            double horizontal = Math.sqrt(desired.x * desired.x + desired.z * desired.z);
            if (desired.y * 2 < horizontal && desired.y * 2 > -horizontal) {
                if (horizontal > 0) desired.set(desired.x, 0, desired.z).normalize().mul(magnitude); else desired.zero();
            }
            var current = body.branchVelocity(new Vector3d());
            if (magnitude > 10) {
                var accel = new Vector3d(desired).sub(current).mul(35 * MASS_TOTAL);
                body.forceAtCenter(clamp(accel.x, MIN_SWIM[0], MAX_SWIM[0]), clamp(accel.y, MIN_SWIM[1], MAX_SWIM[1]), clamp(accel.z, MIN_SWIM[2], MAX_SWIM[2]));
            }
            var axis = body.axis(1, new Vector3d());
            var angularWorld = body.angularVelocity(new Vector3d());
            var externalWorld = body.branchTorque(new Vector3d());
            Vector3d tilt;
            if (desired.lengthSquared() < 5) { pitch = 500; tilt = new Vector3d(0, 1, 0).cross(axis); }
            else { pitch = 2000; tilt = new Vector3d(desired).normalize().cross(axis); }
            var angularRoot = toRoot(angularWorld, new Vector3d());
            var control = BRANCH_I.transform(toRoot(tilt, new Vector3d()), new Vector3d()).mul(-pitch);
            control.sub(50 * BRANCH_IV3.x * angularRoot.x, 50 * BRANCH_IV3.y * angularRoot.y, 50 * BRANCH_IV3.z * angularRoot.z);
            control.add(toRoot(externalWorld, new Vector3d()));
            var torqueWorld = toWorld(control, new Vector3d());
            body.torque(torqueWorld.x - externalWorld.x, torqueWorld.y - externalWorld.y, torqueWorld.z - externalWorld.z);
        }

        @Override void onSimulatorStepImpl(double dt) {
            var walk = new Vector3d();
            h.calcDesiredWalkVelocity(walk);
            desiredLinear.set(walk).add(initialLinear);
            if (desiredLinear.length() < .1) desiredLinear.zero();
            initialLinear.mul(1 - .05 * dt / (1.0 / 30));
        }
    }

    static final class Ragdoll extends HumanoidState {
        Ragdoll(Humanoid h, StateType prior) { super(h, prior); timer = 8; }
        @Override public StateType type() { return StateType.RAGDOLL; }
        @Override boolean enableAutoJump() { return false; }
        @Override void onExit() { h.touchedHard = false; }
        @Override void onStepImpl() {
            if (timer <= 7 && body.velocity(new Vector3d()).length() < 1 && body.angularVelocity(new Vector3d()).length() < 1) timer = 0;
        }
    }

    static final class FallingDown extends HumanoidState {
        FallingDown(Humanoid h, StateType prior) { super(h, prior); timer = 3; }
        @Override public StateType type() { return StateType.FALLING_DWN; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Dead extends HumanoidState {
        Dead(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.DEAD; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Physics extends HumanoidState {
        Physics(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.PHYSICS; }
        @Override boolean enableAutoJump() { return false; }
    }

    static final class Seated extends HumanoidState {
        Seated(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.SEATED; }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }
        @Override boolean enableAutoJump() { return false; }
        @Override boolean kinematic() { return true; }
        @Override public boolean kinematicHold() { return true; }
    }

    static final class PlatformStanding extends HumanoidState {
        PlatformStanding(Humanoid h, StateType prior) { super(h, prior); }
        @Override public StateType type() { return StateType.PLATFORM_STANDING; }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }
        @Override boolean enableAutoJump() { return false; }
        @Override boolean kinematic() { return h.standKinematic; }
        @Override public boolean kinematicHold() { return h.standKinematic; }
    }

    /** RUNNING_NO_PHYS and STRAFING_NO_PHYS: the torso leaves the kernel and is integrated by hand each humanoid step. */
    static final class MovingNoPhysics extends HumanoidState {
        final StateType type;
        MovingNoPhysics(Humanoid h, StateType prior, StateType type) { super(h, prior); this.type = type; }
        @Override public StateType type() { return type; }
        @Override boolean armsCollide() { return false; }
        @Override boolean legsCollide() { return false; }
        @Override boolean kinematic() { return true; }

        @Override void onSimulatorStepImpl(double dt) {
            var root = body.position(new Vector3d());
            var rotation = body.rotation(new Quaterniond());
            var desired = new Vector3d();
            double rotationY = h.calcDesiredWalkVelocity(desired);
            var floorVelocity = floorPointVelocity(new Vector3d());
            desired.add(floorVelocity);
            if (floor != null) {
                double dot = floorNormal.y;
                if (dot < h.steepSlopeAngle()) {
                    var downhill = new Vector3d(0, 1, 0).fma(-dot, floorNormal).negate();
                    if (downhill.length() > EPSILON) {
                        downhill.normalize();
                        var onto = new Vector3d(desired).fma(-desired.dot(floorNormal), floorNormal);
                        desired.set(onto).fma(h.walkSpeed, downhill).fma(-onto.dot(downhill), downhill);
                    }
                }
                double error = desiredAltitude() - root.y;
                if (Math.abs(error) > 0) desired.y += error / dt;
            }
            var current = body.velocity(new Vector3d());
            double xz = Math.sqrt((desired.x - current.x) * (desired.x - current.x) + (desired.z - current.z) * (desired.z - current.z)) * RUNNING_K_MOVE_P;
            double max = floor != null ? MAX_LINEAR_GROUND_MOVE_FORCE : MAX_LINEAR_MOVE_FORCE;
            if (xz > max) {
                double scale = max * dt / xz * RUNNING_K_MOVE_P;
                double dx = (desired.x - current.x) * scale, dz = (desired.z - current.z) * scale;
                if ((dx >= 0 && dx <= desired.x - current.x) || (dx < 0 && dx >= desired.x - current.x)) desired.x = current.x + dx;
                if ((dz >= 0 && dz <= desired.z - current.z) || (dz < 0 && dz >= desired.z - current.z)) desired.z = current.z + dz;
            }
            root.fma(dt, desired);
            if (rotationY != 0) rotation.premul(new Quaterniond().rotationY(rotationY * dt));
            body.place(root, rotation, desired, new Vector3d(0, rotationY, 0));
        }
    }
}
