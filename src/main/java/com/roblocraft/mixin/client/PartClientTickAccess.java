package com.roblocraft.mixin.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.entity.EntityTickList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientLevel.class)
public interface PartClientTickAccess {
    @Accessor("tickingEntities") EntityTickList roblocraft$partTicks();
}
