package com.roblocraft.gear;

import net.minecraft.world.entity.LivingEntity;

public interface GearEffects {
    int roblocraft$tint();
    void roblocraft$tint(int color);
    long roblocraft$forceUntil();
    void roblocraft$forceUntil(long tick);
    default boolean roblocraft$forceVisible(){return true;}
    default void roblocraft$forceVisible(boolean value) {}
    static boolean protectedByForceField(LivingEntity entity) {
        return entity.isAlive() && ((GearEffects)entity).roblocraft$forceUntil() > entity.level().getGameTime();
    }
}
