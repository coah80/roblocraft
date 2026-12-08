package com.roblocraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PartsTickPolicy;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectCollection;

@Mixin(ChunkMap.class)
public abstract class PartTrackingSectionMixin {
    @Unique private PhysicsPartEntity roblocraft$currentPart;
    @Shadow @Final private ServerLevel level;
    @Unique private com.roblocraft.parts.DormantPartTrackers roblocraft$dormant;
    @Unique private static final boolean ROBOLOCRAFT_DORMANT=!Boolean.getBoolean("roblocraft.parts.noDormantTrackers");
    @Inject(method="addEntity",at=@At("TAIL"))
    private void roblocraft$added(Entity entity,CallbackInfo ci){if(roblocraft$dormant!=null)roblocraft$dormant.added(((ChunkMapEntityAccess)this).roblocraft$entityMap().get(entity.getId()));}
    @Inject(method="removeEntity",at=@At("HEAD"))
    private void roblocraft$removed(Entity entity,CallbackInfo ci){if(roblocraft$dormant!=null)roblocraft$dormant.removed(((ChunkMapEntityAccess)this).roblocraft$entityMap().get(entity.getId()),entity,level.getGameTime());}
    @WrapOperation(method="tick()V",at=@At(value="INVOKE",target="Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;values()Lit/unimi/dsi/fastutil/objects/ObjectCollection;",ordinal=0,remap=false))
    private ObjectCollection<?> roblocraft$trackers(Int2ObjectMap<?> map,Operation<ObjectCollection<?>> original){
        var source=original.call(map);if(!ROBOLOCRAFT_DORMANT||!PartsTickPolicy.TRACKER)return source;
        if(roblocraft$dormant==null)roblocraft$dormant=new com.roblocraft.parts.DormantPartTrackers();
        return roblocraft$dormant.filter(source,level.getGameTime());
    }
    @WrapOperation(method="tick()V",at=@At(value="INVOKE",target="Lnet/minecraft/core/SectionPos;of(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"))
    private SectionPos roblocraft$section(EntityAccess entity,Operation<SectionPos> original){
        roblocraft$currentPart=null;
        if(PartsTickPolicy.TRACKER&&entity instanceof PhysicsPartEntity part){
            roblocraft$currentPart=part;
            var position=part.blockPosition();
            var section=part.trackingSection;
            int x=position.getX()>>4,y=position.getY()>>4,z=position.getZ()>>4;
            if(section==null||section.x()!=x||section.y()!=y||section.z()!=z)part.trackingSection=section=SectionPos.of(x,y,z);
            return section;
        }
        return original.call(entity);
    }
    @WrapOperation(method="tick()V",at=@At(value="INVOKE",target="Ljava/util/Objects;equals(Ljava/lang/Object;Ljava/lang/Object;)Z"))
    private boolean roblocraft$sameSection(Object previous,Object next,Operation<Boolean> original){
        if(previous==next)return true;
        if(roblocraft$currentPart!=null&&previous instanceof SectionPos old&&next instanceof SectionPos current&&old.getX()==current.getX()&&old.getY()==current.getY()&&old.getZ()==current.getZ()){roblocraft$currentPart.trackingSection=old;return true;}
        return original.call(previous,next);
    }
}
