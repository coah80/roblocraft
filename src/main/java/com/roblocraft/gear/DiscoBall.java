package com.roblocraft.gear;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class DiscoBall extends Entity {
    public static final EntityType<DiscoBall> TYPE = net.minecraft.core.Registry.register(BuiltInRegistries.ENTITY_TYPE, GearServer.id("disco_ball"),
        net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder.<DiscoBall>create(MobCategory.MISC, DiscoBall::new).dimensions(EntityDimensions.fixed(1.44f, 1.44f)).trackRangeBlocks(128).trackedUpdateRate(1).build());
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(DiscoBall.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(DiscoBall.class, EntityDataSerializers.INT);
    private Vec3 goal = Vec3.ZERO, vel = Vec3.ZERO;
    public DiscoBall(EntityType<? extends DiscoBall> type, Level level) { super(type, level); noPhysics = true; setNoGravity(true); }
    public float sizeStuds() { return entityData.get(SIZE); }
    public int ownerId() { return entityData.get(OWNER); }
    public void launch(Vec3 goal, float sizeStuds, int ownerId) { this.goal = goal; entityData.set(SIZE, sizeStuds); entityData.set(OWNER, ownerId); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(SIZE, 4f); b.define(OWNER, -1); }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide || isRemoved()) return;
        double radius = sizeStuds() / 2.0, mass = .7 * (4.0 / 3.0) * Math.PI * radius * radius * radius;
        Vec3 pos = position();
        for (int i = 0; i < 4; i++) {
            double dt = .0125;
            double ex = (goal.x - pos.x) / GearMath.STUD, ey = (goal.y - pos.y) / GearMath.STUD, ez = (goal.z - pos.z) / GearMath.STUD;
            double vx = vel.x / GearMath.STUD, vy = vel.y / GearMath.STUD, vz = vel.z / GearMath.STUD;
            double fx = clamp(10000 * ex - 1000 * vx), fy = clamp(10000 * ey - 1000 * vy), fz = clamp(10000 * ez - 1000 * vz);
            vel = vel.add(fx / mass * GearMath.STUD * dt, (fy / mass - 196.2) * GearMath.STUD * dt, fz / mass * GearMath.STUD * dt);
            pos = pos.add(vel.scale(dt));
        }
        this.vel = vel;
        setPos(pos);
        setDeltaMovement(vel.scale(.05));
        hurtMarked = true;
    }
    private static double clamp(double v) { return Math.max(-10000, Math.min(10000, v)); }
    @Override public boolean hurt(DamageSource source, float amount) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.putFloat("Size", sizeStuds()); t.putInt("Owner", ownerId()); t.putDouble("GX", goal.x); t.putDouble("GY", goal.y); t.putDouble("GZ", goal.z); t.putDouble("VX", vel.x); t.putDouble("VY", vel.y); t.putDouble("VZ", vel.z); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { entityData.set(SIZE, t.getFloat("Size")); entityData.set(OWNER, t.contains("Owner") ? t.getInt("Owner") : -1); goal = new Vec3(t.getDouble("GX"), t.getDouble("GY"), t.getDouble("GZ")); vel = new Vec3(t.getDouble("VX"), t.getDouble("VY"), t.getDouble("VZ")); }
}
