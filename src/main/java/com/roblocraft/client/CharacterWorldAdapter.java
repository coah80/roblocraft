package com.roblocraft.client;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.humanoid.CharacterWorld;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.SectionVoxelCache;
import com.roblocraft.physics.StaticBox;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** The character's view of the Minecraft world: block collision shapes and physics parts as boxes in studs, and fluid cells as terrain water. */
public final class CharacterWorldAdapter implements CharacterWorld {
    private static final double STUD = .36;
    private static final int PAD = 6;
    private final Level level;
    private final SectionVoxelCache voxels;
    private final List<StaticBox> boxes = new ArrayList<>();
    private final HashMap<Long, StaticBox> cache = new HashMap<>();
    private final HashMap<Integer, CachedPart> partCache = new HashMap<>();
    private final HashMap<Integer, double[]> partPoses = new HashMap<>();
    private final java.util.HashSet<Integer> seenIds = new java.util.HashSet<>();
    private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
    private long lastTick = Long.MIN_VALUE;

    private static final class CachedPart {
        int version;
        double x, y, z;
        StaticBox[] boxes;
        double[] bounds;
    }

    public CharacterWorldAdapter(Level level) {
        this.level = level;
        voxels = new SectionVoxelCache(level, true);
    }

    public Level level() { return level; }

