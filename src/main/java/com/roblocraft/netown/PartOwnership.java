package com.roblocraft.netown;

import com.roblocraft.RobloxServer;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsPartManager;
import com.roblocraft.physics.RigidBox;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Quaterniond;
import java.util.*;

public final class PartOwnership {
    private static final boolean LOG = Boolean.getBoolean("roblocraft.net.log");
    private final PhysicsPartManager manager;
    private final ServerLevel level;

    private final LinkedHashSet<PhysicsPartEntity> remote = new LinkedHashSet<>();
    private final Map<UUID, Sent> relays = new HashMap<>();
    private long lastTick;
    public long assigned, taken, relayedItems, relayedPackets, relayedBytes, wokenNeighbours;

    public PartOwnership(PhysicsPartManager manager, ServerLevel level) { this.manager = manager; this.level = level; }

    private record Client(ServerPlayer player, NetOwnServer.Info info, double x, double z, double radius) {
        double distanceSq(double px, double pz) { double dx = px - x, dz = pz - z; return dx * dx + dz * dz; }

        double relativeError(double px, double pz) { return distanceSq(px, pz) / (radius * radius); }

        boolean inRange(double px, double pz, double slop) { double r = radius * slop; return distanceSq(px, pz) < r * r; }
    }

    public boolean remote(PhysicsPartEntity part) { return part.remoteOwned(); }
    public int remoteCount() { return remote.size(); }

    public void tick(long tick) {
        lastTick = tick;
        if (tick % NetOwn.OWNER_JOB_TICKS != 0) return;
        List<Client> clients = clients();
        if (clients.isEmpty()) {
            if (!remote.isEmpty()) for (var part : new ArrayList<>(remote)) take(group(part), tick, 0);
            return;
        }
        Map<PhysicsPartEntity, List<PhysicsPartEntity>> groups = groups();
        var linked = manager.world.linkedBodies();
        for (var group : groups.values()) evaluate(group, clients, tick, linked);
    }

    private List<Client> clients() {
        List<Client> result = null;
        for (ServerPlayer player : level.players()) {
            var info = NetOwnServer.info(player);
            if (info == null || !info.simulate || !player.isAlive() || player.isSpectator() || !RobloxServer.enabled(player)) continue;
            double radius = Math.max(NetOwn.MIN_RADIUS, Math.min(NetOwn.MAX_RADIUS, info.radius));
            if (result == null) result = new ArrayList<>(4);
            result.add(new Client(player, info, player.getX(), player.getZ(), radius));
        }
        return result == null ? List.of() : result;
    }

    private Map<PhysicsPartEntity,List<PhysicsPartEntity>> groups(){
        var assemblies=new LinkedHashMap<com.roblocraft.physics.RigidBox,List<PhysicsPartEntity>>();
        for(var part:manager.parts())if(part.body!=null&&!part.isRemoved())assemblies.computeIfAbsent(part.body.assemblyBody(),k->new ArrayList<>()).add(part);
        var result=new LinkedHashMap<PhysicsPartEntity,List<PhysicsPartEntity>>();
        for(var group:assemblies.values())result.put(group.get(0),group);
        return result;
    }

    private List<PhysicsPartEntity> group(PhysicsPartEntity part){
        if(part.body==null)return List.of(part);
        var body=part.body.assemblyBody();
        if(body==part.body)return List.of(part);
        var result=new ArrayList<PhysicsPartEntity>();
        for(var peer:manager.parts())if(peer.body!=null&&!peer.isRemoved()&&peer.body.assemblyBody()==body)result.add(peer);
        return result;
    }

    private void evaluate(List<PhysicsPartEntity> group, List<Client> clients, long tick, Set<RigidBox> linked) {
        var root = group.get(0);
        for (var part : group) if (part.getId() < root.getId()) root = part;
        int owner = root.owner();
        boolean fixed = false;
        for (var part : group) fixed |= part.anchored || part.body.limitFrozen || linked.contains(part.body);
        if (fixed || root.netown.holdUntil > tick) { if (owner >= 0 || anyRemote(group)) take(group, tick, 0); return; }
        Client current = owner >= 0 ? byEntity(clients, owner) : null;
        if (root.netown.manualOwner >= 0) {
            Client manual = byEntity(clients, root.netown.manualOwner);
            if (manual != null) { if (owner != manual.player.getId()) assign(group, manual, tick); return; }
            root.netown.manualOwner = -1;
        }
        if (owner >= 0 && current == null) { take(group, tick, 0); owner = -1; }
        var pos = root.body.position;
        double px = pos.x, pz = pos.z;
        if (current != null && !current.info.overloaded && group.size() == 1 && root.body.linearVelocity.length() >= NetOwn.PROJECTILE_SPEED) return;
        Client closest = null;
        double best = 1e20;
        for (var client : clients) {
            double error = client.relativeError(px, pz);
            if (error < best) { best = error; closest = client; if (error == 0) break; }
        }
        boolean currentOk = current != null && current.inRange(px, pz, NetOwn.SERVER_SLOP);
        boolean closestOk = closest != null && closest != current && tick >= root.netown.switchAfter && closest.inRange(px, pz, NetOwn.SERVER_SLOP);
        if (currentOk) {
            if (closestOk && tick >= root.netown.handoffAfter && closerToOther(px, pz, current, closest)) assign(group, closest, tick);
            return;
        }
        if (closestOk) assign(group, closest, tick);
        else if (owner >= 0) take(group, tick, 0);
    }

