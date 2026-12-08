package com.roblocraft.humanoid;

/** The engine's HumanoidState::StateType, in enum order (the ordinal is the numeric value). */
public enum StateType {
    FALLING_DWN, RAGDOLL, GETTING_UP, JUMPING, SWIMMING, FREE_FALL, FLYING, LANDED, RUNNING, RUNNING_SLAVE, RUNNING_NO_PHYS, STRAFING_NO_PHYS, CLIMBING, SEATED, PLATFORM_STANDING, DEAD, PHYSICS;
    public static final StateType[] ALL = values();
}
