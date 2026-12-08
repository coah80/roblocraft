package com.roblocraft.gear;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

public final class HyperlaserShotEntity extends Entity {
    public static final EntityType<HyperlaserShotEntity> TYPE = Registry();
    public static final int TOOTHPASTE = 0x00ffff;
    private static final double DT = .05;
    private UUID owner;
    public Vec3 velocity = Vec3.ZERO;
    public int age;
    private static EntityType<HyperlaserShotEntity> Registry() {
        return net.minecraft.core.Registry.register(BuiltInRegistries.ENTITY_TYPE, GearServer.id("hyperlaser_shot"),
                net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder.<HyperlaserShotEntity>create(MobCategory.MISC, HyperlaserShotEntity::new)
                        .dimensions(net.minecraft.world.entity.EntityDimensions.fixed(.08f, .08f)).trackRangeBlocks(160).trackedUpdateRate(1).build());
    }
    public HyperlaserShotEntity(EntityType<?> type, Level level) { super(type, level); noPhysics = true; setNoGravity(true); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    public void launch(ServerPlayer owner, Vec3 velocity) { this.owner = owner.getUUID(); this.velocity = velocity; setDeltaMovement(velocity.scale(DT)); hurtMarked = true; }
    public Vec3 motion() { return velocity; }
    private ServerPlayer owner() { return level() instanceof ServerLevel s && owner != null ? s.getServer().getPlayerList().getPlayer(owner) : null; }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        var level = (ServerLevel) level();
        if (++age > 20) { discard(); return; }
        Vec3 start = position(), end = start.add(velocity.scale(DT));
        AABB sweep = new AABB(start, end).inflate(.08);
        LivingEntity hit = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, sweep.inflate(.4))) {
            if (!living.isAlive() || !GearRules.humanoid(living)) continue;
            if (owner != null && owner.equals(living.getUUID())) continue;
            if (!living.getBoundingBox().inflate(.2).intersects(sweep) && living.getBoundingBox().clip(start, end).isEmpty()) continue;
            double d = living.distanceToSqr(start);
            if (d < best) { best = d; hit = living; }
        }
        if (hit != null) {
            if (!GearEffects.protectedByForceField(hit)) {
                GearServer.sound(level, hit.position(), "hyperlaser_gun_130113415", .5f, 1);
                com.roblocraft.gear.impl.HyperlaserGunGear.dematerialize(level, hit, owner());
            }
            discard();
            return;
        }
        setPos(end);
        setBoundingBox(AABB.ofSize(position(), .072, .072, .072));
        setDeltaMovement(velocity.scale(DT));
        hurtMarked = true;
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) { if (owner != null) tag.putUUID("Owner", owner); tag.putInt("Age", age); tag.putDouble("VX", velocity.x); tag.putDouble("VY", velocity.y); tag.putDouble("VZ", velocity.z); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) { if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner"); age = tag.getInt("Age"); velocity = new Vec3(tag.getDouble("VX"), tag.getDouble("VY"), tag.getDouble("VZ")); }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 160 * 160; }
}
