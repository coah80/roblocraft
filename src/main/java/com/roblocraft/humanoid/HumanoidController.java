package com.roblocraft.humanoid;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/** What the rest of the mod sees of the simulated character: the Animate script's pose, facing, and movement speeds. The physics lives in {@link Humanoid}. */
public final class HumanoidController {
    /** The states the Animate and Sound scripts tell apart. Landed and Flying raise the FreeFalling event; Ragdoll covers Ragdoll and Physics, which raise an event nothing connects to. */
    public enum State { Running, Jumping, Freefall, Landed, Climbing, Swimming, Dead, Seated, PlatformStanding, Ragdoll, FallingDown, GettingUp }
    private final Humanoid humanoid;
    private double yaw;

    public HumanoidController(CharacterWorld world) { humanoid = new Humanoid(world); }

    public Humanoid humanoid() { return humanoid; }

    public State getState() { return animationState(humanoid.stateType()); }

    public static State animationState(StateType type) {
        return switch (type) {
            case RUNNING, RUNNING_SLAVE, RUNNING_NO_PHYS, STRAFING_NO_PHYS -> State.Running;
            case LANDED -> State.Landed;
            case JUMPING -> State.Jumping;
            case FREE_FALL, FLYING -> State.Freefall;
            case CLIMBING -> State.Climbing;
            case SWIMMING -> State.Swimming;
            case SEATED -> State.Seated;
            case PLATFORM_STANDING -> State.PlatformStanding;
            case DEAD -> State.Dead;
            case FALLING_DWN -> State.FallingDown;
            case GETTING_UP -> State.GettingUp;
            case RAGDOLL, PHYSICS -> State.Ragdoll;
        };
    }

    /** Root part velocity relative to the floor, in studs per second. */
    public Vector getVelocity() {
        var v = humanoid.body.velocity(new Vector3d()).sub(humanoid.state().floorPointVelocity(new Vector3d()));
        return new Vector(v.x, v.y, v.z);
    }

    public double getSpeed() {
        var v = getVelocity();
        return humanoid.stateType() == StateType.CLIMBING ? Math.abs(v.y()) : humanoid.stateType() == StateType.SWIMMING ? v.length() : v.horizontalLength();
    }

    /** Facing as a Minecraft yaw in radians (0 faces +Z): the heading of the torso's look vector. */
    public double getYaw() {
        var look = humanoid.body.axis(2, new Vector3d()).negate();
        if (look.x * look.x + look.z * look.z > 1e-4) yaw = Math.PI - Humanoid.heading(look.x, look.z);
        return yaw;
    }

    public void setYaw(double value) {
        yaw = value;
        var root = humanoid.body.position(new Vector3d());
        humanoid.body.place(root, new Quaterniond().rotationY(Math.PI - value), humanoid.body.velocity(new Vector3d()), humanoid.body.angularVelocity(new Vector3d()));
    }
}
