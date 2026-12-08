package com.roblocraft.mixin.client;

import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.client.ui.UiConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.resources.sounds.SoundInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
public abstract class MobSoundMixin {
    @Inject(method="play",at=@At("HEAD"),cancellable=true)
    private void robloxReplaceMobDeath(SoundInstance sound,CallbackInfo ci){var mc=Minecraft.getInstance();if(!UiConfig.mobOof||mc.level==null||!sound.getLocation().getNamespace().equals("minecraft"))return;for(var e:mc.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new net.minecraft.world.phys.AABB(sound.getX()-2,sound.getY()-2,sound.getZ()-2,sound.getX()+2,sound.getY()+2,sound.getZ()+2))){if(!MobBreakup.eligible(e))continue;var death=((MobSoundAccess)e).robloxDeathSound();if(death!=null&&death.getLocation().equals(sound.getLocation())){ci.cancel();return;}}}
}
