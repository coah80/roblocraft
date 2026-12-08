package com.roblocraft.client.netown;

import com.roblocraft.Roblocraft;
import com.roblocraft.RobloxServer;
import com.roblocraft.f3x.F3xJoints;
import com.roblocraft.netown.*;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.SectionVoxelCache;
import com.roblocraft.physics.PhysicsWorld;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import java.util.*;

public final class ClientPartSim {
    private static final ClientPartSim INSTANCE = new ClientPartSim();
    public static ClientPartSim get() { return INSTANCE; }

    private ClientLevel level;
    private PhysicsWorld world;
    public PhysicsWorld moverWorld(PhysicsPartEntity part) {
        return part != null && part.netown.owned && owned.get(part.getId()) == part ? world : null;
    }
    public void setGravity(double value){if(world!=null)world.setGravity(value);}
    private SectionVoxelCache voxels;

    private final Int2ObjectOpenHashMap<PhysicsPartEntity> inWorld = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<PhysicsPartEntity> owned = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<PartStatePayload.Entry> takeovers = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<double[]> proxyPose = new Int2ObjectOpenHashMap<>();
    private final Set<Integer> sleepingSent = new HashSet<>();
    private final List<PhysicsPartEntity> parts = new ArrayList<>(), ownedList = new ArrayList<>();
    private final List<LivingEntity> living = new ArrayList<>();
    private long jointSignature;
    private boolean hello, wasSimulating;
    private int ticks, cursor, packetsPerStep = 1;
    private double radius = startRadius(), stepAverage;
    private long lastSampleTick;
    private int lastOwnerCount;

    public long sentItems, sentPackets, sentBytes, received, takeoverCount, skippedUnwritable;
    public double stepMs;

