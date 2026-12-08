package com.roblocraft.gear.impl;

import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearMath;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.physics.Material;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class DarkheartGear extends ClassicSwordGear {
    private static final int BLACK = 0x111111;
    private static final double SPEED = 80 * GearMath.STUD;
    private static final double HOLD_DROP = -GearMath.GRAVITY / 1250 * GearMath.STUD;
    private static final int LAUNCH_TICKS = 5;
    private static final int DEBRIS_TICKS = 200;
    private static final float[][] LAYOUT = {{0, 3, 0, 2, 2, 1}, {0, 4.5f, 0, 2, 1, 1}, {1.5f, 3, 0, 1, 2, 1}, {-1.5f, 3, 0, 1, 2, 1}, {.5f, 1, 0, 1, 2, 1}, {-.5f, 1, 0, 1, 2, 1}};
    private final List<Shard> shards = new ArrayList<>();

    public DarkheartGear() { super(GearKind.DARKHEART, 20, 18, 36, 4, -1.5f, 1.5, 1.4, 4, 10, 4000, 10, 3.2); }

    @Override protected void onHit(ServerPlayer owner, LivingEntity target, double roblox) {
        float heal = (float) GearMath.damage(roblox * .4, owner.getMaxHealth(), true);
        float before = owner.getHealth();
        owner.setHealth(Math.min(owner.getMaxHealth(), before + heal));
        trace("darkheart lifesteal roblox=" + (roblox * .4) + " mc=" + heal + " before=" + before + " after=" + owner.getHealth());
    }

    @Override protected void onKill(ServerPlayer owner, LivingEntity target) {
        var level = owner.serverLevel();
        long now = level.getGameTime();
        int parts = 0;
        var dead = level.getEntitiesOfClass(PhysicsPartEntity.class, target.getBoundingBox().inflate(4), p -> p.avatarPart() >= 0 && target.getUUID().equals(p.avatarOwner()) && p.born >= now - 1);
        for (PhysicsPartEntity original : dead) {
            if (original.body == null) continue;
            var position = original.body.position;
            var rotation = new Quaternionf(original.body.orientation);
            var size = original.size(new Vector3f());
            original.discard();
            if (darken(level, new Vec3(position.x, position.y, position.z), size, rotation, now)) parts++;
        }
        if (dead.isEmpty()) {
            float studs = target.getBbHeight() / 5;
            var facing = new Quaternionf().rotationY(-(float) Math.toRadians(target.yBodyRot));
            for (float[] part : LAYOUT) {
                var offset = new Vector3f(part[0], part[1], part[2]).mul(studs).rotate(facing);
                var origin = target.position();
                if (darken(level, origin.add(offset.x, offset.y, offset.z), new Vector3f(part[3], part[4], part[5]).mul(studs), new Quaternionf(facing), now)) parts++;
            }
        }
        trace("darkheart death parts=" + parts + " anchoredTicks=" + LAUNCH_TICKS + " speed=80 studs/s color=111111 debris=10s");
    }

    private boolean darken(ServerLevel level, Vec3 center, Vector3f size, Quaternionf rotation, long now) {
        var part = PhysicsParts.spawnBox(level, center, size, rotation, Vec3.ZERO, Vec3.ZERO, Material.Plastic, BLACK, DEBRIS_TICKS, false);
        if (part == null) return false;
        part.anchored = true;
        if (part.body != null) { part.body.anchored = true; part.body.linearVelocity.zero(); part.body.angularVelocity.zero(); part.syncBody(); }
        double x = level.random.nextDouble() - .5, z = level.random.nextDouble() - .5;
        double length = Math.hypot(x, z);
        if (length < 1e-9) { x = 1; z = 0; length = 1; }
        shards.add(new Shard(part, now + LAUNCH_TICKS, x / length * SPEED, z / length * SPEED));
        return true;
    }

    @Override public void levelTick(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Shard> it = shards.iterator(); it.hasNext(); ) {
            Shard shard = it.next();
            if (shard.part.isRemoved()) { it.remove(); continue; }
            if (shard.part.level() != level || now < shard.launch) continue;
            var body = shard.part.body;
            if (body == null) continue;
            if (shard.part.anchored) { shard.part.anchored = false; body.anchored = false; }
            body.sleeping = false;
            body.linearVelocity.set(shard.vx, HOLD_DROP, shard.vz);
            shard.part.syncBody();
        }
    }

    private record Shard(PhysicsPartEntity part, long launch, double vx, double vz) {}
}