    private boolean anyRemote(List<PhysicsPartEntity> group) { for (var part : group) if (part.remoteOwned()) return true; return false; }

    private static Client byEntity(List<Client> clients, int id) { for (var client : clients) if (client.player.getId() == id) return client; return null; }

    private static boolean closerToOther(double px, double pz, Client owner, Client other) {
        if (owner.x == other.x && owner.z == other.z) return false;
        double own = Math.sqrt(owner.distanceSq(px, pz)), theirs = Math.sqrt(other.distanceSq(px, pz));
        return own - theirs > NetOwn.HANDOFF_MARGIN + owner.radius * (NetOwn.SERVER_SLOP - 1);
    }

    private void assign(List<PhysicsPartEntity> group, Client client, long tick) {
        var entries = new ArrayList<PartStatePayload.Entry>(group.size());
        double now = NetClock.server();
        for (var part : group) {
            part.setOwner(client.player.getId());
            part.netown.switchAfter = tick + NetOwn.SWITCH_DELAY_TICKS;
            part.netown.handoffAfter = tick + NetOwn.HANDOFF_DWELL_TICKS;
            part.netown.acceptedAt = Double.NaN;
            part.netown.stamp = now;
            part.netown.version++;
            part.netown.sleepingReported = part.body.sleeping;
            part.body.anchored = true;
            remote.add(part);
            entries.add(entry(part, 0));
        }
        assigned++;
        if (LOG) com.roblocraft.Roblocraft.LOGGER.info("[NetOwn] t={} assign parts={} to={}", tick, group.size() == 1 ? String.valueOf(group.get(0).getId()) : group.get(0).getId() + "+" + (group.size() - 1), client.player.getGameProfile().getName());
        if (client.player.connection != null) ServerPlayNetworking.send(client.player, new PartStatePayload((long) now, true, entries));
    }

    private void take(List<PhysicsPartEntity> group, long tick, int hold) {
        for (var part : group) {
            if (hold > 0) part.netown.holdUntil = Math.max(part.netown.holdUntil, tick + hold);
            if (!part.remoteOwned()) continue;
            part.setOwner(-1);
            part.netown.switchAfter = tick + NetOwn.SWITCH_DELAY_TICKS;
            part.netown.acceptedAt = Double.NaN;
            part.netown.version++;
            remote.remove(part);
            if (part.body != null) {
                part.body.anchored = part.anchored;
                if (!part.netown.sleepingReported && !part.body.limitFrozen) part.body.wake();
            }
            taken++;
            if (LOG) com.roblocraft.Roblocraft.LOGGER.info("[NetOwn] t={} take part={} hold={}", tick, part.getId(), hold);
        }
    }

    public void freeze(PhysicsPartEntity part){take(List.of(part),level.getGameTime(),0);}

    public void claim(PhysicsPartEntity part, int ticks) {
        if (!part.remoteOwned()) return;
        take(group(part), level.getGameTime(), ticks);
    }

    public void claim(PhysicsPartEntity part) { claim(part, NetOwn.SERVER_HOLD_TICKS); }

    public void hold(PhysicsPartEntity part, int ticks) {
        long tick = level.getGameTime();
        part.netown.holdUntil = Math.max(part.netown.holdUntil, tick + ticks);
        if (part.remoteOwned()) take(group(part), tick, ticks);
    }

    public void forget(PhysicsPartEntity part) { remote.remove(part); }

    public void dropPlayer(ServerPlayer player) {
        relays.remove(player.getUUID());
        if (remote.isEmpty()) return;
        for (var part : new ArrayList<>(remote)) if (part.owner() == player.getId()) take(group(part), lastTick, 0);
    }

