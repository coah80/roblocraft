package com.roblocraft.gear;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public final class GrappleHookEntity extends Entity {
    public static final EntityType<GrappleHookEntity> TYPE = Registry();
    public static final int FLY = 0, STUCK = 1, PULL = 2;
    public static final double SPEED = 70, MAX_STUDS = 200, DT = .05;
    private static final double STUD = GearMath.STUD, GRAVITY = GearMath.GRAVITY * .02 * STUD;
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(GrappleHookEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(GrappleHookEntity.class, EntityDataSerializers.INT);
    private UUID ownerId, instance;
    public Vec3 velocity = Vec3.ZERO;
    private int stuckAt, age, stuckEntity = -1;
    private Vec3 stuckOffset = Vec3.ZERO;
    private static EntityType<GrappleHookEntity> Registry() {
        return net.minecraft.core.Registry.register(BuiltInRegistries.ENTITY_TYPE, GearServer.id("grapple_hook_projectile"),
                net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder.<GrappleHookEntity>create(MobCategory.MISC, GrappleHookEntity::new)
                        .dimensions(net.minecraft.world.entity.EntityDimensions.fixed(.36f, .15f)).trackRangeBlocks(160).trackedUpdateRate(1).build());
    }
    public GrappleHookEntity(EntityType<?> type, Level level) { super(type, level); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(OWNER, -1); b.define(PHASE, FLY); }
    public int ownerEntity() { return entityData.get(OWNER); }
    public int phase() { return entityData.get(PHASE); }
    public Vec3 motion() { return velocity; }
    public void launch(ServerPlayer owner, Vec3 velocity, UUID instance) {
        this.ownerId = owner.getUUID(); this.instance = instance; this.velocity = velocity; entityData.set(OWNER, owner.getId());
        setDeltaMovement(velocity.scale(DT)); hurtMarked = true;
    }
    public ServerPlayer owner() { return level() instanceof ServerLevel s && ownerId != null ? s.getServer().getPlayerList().getPlayer(ownerId) : null; }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        var level = (ServerLevel) level();
        age++;
        ServerPlayer owner = owner();
        if (owner == null || !owner.isAlive()) { discard(); return; }
        if (owner.getEyePosition().distanceTo(position()) > MAX_STUDS * STUD) { com.roblocraft.gear.impl.GrappleHookGear.release(owner, instance, false); return; }
        if (stuckEntity >= 0 && phase() != FLY) {
            Entity anchor = level.getEntity(stuckEntity);
            if (anchor == null || !anchor.isAlive()) { com.roblocraft.gear.impl.GrappleHookGear.release(owner, instance, false); return; }
            setPos(anchor.position().add(stuckOffset));
            if (phase() == PULL) com.roblocraft.gear.impl.GrappleHookGear.pull(owner, position(), instance);
        }
        if (phase() == FLY) fly(level, owner);
        else if (phase() == STUCK && age >= stuckAt + 8) {
            entityData.set(PHASE, PULL);
            velocity = Vec3.ZERO;
            GearServer.sound(level, owner.position(), "grapple_hook_13510737", 1, 1);
            GearServer.sound(level, position(), "grapple_hook_13510737", 1, 1);
            com.roblocraft.gear.impl.GrappleHookGear.pull(owner, position(), instance);
        }
        setDeltaMovement(velocity.scale(DT));
        hurtMarked = true;
    }
    private void fly(ServerLevel level, ServerPlayer owner) {
        velocity = velocity.add(0, -com.roblocraft.luau.mc.WorldGravity.get(level()) * .02 * STUD * DT, 0);
        Vec3 start = position(), end = start.add(velocity.scale(DT));
        var move = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (move.getType() == HitResult.Type.BLOCK) { connect(level, move.getLocation()); return; }
        setPos(end);
        setBoundingBox(AABB.ofSize(position(), .36, .144, .36));
        Vec3 best = null;
        double bestDistance = 2 * STUD;
        for (Direction direction : Direction.values()) {
            Vec3 to = position().add(Vec3.atLowerCornerOf(direction.getNormal()).scale(2 * STUD));
            var hit = level.clip(new ClipContext(position(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            double distance = position().distanceTo(hit.getLocation());
            if (distance < bestDistance) { bestDistance = distance; best = hit.getLocation(); }
        }
        for (Entity e : level.getEntities(this, AABB.ofSize(position(), 4 * STUD, 4 * STUD, 4 * STUD))) {
            if (!(e instanceof LivingEntity living) || !living.isAlive() || !GearRules.humanoid(living)) continue;
            if (ownerId != null && ownerId.equals(e.getUUID())) continue;
            double distance = position().distanceTo(e.position());
            if (distance >= bestDistance) continue;
            bestDistance = distance; best = e.position();
            stuckEntity = e.getId(); stuckOffset = position().subtract(e.position());
        }
        if (best != null) connect(level, best);
    }
    private void connect(ServerLevel level, Vec3 at) {
        setPos(at);
        velocity = Vec3.ZERO;
        entityData.set(PHASE, STUCK);
        stuckAt = age;
        GearServer.sound(level, position(), "grapple_hook_16211030", 1, 1);
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        if (instance != null) tag.putUUID("Instance", instance);
        tag.putInt("Phase", phase()); tag.putInt("Age", age); tag.putInt("StuckAt", stuckAt); tag.putInt("StuckEntity", stuckEntity);
        tag.putDouble("VX", velocity.x); tag.putDouble("VY", velocity.y); tag.putDouble("VZ", velocity.z);
        tag.putDouble("OX", stuckOffset.x); tag.putDouble("OY", stuckOffset.y); tag.putDouble("OZ", stuckOffset.z);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerId = tag.getUUID("Owner");
        if (tag.hasUUID("Instance")) instance = tag.getUUID("Instance");
        entityData.set(PHASE, tag.getInt("Phase")); age = tag.getInt("Age"); stuckAt = tag.getInt("StuckAt"); stuckEntity = tag.getInt("StuckEntity");
        velocity = new Vec3(tag.getDouble("VX"), tag.getDouble("VY"), tag.getDouble("VZ"));
        stuckOffset = new Vec3(tag.getDouble("OX"), tag.getDouble("OY"), tag.getDouble("OZ"));
    }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 160 * 160; }
}
