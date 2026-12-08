package com.roblocraft.mixin;

import com.roblocraft.parts.LargeParts;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Level.class)
public abstract class LargePartQueryMixin {
    @Inject(method="getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",at=@At("RETURN"))
    private void roblocraft$large(Entity except,AABB bounds,Predicate<? super Entity> filter,CallbackInfoReturnable<List<Entity>> ci){
        var out=ci.getReturnValue();
        for(var part:LargeParts.in((Level)(Object)this,bounds))if(part!=except&&!part.isRemoved()&&part.getBoundingBox().intersects(bounds)&&filter.test(part)&&!out.contains(part))out.add(part);
    }
    @Inject(method="getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V",at=@At("RETURN"))
    private <T extends Entity> void roblocraft$typed(EntityTypeTest<Entity,T> type,AABB bounds,Predicate<? super T> filter,List<? super T> out,int limit,CallbackInfo ci){
        for(var part:LargeParts.in((Level)(Object)this,bounds)){
            if(out.size()>=limit)return;
            if(part.isRemoved()||!part.getBoundingBox().intersects(bounds))continue;
            T match=type.tryCast(part);
            if(match!=null&&filter.test(match)&&!out.contains(match))out.add(match);
        }
    }
}
