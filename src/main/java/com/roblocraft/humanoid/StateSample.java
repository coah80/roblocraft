package com.roblocraft.humanoid;

import com.roblocraft.humanoid.HumanoidController.State;

/** What the engine's fireEvents reads once per 60 Hz humanoid step: the state, and the floor-relative speeds the movement signals report (studs per second). */
public record StateSample(StateType type, float run, float climb, float swim, float headVy, boolean moving) {
    /** A sample for callers that only know the animation state and one speed (vanilla players, previews, the server's sword pose). */
    public static StateSample of(State state, float speed, float vertical) {
        StateType type = switch (state) {
            case Running -> StateType.RUNNING;
            case Jumping -> StateType.JUMPING;
            case Freefall -> StateType.FREE_FALL;
            case Landed -> StateType.LANDED;
            case Climbing -> StateType.CLIMBING;
            case Swimming -> StateType.SWIMMING;
            case Dead -> StateType.DEAD;
            case Seated -> StateType.SEATED;
            case PlatformStanding -> StateType.PLATFORM_STANDING;
            case Ragdoll -> StateType.RAGDOLL;
            case FallingDown -> StateType.FALLING_DWN;
            case GettingUp -> StateType.GETTING_UP;
        };
        return new StateSample(type, speed, speed, speed, vertical, speed > .01f);
    }
}
