package com.roblocraft.mixin.client;

import net.minecraft.client.sounds.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundEngine.class)
public interface FxSoundEngineAccess {
    @Accessor("channelAccess") ChannelAccess roblocraft$channels();
}
