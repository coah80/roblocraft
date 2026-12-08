package com.roblocraft.gear;

import com.roblocraft.RobloxServer;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public class GearProjectile extends Entity {
    private static final EntityDataAccessor<Integer> KIND=SynchedEntityData.defineId(GearProjectile.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOR=SynchedEntityData.defineId(GearProjectile.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HIDDEN=SynchedEntityData.defineId(GearProjectile.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DOOMSPIRE=SynchedEntityData.defineId(GearProjectile.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Quaternionf> ROLL=SynchedEntityData.defineId(GearProjectile.class,EntityDataSerializers.QUATERNION);
    public Quaternionf roll(){return new Quaternionf(entityData.get(ROLL));}
    public Vec3 velocity=Vec3.ZERO;
    private Vec3 rocketTarget=Vec3.ZERO;
    private UUID owner;
    public int age,bounces,paintTouches;
    public double damage=8;
    private double flashAt=.4,flashInterval=.4;
    private int flashes;
    private boolean hitEnabled=true;
    private boolean superballFirstLivingTouchPending;
    private int lastTouch;
    private int paintExpires=Integer.MAX_VALUE;
    private final Set<Integer> inside=new HashSet<>();
    private final Set<Integer> touching=new HashSet<>();
    private final Map<Integer,Vec3> pushPositions=new HashMap<>();
    public GearProjectile(EntityType<? extends GearProjectile> type,Level level){super(type,level);noPhysics=true;}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){b.define(ROLL,new Quaternionf());b.define(KIND,GearKind.ROCKET_LAUNCHER.ordinal());b.define(COLOR,0x0d69ac);b.define(HIDDEN,false);b.define(DOOMSPIRE,false);}
    public boolean doomspire(){return entityData.get(DOOMSPIRE);}
    @Override public boolean isPickable(){return doomspire()&&!isRemoved()&&!hidden();}
    @Override public boolean canBeCollidedWith(){return isPickable()&&kind()==GearKind.TIMEBOMB;}
    @Override public boolean canCollideWith(Entity other){return canBeCollidedWith()&&!other.isPassengerOfSameVehicle(this);}
    public GearKind kind(){return GearKind.values()[entityData.get(KIND)];}
    public int color(){return entityData.get(COLOR);}
    public boolean hidden(){return entityData.get(HIDDEN);}
    public void configure(GearKind kind,ServerPlayer owner,Vec3 velocity,int color){
        this.owner=owner.getUUID();this.velocity=velocity;entityData.set(KIND,kind.ordinal());entityData.set(COLOR,color);
        entityData.set(DOOMSPIRE,com.roblocraft.DoomspireRule.enabled(owner.serverLevel())&&(kind==GearKind.ROCKET_LAUNCHER||kind==GearKind.SLINGSHOT||kind==GearKind.SUPERBALL||kind==GearKind.TIMEBOMB));
        if(kind==GearKind.ROCKET_LAUNCHER&&doomspire()){rocketTarget=velocity;this.velocity=Vec3.ZERO;}
        superballFirstLivingTouchPending=kind==GearKind.SUPERBALL&&!doomspire()&&!RobloxServer.enabled(owner);
        damage=kind==GearKind.SUPERBALL?(doomspire()?55:25):kind==GearKind.PAINTBALL_GUN?2:8;updateBounds();
        for(Entity e:level().getEntities(this,getBoundingBox().inflate(radius()),GearRules::collision))if(e.getBoundingBox().inflate(radius()).contains(position()))inside.add(e.getId());
    }
    public ServerPlayer owner(){return level() instanceof ServerLevel s&&owner!=null?s.getServer().getPlayerList().getPlayer(owner):null;}
    public double radius(){return kind()==GearKind.SUPERBALL||kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB?.36:.18;}
    public int lifetime(){return switch(kind()){case ROCKET_LAUNCHER->200;case SLINGSHOT->40;case SUPERBALL->doomspire()?40:100;case PAINTBALL_GUN->160;case FUSE_BOMB->100000;default->(int)Math.ceil(GearMath.fuse()*20);};}
    private Vec3 extents(){
        Vec3 heading=velocity.lengthSqr()<1e-8?rocketTarget:velocity;
        if(kind()!=GearKind.ROCKET_LAUNCHER||heading.lengthSqr()<1e-8)return new Vec3(radius(),radius(),radius());
        Quaternionf q=new Quaternionf().rotationTo(new Vector3f(0,0,-1),heading.normalize().toVector3f());
        Vector3f x=q.transform(new Vector3f(.18f,0,0)),y=q.transform(new Vector3f(0,.18f,0)),z=q.transform(new Vector3f(0,0,.72f));
        return new Vec3(Math.abs(x.x)+Math.abs(y.x)+Math.abs(z.x),Math.abs(x.y)+Math.abs(y.y)+Math.abs(z.y),Math.abs(x.z)+Math.abs(y.z)+Math.abs(z.z));
    }
    private AABB expand(AABB box){Vec3 e=extents();return box.inflate(e.x,e.y,e.z);}
    private void updateBounds(){Vec3 e=extents();setBoundingBox(new AABB(getX()-e.x,getY()-e.y,getZ()-e.z,getX()+e.x,getY()+e.y,getZ()+e.z));}
    public void applyImpulse(Vec3 delta){if(kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB){velocity=velocity.add(delta);setDeltaMovement(velocity.scale(.05));hurtMarked=true;}}

    @Override public void tick(){
        super.tick();updateBounds();
        if(level().isClientSide)return;
        var level=(ServerLevel)level();age++;
        if(!level.hasChunkAt(BlockPos.containing(position()))||!level.isPositionEntityTicking(BlockPos.containing(position()))){discard();return;}
        if(kind()==GearKind.FUSE_BOMB&&entityData.get(HIDDEN)){if(age>=102)discard();return;}
        if(kind()==GearKind.FUSE_BOMB&&age<=91&&(age-1)%10==0)entityData.set(COLOR,fuseColor((age-1)/10));
        if(kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB){
            Set<Integer> nearby=new HashSet<>();
            for(LivingEntity e:level.getEntitiesOfClass(LivingEntity.class,getBoundingBox().inflate(1))){
                nearby.add(e.getId());Vec3 previous=pushPositions.put(e.getId(),e.position()),movement=e.getDeltaMovement();
                if(e instanceof net.minecraft.world.entity.player.Player&&previous!=null)movement=e.position().subtract(previous);
                if(e.isAlive()&&GearRules.collision(e)&&e.getBoundingBox().intersects(getBoundingBox().inflate(.1))&&movement.horizontalDistanceSqr()>(doomspire()?.0025:.0004)&&(!doomspire()||e.onGround()&&e.getY()<getY()+radius()*.5)){
                    if(movement.horizontalDistance()>1)movement=new Vec3(movement.x,0,movement.z).normalize();
                    applyImpulse(movement.multiply(20,0,20));
                }
            }
            pushPositions.keySet().retainAll(nearby);
        }
        if(kind()==GearKind.TIMEBOMB){
            while(age*.05>=flashAt&&flashInterval>.1){
                flashes++;entityData.set(COLOR,doomspire()?(flashes%2==1?0xff0000:0x111111):(flashes%2==1?0x1b2a35:0xc4281c));
                GearServer.sound(level,position(),"clickfast",.5f,1);flashInterval*=.9;flashAt+=flashInterval;
            }
        }
        if(age>=Math.min(lifetime(),paintExpires)){
            if(kind()==GearKind.TIMEBOMB){GearServer.sound(level,position(),"rocket_shot",1,1);RobloxExplosion.explode(level,position(),12,1000000,owner(),false);}
            discard();return;
        }
        Set<Integer> nextTouch=new HashSet<>();
        for(int step=0;step<4&&!isRemoved();step++){
            double h=.0125;
            double gravity=kind()==GearKind.ROCKET_LAUNCHER?(doomspire()?1:0):kind()==GearKind.PAINTBALL_GUN?.12:1;
            if(kind()!=GearKind.ROCKET_LAUNCHER)velocity=GearFluids.sphere(level,position(),radius(),Material.Plastic.density,velocity,h);
            Vec3 movement=velocity.scale(h).add(0,-.5*com.roblocraft.luau.mc.WorldGravity.get(level())*GearMath.STUD*gravity*h*h,0);
            velocity=velocity.add(0,-com.roblocraft.luau.mc.WorldGravity.get(level())*GearMath.STUD*gravity*h,0);
            if(kind()==GearKind.ROCKET_LAUNCHER&&doomspire()){
                double mass=4*Material.Plastic.density,response=1-Math.exp(-12500/mass*h),limit=5000/mass*GearMath.STUD*h;
                Vec3 error=rocketTarget.subtract(velocity).scale(response);
                velocity=velocity.add(Math.clamp(error.x,-limit,limit),Math.clamp(error.y,-limit,limit),Math.clamp(error.z,-limit,limit));
                movement=velocity.scale(h);
            }
            Vec3 start=position(),end=start.add(movement);
            if(!level.hasChunkAt(BlockPos.containing(end))||!level.isPositionEntityTicking(BlockPos.containing(end))){discard();return;}
            HitResult nearest=null;double distance=Double.POSITIVE_INFINITY;
            AABB sweep=getBoundingBox().expandTowards(movement).inflate(.001);
            BlockPos lo=BlockPos.containing(sweep.minX,sweep.minY,sweep.minZ),hi=BlockPos.containing(sweep.maxX,sweep.maxY,sweep.maxZ);
            for(BlockPos p:BlockPos.betweenClosed(lo,hi)){
                if(!level.hasChunkAt(p)){discard();return;}
                var state=level.getBlockState(p);
                for(AABB box:state.getCollisionShape(level,p).toAabbs()){
                    AABB expanded=expand(box.move(p));
                    var hit=expanded.clip(start,end);
                    if(expanded.contains(start)) {
                        Direction face=normal(expanded,start);
                        Vec3 point=switch(face){
                            case WEST->new Vec3(expanded.minX,start.y,start.z);case EAST->new Vec3(expanded.maxX,start.y,start.z);
                            case DOWN->new Vec3(start.x,expanded.minY,start.z);case UP->new Vec3(start.x,expanded.maxY,start.z);
                            case NORTH->new Vec3(start.x,start.y,expanded.minZ);case SOUTH->new Vec3(start.x,start.y,expanded.maxZ);
                        };
                        if(velocity.dot(Vec3.atLowerCornerOf(face.getNormal()))<0)hit=Optional.of(point);
                        else continue;
                    }
                    if(hit.isEmpty()||start.distanceToSqr(hit.get())>=distance)continue;
                    Vec3 point=hit.get();Direction normal=normal(expanded,point);
                    nearest=new BlockHitResult(point,normal,p.immutable(),false);distance=start.distanceToSqr(point);
                }
            }
            for(Entity e:level.getEntities(this,sweep.inflate(16),e->e.getBoundingBox().intersects(sweep)&&(e!=owner()||kind()!=GearKind.ROCKET_LAUNCHER&&!(doomspire()&&kind()==GearKind.TIMEBOMB&&age<=5))&&GearRules.collision(e))){
                AABB expanded=expand(e.getBoundingBox());
                if(expanded.contains(start)){inside.add(e.getId());continue;}
                if(inside.remove(e.getId())&&!expanded.contains(end))continue;
                var hit=expanded.clip(start,end);
                Vec3 point=hit.orElse(null);
                if(point==null||start.distanceToSqr(point)>=distance)continue;
                nearest=new EntityHitResult(e,point);distance=start.distanceToSqr(point);
            }
            if(nearest==null){setPos(end);updateBounds();continue;}
            setPos(nearest.getLocation());updateBounds();
            if(nearest instanceof EntityHitResult entityHit){
                Entity e=entityHit.getEntity();boolean entering=!touching.contains(e.getId())&&!nextTouch.contains(e.getId());nextTouch.add(e.getId());
                if(entering&&hitEnabled)touch(level,nearest);
                if(!isRemoved()){
                    Vec3 incoming=velocity;
                    Direction face=normal(e.getBoundingBox().inflate(radius()),nearest.getLocation());
                    Vec3 n=Vec3.atLowerCornerOf(face.getNormal());
                    double dot=velocity.dot(n),elasticity=kind()==GearKind.SUPERBALL?GearRules.elasticity(e instanceof PhysicsPartEntity p?p.material:Material.Plastic):kind()==GearKind.PAINTBALL_GUN?0:.5;
                    if(dot<0){velocity=velocity.subtract(n.scale((1+elasticity)*dot));bounces++;}
                    double mass=4*Math.PI/3*Math.pow(radius()/.36,3)*Material.Plastic.density;
                    if(!GearRules.humanoid(e)||doomspire())GearRules.push(e,incoming.subtract(velocity).scale(mass),position());
                    setPos(position().add(n.scale(.002)));updateBounds();
                }

            }else{
                if(hitEnabled)touch(level,nearest);
                if(!isRemoved()){
                    Vec3 n=Vec3.atLowerCornerOf(((BlockHitResult)nearest).getDirection().getNormal());
                    double elasticity=kind()==GearKind.SUPERBALL?GearRules.elasticity(PhysicsParts.material(level.getBlockState(((BlockHitResult)nearest).getBlockPos()))):kind()==GearKind.PAINTBALL_GUN?0:.5;
                    double dot=velocity.dot(n);
                    if(dot<0){velocity=velocity.subtract(n.scale((1+elasticity)*dot));bounces++;}
                    setPos(position().add(n.scale(.002)));updateBounds();
                    if((kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB)&&n.y>.5&&Math.abs(velocity.y)<1){velocity=velocity.multiply(Math.exp(-.3*h),0,Math.exp(-.3*h));}
                }
            }
        }
        if((kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB)&&velocity.horizontalDistance()>.001){
            Vec3 axis=new Vec3(velocity.z,0,-velocity.x).normalize();
            entityData.set(ROLL,new Quaternionf().rotationAxis((float)(velocity.horizontalDistance()*.05/radius()),axis.toVector3f()).mul(roll()).normalize());
        }
        if(kind()==GearKind.FUSE_BOMB&&!entityData.get(HIDDEN)&&age>=100){
            GearServer.sound(level,position(),"rocket_shot",1,1);RobloxExplosion.explode(level,position(),12,1000000,owner(),false);
            entityData.set(HIDDEN,true);velocity=Vec3.ZERO;
        }
        touching.clear();touching.addAll(nextTouch);
        setDeltaMovement(velocity.scale(.05));hurtMarked=true;
    }
    private static Direction normal(AABB box,Vec3 p){
        double[] d={Math.abs(p.x-box.minX),Math.abs(p.x-box.maxX),Math.abs(p.y-box.minY),Math.abs(p.y-box.maxY),Math.abs(p.z-box.minZ),Math.abs(p.z-box.maxZ)};
        int n=0;for(int i=1;i<6;i++)if(d[i]<d[n])n=i;
        return new Direction[]{Direction.WEST,Direction.EAST,Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH}[n];
    }
    private void touch(ServerLevel level,HitResult hit){
        if(kind()==GearKind.TIMEBOMB||kind()==GearKind.FUSE_BOMB)return;
        if(kind()==GearKind.ROCKET_LAUNCHER){
            Vec3 center=position();
            GearServer.sound(level,center,"collide",1,1);RobloxExplosion.explode(level,center,4,500000,owner(),false);discard();return;
        }
        LivingEntity living=hit instanceof EntityHitResult e&&GearRules.humanoid(e.getEntity())?(LivingEntity)e.getEntity():null;
        if(kind()==GearKind.SUPERBALL){
            if(age-lastTouch<=2&&!(superballFirstLivingTouchPending&&living!=null))return;
            if(living!=null)superballFirstLivingTouchPending=false;
            lastTouch=age;GearServer.sound(level,position(),"short_spring_sound",1,1);
        }
        if(living!=null){if((living!=owner()||!doomspire())&&!(doomspire()&&GearServer.doomspireTeammate(owner(),living))){GearServer.damage(living,damage,owner());if(kind()==GearKind.SUPERBALL&&!doomspire())hitEnabled=false;}}
        else if(hit instanceof EntityHitResult eh&&eh.getEntity() instanceof PhysicsPartEntity npcPart&&com.roblocraft.luau.mc.NpcDamage.humanoid(npcPart)!=null){com.roblocraft.luau.mc.NpcDamage.damage(npcPart,damage,owner());if(kind()==GearKind.SUPERBALL&&!doomspire())hitEnabled=false;if(kind()==GearKind.PAINTBALL_GUN)paintExpires=Math.min(paintExpires,age+40);}
        else if(kind()==GearKind.SLINGSHOT||kind()==GearKind.SUPERBALL){
            damage/=2;
            if(kind()==GearKind.SLINGSHOT&&(doomspire()?damage<=1:damage<1))discard();
            if(kind()==GearKind.SUPERBALL&&(doomspire()?damage<=2:damage<2)){if(doomspire())discard();else hitEnabled=false;}
        }
        if(kind()==GearKind.PAINTBALL_GUN){paint(level,hit);if(living!=null)paintExpires=Math.min(paintExpires,age+40);else discard();}
    }
    private void paint(ServerLevel level,HitResult hit){
        paintTouches++;
        if(hit instanceof EntityHitResult entity){
            if(entity.getEntity() instanceof PhysicsPartEntity part&&part.body.mass<240)part.setColor(color());
            if(GearRules.humanoid(entity.getEntity()))((GearEffects)entity.getEntity()).roblocraft$tint(color());
            if(!GearRules.humanoid(entity.getEntity()))GearRules.push(entity.getEntity(),velocity.scale(4*Math.PI/3*Math.pow(radius()/.36,3)*Material.Plastic.density),position());
        }
        if(hit instanceof BlockHitResult block&&level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)){
            var state=level.getBlockState(block.getBlockPos());
            if(GearRules.paintEligible(state,level,block.getBlockPos())&&owner()!=null&&owner().serverLevel()==level&&GearRules.allowed(owner(),block.getBlockPos()))
                level.setBlockAndUpdate(block.getBlockPos(),GearServer.concrete(color()).defaultBlockState());
        }
        for(int i=0;i<3;i++){
            Vec3 offset=new Vec3(level.random.nextInt(3)-1,level.random.nextInt(2),level.random.nextInt(3)-1);
            Vec3 point=position().add(offset.scale(GearMath.STUD));
            var toward=offset.scale(GearMath.STUD).subtract(point);
            Quaternionf q=toward.lengthSqr()<1e-8?new Quaternionf():new Quaternionf().rotationTo(new Vector3f(0,0,-1),toward.normalize().toVector3f());
            var part=PhysicsParts.spawnBox(level,point,new Vector3f(.36f,.144f,.36f),q,offset.scale(15*GearMath.STUD),Vec3.ZERO,Material.Plastic,color(),2400,false);
            if(part!=null)part.addTag("roblocraft_splat");
        }
    }
    private static int fuseColor(int step){return (144<<16)|(Math.round((1f-step/10f)*25)<<8);}
    @Override protected void addAdditionalSaveData(CompoundTag t){t.putString("KindId",kind().id);t.putInt("Color",color());if(owner!=null)t.putUUID("Owner",owner);t.putInt("Age",age);t.putDouble("Damage",damage);t.putDouble("VX",velocity.x);t.putDouble("VY",velocity.y);t.putDouble("VZ",velocity.z);t.putInt("Bounces",bounces);t.putInt("LastTouch",lastTouch);t.putInt("PaintExpires",paintExpires);t.putBoolean("HitEnabled",hitEnabled);t.putBoolean("SuperballFirstLivingTouchPending",superballFirstLivingTouchPending);t.putDouble("FlashAt",flashAt);t.putDouble("FlashInterval",flashInterval);t.putInt("Flashes",flashes);t.putBoolean("Hidden",entityData.get(HIDDEN));t.putBoolean("Doomspire",doomspire());t.putDouble("TargetVX",rocketTarget.x);t.putDouble("TargetVY",rocketTarget.y);t.putDouble("TargetVZ",rocketTarget.z);}
    private static GearKind savedKind(CompoundTag tag){
        if(tag.contains("KindId",8)){
            String id=tag.getString("KindId");
            for(var kind:GearKind.values())if(kind.id.equals(id))return kind;
            return GearKind.ROCKET_LAUNCHER;
        }
        int index=tag.getInt("Kind");
        if(index==13)return GearKind.ROCKET_LAUNCHER;
        if(index>13)index--;
        return index>=0&&index<GearKind.values().length?GearKind.values()[index]:GearKind.ROCKET_LAUNCHER;
    }
    @Override protected void readAdditionalSaveData(CompoundTag t){entityData.set(KIND,savedKind(t).ordinal());entityData.set(COLOR,t.getInt("Color"));if(t.hasUUID("Owner"))owner=t.getUUID("Owner");age=t.getInt("Age");damage=t.getDouble("Damage");velocity=new Vec3(t.getDouble("VX"),t.getDouble("VY"),t.getDouble("VZ"));bounces=t.getInt("Bounces");lastTouch=t.getInt("LastTouch");paintExpires=t.contains("PaintExpires")?t.getInt("PaintExpires"):Integer.MAX_VALUE;hitEnabled=t.getBoolean("HitEnabled");superballFirstLivingTouchPending=t.getBoolean("SuperballFirstLivingTouchPending");flashAt=t.getDouble("FlashAt");flashInterval=t.getDouble("FlashInterval");flashes=t.getInt("Flashes");entityData.set(HIDDEN,t.getBoolean("Hidden"));entityData.set(DOOMSPIRE,t.getBoolean("Doomspire"));rocketTarget=new Vec3(t.getDouble("TargetVX"),t.getDouble("TargetVY"),t.getDouble("TargetVZ"));}
}
