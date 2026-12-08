package com.roblocraft.mixin.client;

import com.roblocraft.client.loading.LoadingSession;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.Function;

/** Tells the loading session which level folder is being opened or created, before any of its screens appear. */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
    @Inject(method="openWorld",at=@At("HEAD"))
    private void robloxOpen(String id,Runnable onFail,CallbackInfo ci){LoadingSession.world(id,false);}
    @Inject(method="createFreshLevel",at=@At("HEAD"))
    private void robloxCreate(String id,LevelSettings settings,WorldOptions options,Function<RegistryAccess,WorldDimensions> dimensions,Screen parent,CallbackInfo ci){LoadingSession.world(id,true);}
}
