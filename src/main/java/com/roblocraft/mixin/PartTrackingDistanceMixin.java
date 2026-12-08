package com.roblocraft.mixin;

import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PartsTickPolicy;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class PartTrackingDistanceMixin {
    @WrapOperation(method="updatePlayer",at=@At(value="INVOKE",target="Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private net.minecraft.world.phys.Vec3 roblocraft$surface(net.minecraft.world.phys.Vec3 player,net.minecraft.world.phys.Vec3 center,Operation<net.minecraft.world.phys.Vec3> original){
        if(entity instanceof PhysicsPartEntity part&&com.roblocraft.parts.LargeParts.huge(part)){
            var b=part.getBoundingBox();
            return player.subtract(Math.clamp(player.x,b.minX,b.maxX),Math.clamp(player.y,b.minY,b.maxY),Math.clamp(player.z,b.minZ,b.maxZ));
        }
        return original.call(player,center);
    }
    @WrapOperation(method="updatePlayer",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ChunkMap;isChunkTracked(Lnet/minecraft/server/level/ServerPlayer;II)Z"))
    private boolean roblocraft$surfaceChunk(net.minecraft.server.level.ChunkMap map,ServerPlayer player,int x,int z,Operation<Boolean> original){
        if(entity instanceof PhysicsPartEntity part&&com.roblocraft.parts.LargeParts.huge(part)){
            var b=part.getBoundingBox();
            x=net.minecraft.util.Mth.floor(Math.clamp(player.getX(),b.minX,b.maxX))>>4;
            z=net.minecraft.util.Mth.floor(Math.clamp(player.getZ(),b.minZ,b.maxZ))>>4;
        }
        return original.call(map,player,x,z);
    }
    @WrapOperation(method="getEffectiveRange",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;getIndirectPassengers()Ljava/lang/Iterable;"))
    private Iterable<Entity> roblocraft$passengers(Entity entity,Operation<Iterable<Entity>> original){
        if(PartsTickPolicy.DISTANCE&&entity instanceof PhysicsPartEntity&&entity.getPassengers().isEmpty())return java.util.Collections.emptyList();
        return original.call(entity);
    }
    @Shadow @Final Entity entity;
    @Shadow @Final Set<ServerPlayerConnection> seenBy;
    @Unique private ServerPlayer roblocraft$player;
    @Unique private Object roblocraft$level;
    @Unique private double roblocraft$px,roblocraft$py,roblocraft$pz,roblocraft$ex,roblocraft$ey,roblocraft$ez;
    @Unique private int roblocraft$view,roblocraft$range;
    @Unique private Object roblocraft$trackingView;
    @Unique private int roblocraft$serverView;
    @Inject(method="updatePlayer",at=@At("HEAD"),cancellable=true)
    private void roblocraft$distance(ServerPlayer player,CallbackInfo ci){
        if(!PartsTickPolicy.DISTANCE||!(entity instanceof PhysicsPartEntity part)||com.roblocraft.parts.LargeParts.huge(part)||!(part.anchored||part.body!=null&&part.body.sleeping)||!entity.getPassengers().isEmpty())return;
        int view=player.requestedViewDistance(),range=player.server.getScaledTrackingDistance(160),serverView=player.server.getPlayerList().getViewDistance();var trackingView=player.getChunkTrackingView();
        if(roblocraft$player==player&&roblocraft$level==player.level()&&roblocraft$px==player.getX()&&roblocraft$py==player.getY()&&roblocraft$pz==player.getZ()&&roblocraft$ex==entity.getX()&&roblocraft$ey==entity.getY()&&roblocraft$ez==entity.getZ()&&roblocraft$view==view&&roblocraft$range==range&&roblocraft$serverView==serverView&&roblocraft$trackingView==trackingView&&seenBy.contains(player.connection)){ci.cancel();return;}
        roblocraft$player=player;roblocraft$level=player.level();roblocraft$px=player.getX();roblocraft$py=player.getY();roblocraft$pz=player.getZ();roblocraft$ex=entity.getX();roblocraft$ey=entity.getY();roblocraft$ez=entity.getZ();roblocraft$view=view;roblocraft$range=range;
        roblocraft$serverView=serverView;roblocraft$trackingView=trackingView;
    }
}