    private static boolean sane(PartStatePayload.Entry e) {
        if (!e.finite()) return false;
        double v = Math.sqrt((double) e.vx() * e.vx() + (double) e.vy() * e.vy() + (double) e.vz() * e.vz());
        double w = Math.sqrt((double) e.wx() * e.wx() + (double) e.wy() * e.wy() + (double) e.wz() * e.wz());
        return v <= NetOwn.MAX_SPEED * 1.5 && w <= NetOwn.MAX_ANGULAR * 1.5;
    }

    public void accept(ServerPlayer player, NetOwnServer.Info info, PartStatePayload payload) {
        long wall = System.nanoTime();
        if (wall - info.windowStart > 1_000_000_000L) { info.windowStart = wall; info.packets = 0; info.items = 0; }
        int size = payload.entries().size();
        if (++info.packets > NetOwn.MAX_PACKETS_PER_SECOND || (info.items += size) > NetOwn.MAX_ITEMS_PER_SECOND || size > NetOwn.MAX_ITEMS_PER_PACKET || payload.takeover()) { info.dropped++; return; }
        double now = NetClock.server();
        double stamp = payload.stamp();
        if (Math.abs(stamp - now) > NetOwn.STAMP_WINDOW_MS) { info.dropped++; return; }
        long tick = level.getGameTime();
        double radius = Math.max(NetOwn.MIN_RADIUS, Math.min(NetOwn.MAX_RADIUS, info.radius)) * NetOwn.CLIENT_SLOP + NetOwn.RANGE_SLACK;
        Quaterniond q = new Quaterniond();
        for (var e : payload.entries()) {
            if (!(level.getEntity(e.id()) instanceof PhysicsPartEntity part) || part.isRemoved() || part.owner() != player.getId() || part.body == null || part.anchored) { info.rejected++; continue; }
            if (!sane(e)) { info.rejected++; violation(part, tick); continue; }
            var body = part.body;
            double dt = Double.isNaN(part.netown.acceptedAt) ? .25 : Math.min(1, Math.max(.05, (now - part.netown.acceptedAt) / 1000));
            double dx = e.x() - body.position.x, dy = e.y() - body.position.y, dz = e.z() - body.position.z;
            double speed = Math.sqrt((double) e.vx() * e.vx() + (double) e.vy() * e.vy() + (double) e.vz() * e.vz());
            double limit = Math.max(NetOwn.MAX_SPEED, speed * 1.5) * dt + NetOwn.TELEPORT_SLACK;
            double reach = radius + speed * .5;
            double ox = e.x() - player.getX(), oz = e.z() - player.getZ();
            if (dx * dx + dy * dy + dz * dz > limit * limit || ox * ox + oz * oz > reach * reach || e.y() < level.getMinBuildHeight() - 64 || e.y() > level.getMaxBuildHeight() + 512 || !level.getWorldBorder().isWithinBounds(e.x(), e.z())) {
                info.rejected++;
                violation(part, tick);
                continue;
            }
            q.set(e.qx(), e.qy(), e.qz(), e.qw());
            if (!(q.lengthSquared() > 1e-9)) { info.rejected++; continue; }
            q.normalize();
            body.position.set(e.x(), e.y(), e.z());
            body.orientation.set(q);
            body.refresh();
            if (e.sleeping()) { body.linearVelocity.zero(); body.angularVelocity.zero(); body.sleeping = true; }
            else { body.sleeping = false; body.linearVelocity.set(e.vx(), e.vy(), e.vz()); body.angularVelocity.set(e.wx(), e.wy(), e.wz()); }
            part.netown.stamp = stamp - e.age();
            part.netown.acceptedAt = now;
            part.netown.sleepingReported = e.sleeping();
            part.netown.version++;
            info.accepted++;
        }
    }

    private void violation(PhysicsPartEntity part, long tick) {
        if (tick - part.netown.violationStart > NetOwn.VIOLATION_WINDOW_TICKS) { part.netown.violationStart = tick; part.netown.violations = 0; }
        if (LOG) com.roblocraft.Roblocraft.LOGGER.info("[NetOwn] t={} violation part={} count={}", tick, part.getId(), part.netown.violations + 1);
        if (++part.netown.violations >= NetOwn.MAX_VIOLATIONS) { part.netown.violations = 0; claim(part); }
    }

    private static final class Sent {
        final Int2ObjectOpenHashMap<double[]> parts = new Int2ObjectOpenHashMap<>();
        final Int2ObjectOpenHashMap<Quaterniond> rotations = new Int2ObjectOpenHashMap<>();
        final Int2ObjectOpenHashMap<long[]> versions = new Int2ObjectOpenHashMap<>();
    }

    private record Nugget(PhysicsPartEntity part, double error) {}

    private final Quaterniond rotationA = new Quaterniond(), rotationB = new Quaterniond();

