package com.roblocraft.mixin;

import com.roblocraft.gear.GearEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class GearEffectsMixin implements GearEffects {
    /** Not SynchedEntityData: items on LivingEntity renumber every vanilla item after them, which a server without the mod would not match. See EntitySync. */
    @Unique private int roblocraftTint=0xffffff;
    @Unique private long roblocraftForce;
    @Unique private boolean roblocraftForceVisible=true;
    @Override public boolean roblocraft$forceVisible(){return roblocraftForceVisible;}
    @Override public void roblocraft$forceVisible(boolean value){if(roblocraftForceVisible==value)return;roblocraftForceVisible=value;com.roblocraft.EntitySync.changed((LivingEntity)(Object)this);}
    @Override public int roblocraft$tint() { return roblocraftTint; }
    @Override public void roblocraft$tint(int color) { color&=0xffffff; if(roblocraftTint==color)return; roblocraftTint=color; com.roblocraft.EntitySync.changed((LivingEntity)(Object)this); }
    @Override public long roblocraft$forceUntil() { return roblocraftForce; }
    @Override public void roblocraft$forceUntil(long tick) { if(roblocraftForce==tick)return; roblocraftForce=tick; com.roblocraft.EntitySync.changed((LivingEntity)(Object)this); }
    @Inject(method="addAdditionalSaveData",at=@At("TAIL"))
    private void saveTint(CompoundTag tag,CallbackInfo ci) { tag.putInt("RoblocraftPaint",roblocraft$tint()); }
    @Inject(method="readAdditionalSaveData",at=@At("TAIL"))
    private void loadTint(CompoundTag tag,CallbackInfo ci) { if(tag.contains("RoblocraftPaint"))roblocraft$tint(tag.getInt("RoblocraftPaint")); }
    @Inject(method="hurt",at=@At("HEAD"),cancellable=true)
    private void forceFieldDamage(DamageSource source,float amount,CallbackInfoReturnable<Boolean> ci){
        var entity=(LivingEntity)(Object)this;
        if(com.roblocraft.luau.mc.LuauServer.preventDeath(entity,amount)){ci.setReturnValue(false);return;}
        boolean gear=source.typeHolder().is(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,com.roblocraft.gear.GearServer.id("gear")));
        boolean explosion=source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
        if((gear||explosion)&&GearEffects.protectedByForceField(entity))ci.setReturnValue(false);
        if(source.typeHolder().is(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,com.roblocraft.gear.GearServer.id("explosion")))&&entity instanceof net.minecraft.world.entity.player.Player p&&(p.isCreative()||p.isSpectator()))ci.setReturnValue(false);
    }
    @Inject(method="die",at=@At("TAIL"))
    private void clearTint(DamageSource source,CallbackInfo ci) { roblocraft$tint(0xffffff); roblocraft$forceUntil(0); }
}
