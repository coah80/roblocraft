package com.roblocraft.gear;

import com.roblocraft.fx.EffectProperties;
import com.roblocraft.parts.PhysicsPartEntity;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class SubspaceMineEntity extends Entity {
    public static final EntityType<SubspaceMineEntity> TYPE = Registry();
    public static final int HOT_PINK = 0xff00bf;
    private static final EntityDataAccessor<Float> TRANSPARENCY = SynchedEntityData.defineId(SubspaceMineEntity.class, EntityDataSerializers.FLOAT);
    private static final double STUD = GearMath.STUD, GRAVITY = GearMath.GRAVITY * STUD, DT = .05, RADIUS = STUD;
    private static EntityType<SubspaceMineEntity> Registry() {
        return net.minecraft.core.Registry.register(BuiltInRegistries.ENTITY_TYPE, GearServer.id("subspace_mine"),
                net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder.<SubspaceMineEntity>create(MobCategory.MISC, SubspaceMineEntity::new)
                        .dimensions(net.minecraft.world.entity.EntityDimensions.fixed(.72f, .72f)).trackRangeBlocks(128).trackedUpdateRate(1).build());
    }
    private UUID owner;
    public Vec3 velocity = Vec3.ZERO;
    private int mode, step, still, life;
    private boolean grounded, blasted;
    private final Set<Integer> touching = new HashSet<>();

    public SubspaceMineEntity(EntityType<?> type, Level level) { super(type, level); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(TRANSPARENCY, 0f); }
    public float transparency() { return entityData.get(TRANSPARENCY); }
    public boolean armed() { return mode >= 2 && mode < 4; }
    public int mode() { return mode; }
    public Vec3 motion() { return velocity; }
    public void plant(ServerPlayer owner) { this.owner = owner.getUUID(); setBoundingBox(AABB.ofSize(position(), RADIUS * 2, RADIUS * 2, RADIUS * 2)); }
    private ServerPlayer owner() { return level() instanceof ServerLevel s && owner != null ? s.getServer().getPlayerList().getPlayer(owner) : null; }
    private void fadeTo(float value) { entityData.set(TRANSPARENCY, value); }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        var level = (ServerLevel) level();
        life++;
        if (mode < 4) physics(level);
        switch (mode) {
            case 0 -> calibrate(level);
            case 1 -> armFade();
            case 2 -> armed(level);
            case 3 -> pulse();
            case 4 -> blastFade(level);
            default -> { if (++step >= 80) discard(); }
        }
    }
    private void calibrate(ServerLevel level) {
        if ((life - 1) % 30 == 0) GearServer.sound(level, position(), "subspace_tripmine_11956590", 1f, 1);
        if (life % 10 != 1) return;
        if (velocity.length() / STUD > .05) still = 0;
        if (still > 40) { mode = 1; step = 0; fadeTo(0); return; }
        still += 10;
    }
    private void armFade() {
        step++;
        fadeTo(Math.min(1, step * .1f));
        if (step >= 11) { mode = 2; fadeTo(1); }
    }
    private void armed(ServerLevel level) {
        if (life > 2400) { mode = 3; step = 0; GearServer.sound(level, position(), "subspace_tripmine_11984254", 1f, 1); return; }
        if (life % 10 == 0 && level.random.nextInt(20) == 0) { mode = 3; step = 0; GearServer.sound(level, position(), "subspace_tripmine_11984254", 1f, 1); }
    }
    private void pulse() {
        step++;
        fadeTo(step <= 5 ? .9f - (step - 1) * .1f : .5f + (step - 5) * .1f);
        if (step >= 11) {
            if (life > 2400) discard();
            else { mode = 2; fadeTo(1); }
        }
    }
    private void blastFade(ServerLevel level) {
        step++;
        if (!blasted) {
            fadeTo(Math.max(0, 1 - step * .2f));
            if (step >= 5) {
                blasted = true;
                GearServer.sound(level, position(), "subspace_tripmine_11984351", 1f, 1);
                Vec3 at = position();
                RobloxExplosion.explode(level, at, 16, 1000000, owner(), false);
                paint(level, at);
                step = 0;
            }
        } else {
            fadeTo(Math.min(1, step * .2f));
            if (step >= 5) { mode = 5; step = 0; fadeTo(1); }
        }
    }
    private void paint(ServerLevel level, Vec3 at) {
        double r = 16 * STUD;
        var box = new AABB(at.x - r, at.y - r, at.z - r, at.x + r, at.y + r, at.z + r);
        for (PhysicsPartEntity part : level.getEntitiesOfClass(PhysicsPartEntity.class, box)) {
            if (part.body == null || part.position().distanceTo(at) > r) continue;
            if (part.body.mass * part.material.density >= 300) continue;
            part.setColor(HOT_PINK);
            if (part.blockState() != null) part.setPaintTint(HOT_PINK);
            var effects = part.effects();
            var spark = EffectProperties.defaults("Sparkles");
            spark.putInt("Color", HOT_PINK);
            effects.put("Sparkles", spark);
            part.setEffects(effects);
            com.roblocraft.gear.impl.SubspaceTripmineGear.spark(level, part, level.getGameTime() + 100);
        }
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!living.isAlive() || living.position().distanceTo(at) > r) continue;
            ((GearEffects) living).roblocraft$tint(HOT_PINK);
        }
    }
    private void beginExplode() { if (mode >= 4) return; mode = 4; step = 0; blasted = false; fadeTo(1); }
    private void touch() { if (mode >= 4) return; if (mode < 2) still = 0; else beginExplode(); }
    private void physics(ServerLevel level) {
        velocity = velocity.add(0, -com.roblocraft.luau.mc.WorldGravity.get(level()) * STUD * DT, 0);
        velocity = GearFluids.sphere(level, position(), RADIUS, com.roblocraft.physics.Material.Plastic.density, velocity, DT);
        Vec3 move = velocity.scale(DT);
        Vec3 allowed = Entity.collideBoundingBox(this, move, getBoundingBox(), level, supports(level, getBoundingBox().expandTowards(move)));
        boolean hitX = Math.abs(allowed.x - move.x) > 1e-7, hitY = Math.abs(allowed.y - move.y) > 1e-7, hitZ = Math.abs(allowed.z - move.z) > 1e-7;
        setPos(position().add(allowed));
        boolean ground = hitY && move.y < 0;
        if (hitX) velocity = new Vec3(-.5 * velocity.x, velocity.y, velocity.z);
        if (hitZ) velocity = new Vec3(velocity.x, velocity.y, -.5 * velocity.z);
        if (hitY) velocity = new Vec3(velocity.x, -.5 * velocity.y, velocity.z);
        if (ground) {
            velocity = new Vec3(velocity.x * .3, Math.min(0, velocity.y), velocity.z * .3);
            if (velocity.horizontalDistance() < .02) velocity = Vec3.ZERO;
        }
        if ((hitX || hitY || hitZ) && !grounded) touch();
        grounded = ground;
        setBoundingBox(AABB.ofSize(position(), RADIUS * 2, RADIUS * 2, RADIUS * 2));
        Set<Integer> next = new HashSet<>();
        for (Entity e : level.getEntities(this, getBoundingBox().inflate(.02), this::counts)) {
            next.add(e.getId());
            if (!touching.contains(e.getId())) touch();
        }
        touching.clear();
        touching.addAll(next);
        setDeltaMovement(velocity.scale(DT));
        hurtMarked = true;
    }
    private java.util.List<net.minecraft.world.phys.shapes.VoxelShape> supports(ServerLevel level, AABB sweep) {
        var shapes = new java.util.ArrayList<>(level.getEntityCollisions(this, sweep));
        for (PhysicsPartEntity part : level.getEntitiesOfClass(PhysicsPartEntity.class, sweep.inflate(.01)))
            if (!part.isRemoved() && part.canCollide() && (part.sleeping() || part.body != null && part.body.linearVelocity.length() < 1)) shapes.add(net.minecraft.world.phys.shapes.Shapes.create(part.getBoundingBox()));
        return shapes;
    }
    private boolean counts(Entity e) {
        return e != this && e.isAlive() && (e instanceof LivingEntity || e instanceof GearProjectile || e instanceof PhysicsPartEntity || e instanceof HyperlaserShotEntity || e instanceof GrappleHookEntity);
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("Mode", mode); tag.putInt("Step", step); tag.putInt("Still", still); tag.putInt("Life", life); tag.putBoolean("Blasted", blasted);
        tag.putDouble("VX", velocity.x); tag.putDouble("VY", velocity.y); tag.putDouble("VZ", velocity.z);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
        mode = tag.getInt("Mode"); step = tag.getInt("Step"); still = tag.getInt("Still"); life = tag.getInt("Life"); blasted = tag.getBoolean("Blasted");
        velocity = new Vec3(tag.getDouble("VX"), tag.getDouble("VY"), tag.getDouble("VZ"));
    }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 128 * 128; }
}