    public boolean terrainReady(double x, double z) {
        if (com.roblocraft.client.terrain.TerrainClient.hidesBlocks()) return true;
        int x0 = (int) Math.floor(x) - PAD - 1, x1 = (int) Math.floor(x) + PAD + 1, z0 = (int) Math.floor(z) - PAD - 1, z1 = (int) Math.floor(z) + PAD + 1;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) if (!voxels.loaded(cx << 4, cz << 4)) return false;
        return true;
    }
    @Override public List<StaticBox> statics() { return boxes; }

    public void refresh(double x, double y, double z) {
        boxes.clear();
        moving.clear();
        if (cache.size() > 8000) cache.clear();
        if (partCache.size() > 2048) partCache.clear();
        if (!com.roblocraft.client.terrain.TerrainClient.hidesBlocks()) {
            int x0 = (int) Math.floor(x) - PAD, x1 = (int) Math.floor(x) + PAD, y0 = (int) Math.floor(y) - PAD, y1 = (int) Math.floor(y) + PAD + 2, z0 = (int) Math.floor(z) - PAD, z1 = (int) Math.floor(z) + PAD;
            for (int bx = x0; bx <= x1; bx++) for (int by = y0; by <= y1; by++) for (int bz = z0; bz <= z1; bz++) {
                var shapes = voxels.collisionBoxes(bx, by, bz);
                if (shapes.isEmpty() && !climbableCell(bx, by, bz)) continue;
                position.set(bx, by, bz);
                var state = level.getBlockState(position);
                boolean climbable = state.is(BlockTags.CLIMBABLE);
                if (shapes.isEmpty()) {
                    var outline = state.getShape(level, position).toAabbs();
                    for (int i = 0; i < outline.size(); i++) {
                        var o = outline.get(i);
                        var box = new StaticBox(-((long) bx & 0x3ffffff) * 64 - (by & 0x3f) * 1000003L - i - 1_000_000_000_000L, (bx + (o.minX + o.maxX) / 2) / STUD, (by + (o.minY + o.maxY) / 2) / STUD, (bz + (o.minZ + o.maxZ) / 2) / STUD, (o.maxX - o.minX) / 2 / STUD, (o.maxY - o.minY) / 2 / STUD, (o.maxZ - o.minZ) / 2 / STUD);
                        box.truss = true; box.sensor = true;
                        boxes.add(box);
                    }
                    continue;
                }
                long cell = ((long) bx & 0x3ffffff) << 38 | ((long) bz & 0x3ffffff) << 12 | (by & 0xfff);
                for (int i = 0; i < shapes.size(); i++) {
                    var b = shapes.get(i).bounds();
                    long key = cell * 16 + i;
                    double cx = (b.minX() + b.maxX()) / 2 / STUD, cy = (b.minY() + b.maxY()) / 2 / STUD, cz = (b.minZ() + b.maxZ()) / 2 / STUD, hx = (b.maxX() - b.minX()) / 2 / STUD, hy = (b.maxY() - b.minY()) / 2 / STUD, hz = (b.maxZ() - b.minZ()) / 2 / STUD;
                    var box = cache.get(key);
                    if (box == null || box.cx != cx || box.cy != cy || box.cz != cz || box.hx != hx || box.hy != hy || box.hz != hz || box.truss != climbable) {
                        box = new StaticBox(key, cx, cy, cz, hx, hy, hz);
                        box.truss = climbable;
                        cache.put(key, box);
                    }
                    boxes.add(box);
                }
            }
        }
        long now = level.getGameTime();
        double elapsed = lastTick == Long.MIN_VALUE ? 1 : Math.max(1, now - lastTick);
        lastTick = now;
        var area = new AABB(x - PAD, y - PAD, z - PAD, x + PAD, y + PAD + 2, z + PAD);
        var self = Minecraft.getInstance().player;
        for (var part : level.getEntitiesOfClass(PhysicsPartEntity.class, area)) {
            if (part.isRemoved() || !part.canCollide() || !part.characterCollision() || part.avatarOwner() != null || com.roblocraft.luau.client.ToolClient.ownPart(part.getId()) || !part.groupAllows(self)) continue;
            var pos = part.position();
            boolean anchored = part.anchored || part.f3x();
            if (anchored) {
                var cp = partCache.get(part.getId());
                if (cp != null && cp.version == part.dataVersion && cp.x == pos.x && cp.y == pos.y && cp.z == pos.z) {
                    if (cp.bounds == null) {
                        for (var b : cp.boxes) boxes.add(b);
                    } else {
                        double[] ab = cp.bounds;
                        for (int i = 0; i < cp.boxes.length; i++) {
                            int o = i * 6;
                            if (ab[o + 3] < area.minX || ab[o] > area.maxX || ab[o + 4] < area.minY || ab[o + 1] > area.maxY || ab[o + 5] < area.minZ || ab[o + 2] > area.maxZ) continue;
                            boxes.add(cp.boxes[i]);
                        }
                    }
                    continue;
                }
            }
            double vx = 0, vy = 0, vz = 0;
            if (!part.anchored) {
                var last = partPoses.get(part.getId());
                if (last != null) {
                    double scale = 1 / (elapsed * .05 * STUD);
                    vx = (pos.x - last[0]) * scale; vy = (pos.y - last[1]) * scale; vz = (pos.z - last[2]) * scale;
                    last[0] = pos.x; last[1] = pos.y; last[2] = pos.z;
                } else partPoses.put(part.getId(), new double[]{pos.x, pos.y, pos.z});
            }
            var q = new Quaterniond(part.rotation());
            var size = part.size();
            double volume = size.x / STUD * (size.y / STUD) * (size.z / STUD);
            String shape = part.buildingShape();
            var local = part.localCollisionBoxes();
            int startIdx = boxes.size();
            boolean canCache = anchored;
            if (!local.isEmpty()) {
                var turn = new org.joml.Matrix3d().set(q);
                if (anchored && vx == 0 && vy == 0 && vz == 0) {
                    int n = local.size();
                    StaticBox[] all = new StaticBox[n];
                    double[] ab = new double[n * 6];
                    for (int i = 0; i < n; i++) {
                        float[] b = local.get(i);
                        double lx = (b[0] + b[3]) * .5, ly = (b[1] + b[4]) * .5, lz = (b[2] + b[5]) * .5, hx = (b[3] - b[0]) * .5, hy = (b[4] - b[1]) * .5, hz = (b[5] - b[2]) * .5;
                        double wx = pos.x + turn.m00 * lx + turn.m10 * ly + turn.m20 * lz, wy = pos.y + turn.m01 * lx + turn.m11 * ly + turn.m21 * lz, wz = pos.z + turn.m02 * lx + turn.m12 * ly + turn.m22 * lz;
                        double ex = Math.abs(turn.m00) * hx + Math.abs(turn.m10) * hy + Math.abs(turn.m20) * hz, ey = Math.abs(turn.m01) * hx + Math.abs(turn.m11) * hy + Math.abs(turn.m21) * hz, ez = Math.abs(turn.m02) * hx + Math.abs(turn.m12) * hy + Math.abs(turn.m22) * hz;
                        var box = new StaticBox(StaticBox.partKey(part.getId(), i), wx / STUD, wy / STUD, wz / STUD,
                            (b[3] - b[0]) / 2 / STUD, (b[4] - b[1]) / 2 / STUD, (b[5] - b[2]) / 2 / STUD, q);
                        box.truss = shape != null && shape.equals("Truss");
                        fill(box, part, volume, 0, 0, 0);
                        all[i] = box;
                        int o = i * 6;
                        ab[o] = wx - ex; ab[o + 1] = wy - ey; ab[o + 2] = wz - ez; ab[o + 3] = wx + ex; ab[o + 4] = wy + ey; ab[o + 5] = wz + ez;
                        if (wx + ex < area.minX || wx - ex > area.maxX || wy + ey < area.minY || wy - ey > area.maxY || wz + ez < area.minZ || wz - ez > area.maxZ) boxes.remove(boxes.size() - 1);
                    }
                    var cp = partCache.computeIfAbsent(part.getId(), k -> new CachedPart());
                    cp.version = part.dataVersion; cp.x = pos.x; cp.y = pos.y; cp.z = pos.z;
                    cp.boxes = all; cp.bounds = ab;
                    canCache = false;
                } else {
                    for (int i = 0; i < local.size(); i++) {
                        float[] b = local.get(i);
                        double lx = (b[0] + b[3]) * .5, ly = (b[1] + b[4]) * .5, lz = (b[2] + b[5]) * .5, hx = (b[3] - b[0]) * .5, hy = (b[4] - b[1]) * .5, hz = (b[5] - b[2]) * .5;
                        double wx = pos.x + turn.m00 * lx + turn.m10 * ly + turn.m20 * lz, wy = pos.y + turn.m01 * lx + turn.m11 * ly + turn.m21 * lz, wz = pos.z + turn.m02 * lx + turn.m12 * ly + turn.m22 * lz;
                        double ex = Math.abs(turn.m00) * hx + Math.abs(turn.m10) * hy + Math.abs(turn.m20) * hz, ey = Math.abs(turn.m01) * hx + Math.abs(turn.m11) * hy + Math.abs(turn.m21) * hz, ez = Math.abs(turn.m02) * hx + Math.abs(turn.m12) * hy + Math.abs(turn.m22) * hz;
                        if (wx + ex < area.minX || wx - ex > area.maxX || wy + ey < area.minY || wy - ey > area.maxY || wz + ez < area.minZ || wz - ez > area.maxZ) continue;
                        var box = new StaticBox(StaticBox.partKey(part.getId(), i), wx / STUD, wy / STUD, wz / STUD,
                            (b[3] - b[0]) / 2 / STUD, (b[4] - b[1]) / 2 / STUD, (b[5] - b[2]) / 2 / STUD, q);
                        box.truss = shape != null && shape.equals("Truss");
                        fill(box, part, volume, vx, vy, vz);
                    }
                    canCache = false;
                }
            } else if (shape != null && !shape.equals("Normal") && !shape.equals("Seat") && !shape.equals("VehicleSeat") && !shape.equals("Spawn") && !shape.equals("RbxTruss")) {
                var slices = part.collisionSlices();
                for (int i = 0; i < slices.size(); i++) {
                    var s = slices.get(i);
                    var box = new StaticBox(StaticBox.partKey(part.getId(), i), (s.minX + s.maxX) / 2 / STUD, (s.minY + s.maxY) / 2 / STUD, (s.minZ + s.maxZ) / 2 / STUD, (s.maxX - s.minX) / 2 / STUD, (s.maxY - s.minY) / 2 / STUD, (s.maxZ - s.minZ) / 2 / STUD);
                    box.truss = shape.equals("Truss");
                    fill(box, part, volume, vx, vy, vz);
                }
            } else {
                var box = new StaticBox(StaticBox.partKey(part.getId(), 0), pos.x / STUD, pos.y / STUD, pos.z / STUD, size.x / 2 / STUD, size.y / 2 / STUD, size.z / 2 / STUD, q);
                box.truss = "RbxTruss".equals(shape);
                fill(box, part, volume, vx, vy, vz);
            }
            if (canCache && vx == 0 && vy == 0 && vz == 0 && boxes.size() > startIdx) {
                var cp = partCache.computeIfAbsent(part.getId(), k -> new CachedPart());
                cp.version = part.dataVersion; cp.x = pos.x; cp.y = pos.y; cp.z = pos.z;
                int count = boxes.size() - startIdx;
                cp.boxes = new StaticBox[count];
                cp.bounds = null;
                for (int i = 0; i < count; i++) cp.boxes[i] = boxes.get(startIdx + i);
            }
        }
        boolean selfJumped = haveSelf && (Math.hypot(x - lastSelf.x, z - lastSelf.z) > JUMP_BLOCKS || Math.abs(y - lastSelf.y) > JUMP_BLOCKS_Y);
        lastSelf = new Vec3(x, y, z);
        haveSelf = true;
        seenIds.clear();
        if (level instanceof net.minecraft.client.multiplayer.ClientLevel cl && ClientEntities.synced(cl)) {
            var others = ClientEntities.others();
            for (int i = 0, n = others.size(); i < n; i++) {
                var entity = others.get(i);
                if (entity == self || !entity.getBoundingBox().intersects(area)) continue;
                if (entity instanceof AbstractClientPlayer q) {
                    if (RobloxServer.clientServerFeatures && q.isAlive() && !q.isSpectator() && !q.isPassenger() && !q.getAbilities().flying && AvatarClient.syncedRecently(q)) {
                        seenIds.add(q.getId());
                        if (remoteSolid(q, x, y, z, selfJumped)) addRemotePlayer(q);
                    } else if (vanillaPlayer(q) && q.isAlive() && !q.isSpectator() && !q.isPassengerOfSameVehicle(self) && q.getBbWidth() >= .25f) {
                        seenIds.add(q.getId());
                        if (remoteSolid(q, x, y, z, selfJumped)) addLivingBox(q);
                    }
                } else if (entity instanceof net.minecraft.world.entity.LivingEntity mob) {
                    if ((!(mob instanceof net.minecraft.world.entity.player.Player other) || vanillaPlayer(other)) && mob.isAlive() && !mob.isSpectator() && !mob.isPassengerOfSameVehicle(self) && mob.getBbWidth() >= .25f) {
                        seenIds.add(mob.getId());
                        if (remoteSolid(mob, x, y, z, selfJumped)) addLivingBox(mob);
                    }
                } else if (entity.canBeCollidedWith() && !(entity instanceof com.roblocraft.gear.GearProjectile projectile && (projectile.kind() == com.roblocraft.gear.GearKind.SLINGSHOT || projectile.kind() == com.roblocraft.gear.GearKind.SUPERBALL)) && !entity.isPassengerOfSameVehicle(self)) {
                    addSolidEntityBox(entity);
                }
            }
        } else {
            for (var entity : level.getEntities(self, area, e -> e.canBeCollidedWith() && !(e instanceof com.roblocraft.gear.GearProjectile projectile&&(projectile.kind()==com.roblocraft.gear.GearKind.SLINGSHOT||projectile.kind()==com.roblocraft.gear.GearKind.SUPERBALL)) && !(e instanceof PhysicsPartEntity) && !(e instanceof net.minecraft.world.entity.player.Player) && !(e instanceof net.minecraft.world.entity.LivingEntity) && !e.isPassengerOfSameVehicle(self))) {
                addSolidEntityBox(entity);
            }
            if (RobloxServer.clientServerFeatures) {
                for (var q : level.getEntitiesOfClass(AbstractClientPlayer.class, area, p -> p != self && p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.getAbilities().flying && AvatarClient.syncedRecently(p))) {
                    seenIds.add(q.getId());
                    if (remoteSolid(q, x, y, z, selfJumped)) addRemotePlayer(q);
                }
            }
            for (var mob : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, area, e -> e != self && (!(e instanceof net.minecraft.world.entity.player.Player other) || vanillaPlayer(other)) && e.isAlive() && !e.isSpectator() && !e.isPassengerOfSameVehicle(self) && e.getBbWidth() >= .25f)) {
                seenIds.add(mob.getId());
                if (remoteSolid(mob, x, y, z, selfJumped)) addLivingBox(mob);
            }
        }
        if (!tracks.isEmpty()) tracks.entrySet().removeIf(e -> !seenIds.contains(e.getKey()) && level.getGameTime() - e.getValue().tick > 40);
        if (partPoses.size() > 512) partPoses.clear();
    }

    private void addSolidEntityBox(net.minecraft.world.entity.Entity entity) {
        var b = entity.getBoundingBox();
        var box = new StaticBox(-(entity.getId() * 64L) - 40_000_000_000L, (b.minX + b.maxX) / 2 / STUD, (b.minY + b.maxY) / 2 / STUD, (b.minZ + b.maxZ) / 2 / STUD, (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD);
        var motion = entity.getDeltaMovement();
        box.anchored = false; box.mass = Math.max(1, (b.maxX - b.minX) / STUD * ((b.maxY - b.minY) / STUD) * ((b.maxZ - b.minZ) / STUD));
        if (entity instanceof com.roblocraft.gear.GearProjectile projectile && projectile.doomspire()) { box.part = true; box.mass = 4 * Math.PI / 3 * Math.pow(projectile.radius() / STUD, 3) * com.roblocraft.physics.Material.Plastic.density; }
        box.vx = motion.x / (.05 * STUD); box.vy = motion.y / (.05 * STUD); box.vz = motion.z / (.05 * STUD);
        boxes.add(box);
    }

    private void addRemotePlayer(AbstractClientPlayer q) {
        var pos = q.position();
        if (q.getPose() == Pose.SWIMMING || q.getPose() == Pose.SLEEPING || q.isFallFlying() || q.isAutoSpinAttack()) {
            var b = q.getBoundingBox();
            characterBox(-(q.getId() * 64L) - 120_000_000_000L - (tracks.get(q.getId()).epoch & 31) * 1_000_000_000L, (b.minX + b.maxX) / 2 / STUD, (b.minY + b.maxY) / 2 / STUD, (b.minZ + b.maxZ) / 2 / STUD, (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD, new Quaterniond());
            return;
        }
        var rotation = new Quaterniond().rotateY(Math.toRadians(180 - AvatarClient.bodyYaw(q, 1)));
        double fx = pos.x / STUD, fy = pos.y / STUD, fz = pos.z / STUD;
        var offset = new Vector3d();
        var shape = characterShape(q);
        for (int i = 0; i < shape.length; i++) {
            rotation.transform(offset.set(shape[i][0], shape[i][1], shape[i][2]));
            characterBox(-(q.getId() * 64L + i) - 80_000_000_000L - (tracks.get(q.getId()).epoch & 31) * 1_000_000_000L, fx + offset.x, fy + offset.y, fz + offset.z, shape[i][3], shape[i][4], shape[i][5], rotation);
        }
    }

    private void addLivingBox(net.minecraft.world.entity.LivingEntity mob) {
        var b = mob.getBoundingBox();
        characterBox(-(mob.getId() * 64L) - 160_000_000_000L - (tracks.get(mob.getId()).epoch & 31) * 1_000_000_000L, (b.minX + b.maxX) / 2 / STUD, (b.minY + b.maxY) / 2 / STUD, (b.minZ + b.maxZ) / 2 / STUD, (b.maxX - b.minX) / 2 / STUD, (b.maxY - b.minY) / 2 / STUD, (b.maxZ - b.minZ) / 2 / STUD, new Quaterniond());
    }

    private static final double JUMP_BLOCKS = 1.5, JUMP_BLOCKS_Y = 6, DEEP_BLOCKS = .2;
    private static final double[][] R6_SHAPE = {{0, 4.5, 0, 1, .5, .5}, {0, 3, 0, 1, 1, .5}};
    private static final int[] R15_COLLIDERS = {com.roblocraft.client.avatar.R15Rig.HEAD, com.roblocraft.client.avatar.R15Rig.UPPER_TORSO, com.roblocraft.client.avatar.R15Rig.LOWER_TORSO};

    private static final class Track {
        double x, y, z;
        long tick = Long.MIN_VALUE;
        boolean ignoring = true;
        int epoch;
    }

    private final HashMap<Integer, Track> tracks = new HashMap<>();
    private Vec3 lastSelf = Vec3.ZERO;
    private boolean haveSelf;

    private static boolean vanillaPlayer(net.minecraft.world.entity.player.Player other) {
        return RobloxServer.clientServerFeatures && !other.isLocalPlayer() && !RobloxServer.visual(other) && !other.getAbilities().flying && !other.isPassenger();
    }

    private boolean remoteSolid(net.minecraft.world.entity.Entity other, double x, double y, double z, boolean selfJumped) {
        var track = tracks.computeIfAbsent(other.getId(), id -> new Track());
        long now = level.getGameTime();
        var pos = other.position();
        if (track.tick == Long.MIN_VALUE || now - track.tick > 10) track.ignoring = true;
        else {
            double elapsed = Math.max(1, now - track.tick);
            if (Math.hypot(pos.x - track.x, pos.z - track.z) > JUMP_BLOCKS * elapsed || Math.abs(pos.y - track.y) > JUMP_BLOCKS_Y * elapsed) track.ignoring = true;
        }
        if (selfJumped) track.ignoring = true;
        track.x = pos.x; track.y = pos.y; track.z = pos.z; track.tick = now;
        var b = other.getBoundingBox();
        double dx = pos.x - x, dz = pos.z - z;
        if (dx * dx + dz * dz < DEEP_BLOCKS * DEEP_BLOCKS && y < b.maxY - .3 && y + 1.8 > b.minY + .3) { track.ignoring = true; return false; }
        if (!track.ignoring) return true;
        boolean overlap = b.minX - .1 < x + .4 && b.maxX + .1 > x - .4 && b.minZ - .1 < z + .4 && b.maxZ + .1 > z - .4 && b.minY < y + 1.8 && b.maxY > y;
        if (overlap) return false;
        track.ignoring = false;
        track.epoch++;
        return true;
    }

    private double[][] characterShape(AbstractClientPlayer player) {
        if (!AvatarClient.r15(player)) return R6_SHAPE;
        var layout = AvatarClient.definition(player).layout();
        var rest = layout.pose(java.util.Map.of(), layout.rootHeight);
        double[][] shape = new double[R15_COLLIDERS.length][];
        for (int i = 0; i < shape.length; i++) {
            int part = R15_COLLIDERS[i];
            shape[i] = new double[]{rest[part].m30(), rest[part].m31(), rest[part].m32(), layout.sizes[part][0] / 2.0, layout.sizes[part][1] / 2.0, layout.sizes[part][2] / 2.0};
        }
        return shape;
    }

    private void characterBox(long key, double cx, double cy, double cz, double hx, double hy, double hz, Quaterniond rotation) {
        var box = new StaticBox(key, cx, cy, cz, hx, hy, hz, rotation);
        box.part = true;
        boxes.add(box);
    }

    private void fill(StaticBox box, PhysicsPartEntity part, double volume, double vx, double vy, double vz) {
        box.part = true; box.mass = Math.max(.1, volume); box.anchored = part.anchored || part.f3x(); box.vx = vx; box.vy = vy; box.vz = vz;
        boxes.add(box);
        if (vx != 0 || vy != 0 || vz != 0) moving.add(box);
    }

    private final List<StaticBox> moving = new ArrayList<>();

    @Override public void advance(double seconds) {
        for (int i = 0; i < moving.size(); i++) {
            var box = moving.get(i);
            int at = boxes.indexOf(box);
            if (at < 0) continue;
            var moved = new StaticBox(box.key, box.cx + box.vx * seconds, box.cy + box.vy * seconds, box.cz + box.vz * seconds, box.hx, box.hy, box.hz, box.rotation);
            moved.part = box.part; moved.mass = box.mass; moved.anchored = box.anchored; moved.vx = box.vx; moved.vy = box.vy; moved.vz = box.vz; moved.friction = box.friction; moved.elasticity = box.elasticity; moved.truss = box.truss;
            boxes.set(at, moved);
            moving.set(i, moved);
        }
    }

    private boolean climbableCell(int x, int y, int z) { position.set(x, y, z); return level.getBlockState(position).is(BlockTags.CLIMBABLE); }

    @Override public boolean cellHasWater(int x, int y, int z) {
        position.set(x, y, z);
        var fluid = level.getFluidState(position);
        return !fluid.isEmpty() && (fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA));
    }

    @Override public double surface(int x, int y, int z) {
        position.set(x, y + 1, z);
        if (!level.getFluidState(position).isEmpty()) return (y + 1) / STUD;
        position.set(x, y, z);
        return (y + level.getFluidState(position).getHeight(level, position)) / STUD;
    }
}
