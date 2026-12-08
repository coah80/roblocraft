package com.roblocraft.mixin;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.*;

@Mixin(EntityGetter.class)
public interface PartCollisionMixin {
    @Inject(method="getEntityCollisions",at=@At("HEAD"),cancellable=true)
    private void f3xCollision(Entity entity,AABB bounds,CallbackInfoReturnable<List<VoxelShape>> ci) {
        var world=(EntityGetter)this;
        var entities=world.getEntities(entity,bounds.inflate(1e-7),e->e instanceof PhysicsPartEntity p?p.canBeCollidedWith()&&p.groupAllows(entity)&&!p.ghostFor(entity):entity==null?e.canBeCollidedWith():entity.canCollideWith(e));
        var shapes=new ArrayList<VoxelShape>();
        for(var e:entities)if(e instanceof PhysicsPartEntity part){for(var box:part.collisionSlices())if(box.intersects(bounds))shapes.add(Shapes.create(box));}else shapes.add(Shapes.create(e.getBoundingBox()));
        ci.setReturnValue(shapes);
    }
}
