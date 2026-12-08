package com.roblocraft.mixin;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
public abstract class PartTrackerMixin implements com.roblocraft.parts.IdlePartTracker {
    @Shadow @Final private Entity entity;
    @Shadow private int tickCount;
    @Shadow private java.util.List<Entity> lastPassengers;
    @Shadow private boolean wasRiding;
    @Shadow protected abstract void sendDirtyEntityData();
    private static final boolean DIRTY=!Boolean.getBoolean("roblocraft.parts.vanillaDirtyTracker");
    @org.spongepowered.asm.mixin.Unique private long roblocraft$idleSince=-1;
    public boolean roblocraft$beginIdle(long tick){if(wasRiding||!lastPassengers.isEmpty())return false;if(roblocraft$idleSince<0)roblocraft$idleSince=tick;return true;}
    public void roblocraft$endIdle(long tick){if(roblocraft$idleSince>=0){if(tick>roblocraft$idleSince)tickCount+=(int)(tick-roblocraft$idleSince);roblocraft$idleSince=-1;}}
    @Inject(method="sendChanges",at=@At("HEAD"),cancellable=true)
    private void roblocraft$poses(CallbackInfo ci){
        if(roblocraft$idleSince>=0){long tick=entity.level().getGameTime();roblocraft$endIdle(tick);roblocraft$idleSince=tick+1;}
        if(com.roblocraft.parts.PartsTickPolicy.TRACKER&&entity instanceof PhysicsPartEntity&&(DIRTY||!entity.getEntityData().isDirty())&&!entity.hurtMarked&&lastPassengers.isEmpty()&&!wasRiding&&entity.getPassengers().isEmpty()&&!entity.isPassenger()){
            if(entity.getEntityData().isDirty())sendDirtyEntityData();
            tickCount++;ci.cancel();
        }
    }
}
