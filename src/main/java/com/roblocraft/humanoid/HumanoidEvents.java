package com.roblocraft.humanoid;

import java.util.ArrayList;
import java.util.List;

/** HumanoidState::fireEvents and the constructor-time movement signals: turns the per-step state samples into the Humanoid events the Animate and Sound scripts connect to. */
public final class HumanoidEvents {
    /** The Humanoid events; the handlers ignore the engine's bool where the 2016 scripts do. */
    public interface Listener {
        default void died() {}
        default void running(float speed) {}
        default void climbing(float speed) {}
        default void swimming(float speed) {}
        default void jumping(boolean active) {}
        default void freeFalling(boolean active) {}
        default void gettingUp(boolean active) {}
        default void fallingDown(boolean active) {}
        default void ragdoll(boolean active) {}
        default void seated(boolean active) {}
        default void platformStanding(boolean active) {}
        default void stateChanged(StateType old, StateType now) {}
    }

    /** HumanoidState::minMoveVelocity. */
    private static final float MIN_MOVE_VELOCITY = .5f;
    private final List<Listener> listeners = new ArrayList<>();
    /** A character spawns in Running with RunningNoPhysics as its prior state. */
    private StateType type, prior = StateType.RUNNING_NO_PHYS;
    private float last, headVy;
    private boolean moving;

    public HumanoidEvents add(Listener listener) { listeners.add(listener); return this; }
    /** Head.Velocity.Y of the sample being dispatched. */
    public float headVelocityY() { return headVy; }
    /** Whether Humanoid.MoveDirection is non-zero in the sample being dispatched. */
    public boolean moving() { return moving; }
    public StateType type() { return type == null ? prior : type; }

    public void feed(Iterable<StateSample> samples) { for (var s : samples) feed(s); }

    public void feed(StateSample s) {
        headVy = s.headVy();
        moving = s.moving();
        if (s.type() != type) {
            type = s.type();
            last = 0;
            construct(s);
            if (prior != type) {
                fire(prior, false, s);
                fire(type, true, s);
                for (var l : listeners) l.stateChanged(prior, type);
                prior = type;
            }
        }
        movement(s);
    }

    /** Signals the state's constructor raises before the step's fireEvents (RunningBase, RunningNoPhysics, Swimming). */
    private void construct(StateSample s) {
        switch (type) {
            case RUNNING, RUNNING_SLAVE, LANDED, CLIMBING -> signal(0, s.run());
            case RUNNING_NO_PHYS -> { for (var l : listeners) l.running(s.run()); }
            case SWIMMING -> { for (var l : listeners) l.swimming(0); }
            default -> {}
        }
    }

    /** HumanoidState::fireEvent(stateType, entering). */
    private void fire(StateType t, boolean entering, StateSample s) {
        for (var l : listeners) switch (t) {
            case RUNNING, RUNNING_NO_PHYS -> l.running(s.run());
            case CLIMBING -> l.climbing(0);
            case FALLING_DWN -> l.fallingDown(entering);
            case PHYSICS, RAGDOLL -> l.ragdoll(entering);
            case GETTING_UP -> l.gettingUp(entering);
            case JUMPING -> l.jumping(entering);
            case FLYING, LANDED, FREE_FALL -> l.freeFalling(entering);
            case SEATED -> l.seated(entering);
            case PLATFORM_STANDING -> l.platformStanding(entering);
            case DEAD -> l.died();
            case SWIMMING -> l.swimming(0);
            default -> {}
        }
    }

    /** The movement signal each state's fireEvents raises every step. */
    private void movement(StateSample s) {
        switch (type) {
            case RUNNING, RUNNING_SLAVE, RUNNING_NO_PHYS, STRAFING_NO_PHYS -> signal(0, s.run());
            case CLIMBING -> signal(1, s.climb());
            case SWIMMING -> signal(2, s.swim());
            default -> {}
        }
    }

    /** HumanoidState::fireMovementSignal: speeds under minMoveVelocity read as 0, and the signal only fires when the value moves more than 5% from the last one sent. */
    private void signal(int kind, float velocity) {
        float clamped = velocity < MIN_MOVE_VELOCITY ? 0 : velocity;
        if (clamped < last * .95f || clamped > last * 1.05f) {
            for (var l : listeners) switch (kind) { case 0 -> l.running(clamped); case 1 -> l.climbing(clamped); default -> l.swimming(clamped); }
            last = clamped;
        }
    }
}