    private static double startRadius() {
        String override = System.getProperty("roblocraft.net.radius");
        return override == null ? NetOwn.MIN_RADIUS : Math.max(NetOwn.MIN_RADIUS, Math.min(NetOwn.MAX_RADIUS, Double.parseDouble(override)));
    }

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(PartStatePayload.TYPE, (payload, context) -> INSTANCE.receive(context.client(), payload));
        ClientPlayNetworking.registerGlobalReceiver(NetOwnPayloads.ClockPong.TYPE, (payload, context) -> NetClock.pong(payload.client(), payload.server()));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> INSTANCE.joined());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> INSTANCE.left());
        ClientTickEvents.END_CLIENT_TICK.register(INSTANCE::tick);
        if (System.getProperty("roblocraft.mp.control") != null) NetOwnProbe.initialize();
    }

    private void joined() { reset(); NetClock.reset(); hello = false; radius = startRadius(); }
    private void left() { reset(); NetClock.reset(); hello = false; }

    private void reset() {
        for (var part : inWorld.values()) part.body = null;
        inWorld.clear();
        owned.clear();
        takeovers.clear();
        proxyPose.clear();
        sleepingSent.clear();
        world = null;
        voxels = null;
        level = null;
        jointSignature = 0;
        wasSimulating = false;
        cursor = 0;
    }

    private boolean simulating(Minecraft mc) { return !mc.hasSingleplayerServer() && RobloxServer.clientEnabled && NetClock.synced(); }

    private boolean ready(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.getConnection() != null && RobloxServer.clientServerFeatures && ClientPlayNetworking.canSend(NetOwnPayloads.Hello.TYPE);
    }

    private void receive(Minecraft mc, PartStatePayload payload) {
        if (mc.level == null || mc.player == null) return;
        received += payload.entries().size();
        double now = NetClock.server();
        for (var e : payload.entries()) {
            if (!(mc.level.getEntity(e.id()) instanceof PhysicsPartEntity part)) continue;
            if (payload.takeover()) {
                takeovers.put(e.id(), e);
                if (part.netown.owned && part.body != null) applyState(part, e);
                continue;
            }
            if (part.netown.owned) continue;
            if (!part.netown.streamed) {
                part.netown.streamed = true;
                com.roblocraft.client.StaticParts.demote(part);
                if (!part.netown.buffer.seeded()) part.netown.buffer.seed(part.getX(), part.getY(), part.getZ(), part.currentRotation());
            }
            if ((e.flags() & PartStatePayload.DISCONTINUITY) != 0) part.netown.buffer.seed(e.x(), e.y(), e.z(), new Quaternionf(e.qx(), e.qy(), e.qz(), e.qw()));
            part.netown.buffer.push(payload.stamp() - e.age(), now, e.x(), e.y(), e.z(), new Quaternionf(e.qx(), e.qy(), e.qz(), e.qw()), e.vx(), e.vy(), e.vz(), e.sleeping());
        }
    }

    private void applyState(PhysicsPartEntity part, PartStatePayload.Entry e) {
        var body = part.body;
        body.position.set(e.x(), e.y(), e.z());
        body.orientation.set(e.qx(), e.qy(), e.qz(), e.qw()).normalize();
        body.refresh();
        body.linearVelocity.set(e.vx(), e.vy(), e.vz());
        body.angularVelocity.set(e.wx(), e.wy(), e.wz());
        if (e.sleeping()) world.settle(body); else world.wake(body);
        body.linearVelocity.set(e.sleeping() ? 0 : e.vx(), e.sleeping() ? 0 : e.vy(), e.sleeping() ? 0 : e.vz());
        body.angularVelocity.set(e.sleeping() ? 0 : e.wx(), e.sleeping() ? 0 : e.wy(), e.sleeping() ? 0 : e.wz());
        takeovers.remove(part.getId());
    }

    private void tick(Minecraft mc) {
        if (!ready(mc)) { if (level != null) reset(); return; }
        if (!hello) { ClientPlayNetworking.send(new NetOwnPayloads.Hello(NetOwn.PROTOCOL, !mc.hasSingleplayerServer())); hello = true; }
        ticks++;
        if (ticks % 20 == 1 && !mc.hasSingleplayerServer()) ClientPlayNetworking.send(new NetOwnPayloads.ClockPing(NetClock.local()));
        if (mc.level != level) { reset(); level = mc.level; }
        parts.clear();
        boolean simulate = simulating(mc);
        var dynamic = com.roblocraft.client.ClientEntities.dynamicParts();
        for (int i = 0; i < dynamic.size(); i++) { var part = dynamic.get(i); if (!part.isRemoved()) parts.add(part); }
        double now = NetClock.server();
        if (!simulate && wasSimulating) reset2();
        wasSimulating = simulate;
        if (simulate) simulate(mc, now);
        drawStreamed(now);
    }

    private void reset2() {
        for (var part : inWorld.values()) part.body = null;
        inWorld.clear();
        for (var part : owned.values()) release(part);
        owned.clear();
        world = null;
        voxels = null;
    }

    private void drawStreamed(double now) {
        double[] p = new double[3];
        Quaternionf q = new Quaternionf();
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            var net = part.netown;
            if (!net.streamed || net.owned) continue;
            if (!net.buffer.sample(now)) continue;
            p[0] = net.buffer.x; p[1] = net.buffer.y; p[2] = net.buffer.z;
            q.set(net.buffer.rotation);
            net.applyOffset(p, q);
            part.applyPose(p[0], p[1], p[2], q, net.buffer.sleeping);
        }
    }

    private void release(PhysicsPartEntity part) {
        var net = part.netown;
        net.owned = false;
        part.body = null;
        sleepingSent.remove(part.getId());
        if (part.owner() >= 0) { net.streamed = true; net.buffer.seed(part.getX(), part.getY(), part.getZ(), part.currentRotation()); }
    }

    private void simulate(Minecraft mc, double now) {
        int me = mc.player.getId();
        ownedList.clear();
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            if (part.owner() == me && !part.anchored) ownedList.add(part);
        }

        if (!owned.isEmpty()) {
            var iterator = owned.int2ObjectEntrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                var part = entry.getValue();
                if (part.isRemoved() || part.owner() != me || part.anchored) {
                    if (world != null && part.body != null) world.remove(part.body);
                    inWorld.remove(entry.getIntKey());
                    release(part);
                    iterator.remove();
                }
            }
        }
        if (ownedList.isEmpty()) {
            if (world != null) { for (var part : inWorld.values()) part.body = null; inWorld.clear(); world = null; voxels = null; jointSignature = 0; }
            adjustRadius(mc, 0);
            lastOwnerCount = 0;
            return;
        }
        if (world == null) buildWorld();
        long start = System.nanoTime();
        for (int i = 0; i < ownedList.size(); i++) adopt(ownedList.get(i), now);
        syncProxies();
        refreshJoints();
        wakeSleepers();
        push();
        world.tick();
        separate(mc);
        double ms = (System.nanoTime() - start) / 1e6;
        stepMs = ms;
        stepAverage += .1 * (ms - stepAverage);
        draw();
        send(mc, now);
        adjustRadius(mc, ownedList.size());
        lastOwnerCount = ownedList.size();
    }

    private void buildWorld() {
        for (var part : inWorld.values()) part.body = null;
        inWorld.clear();
        voxels = new SectionVoxelCache(level, false);
        world = new PhysicsWorld(voxels);
        world.setGravity(com.roblocraft.luau.mc.WorldGravity.get(level));
        jointSignature = 0;
    }

    private void adopt(PhysicsPartEntity part, double now) {
        int id = part.getId();
        if (owned.containsKey(id) && part.body != null && inWorld.get(id) == part) { part.body.anchored = false; return; }
        var shown = part.currentPose();
        var shownRotation = part.currentRotation();
        if (part.body != null && world.bodies().contains(part.body)) world.remove(part.body);
        part.body = null;
        part.attach();
        var body = part.body;
        var takeover = takeovers.remove(id);
        if (takeover != null) {
            body.position.set(takeover.x(), takeover.y(), takeover.z());
            body.orientation.set(takeover.qx(), takeover.qy(), takeover.qz(), takeover.qw()).normalize();
            body.refresh();
            body.anchored = false;
            body.linearVelocity.set(takeover.vx(), takeover.vy(), takeover.vz());
            body.angularVelocity.set(takeover.wx(), takeover.wy(), takeover.wz());
            body.sleeping = takeover.sleeping();
            if (body.sleeping) { body.linearVelocity.zero(); body.angularVelocity.zero(); }
            takeoverCount++;
        } else {
            body.anchored = false;
            body.sleeping = part.sleeping();
        }
        body.canCollide = part.canCollide();
        body.hulls = part.hullShapes();
        body.refresh();
        world.add(body);
        inWorld.put(id, part);
        owned.put(id, part);
        part.netown.owned = true;
        part.netown.streamed = false;
        part.netown.buffer.clear();
        sleepingSent.remove(id);
        part.netown.blend(shown.x, shown.y, shown.z, shownRotation, body.position.x, body.position.y, body.position.z, new Quaternionf((float) body.orientation.x, (float) body.orientation.y, (float) body.orientation.z, (float) body.orientation.w));
    }

    private static final net.minecraft.world.level.entity.EntityTypeTest<net.minecraft.world.entity.Entity, PhysicsPartEntity> PARTS = net.minecraft.world.level.entity.EntityTypeTest.forClass(PhysicsPartEntity.class);
    private final java.util.ArrayList<PhysicsPartEntity> near = new java.util.ArrayList<>();
    private int proxyStamp;

    private void syncProxies() {
        double range = 20;
        int stamp = ++proxyStamp;
        near.clear();
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for (int j = 0; j < ownedList.size(); j++) {
            var b = ownedList.get(j).body;
            if (b == null) continue;
            minX = Math.min(minX, b.position.x); minY = Math.min(minY, b.position.y); minZ = Math.min(minZ, b.position.z);
            maxX = Math.max(maxX, b.position.x); maxY = Math.max(maxY, b.position.y); maxZ = Math.max(maxZ, b.position.z);
        }
        if (maxX - minX <= range && maxY - minY <= range && maxZ - minZ <= range) {
            level.getEntities(PARTS, new net.minecraft.world.phys.AABB(minX - range, minY - range, minZ - range, maxX + range, maxY + range, maxZ + range), part -> {
                if (part.isRemoved() || !part.canCollide() || owned.containsKey(part.getId())) return false;
                double px = part.getX(), py = part.getY(), pz = part.getZ();
                for (int j = 0; j < ownedList.size(); j++) {
                    var b = ownedList.get(j).body;
                    if (b == null) continue;
                    double dx = px - b.position.x, dy = py - b.position.y, dz = pz - b.position.z;
                    if (dx * dx + dy * dy + dz * dz >= range * range) continue;
                    part.proxySeen = stamp;
                    near.add(part);
                    break;
                }
                return false;
            });
        } else for (int j = 0; j < ownedList.size(); j++) {
            var b = ownedList.get(j).body;
            if (b == null) continue;
            double bx = b.position.x, by = b.position.y, bz = b.position.z;
            level.getEntities(PARTS, new net.minecraft.world.phys.AABB(bx - range, by - range, bz - range, bx + range, by + range, bz + range), part -> {
                if (part.proxySeen == stamp || part.isRemoved() || !part.canCollide() || owned.containsKey(part.getId())) return false;
                double dx = part.getX() - bx, dy = part.getY() - by, dz = part.getZ() - bz;
                if (dx * dx + dy * dy + dz * dz >= range * range) return false;
                part.proxySeen = stamp;
                near.add(part);
                return false;
            });
        }
        var stale = inWorld.int2ObjectEntrySet().iterator();
        while (stale.hasNext()) {
            var entry = stale.next();
            var part = entry.getValue();
            if (part.proxySeen == stamp || owned.containsKey(entry.getIntKey())) continue;
            if (part.body != null) world.remove(part.body);
            part.body = null;
            proxyPose.remove(entry.getIntKey());
            stale.remove();
        }
        for (int i = 0; i < near.size(); i++) {
            var part = near.get(i);
            int id = part.getId();
            if (inWorld.get(id) != part) {
                part.body = null;
                part.attach();
                part.body.anchored = true;
                part.body.sleeping = false;
                world.add(part.body);
                inWorld.put(id, part);
                proxyPose.remove(id);
            }
            var body = part.body;
            var pos = part.currentPose();
            var rotation = part.currentRotation();
            double[] last = proxyPose.get(id);
            boolean fresh = last == null;
            if (fresh) { last = new double[]{pos.x, pos.y, pos.z, 0, rotation.x, rotation.y, rotation.z, rotation.w}; proxyPose.put(id, last); }
            boolean moved = Math.abs(last[0] - pos.x) + Math.abs(last[1] - pos.y) + Math.abs(last[2] - pos.z) > 1e-4;
            boolean turned = Math.abs(last[4] - rotation.x) + Math.abs(last[5] - rotation.y) + Math.abs(last[6] - rotation.z) + Math.abs(last[7] - rotation.w) > 1e-6;
            if (!fresh && !moved && !turned && last[3] == 0 && body.canCollide == part.canCollide()) continue;
            last[4] = rotation.x; last[5] = rotation.y; last[6] = rotation.z; last[7] = rotation.w;
            body.linearVelocity.set((pos.x - last[0]) * 20, (pos.y - last[1]) * 20, (pos.z - last[2]) * 20);
            body.position.set(pos.x, pos.y, pos.z);
            body.orientation.set(rotation.x, rotation.y, rotation.z, rotation.w);
            body.refresh();
            body.anchored = true;
            body.canCollide = part.canCollide();
            last[0] = pos.x; last[1] = pos.y; last[2] = pos.z; last[3] = moved ? 1 : 0;
        }

        var iterator = inWorld.int2ObjectEntrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!entry.getValue().isRemoved() || owned.containsKey(entry.getIntKey())) continue;
            if (entry.getValue().body != null) world.remove(entry.getValue().body);
            entry.getValue().body = null;
            proxyPose.remove(entry.getIntKey());
            iterator.remove();
        }
    }

    private void refreshJoints() {
        long signature = 17;
        for (int i = 0; i < ownedList.size(); i++) signature = signature * 31 + ownedList.get(i).getId() * 7919L + ownedList.get(i).buildingRevision();
        if (signature == jointSignature) return;
        jointSignature = signature;
        world.clearJoints();
        Map<UUID, PhysicsPartEntity> byUuid = new HashMap<>();
        for (var part : ownedList) byUuid.put(part.getUUID(), part);
        for (var part : ownedList) {
            ListTag edges = F3xJoints.links(part);
            part.body.jointIncomplete = false;
            for (int i = 0; i < edges.size(); i++) {
                CompoundTag edge = edges.getCompound(i);
                if (!edge.hasUUID("Peer")) continue;
                var peer = byUuid.get(edge.getUUID("Peer"));
                if (peer == null) { part.body.jointIncomplete = true; continue; }
                ListTag reverse = F3xJoints.links(peer);
                boolean reciprocal = false;
                for (int j = 0; j < reverse.size() && !reciprocal; j++) { var back = reverse.getCompound(j); reciprocal = back.hasUUID("Peer") && back.getUUID("Peer").equals(part.getUUID()); }
                if (reciprocal && part.getUUID().compareTo(peer.getUUID()) < 0) {
                    var offset = new Vector3d(edge.getDouble("X"), edge.getDouble("Y"), edge.getDouble("Z")).mul(.36);
                    var rotation = new Quaterniond(edge.getDouble("QX"), edge.getDouble("QY"), edge.getDouble("QZ"), edge.getDouble("QW"));
                    if (offset.isFinite() && Double.isFinite(rotation.lengthSquared()) && rotation.lengthSquared() > 1e-12) world.weld(part.body, peer.body, offset, rotation);
                }
            }
        }
    }

    private void wakeSleepers() {
        for (int i = 0; i < ownedList.size(); i++) {
            var sleeper = ownedList.get(i).body;
            if (sleeper == null || !sleeper.sleeping) continue;
            var box = sleeper.bounds().expand(.05);
            for (var entry : proxyPose.int2ObjectEntrySet()) {
                if (entry.getValue()[3] == 0) continue;
                var proxy = inWorld.get(entry.getIntKey());
                if (proxy == null || proxy.body == null) continue;
                var other = proxy.body.bounds();
                if (other.maxX() >= box.minX() && other.minX() <= box.maxX() && other.maxY() >= box.minY() && other.minY() <= box.maxY() && other.maxZ() >= box.minZ() && other.minZ() <= box.maxZ()) { world.wake(sleeper); break; }
            }
        }
    }

    private void push() {
        living.clear();
        var player = Minecraft.getInstance().player;
        for (Entity entity : com.roblocraft.client.ClientEntities.others()) {
            if (entity instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && l.distanceToSqr(player) < 48 * 48) living.add(l);
        }
        if (living.isEmpty()) return;
        for (int i = 0; i < ownedList.size(); i++) {
            var part = ownedList.get(i);
            var body = part.body;
            if (body == null || part.anchored || !part.canCollide() || body.frozen) continue;
            var box = body.bounds();
            for (int j = 0; j < living.size(); j++) {
                var entity = living.get(j);
                var other = entity.getBoundingBox();
                if (other.maxX <= box.minX() - .03 || other.minX >= box.maxX() + .03 || other.maxY <= box.minY() - .03 || other.minY >= box.maxY() + .03 || other.maxZ <= box.minZ() - .03 || other.minZ >= box.maxZ() + .03) continue;
                double x = entity.getX() - body.position.x, z = entity.getZ() - body.position.z;
                if (Math.hypot(x, z) < .01) continue;
                double vx = entity.getDeltaMovement().x, vz = entity.getDeltaMovement().z;
                double sx = entity.getX() - entity.xo, sz = entity.getZ() - entity.zo;
                if (sx * sx + sz * sz > vx * vx + vz * vz) { vx = sx; vz = sz; }
                if (vx * vx + vz * vz > .0004) world.applyImpulse(body, vx * body.mass * 4, 0, vz * body.mass * 4, body.position.x, body.position.y, body.position.z);
            }
        }
    }

    private void separate(Minecraft mc) {
        var player = mc.player;
        if (player == null) return;
        double x = player.getX(), y = player.getY(), z = player.getZ();
        var box = player.getBoundingBox();
        boolean moved = false;
        for (int i = 0; i < ownedList.size(); i++) {
            var part = ownedList.get(i);
            var body = part.body;
            if (body == null || !part.canCollide() || body.frozen || body.anchored) continue;
            if (!(part.f3x() || part.anchored || body.sleeping || body.linearVelocity.length() < 1)) continue;
            var b = body.bounds();
            if (box.maxX <= b.minX() || box.minX >= b.maxX() || box.maxY <= b.minY() || box.minY >= b.maxY() || box.maxZ <= b.minZ() || box.minZ >= b.maxZ()) continue;
            double lx = box.maxX - b.minX(), rx = b.maxX() - box.minX;
            double ly = box.maxY - b.minY(), ry = b.maxY() - box.minY;
            double lz = box.maxZ - b.minZ(), rz = b.maxZ() - box.minZ;
            double dx = lx < rx ? -lx : rx, dy = ly < ry ? -ly : ry, dz = lz < rz ? -lz : rz;
            double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
            double mx = 0, my = 0, mz = 0;
            if (ax <= ay && ax <= az) mx = dx;
            else if (ay <= az) my = dy;
            else mz = dz;
            x += mx; y += my; z += mz;
            box = box.move(mx, my, mz);
            moved = true;
        }
        if (moved) player.setPos(x, y, z);
    }

    private void draw() {
        double[] p = new double[3];
        Quaternionf q = new Quaternionf();
        for (int i = 0; i < ownedList.size(); i++) {
            var part = ownedList.get(i);
            var body = part.body;
            if (body == null) continue;
            p[0] = body.position.x; p[1] = body.position.y; p[2] = body.position.z;
            q.set((float) body.orientation.x, (float) body.orientation.y, (float) body.orientation.z, (float) body.orientation.w);
            part.netown.applyOffset(p, q);
            part.applyPose(p[0], p[1], p[2], q, body.sleeping);
        }
    }

    private void send(Minecraft mc, double now) {
        if (ownedList.isEmpty() || !ClientPlayNetworking.canSend(PartStatePayload.TYPE)) return;
        if ((ticks & 3) == 3) return;
        var channel = ((com.roblocraft.mixin.client.ConnectionAccess) mc.getConnection().getConnection()).robloxChannel();
        if (channel != null && !channel.isWritable()) { skippedUnwritable++; return; }
        int n = ownedList.size();
        List<PartStatePayload.Entry> entries = new ArrayList<>();
        int bytes = 16;
        long stamp = (long) now;
        int visited = 0;
        int packets = 0, awake = 0;
        for (int i = 0; i < n; i++) { var b = ownedList.get(i).body; if (b != null && !b.sleeping) awake++; }
        if (ticks % NetOwn.ADAPT_TICKS == 0) {
            double health = channel == null ? 1 : Math.max(0, Math.min(1, channel.bytesBeforeUnwritable() / 65536.0));
            if (health <= NetOwn.HEALTH_LOW && packetsPerStep > 1) packetsPerStep--;
            else if (health >= NetOwn.HEALTH_HIGH && sentPackets > 0 && (double) packetsPerStep * (sentItems / Math.max(1, sentPackets)) < awake) packetsPerStep = Math.min(4, packetsPerStep + 1);
        }
        if (cursor >= n) cursor = 0;
        while (visited < n && packets < packetsPerStep) {
            var part = ownedList.get((cursor + visited) % n);
            visited++;
            var body = part.body;
            if (body == null) continue;
            boolean report = !body.sleeping || !sleepingSent.contains(part.getId());
            if (!report) continue;
            if (body.sleeping) sleepingSent.add(part.getId()); else sleepingSent.remove(part.getId());
            var entry = new PartStatePayload.Entry(part.getId(), body.position.x, body.position.y, body.position.z, (float) body.orientation.x, (float) body.orientation.y, (float) body.orientation.z, (float) body.orientation.w,
                (float) body.linearVelocity.x, (float) body.linearVelocity.y, (float) body.linearVelocity.z, (float) body.angularVelocity.x, (float) body.angularVelocity.y, (float) body.angularVelocity.z, body.sleeping ? PartStatePayload.SLEEPING : 0, 0);
            int size = PartStatePayload.size(entry);
            if (!entries.isEmpty() && bytes + size > NetOwn.PACKET_BYTES) {
                flush(stamp, entries, bytes);
                entries = new ArrayList<>();
                bytes = 16;
                packets++;
                if (packets >= packetsPerStep) { visited--; break; }
            }
            entries.add(entry);
            bytes += size;
        }
        cursor = (cursor + visited) % Math.max(1, n);
        if (!entries.isEmpty()) flush(stamp, entries, bytes);
    }

    private void flush(long stamp, List<PartStatePayload.Entry> entries, int bytes) {
        ClientPlayNetworking.send(new PartStatePayload(stamp, false, entries));
        sentItems += entries.size();
        sentPackets++;
        sentBytes += bytes;
    }

    private void adjustRadius(Minecraft mc, int ownedCount) {
        if (ticks % NetOwn.RADIUS_ADJUST_TICKS != 0) return;
        double duty = stepAverage / 50.0;
        double next = radius;
        boolean fpsOk = mc.getFps() > NetOwn.FPS_OK;
        if (!fpsOk || duty > NetOwn.DUTY_LIMIT) next = radius * NetOwn.RADIUS_SHRINK;
        else if (duty < NetOwn.DUTY_LOW) next = radius * NetOwn.RADIUS_GROW;
        next = Math.max(NetOwn.MIN_RADIUS, Math.min(NetOwn.MAX_RADIUS, next));
        if (next == radius) return;
        radius = next;
        if (ClientPlayNetworking.canSend(NetOwnPayloads.SimRadius.TYPE)) ClientPlayNetworking.send(new NetOwnPayloads.SimRadius((float) radius));
    }

    public String describe() {
        return "owned=" + owned.size() + " world=" + inWorld.size() + " radius=" + String.format("%.2f", radius) + " stepMs=" + String.format("%.2f", stepMs) + " sent=" + sentItems + "/" + sentPackets + " bytes=" + sentBytes
            + " received=" + received + " takeovers=" + takeoverCount + " rtt=" + String.format("%.1f", NetClock.rtt()) + " synced=" + NetClock.synced();
    }

    public int ownedCount() { return owned.size(); }
    public double radius() { return radius; }
}
