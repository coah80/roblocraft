package com.roblocraft.mixin;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.network.ServerPlayerConnection;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="net.minecraft.server.level.ChunkMap$TrackedEntity")
public interface PartTrackedEntityAccess {
    @Accessor("entity") Entity roblocraft$entity();
    @Accessor("lastSectionPos") SectionPos roblocraft$section();
    @Accessor("serverEntity") ServerEntity roblocraft$serverEntity();
    @Accessor("seenBy") Set<ServerPlayerConnection> roblocraft$seenBy();
}
