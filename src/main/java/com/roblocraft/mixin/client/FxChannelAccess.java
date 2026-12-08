package com.roblocraft.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Channel.class)
public interface FxChannelAccess {
    @Accessor("source") int roblocraft$source();
}