    private void wakeNeighbours() {
        if (remote.isEmpty()) return;
        for (var moving : remote) {
            if (moving.netown.sleepingReported || moving.body == null) continue;
            var box = moving.getBoundingBox().inflate(.05);
            for (var other : manager.parts()) {
                if (other.body == null || !other.body.sleeping || other.body.anchored || other.remoteOwned() || !other.canCollide() || !other.getBoundingBox().intersects(box)) continue;
                manager.world.wake(other.body);
                wokenNeighbours++;
            }
        }
    }

    public void relay(long tick) {
        if (remote.isEmpty()) { if (!relays.isEmpty() && tick % 200 == 0) relays.clear(); return; }
        if ((tick & 3) == 3) return;
        wakeNeighbours();
        for (ServerPlayer player : level.players()) {
            var info = NetOwnServer.info(player);
            if (info == null || !info.relay || player.connection == null) continue;
            var sent = relays.computeIfAbsent(player.getUUID(), id -> new Sent());
            List<Nugget> nuggets = null;
            double fx = player.getX(), fy = player.getY(), fz = player.getZ();
            for (var part : remote) {
                if (part.owner() == player.getId() || part.body == null || part.netown.version == 0 || !part.trackedBy(player)) continue;
                long[] version = sent.versions.get(part.getId());
                if (version != null && version[0] == part.netown.version) continue;
                var body = part.body;
                double error;
                double[] last = sent.parts.get(part.getId());
                if (last == null) error = Double.MAX_VALUE;
                else {
                    rotationA.set(body.orientation);
                    rotationB.set(sent.rotations.get(part.getId()));
                    double stud = NetOwn.STUD;
                    double dx = fx - body.position.x, dy = fy - body.position.y, dz = fz - body.position.z;
                    error = PoseError.error((body.position.x - last[0]) / stud, (body.position.y - last[1]) / stud, (body.position.z - last[2]) / stud, PoseError.sumDeltaAxis(rotationA, rotationB), body.radius / stud, (dx * dx + dy * dy + dz * dz) / (stud * stud));
                }
                if (nuggets == null) nuggets = new ArrayList<>();
                nuggets.add(new Nugget(part, error));
            }
            if (nuggets == null) continue;
            nuggets.sort((a, b) -> Double.compare(b.error, a.error));
            var entries = new ArrayList<PartStatePayload.Entry>();
            int bytes = 16;
            double newest = 0;
            for (var nugget : nuggets) if (nugget.part.netown.stamp > newest) newest = nugget.part.netown.stamp;
            for (var nugget : nuggets) {
                var part = nugget.part;
                var entry = entry(part, (int) Math.max(0, Math.min(2000, newest - part.netown.stamp)));
                int size = PartStatePayload.size(entry);
                if (!entries.isEmpty() && bytes + size > NetOwn.PACKET_BYTES) break;
                bytes += size;
                entries.add(entry);
                var body = part.body;
                sent.parts.put(part.getId(), new double[]{body.position.x, body.position.y, body.position.z});
                sent.rotations.put(part.getId(), new Quaterniond(body.orientation));
                sent.versions.put(part.getId(), new long[]{part.netown.version});
            }
            ServerPlayNetworking.send(player, new PartStatePayload((long) Math.ceil(newest), false, entries));
            relayedItems += entries.size();
            relayedPackets++;
            relayedBytes += bytes;
        }
        if (LOG && tick % 100 == 0) com.roblocraft.Roblocraft.LOGGER.info("[NetOwn] t={} {}", tick, describe());
        if (tick % 200 == 0) for (var state : relays.values()) state.parts.int2ObjectEntrySet().removeIf(e -> manager.part(e.getIntKey()) == null);
    }

    private static PartStatePayload.Entry entry(PhysicsPartEntity part, int age) {
        var body = part.body;
        int flags = part.netown.sleepingReported || body.sleeping ? PartStatePayload.SLEEPING : 0;
        return new PartStatePayload.Entry(part.getId(), body.position.x, body.position.y, body.position.z, (float) body.orientation.x, (float) body.orientation.y, (float) body.orientation.z, (float) body.orientation.w,
            (float) body.linearVelocity.x, (float) body.linearVelocity.y, (float) body.linearVelocity.z, (float) body.angularVelocity.x, (float) body.angularVelocity.y, (float) body.angularVelocity.z, flags, age);
    }

    public String describe() {
        return "remote=" + remote.size() + " assigned=" + assigned + " taken=" + taken + " relayed=" + relayedItems + "/" + relayedPackets + " bytes=" + relayedBytes + " woke=" + wokenNeighbours;
    }
}
