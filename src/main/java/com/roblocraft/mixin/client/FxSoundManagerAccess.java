package com.roblocraft.mixin.client;

import net.minecraft.client.sounds.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface FxSoundManagerAccess {
    @Accessor("soundEngine") SoundEngine roblocraft$engine();
}
