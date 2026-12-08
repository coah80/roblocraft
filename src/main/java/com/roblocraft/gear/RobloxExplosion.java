package com.roblocraft.gear;

import com.roblocraft.RobloxServer;
import com.roblocraft.parts.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;
import java.util.*;

/** ROBLOX2016 Explosion.cpp: BlastRadius/BlastPressure/DestroyJointRadiusPercent/ExplosionType, run in one step. */
public final class RobloxExplosion {
    private record Blast(ServerLevel level,Vec3 center,double radius,double pressure,double joints,Type type,ServerPlayer owner,long tick){}
    private static final List<Blast> pending=new ArrayList<>();
    public static void tick(ServerLevel level){
        var ready=pending.stream().filter(blast->blast.level==level&&blast.tick<=level.getGameTime()).toList();
        pending.removeAll(ready);
        for(var blast:ready)explode(level,blast.center,blast.radius,blast.pressure,blast.joints,blast.type,blast.owner,false,false,blast.owner,false);
    }
    public static void clear(net.minecraft.server.MinecraftServer server){pending.removeIf(blast->blast.level.getServer()==server);com.roblocraft.DoomspireRule.clear(server);}
    public static void explodeLuau(ServerLevel level,Vec3 center,double radius,double pressure,double joints,boolean craters,boolean visible,double timeScale){
        double r=clamp(radius,0,100)*GearMath.STUD;if(!level.hasChunkAt(BlockPos.containing(center)))return;
        var effect=new ExplosionPayload(center,(float)r,(float)pressure,(float)timeScale,visible);for(var p:PlayerLookup.around(level,center,128))ServerPlayNetworking.send(p,effect);if(visible)GearServer.sound(level,center,"rocket_shot",1,1);
        if (joints > 0) com.roblocraft.luau.mc.NpcDamage.explode(level, center, r * joints);
        var debris=crater(level,center,r,craters?Type.NO_DEBRIS:Type.NO_EFFECT,null,true,null);
        blastParts(level,center,r,pressure,joints,debris);
        if(pressure>0)for(Entity e:level.getEntities(null,cube(center,r)))if(!(e instanceof PhysicsPartEntity))knock(e,center,pressure,false,0);
    }
    /** Explosion.ExplosionType: NoCraters, Craters (2016 default), CratersAndDebris. */
    public enum Type { NO_EFFECT, NO_DEBRIS, WITH_DEBRIS }
    /** Safety cap (blocks/s) on the single-body knockback of vanilla entities; Minecraft cannot take 2016's per-part speeds. */
    private static final double ENTITY_SPEED_CAP=40;
    private static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    private static AABB cube(Vec3 c,double r){return new AABB(c.x-r,c.y-r,c.z-r,c.x+r,c.y+r,c.z+r);}
    /** Roblox gear defaults: radius/pressure per gear, joints fully destroyed, and MC blocks becoming debris (no voxel terrain to carve). */
    public static void explode(ServerLevel level,Vec3 center,double radiusStuds,double pressure,ServerPlayer owner,boolean visualOnly) {
        explode(level,center,radiusStuds,pressure,1,Type.WITH_DEBRIS,owner,visualOnly);
    }
    public static void explode(ServerLevel level,Vec3 center,double radiusStuds,double pressure,double destroyJointRadiusPercent,Type type,ServerPlayer owner,boolean visualOnly) {
        if(!visualOnly&&pressure>0&&radiusStuds>0&&com.roblocraft.DoomspireRule.enabled(level)){
            if(pending.size()>=1024)return;
            com.roblocraft.DoomspireRule.protectBlast(level,owner,center);
            var effect=new ExplosionPayload(center,(float)(clamp(radiusStuds,0,100)*GearMath.STUD),0);
            for(var player:PlayerLookup.around(level,center,128))ServerPlayNetworking.send(player,effect);
            pending.add(new Blast(level,center,radiusStuds,pressure,destroyJointRadiusPercent,type,owner,level.getGameTime()+1));
            return;
        }
        explode(level,center,radiusStuds,pressure,destroyJointRadiusPercent,type,owner,visualOnly,false,owner);
    }
    public static void explodeTnt(ServerLevel level,Vec3 center,double radiusStuds,double pressure,LivingEntity owner){
        explode(level,center,radiusStuds,pressure,1,Type.WITH_DEBRIS,owner instanceof ServerPlayer player?player:null,false,true,owner);
    }
    private static void explode(ServerLevel level,Vec3 center,double radiusStuds,double pressure,double destroyJointRadiusPercent,Type type,ServerPlayer owner,boolean visualOnly,boolean tnt,LivingEntity initiator){
        explode(level,center,radiusStuds,pressure,destroyJointRadiusPercent,type,owner,visualOnly,tnt,initiator,true);
    }
    private static void explode(ServerLevel level,Vec3 center,double radiusStuds,double pressure,double destroyJointRadiusPercent,Type type,ServerPlayer owner,boolean visualOnly,boolean tnt,LivingEntity initiator,boolean visible){
        double r=clamp(radiusStuds,0,100)*GearMath.STUD,joints=clamp(destroyJointRadiusPercent,0,1);
        if(!level.hasChunkAt(BlockPos.containing(center)))return;
        var effect=new ExplosionPayload(center,(float)r,visualOnly?0:(float)pressure,1,visible);
        for(var p:PlayerLookup.around(level,center,128))ServerPlayNetworking.send(p,effect);
        if(visualOnly||pressure<=0||r<=0)return;
        AABB cube=cube(center,r),cut=joints<1?cube(center,r*joints):cube;
        var source=GearServer.source(level,"explosion",owner);
        for(Entity e:level.getEntities(null,cube)) {
            if(e instanceof PhysicsPartEntity||!GearRules.radiusAllowed(GearRules.radius(e.getBoundingBox()),r))continue;
            if(e instanceof Player p&&(p.isCreative()||p.isSpectator()))continue;
            boolean cuts=joints>0&&e.getBoundingBox().intersects(cut);
            if(e instanceof ArmorStand){if(cuts){e.hurt(level.damageSources().explosion(null,null),Float.MAX_VALUE);if(e.isRemoved()&&level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS))e.spawnAtLocation(net.minecraft.world.item.Items.ARMOR_STAND);continue;}}
            else if(e instanceof HangingEntity){if(cuts){e.hurt(level.damageSources().explosion(null,null),Float.MAX_VALUE);continue;}}
            else if(e instanceof EndCrystal){if(cuts){e.hurt(GearServer.source(level,"gear",owner),Float.MAX_VALUE);continue;}}
            else if(e instanceof LivingEntity living&&!GearEffects.protectedByForceField(living)&&cuts&&(tnt||!com.roblocraft.DoomspireRule.protectedFromGear(e))) {
                // Head or Torso touching the cut sphere breaks the Neck: the legs (lower 40% of the body) alone never kill
                AABB body=e.getBoundingBox();
                if(new AABB(body.minX,body.minY+body.getYsize()*.4,body.minZ,body.maxX,body.maxY,body.maxZ).intersects(cut)) {
                    living.invulnerableTime=0;
                    living.hurt(source,Float.MAX_VALUE);
                    if(!living.isAlive())continue;
                }
            }
            knock(e,center,pressure,!tnt&&com.roblocraft.DoomspireRule.enabled(level),r);
        }
        if (joints > 0) com.roblocraft.luau.mc.NpcDamage.explode(level, center, r * joints);
        blastParts(level,center,r,pressure,joints,crater(level,center,r,type,owner,tnt,initiator));
    }
    /** doBlast on a vanilla entity: one body of its bounding box, so a character that survives is shoved like a Roblox part. */
    private static void knock(Entity e,Vec3 center,double pressure,boolean doomspire,double r) {
        AABB box=e.getBoundingBox();
        Vec3 dir=box.getCenter().subtract(center);
        dir=dir.lengthSqr()<1e-8?new Vec3(0,1,0):dir.normalize();
        double studs=e instanceof GearProjectile projectile?projectile.radius()/GearMath.STUD:GearRules.radius(box)/GearMath.STUD;
        double mass=e instanceof GearProjectile?4*Math.PI/3*studs*studs*studs:box.getXsize()*box.getYsize()*box.getZsize()/(GearMath.STUD*GearMath.STUD*GearMath.STUD);
        double speed=Math.min(ENTITY_SPEED_CAP,GearMath.impulse(pressure,studs)*GearMath.STUD/Math.max(mass,1e-3));
        if(e instanceof GearProjectile projectile){projectile.applyImpulse(dir.scale(speed));e.hurtMarked=true;}
        else if(!(e instanceof Player roblox&&RobloxServer.enabled(roblox))){e.setDeltaMovement(e.getDeltaMovement().add(dir.scale(speed/20*(doomspire&&e instanceof Player?DoomspireMotion.blastScale(r):1))));e.hurtMarked=true;if(doomspire&&e instanceof Player player&&speed>0)DoomspireMotion.launch(player);}
    }
    /** Terrain cratering: block centres strictly inside the sphere (EXP:216), as debris parts, plain removal, or untouched per ExplosionType. */
    private static Set<PhysicsPartEntity> crater(ServerLevel level,Vec3 center,double r,Type type,ServerPlayer owner,boolean tntBlast,LivingEntity initiator) {
        var debris=Collections.newSetFromMap(new IdentityHashMap<PhysicsPartEntity,Boolean>());
        if(type==Type.NO_EFFECT||!tntBlast&&(owner==null||owner.serverLevel()!=level||!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)))return debris;
        var tntExplosion=tntBlast?new net.minecraft.world.level.Explosion(level,initiator,center.x,center.y,center.z,4,false,level.getGameRules().getBoolean(GameRules.RULE_TNT_EXPLOSION_DROP_DECAY)?net.minecraft.world.level.Explosion.BlockInteraction.DESTROY_WITH_DECAY:net.minecraft.world.level.Explosion.BlockInteraction.DESTROY):null;
        int n=(int)Math.ceil(r);BlockPos origin=BlockPos.containing(center);
        boolean doomspire=!tntBlast&&com.roblocraft.DoomspireRule.enabled(level);
        var cells=new ArrayList<BlockPos>();
        for(BlockPos pos:BlockPos.betweenClosed(origin.offset(-n,-n,-n),origin.offset(n,n,n)))
            if(level.hasChunkAt(pos)&&(doomspire?new Vec3(Math.clamp(center.x,pos.getX(),pos.getX()+1),Math.clamp(center.y,pos.getY(),pos.getY()+1),Math.clamp(center.z,pos.getZ(),pos.getZ()+1)):Vec3.atCenterOf(pos)).distanceToSqr(center)<r*r)cells.add(pos.immutable());
        cells.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed().thenComparing(Comparator.comparingDouble((BlockPos p)->Vec3.atCenterOf(p).distanceToSqr(center)).reversed()));
        com.roblocraft.parts.PartSpawnBatch.begin(level,cells.size());
        try{for(BlockPos pos:cells){
            if(tntBlast&&owner==null&&com.roblocraft.luau.mc.LuauWorldConfig.spawnProtected(level,pos))continue;
            if(!tntBlast&&!GearRules.allowed(owner,pos))continue;
            var state=level.getBlockState(pos);
            float hardness=state.getDestroySpeed(level,pos);
            if(state.isAir()||!state.getFluidState().isEmpty()||hardness<0&&!state.is(Blocks.MOVING_PISTON)||hardness>=50)continue;
            if(state.getBlock() instanceof net.minecraft.world.level.block.TntBlock) {
                level.removeBlock(pos,false);
                PrimedTnt tnt=state.is(com.roblocraft.tnt.RobloxTnt.BLOCK)?new com.roblocraft.tnt.RobloxTntEntity(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,initiator):new PrimedTnt(level,pos.getX()+.5,pos.getY(),pos.getZ()+.5,initiator);
                tnt.setFuse(10+level.random.nextInt(tntBlast?20:10));level.addFreshEntity(tnt);
            } else if(state.hasBlockEntity()||GearRules.dependent(state)||state.getCollisionShape(level,pos).isEmpty()) {
                if(tntExplosion!=null)state.onExplosionHit(level,pos,tntExplosion,(stack,dropPos)->net.minecraft.world.level.block.Block.popResource(level,dropPos,stack));
                else level.destroyBlock(pos,true,owner);
            } else if(type==Type.NO_DEBRIS) {
                level.removeBlock(pos,false);
            } else {
                PhysicsPartEntity part=PhysicsParts.convertBlockToPart(level,pos,Vec3.ZERO,.96f);
                if(part!=null){if(!tntBlast&&com.roblocraft.DoomspireRule.enabled(level))part.setCharacterCollision(false);part.addTag("roblocraft_crater");if(tntBlast&&level.getGameRules().getBoolean(GameRules.RULE_TNT_EXPLOSION_DROP_DECAY))part.addTag("roblocraft_tnt_decay");debris.add(part);}
            }
        }
        }finally{com.roblocraft.parts.PartSpawnBatch.end(level);}
        return debris;
    }
    private static boolean inForceField(ServerLevel level,PhysicsPartEntity part) {
        var id=part.avatarOwner();
        return id!=null&&level.getPlayerByUUID(id) instanceof Player owner&&GearEffects.protectedByForceField(owner);
    }
    /** doBlast on every part touching the cube (EXP:112-178): joints of parts inside the cut sphere break, then each part gets the impulse. */
    public static void blastParts(ServerLevel level,Vec3 center,double r,double pressure,double destroyJointRadiusPercent) {
        blastParts(level,center,r,pressure,destroyJointRadiusPercent,Set.of());
    }
    /** Debris carved out of the terrain start inside the blast sphere, whose wall is solid ground: they take the same impulse
     *  but lifted off the radial (EXP:158-160) so they leave the pit instead of slamming into it. */
    private static void blastParts(ServerLevel level,Vec3 center,double r,double pressure,double destroyJointRadiusPercent,Set<PhysicsPartEntity> debris) {
        var manager=PhysicsParts.manager(level);
        AABB cube=cube(center,r),cut=destroyJointRadiusPercent<1?cube(center,r*destroyJointRadiusPercent):cube;
        var parts=manager.parts().stream().filter(p->p.body!=null&&p.getBoundingBox().intersects(cube)&&GearRules.radiusAllowed(p.body.radius,r)).toList();
        for(var p:parts){
            if(destroyJointRadiusPercent>0&&p.anchored&&p.getTags().contains("roblocraft_wall")&&p.getBoundingBox().intersects(cut)){p.anchored=false;p.body.anchored=false;p.body.wake();}
            manager.ownership().hold(p,com.roblocraft.netown.NetOwn.SERVER_HOLD_TICKS);
        }
        if(destroyJointRadiusPercent>0)manager.breakJoints(parts.stream().filter(p->p.getBoundingBox().intersects(cut)&&!inForceField(level,p)).toList());
        manager.world.markExplosion(parts.stream().map(p->p.body).toList());
        for(var part:parts){
            var delta=new Vector3d(part.body.position).sub(center.x,center.y,center.z);
            if(debris.contains(part))delta.set(delta.x,delta.length()*.75+.5,delta.z);
            blast(part.body,delta,pressure);
        }
    }
    /** accumulateLinearImpulse(normal*P*r^2/4560, position) and accumulateRotationalImpulse(impulse*0.5*r), anchored bodies ignore both. */
    public static void blast(com.roblocraft.physics.RigidBox body,Vector3d dir,double pressure){
        double radiusStuds=body.radius/GearMath.STUD;
        double j=GearMath.impulse(pressure,radiusStuds)*GearMath.STUD;
        Vector3d unit=new Vector3d(dir);
        if(unit.lengthSquared()<1e-12)unit.set(0,1,0);else unit.normalize();
        body.impulse(unit.x*j,unit.y*j,unit.z*j,body.position.x,body.position.y,body.position.z);
        body.angularImpulse(unit.mul(j*.5*body.radius));
    }
}
