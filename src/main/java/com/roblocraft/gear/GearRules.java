package com.roblocraft.gear;

import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.physics.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.vehicle.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.*;
import java.lang.Math;

public final class GearRules {
    public static final double MOVE_REACH = 21.6;
    private static final double MOVE_CONTACT_TOLERANCE = .02;
    public static boolean moveInReach(Vec3 eye, Vec3 hit) {
        double distance = eye.distanceToSqr(hit);
        return Double.isFinite(distance) && distance < MOVE_REACH * MOVE_REACH;
    }
    public static boolean moveJoined(boolean above, boolean below) { return above && below; }
    public static boolean moveJoined(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        return moveJoined(moveSolid(level, pos.above()), moveSolid(level, pos.below()));
    }
    private static boolean moveSolid(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).isCollisionShapeFullBlock(level, pos);
    }
    public static boolean moveTouches(AABB target, AABB support, boolean above) {
        return Math.min(target.maxX, support.maxX) - Math.max(target.minX, support.minX) > 1e-6
                && Math.min(target.maxZ, support.maxZ) - Math.max(target.minZ, support.minZ) > 1e-6
                && Math.abs(above ? support.minY - target.maxY : support.maxY - target.minY) <= MOVE_CONTACT_TOLERANCE;
    }
    public static boolean movePartTouches(AABB target, AABB support, boolean sleeping, boolean above) {
        return sleeping && moveTouches(target, support, above);
    }
    public static boolean moveJoined(PhysicsPartEntity target) {
        var level = target.level();
        AABB bounds = target.getBoundingBox();
        boolean above = false, below = false;
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(bounds.minX, bounds.minY - 1 - MOVE_CONTACT_TOLERANCE, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY + MOVE_CONTACT_TOLERANCE, bounds.maxZ))) {
            if (!level.hasChunkAt(pos) || !moveSolid(level, pos)) continue;
            AABB support = new AABB(pos);
            above |= moveTouches(bounds, support, true);
            below |= moveTouches(bounds, support, false);
            if (moveJoined(above, below)) return true;
        }
        for (var support : level.getEntitiesOfClass(PhysicsPartEntity.class, bounds.inflate(MOVE_CONTACT_TOLERANCE))) {
            if (support == target || support.isRemoved()) continue;
            boolean sleeping = support.body == null ? support.sleeping() : support.body.sleeping;
            above |= movePartTouches(bounds, support.getBoundingBox(), sleeping, true);
            below |= movePartTouches(bounds, support.getBoundingBox(), sleeping, false);
            if (moveJoined(above, below)) return true;
        }
        return false;
    }
    public static boolean convertible(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        return !state.hasBlockEntity() && !dependent(state) && !state.isAir() && state.getFluidState().isEmpty()
                && state.getDestroySpeed(level,pos) >= 0 && state.getDestroySpeed(level,pos) < 50 && !state.getCollisionShape(level,pos).isEmpty();
    }
    public static boolean permission(boolean mayInteract, boolean restricted, boolean spawnProtected, boolean op) {
        return mayInteract && !restricted && (!spawnProtected || op);
    }
    /** Loose parts Grab and Clone leave behind never expire, so they get their own quota and the 600-part cap always keeps room for debris. */
    public static final int MAX_LOOSE = 256;
    public static boolean looseRoom(ServerLevel level) {
        return com.roblocraft.parts.PhysicsParts.manager(level).parts().stream().filter(p -> !p.f3x() && p.lifetime < 0 && p.avatarPart() < 0).count() < MAX_LOOSE;
    }
    /** The same gate vanilla breaking goes through: container locks, then the block-break hook claim and protection mods listen on. */
    public static boolean mayBreak(ServerPlayer player, BlockPos pos, BlockState state, net.minecraft.world.level.block.entity.BlockEntity entity) {
        if (entity instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity container && !container.canOpen(player)) return false;
        return net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(player.serverLevel(), player, pos, state, entity);
    }
    public static boolean allowed(ServerPlayer player, BlockPos pos) {
        if (player == null || !player.serverLevel().hasChunkAt(pos)) return false;
        var level = player.serverLevel();
        return permission(level.mayInteract(player, pos), player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer()),
                player.server.isUnderSpawnProtection(level, pos, player), player.server.getPlayerList().isOp(player.getGameProfile()));
    }
    public static boolean paintEligible(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        float hardness = state.getDestroySpeed(level, pos);
        return state.isCollisionShapeFullBlock(level, pos) && !state.hasBlockEntity() && hardness >= 0 && hardness < 50;
    }
    public static boolean collision(Entity e) {
        return collision(e.isRemoved(), e.isSpectator(), e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof Marker
                || e instanceof Display || e instanceof Interaction || e instanceof AreaEffectCloud || e instanceof LeashFenceKnotEntity,
                e instanceof LivingEntity, e instanceof PhysicsPartEntity, e instanceof Boat || e instanceof AbstractMinecart, e.isPickable());
    }
    public static boolean collision(boolean removed, boolean spectator, boolean ignored, boolean living, boolean part, boolean vehicle, boolean pickable) {
        return !removed && !spectator && !ignored && (living || part || vehicle || pickable);
    }
    public static boolean humanoid(Entity e) { return e instanceof LivingEntity && !(e instanceof ArmorStand); }
    public static boolean dependent(BlockState state) {
        Block b = state.getBlock();
        return b instanceof DoorBlock || b instanceof BedBlock || b instanceof BushBlock || b instanceof PistonHeadBlock
                || b instanceof MovingPistonBlock || b instanceof BaseRailBlock || b instanceof BaseTorchBlock
                || b instanceof BasePressurePlateBlock || b instanceof DiodeBlock || b instanceof AmethystClusterBlock
                || b instanceof BambooStalkBlock || b instanceof BambooSaplingBlock || b instanceof BaseCoralPlantTypeBlock
                || b instanceof BigDripleafBlock || b instanceof BigDripleafStemBlock || b instanceof CakeBlock
                || b instanceof CandleBlock || b instanceof CandleCakeBlock || b instanceof ChorusFlowerBlock
                || b instanceof ChorusPlantBlock || b instanceof CocoaBlock || b instanceof FireBlock || b instanceof FrogspawnBlock
                || b instanceof GrowingPlantBlock || b instanceof HangingRootsBlock || b instanceof LanternBlock
                || b instanceof PointedDripstoneBlock || b instanceof SeaPickleBlock || b instanceof SporeBlossomBlock
                || b instanceof FarmBlock || b instanceof DirtPathBlock
                || b instanceof FaceAttachedHorizontalDirectionalBlock || b instanceof RedStoneWireBlock || b instanceof TripWireBlock
                || b instanceof TripWireHookBlock || b instanceof SnowLayerBlock || b instanceof VineBlock
                || b instanceof CarpetBlock || b instanceof SugarCaneBlock || b instanceof CactusBlock
                || b instanceof LadderBlock || b instanceof MultifaceBlock || b instanceof ScaffoldingBlock
                || b instanceof PistonBaseBlock && state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED);
    }
    public static boolean drops(boolean converted, boolean creative, boolean correctTool) { return converted && !creative && correctTool; }
    public static boolean radiusAllowed(double radius, double blastRadius) { return radius < 2 * blastRadius; }
    public static double radius(AABB box) { return .5 * Math.sqrt(box.getXsize()*box.getXsize()+box.getYsize()*box.getYsize()+box.getZsize()*box.getZsize()); }
    public static double elasticity(Material surface) { return Material.Plastic.elasticityWith(surface, 1); }
    public static BlockState placementState(BlockState state,Quaterniond rotation){
        if(state==null)return null;
        for(var property:state.getProperties()){
            if(property instanceof net.minecraft.world.level.block.state.properties.DirectionProperty direction){
                var old=state.getValue(direction);Vector3d axis=rotation.transform(new Vector3d(old.getStepX(),old.getStepY(),old.getStepZ()));
                var next=net.minecraft.core.Direction.getNearest(axis.x,axis.y,axis.z);if(!direction.getPossibleValues().contains(next))return null;state=state.setValue(direction,next);
            }else if(property==net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS){
                var old=state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS);
                var axis=rotation.transform(new Vector3d(old==net.minecraft.core.Direction.Axis.X?1:0,old==net.minecraft.core.Direction.Axis.Y?1:0,old==net.minecraft.core.Direction.Axis.Z?1:0));
                state=state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,net.minecraft.core.Direction.getNearest(axis.x,axis.y,axis.z).getAxis());
            }
        }
        return state;
    }

    public static boolean axisAligned(Quaterniond q) {
        for (Vector3d axis : new Vector3d[]{new Vector3d(1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,1)}) {
            q.transform(axis);
            if (Math.max(Math.abs(axis.x),Math.max(Math.abs(axis.y),Math.abs(axis.z))) < .99999) return false;
        }
        return true;
    }
    public static boolean replace(boolean block, boolean aligned, boolean snapped, boolean replaceable, boolean converted, boolean creative, boolean matchingItem) {
        return block && aligned && snapped && replaceable && (converted || creative || matchingItem);
    }
    public static final class RateLimiter {
        private long last = Long.MIN_VALUE;
        public boolean accept(long tick, int interval) {
            if (last != Long.MIN_VALUE && tick - last < interval) return false;
            last = tick;
            return true;
        }
    }
    public static void push(Entity target, Vec3 momentum, Vec3 point) {
        if (target instanceof GearProjectile projectile) {
            if(!projectile.doomspire()){target.setDeltaMovement(target.getDeltaMovement().add(momentum.scale(.002)));target.hurtMarked=true;return;}
            double mass=4*Math.PI/3*Math.pow(projectile.radius()/GearMath.STUD,3)*Material.Plastic.density;
            projectile.applyImpulse(momentum.scale(1/Math.max(mass,.001)));
            return;
        }
        if (humanoid(target)) {
            if(target instanceof ServerPlayer player&&com.roblocraft.RobloxServer.enabled(player)&&player.connection!=null&&net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player,GearImpulsePayload.TYPE)){
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,new GearImpulsePayload(momentum.scale(1/com.roblocraft.physics.HumanoidBody.MASS_TOTAL),false));
            }else{var box=target.getBoundingBox();double mass=target instanceof net.minecraft.world.entity.player.Player?com.roblocraft.physics.HumanoidBody.MASS_TOTAL:box.getXsize()*box.getYsize()*box.getZsize()/Math.pow(GearMath.STUD,3)*Material.Plastic.density;target.setDeltaMovement(target.getDeltaMovement().add(momentum.scale(.05/Math.max(mass,.001))));target.hurtMarked=true;if(target instanceof net.minecraft.world.entity.player.Player player&&momentum.lengthSqr()>1e-8)DoomspireMotion.launch(player);}
            return;
        }
        if (target instanceof PhysicsPartEntity part) com.roblocraft.parts.PhysicsParts.applyImpulse(part,momentum,point);
        else { target.setDeltaMovement(target.getDeltaMovement().add(momentum.scale(.002))); target.hurtMarked = true; }
    }
}
