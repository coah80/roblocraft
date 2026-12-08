package com.roblocraft.luau.mc;

import com.roblocraft.humanoid.CharacterWorld;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.physics.StaticBox;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;

final class ServerNpcWorld implements CharacterWorld {
    static final double STUD = 0.36;
    static final int PAD = 6;
    final ServerLevel level;
    final ArrayList<StaticBox> boxes = new ArrayList<>();
    final ArrayList<StaticBox> moving = new ArrayList<>();
    final ArrayList<Integer> movingAt = new ArrayList<>();
    final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    int group;
    int[] masks;

    ServerNpcWorld(ServerLevel level) {
        this.level = level;
    }

    @Override public List<StaticBox> statics() { return boxes; }

    void refresh(double bx, double by, double bz, HashSet<Integer> exclude) {
        refresh(bx, by, bz, exclude, null);
    }

    void refresh(double bx, double by, double bz, HashSet<Integer> exclude, java.util.Collection<PhysicsPartEntity> knownParts) {
        boxes.clear();
        moving.clear();
        movingAt.clear();
        int x0 = (int) Math.floor(bx) - PAD, x1 = (int) Math.floor(bx) + PAD;
        int y0 = (int) Math.floor(by) - PAD, y1 = (int) Math.floor(by) + PAD + 2;
        int z0 = (int) Math.floor(bz) - PAD, z1 = (int) Math.floor(bz) + PAD;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            pos.set(x, y, z);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            boolean climbable = state.is(BlockTags.CLIMBABLE);
            var shapes = state.getCollisionShape(level, pos).toAabbs();
            if (shapes.isEmpty()) {
                if (!climbable) continue;
                var outline = state.getShape(level, pos).toAabbs();
                for (int i = 0; i < outline.size(); i++) {
                    var o = outline.get(i);
                    var box = new StaticBox(-((long) x & 0x3ffffff) * 64 - (y & 0x3f) * 1000003L - i - 1_000_000_000_000L,
                        (x + (o.minX + o.maxX) / 2) / STUD, (y + (o.minY + o.maxY) / 2) / STUD, (z + (o.minZ + o.maxZ) / 2) / STUD,
                        (o.maxX - o.minX) / 2 / STUD, (o.maxY - o.minY) / 2 / STUD, (o.maxZ - o.minZ) / 2 / STUD);
                    box.truss = true;
                    box.sensor = true;
                    boxes.add(box);
                }
                continue;
            }
            for (int i = 0; i < shapes.size(); i++) {
                var b = shapes.get(i);
                long key = (((long) x & 0x3ffffff) << 38 | ((long) z & 0x3ffffff) << 12 | (y & 0xfff)) * 16 + i;
                var box = new StaticBox(key, (x + (b.minX + b.maxX) / 2) / STUD, (y + (b.minY + b.maxY) / 2) / STUD, (z + (b.minZ + b.maxZ) / 2) / STUD,
                    (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD);
                box.truss = climbable;
                boxes.add(box);
            }
        }
        var area = new AABB(bx - PAD, by - PAD, bz - PAD, bx + PAD, by + PAD + 2, bz + PAD);
        java.util.List<PhysicsPartEntity> partList = knownParts == null ? level.getEntitiesOfClass(PhysicsPartEntity.class, area) : new java.util.ArrayList<>(knownParts);
        for (var part : partList) {
            if (knownParts != null) {
                var pp = part.position();
                var ps = part.size();
                double reach = PAD + Math.max(ps.x, Math.max(ps.y, ps.z)) / 2 + 4;
                if (Math.abs(pp.x - bx) > reach || Math.abs(pp.z - bz) > reach || Math.abs(pp.y - by) > reach + 2) continue;
            }
            if (part.isRemoved() || !part.canCollide() || !part.characterCollision() || exclude.contains(part.getId()) || !com.roblocraft.physics.PhysicsWorld.groups(masks, group, part.collisionGroup)) continue;
            var p = part.position();
            var size = part.size();
            double volume = size.x / STUD * (size.y / STUD) * (size.z / STUD);
            String shape = part.buildingShape();
            var local = part.localCollisionBoxes();
            if (!local.isEmpty()) {
                var q = new Quaterniond(part.rotation());
                for (int i = 0; i < local.size(); i++) {
                    float[] b = local.get(i);
                    var offset = q.transform(new Vector3d((b[0] + b[3]) * .5, (b[1] + b[4]) * .5, (b[2] + b[5]) * .5));
                    var box = new StaticBox(StaticBox.partKey(part.getId(), i), (p.x + offset.x) / STUD, (p.y + offset.y) / STUD, (p.z + offset.z) / STUD,
                        (b[3] - b[0]) / 2 / STUD, (b[4] - b[1]) / 2 / STUD, (b[5] - b[2]) / 2 / STUD, q);
                    box.truss = shape != null && shape.equals("Truss");
                    fill(box, part, volume);
                }
            } else if (shape != null && !shape.equals("Normal") && !shape.equals("Seat") && !shape.equals("VehicleSeat") && !shape.equals("Spawn") && !shape.equals("RbxTruss")) {
                var slices = part.collisionSlices();
                for (int i = 0; i < slices.size(); i++) {
                    var s = slices.get(i);
                    var box = new StaticBox(StaticBox.partKey(part.getId(), i), (s.minX + s.maxX) / 2 / STUD, (s.minY + s.maxY) / 2 / STUD, (s.minZ + s.maxZ) / 2 / STUD,
                        (s.maxX - s.minX) / 2 / STUD, (s.maxY - s.minY) / 2 / STUD, (s.maxZ - s.minZ) / 2 / STUD);
                    box.truss = shape.equals("Truss");
                    fill(box, part, volume);
                }
            } else {
                var box = new StaticBox(StaticBox.partKey(part.getId(), 0), p.x / STUD, p.y / STUD, p.z / STUD, size.x / 2 / STUD, size.y / 2 / STUD, size.z / 2 / STUD, new Quaterniond(part.rotation()));
                box.truss = "RbxTruss".equals(shape);
                fill(box, part, volume);
            }
        }
        for (var player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            var b = player.getBoundingBox();
            var box = new StaticBox(-(player.getId() * 64L) - 160_000_000_000L, (b.minX + b.maxX) / 2 / STUD, (b.minY + b.maxY) / 2 / STUD, (b.minZ + b.maxZ) / 2 / STUD,
                (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD, new Quaterniond());
            box.part = true;
            boxes.add(box);
        }
        for (var mob : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area, e -> !(e instanceof net.minecraft.world.entity.player.Player) && e.isAlive() && !e.isSpectator() && e.getBbWidth() >= .25f)) {
            var b = mob.getBoundingBox();
            var box = new StaticBox(-(mob.getId() * 64L) - 200_000_000_000L, (b.minX + b.maxX) / 2 / STUD, (b.minY + b.maxY) / 2 / STUD, (b.minZ + b.maxZ) / 2 / STUD,
                (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD, new Quaterniond());
            box.part = true;
            boxes.add(box);
        }
    }

    private void fill(StaticBox box, PhysicsPartEntity part, double volume) {
        box.part = true;
        box.mass = Math.max(.1, volume);
        box.anchored = part.anchored;
        if (part.body != null) {
            box.vx = part.body.linearVelocity.x / STUD;
            box.vy = part.body.linearVelocity.y / STUD;
            box.vz = part.body.linearVelocity.z / STUD;
        }
        boxes.add(box);
        if (box.vx != 0 || box.vy != 0 || box.vz != 0) {
            moving.add(box);
            movingAt.add(boxes.size() - 1);
        }
    }

    @Override public void advance(double seconds) {
        for (int i = 0; i < moving.size(); i++) {
            var box = moving.get(i);
            int at = movingAt.get(i);
            var moved = new StaticBox(box.key, box.cx + box.vx * seconds, box.cy + box.vy * seconds, box.cz + box.vz * seconds, box.hx, box.hy, box.hz, box.rotation);
            moved.part = box.part; moved.mass = box.mass; moved.anchored = box.anchored; moved.vx = box.vx; moved.vy = box.vy; moved.vz = box.vz; moved.friction = box.friction; moved.elasticity = box.elasticity; moved.truss = box.truss;
            boxes.set(at, moved);
            moving.set(i, moved);
        }
    }

    @Override public boolean cellHasWater(int x, int y, int z) {
        pos.set(x, y, z);
        if (!level.hasChunkAt(pos)) return false;
        var fluid = level.getFluidState(pos);
        return !fluid.isEmpty() && (fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA));
    }

    @Override public double surface(int x, int y, int z) {
        pos.set(x, y + 1, z);
        if (level.hasChunkAt(pos) && !level.getFluidState(pos).isEmpty()) return (y + 1) / STUD;
        pos.set(x, y, z);
        if (!level.hasChunkAt(pos)) return y / STUD;
        return (y + level.getFluidState(pos).getHeight(level, pos)) / STUD;
    }
}
