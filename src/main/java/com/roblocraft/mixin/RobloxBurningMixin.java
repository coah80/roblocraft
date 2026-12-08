package com.roblocraft.mixin;

import com.roblocraft.fire.RobloxBurning;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Entity.class)
public abstract class RobloxBurningMixin implements RobloxBurning {
    /** Not SynchedEntityData: a data item on Entity renumbers every vanilla item, which a server without the mod would not match. See EntitySync. */
    @Unique private boolean roblocraftBurning;
    @Override public boolean roblocraft$burning() { return roblocraftBurning; }
    @Override public void roblocraft$burning(boolean value) { if(roblocraftBurning==value)return; roblocraftBurning=value; com.roblocraft.EntitySync.changed((Entity)(Object)this); }
    @Inject(method="setRemainingFireTicks",at=@At("TAIL"))
    private void extinguished(int ticks,CallbackInfo ci) { if(ticks<=0 && !((Entity)(Object)this).level().isClientSide) roblocraft$burning(false); }
    @Inject(method="lavaHurt",at=@At("TAIL"))
    private void lava(CallbackInfo ci) { RobloxBurning.mark((Entity)(Object)this, false); }
    @Inject(method="thunderHit",at=@At("TAIL"))
    private void lightning(ServerLevel level, LightningBolt bolt, CallbackInfo ci) { RobloxBurning.mark((Entity)(Object)this, false); }
    @Inject(method="checkInsideBlocks",at=@At("TAIL"))
    private void touching(CallbackInfo ci) { RobloxBurning.contact((Entity)(Object)this); }
    @Inject(method="saveWithoutId",at=@At("RETURN"))
    private void saveSource(CompoundTag tag,CallbackInfoReturnable<CompoundTag> ci) { tag.putBoolean("RoblocraftBurning",roblocraft$burning()); }
    @Inject(method="load",at=@At("TAIL"))
    private void loadSource(CompoundTag tag,CallbackInfo ci) { roblocraft$burning(tag.getBoolean("RoblocraftBurning") && ((Entity)(Object)this).getRemainingFireTicks()>0); }
    @Inject(method="displayFireAnimation",at=@At("HEAD"),cancellable=true)
    private void replaceFlames(CallbackInfoReturnable<Boolean> ci) {
        if(((Entity)(Object)this).level().isClientSide && RobloxBurning.active((Entity)(Object)this)) ci.setReturnValue(false);
    }
}
