package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Remotes;
import com.roblocraft.luau.env.Remote;
import com.roblocraft.luau.env.Snap;
import com.roblocraft.luau.env.Wire;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class ReplicaBus implements RbxEnv.Replica, RbxEnv.Net {
    static final int BAND = 4_000_000;
    static final int LOCAL_BAND = 32_000_000;
    static final int CALLS = 500;
    static final int CALL_BYTES = 1_000_000;
    static final int CALL_MAX = 262144;
    static final int MAX_KNOWN = 262144;
    static final int MAX_QUEUED = 128;
    static final int MAX_QUEUED_BEHIND = 4096;
    static final int MAX_QUEUED_BYTES = 8_000_000;
    static final int MAX_OUT = 512;
    static final int MAX_OUT_BYTES = 4_000_000;
    static final int TICK_CALLS = 32;
    static final int TICK_PER_PLAYER = 8;
    static final long TICK_NANOS = 2_000_000L;
    static final long SNAP_INTERVAL = 2_000_000_000L;
    static int outCount;
    static int outBytes;
    static ReplicaBus bus;
    static final Set<UUID> disabled = ConcurrentHashMap.newKeySet();
    static final HashMap<UUID, Slot> slots = new HashMap<>();
    static final ArrayDeque<Out> outgoing = new ArrayDeque<>();

    final RbxEnv env;

    ReplicaBus(RbxEnv env) {
        this.env = env;
    }

    public static void attach(RbxEnv env) {
        bus = new ReplicaBus(env);
        env.replica = bus;
        env.net = bus;
        ArrayList<Instance> all = new ArrayList<>();
        env.descendants(all);
        for (Instance i : all) if (Snap.rooted(i)) Snap.assign(env, i);
    }

    public static void clear() {
        slots.clear();
        synchronized (chatIn) { chatIn.clear(); }
        completedChat.clear();
        filters = 0;
        outgoing.clear();
        outCount = 0;
        outBytes = 0;
        bus = null;
    }

    public static void joined(ServerPlayer sp, Player player) {
        if (bus == null) return;
        Slot slot = new Slot(sp, player);
        slot.scripts = !disabled.contains(sp.getUUID());
        slots.put(sp.getUUID(), slot);
        if (slot.scripts) requestSnap(slot);
        bus.env.players().grantPlayerScripts(player);
    }

    public static void left(Player player) {
        if (bus != null && player != null) Remotes.failPlayer(bus.env, player);
        if (bus != null && player != null) bus.env.ownerWrites.release(player);
        if (player != null && player.host instanceof McPlayerHost host) slots.remove(host.player.getUUID());
    }

    public static void left(UUID id, Player player) {
        if (bus != null && player != null) Remotes.failPlayer(bus.env, player);
        if (bus != null && player != null) bus.env.ownerWrites.release(player);
        slots.remove(id);
    }

    public static void respawned(ServerPlayer sp) {
        Slot slot = slots.get(sp.getUUID());
        if (slot != null) slot.sp = sp;
    }

    public static void resetAll() {
        for (Slot slot : slots.values()) send(slot.sp, LuauNetPayload.RESET, new byte[0]);
        slots.clear();
        synchronized (chatIn) { chatIn.clear(); }
        completedChat.clear();
        filters = 0;
        outgoing.clear();
        outCount = 0;
        outBytes = 0;
    }

    static void requestSnap(Slot slot) {
        slot.wantSnap = true;
        if (slot.snapping) return;
        long now = System.nanoTime();
        if (now - slot.lastSnap < SNAP_INTERVAL) return;
        slot.wantSnap = false;
        slot.lastSnap = now;
        snapshot(slot);
    }

    public static void ingress(ServerPlayer sp, LuauNetPayload payload) {
        if (payload.kind() == LuauNetPayload.STATE) {
            int flag = payload.body().length > 0 ? payload.body()[0] & 0xff : 0;
            Slot slot = slots.get(sp.getUUID());
            if (flag == 2) {
                if (slot != null && slot.scripts) requestSnap(slot);
                return;
            }
            boolean on = flag != 0;
            if (on) disabled.remove(sp.getUUID());
            else disabled.add(sp.getUUID());
            if (slot == null) return;
            boolean was = slot.scripts;
            slot.scripts = on;
            if (!on) slot.wantSnap = false;
            if (on && !was) requestSnap(slot);
            return;
        }
        if (payload.kind() == LuauNetPayload.CHAT) {
            byte[] body = payload.body();
            if (body.length == 0 || body.length > 4000) return;
            synchronized (chatIn) {
                if (chatIn.size() < 128) chatIn.add(new ChatIn(sp.getUUID(), body));
            }
            return;
        }
        if (payload.kind() == LuauNetPayload.TRACKS) {
            Slot slot = slots.get(sp.getUUID());
            if (slot == null || !slot.scripts) return;
            ScriptTracks.accept(sp, payload.body());
            return;
        }
        if (payload.kind() != LuauNetPayload.REMOTE || bus == null) return;
        Slot slot = slots.get(sp.getUUID());
        if (slot == null || !slot.scripts) return;
        byte[] body = payload.body();
        if (body.length > CALL_MAX) return;
        int mode = body.length > 0 ? body[0] & 0xff : -1;
        if (mode == 1 && body.length > 900) {
            warn(slot, "UnreliableRemoteEvent packet exceeds 900 bytes and was dropped");
            return;
        }
        if (!admit(slot, body.length)) return;
        if (slot.inbox.size() >= 512 || slot.inboxBytes > CALL_BYTES) return;
        slot.inbox.add(body);
        slot.inboxBytes += body.length;
    }

    public static void drainChat() {
        if (bus == null || bus.env == null) return;
        ReplicaBus active = bus;
        ArrayList<ChatIn> batch = new ArrayList<>();
        synchronized (chatIn) { while (!chatIn.isEmpty()) batch.add(chatIn.poll()); }
        for (ChatIn in : batch) {
            Slot slot = slots.get(in.from);
            var request = com.roblocraft.luau.env.TextChatServices.parse(in.body);
            if (slot == null || !slot.scripts || request == null || request.text().isBlank() || filters >= 128 || slot.filterJobs >= 4) continue;
            long now = System.nanoTime();
            if (now - slot.chatWindow >= 10_000_000_000L) { slot.chatWindow = now; slot.chats = 0; }
            if (slot.chats >= 7) continue;
            slot.chats++; slot.filterJobs++; filters++;
            slot.sp.getTextFilter().processStreamMessage(com.roblocraft.luau.mc.LuauServer.decode(request.text()))
                .orTimeout(12, java.util.concurrent.TimeUnit.SECONDS).whenComplete((filtered, error) -> {
                    completedChat.add(new FilteredChat(active, slot, request, error == null ? com.roblocraft.luau.mc.LuauServer.encode(filtered.filteredOrEmpty()) : ""));
                });
        }
        FilteredChat done;
        while ((done = completedChat.poll()) != null) {
            filters = Math.max(0, filters - 1); done.slot.filterJobs = Math.max(0, done.slot.filterJobs - 1);
            if (done.owner != active || slots.get(done.slot.sp.getUUID()) != done.slot || !done.slot.scripts || done.text.isEmpty()) continue;
            var request = new com.roblocraft.luau.env.TextChatServices.Packet(done.request.channel(), done.text, done.request.metadata(), 0);
            var deliveries = com.roblocraft.luau.env.TextChatServices.route(active.env, done.slot.player, request);
            var chatted = done.slot.player.eventIfExists("Chatted");
            if (chatted != null) chatted.fire(done.text);
            for (var delivery : deliveries) for (Slot recipient : slots.values()) if (recipient.player == delivery.player() && recipient.scripts) offer(recipient, LuauNetPayload.CHAT, delivery.body());
        }
    }

    record ChatIn(UUID from, byte[] body) {}
    record FilteredChat(ReplicaBus owner, Slot slot, com.roblocraft.luau.env.TextChatServices.Packet request, String text) {}
    static final ArrayDeque<ChatIn> chatIn = new ArrayDeque<>();
    static final ConcurrentLinkedQueue<FilteredChat> completedChat = new ConcurrentLinkedQueue<>();
    static int filters;

    public static void afterTick() {
        if (bus == null) return;
        for (Slot slot : slots.values()) {
            if (!slot.snapping) {
                long now = System.nanoTime();
                if (slot.resnap) {
                    slot.resnap = false;
                    slot.wantSnap = false;
                    slot.queued.clear();
                    slot.queuedBytes = 0;
                    slot.snapQueued = 0;
                    slot.snapQueuedBytes = 0;
                    slot.lastSnap = now;
                    snapshot(slot);
                } else if (slot.wantSnap && now - slot.lastSnap >= SNAP_INTERVAL) {
                    slot.wantSnap = false;
                    slot.lastSnap = now;
                    snapshot(slot);
                }
            }
            flush(slot);
        }
        while (!outgoing.isEmpty()) {
            Out out = outgoing.poll();
            outCount = Math.max(0, outCount - 1);
            outBytes = Math.max(0, outBytes - out.body.length);
            if (out.all) {
                for (Slot slot : slots.values()) ship(slot, out.body, out.unreliable);
            } else {
                Slot slot = slots.get(out.player);
                if (slot != null) ship(slot, out.body, out.unreliable);
            }
        }
        int budget = 262144;
        int left = TICK_CALLS;
        long deadline = System.nanoTime() + TICK_NANOS;
        boolean progressed = true;
        while (progressed && budget > 0 && left > 0 && System.nanoTime() < deadline) {
            progressed = false;
            for (Slot slot : slots.values()) {
                if (slot.tickTaken >= TICK_PER_PLAYER) continue;
                byte[] body = slot.inbox.poll();
                if (body == null) continue;
                progressed = true;
                slot.tickTaken++;
                slot.inboxBytes -= body.length;
                budget -= body.length;
                left--;
                take(slot, body);
                if (left <= 0 || budget <= 0 || System.nanoTime() >= deadline) break;
            }
        }
        for (Slot slot : slots.values()) slot.tickTaken = 0;
        for (Slot slot : slots.values()) {
            if (!slot.scripts) continue;
            byte[] velocities = bus.env.ownerWrites.velocities(slot.player);
            if (velocities != null) send(slot.sp, LuauNetPayload.VELOCITY, velocities);
        }
    }

    static void takeTree(Slot slot, Instance root, ArrayList<Instance> ordered, HashSet<Instance> early) {
        if (root == null || !Snap.visible(root, slot.player)) return;
        ArrayList<Instance> bunch = new ArrayList<>();
        if (early.add(root)) bunch.add(root);
        ArrayList<Instance> kids = new ArrayList<>();
        root.descendants(kids);
        for (Instance i : kids) if (Snap.visible(i, slot.player) && early.add(i)) bunch.add(i);
        bunch.sort((a, b) -> Integer.compare(Snap.depth(a), Snap.depth(b)));
        ordered.addAll(bunch);
    }

    static void snapshot(Slot slot) {
        if (bus == null) return;
        slot.snapping = true;
        try {
        slot.queued.clear();
        slot.queuedBytes = 0;
        slot.snapQueued = 0;
        slot.snapQueuedBytes = 0;
        slot.known.clear();
        slot.created.clear();
        slot.props.clear();
        slot.attrs.clear();
        slot.tags.clear();
        slot.parents.clear();
        slot.destroyed.clear();
        slot.snapped = true;
        String who = slot.player.name();
        byte[] name = who == null || who.isEmpty() ? new byte[0] : who.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] hello = new byte[name.length + 1];
        hello[0] = (byte) (bus.env.placeWorld ? 1 : 0);
        System.arraycopy(name, 0, hello, 1, name.length);
        send(slot.sp, LuauNetPayload.HELLO, hello);
        ArrayList<Instance> ordered = new ArrayList<>();
        HashSet<Instance> early = new HashSet<>();
        takeTree(slot, slot.player, ordered, early);
        Instance first = bus.env.service("ReplicatedFirst");
        takeTree(slot, first, ordered, early);
        ArrayList<Instance> rest = new ArrayList<>();
        bus.env.descendants(rest);
        rest.removeIf(i -> early.contains(i) || !Snap.visible(i, slot.player));
        rest.sort((a, b) -> Integer.compare(Snap.depth(a), Snap.depth(b)));
        ordered.addAll(rest);
        ArrayList<byte[]> records = new ArrayList<>();
        for (Instance i : ordered) if (i.netId == 0) Snap.assign(bus.env, i);
        boolean firstBatch = true;
        for (Instance i : ordered) {
            if (firstBatch && !early.contains(i)) {
                if (!records.isEmpty()) {
                    records.add(new byte[] {(byte) Snap.END});
                    records.add(new byte[] {(byte) Snap.BEGIN});
                }
                firstBatch = false;
            }
            if (slot.known.size() >= MAX_KNOWN) {
                if (!slot.limitWarned) { slot.limitWarned = true; warn(slot, "Replication instance limit reached; extra instances are not sent"); }
                continue;
            }
            if (i.netId == 0) Snap.assign(bus.env, i);
            stamp(i);
            int before = records.size();
            try {
                Snap.addCreate(bus.env, i, records);
            } catch (RuntimeException ex) {
                bus.env.output.warn("Skipped replicating " + i.name() + " because it is too large", null);
                continue;
            }
            if (records.size() == before) continue;
            slot.known.add(i.netId);
        }
        pack(slot, LuauNetPayload.SNAP, records, true);
        } finally {
            slot.snapping = false;
        }
    }

    static void flush(Slot slot) {
        if (!slot.scripts) {
            slot.created.clear();
            slot.props.clear();
            slot.attrs.clear();
            slot.tags.clear();
            slot.parents.clear();
            slot.destroyed.clear();
            return;
        }
        if (slot.snapQueued > 0) { drain(slot); return; }
        ArrayList<Instance> made = new ArrayList<>(slot.created);
        made.removeIf(i -> i.destroyed() || !Snap.visible(i, slot.player));
        made.sort((a, b) -> Integer.compare(Snap.depth(a), Snap.depth(b)));
        ArrayList<byte[]> records = new ArrayList<>();
        for (Instance i : made) {
            if (slot.known.size() >= MAX_KNOWN && (i.netId == 0 || !slot.known.contains(i.netId))) {
                if (!slot.limitWarned) { slot.limitWarned = true; warn(slot, "Replication instance limit reached; extra instances are not sent"); }
                continue;
            }
            if (i.netId == 0) Snap.assign(bus.env, i);
            if (slot.known.contains(i.netId)) continue;
            stamp(i);
            int before = records.size();
            try {
                Snap.addCreate(bus.env, i, records);
            } catch (RuntimeException ex) {
                bus.env.output.warn("Skipped replicating " + i.name() + " because it is too large", null);
            }
            if (records.size() > before) slot.known.add(i.netId);
            slot.props.remove(i);
            slot.attrs.remove(i);
            slot.tags.remove(i);
            slot.parents.remove(i);
        }
        slot.created.clear();
        for (var e : slot.props.entrySet()) {
            Instance i = e.getKey();
            if (i.destroyed() || !slot.known.contains(i.netId) || !Snap.visible(i, slot.player)) continue;
            for (String name : e.getValue()) {
                try {
                    byte[] rec = Snap.prop(bus.env, i, name);
                    if (rec != null && rec.length <= Snap.RECORD) records.add(rec);
                } catch (RuntimeException ignored) {}
            }
        }
        slot.props.clear();
        for (Instance i : slot.attrs) {
            if (i.destroyed() || !slot.known.contains(i.netId)) continue;
            try {
                Snap.addAttrs(bus.env, i, records);
            } catch (RuntimeException ignored) {}
        }
        slot.attrs.clear();
        for (var e : slot.tags.entrySet()) {
            Instance i = e.getKey();
            if (i.destroyed() || !slot.known.contains(i.netId)) continue;
            for (var tag : e.getValue().entrySet()) records.add(Snap.tag(i, tag.getKey(), tag.getValue()));
        }
        slot.tags.clear();
        for (Instance i : slot.parents) {
            if (i.destroyed() || !slot.known.contains(i.netId) || !Snap.visible(i, slot.player)) continue;
            records.add(Snap.parent(i));
        }
        slot.parents.clear();
        ArrayList<Integer> dropped = new ArrayList<>(slot.destroyed);
        for (int id : dropped) {
            slot.known.remove(id);
            records.add(Snap.destroy(id));
        }
        slot.destroyed.clear();
        if (bus != null) for (int id : dropped) {
            Instance inst = bus.env.byNet.get(id);
            if (inst != null) bus.releaseIfIdle(inst);
        }
        pack(slot, LuauNetPayload.DELTA, records, false);
        drain(slot);
    }

    static void pack(Slot slot, int kind, ArrayList<byte[]> records, boolean snap) {
        if (records.isEmpty()) return;
        records.add(0, new byte[] {(byte) Snap.BEGIN});
        records.add(new byte[] {(byte) Snap.END});
        int index = 0;
        int at = 0;
        while (at < records.size()) {
            int size = snap ? 5 : 0;
            int end = at;
            while (end < records.size()) {
                int n = records.get(end).length;
                if (end > at && size + n > Snap.CHUNK) break;
                size += n;
                end++;
                if (n == 1 && records.get(end - 1)[0] == Snap.END) break;
                if (size > Snap.CHUNK) break;
            }
            byte[] body = new byte[size];
            int p = 0;
            if (snap) {
                int chunk = index++;
                boolean last = end >= records.size();
                body[p++] = (byte) (chunk >>> 24);
                body[p++] = (byte) (chunk >>> 16);
                body[p++] = (byte) (chunk >>> 8);
                body[p++] = (byte) chunk;
                body[p++] = (byte) (last ? 1 : 0);
            }
            for (int i = at; i < end; i++) {
                byte[] rec = records.get(i);
                System.arraycopy(rec, 0, body, p, rec.length);
                p += rec.length;
            }
            offer(slot, kind, body);
            at = end;
        }
    }

    static void stamp(Instance i) {
        if (i instanceof BasePart part && part.hostHandle instanceof Entity entity) part.bindEntity(entity.getId());
    }

    static void bindPart(BasePart part, int entity) {
        part.bindEntity(entity);
        if (bus == null || part.netId == 0) return;
        Wire.Buf b = new Wire.Buf();
        b.u8(Snap.ENTITY); b.varint(part.netId); b.varint(entity);
        byte[] body = b.bytes();
        for (Slot slot : slots.values()) if (slot.known.contains(part.netId) && Snap.visible(part, slot.player))
            offer(slot, LuauNetPayload.DELTA, body);
    }

    static void offer(Slot slot, int kind, byte[] body) {
        long now = System.nanoTime();
        if (now - slot.window > 1_000_000_000L) {
            slot.window = now;
            slot.bytes = 0;
        }
        if (slot.bytes + body.length > band(slot) || !slot.queued.isEmpty()) {
            if (!slot.snapping) {
                if (slot.queued.size() - slot.snapQueued >= (slot.snapQueued > 0 ? MAX_QUEUED_BEHIND : MAX_QUEUED) || slot.queuedBytes - slot.snapQueuedBytes + body.length > MAX_QUEUED_BYTES) {
                    slot.queued.clear();
                    slot.queuedBytes = 0;
                    slot.snapQueued = 0;
                    slot.snapQueuedBytes = 0;
                    slot.resnap = true;
                    if (!slot.warned && bus != null) {
                        slot.warned = true;
                        com.roblocraft.Roblocraft.LOGGER.warn("Replication bandwidth limit reached; updates are queued");
                    }
                    return;
                }
                if (!slot.warned && bus != null) {
                    slot.warned = true;
                    com.roblocraft.Roblocraft.LOGGER.warn("Replication bandwidth limit reached; updates are queued");
                }
            }
            slot.queued.add(new LuauNetPayload(kind, body));
            slot.queuedBytes += body.length;
            if (slot.snapping) {
                slot.snapQueued++;
                slot.snapQueuedBytes += body.length;
            }
            return;
        }
        slot.bytes += body.length;
        send(slot.sp, kind, body);
    }

    static void drain(Slot slot) {
        long now = System.nanoTime();
        if (now - slot.window > 1_000_000_000L) {
            slot.window = now;
            slot.bytes = 0;
        }
        while (!slot.queued.isEmpty()) {
            LuauNetPayload next = slot.queued.peek();
            if (slot.bytes + next.body().length > band(slot)) break;
            slot.queued.poll();
            slot.queuedBytes = Math.max(0, slot.queuedBytes - next.body().length);
            if (slot.snapQueued > 0) {
                slot.snapQueued--;
                slot.snapQueuedBytes = Math.max(0, slot.snapQueuedBytes - next.body().length);
            }
            slot.bytes += next.body().length;
            send(slot.sp, next.kind(), next.body());
        }
    }

    static int band(Slot slot) {
        return slot.sp != null && slot.sp.server.isSingleplayerOwner(slot.sp.getGameProfile()) ? LOCAL_BAND : BAND;
    }

    static void ship(Slot slot, byte[] body, boolean unreliable) {
        if (!slot.scripts) return;
        if (!admitOut(slot, body.length)) return;
        if (unreliable && (!slot.queued.isEmpty() || slot.bytes > band(slot))) return;
        offer(slot, LuauNetPayload.REMOTE, body);
    }

    static void warn(Slot slot, String text) {
        if (bus != null) bus.env.output.warn(text, null);
    }

    static boolean admit(Slot slot, int size) {
        long now = System.nanoTime();
        if (now - slot.rateWindow > 1_000_000_000L) {
            slot.rateWindow = now;
            slot.calls = 0;
            slot.callBytes = 0;
        }
        if (slot.calls >= CALLS || slot.callBytes + size > CALL_BYTES) {
            if (now - slot.warnAt > 60_000_000_000L) {
                slot.warnAt = now;
                warn(slot, "Remote call dropped for " + slot.player.name() + ": rate limit exceeded");
            }
            return false;
        }
        slot.calls++;
        slot.callBytes += size;
        return true;
    }

    static boolean admitOut(Slot slot, int size) {
        long now = System.nanoTime();
        if (now - slot.outWindow > 1_000_000_000L) {
            slot.outWindow = now;
            slot.outCalls = 0;
            slot.outCallBytes = 0;
        }
        if (slot.outCalls >= CALLS || slot.outCallBytes + size > CALL_BYTES) {
            if (now - slot.outWarnAt > 60_000_000_000L) {
                slot.outWarnAt = now;
                warn(slot, "Remote call dropped for " + slot.player.name() + ": rate limit exceeded");
            }
            return false;
        }
        slot.outCalls++;
        slot.outCallBytes += size;
        return true;
    }

    static void take(Slot slot, byte[] body) {
        if (body.length > CALL_MAX || bus == null) return;
        try {
            Wire.In in = new Wire.In(body);
            int mode = in.u8();
            int remoteId = in.varint();
            int invoke = in.varint();
            boolean error = in.u8() != 0;
            int n = in.left();
            if (n > CALL_MAX) return;
            if (mode == com.roblocraft.luau.env.OwnerWrites.MODE) {
                bus.env.ownerWrites.apply(slot.player, in);
                return;
            }
            Instance inst = bus.env.byNet.get(remoteId);
            if (mode == 4) {
                if (inst == null || inst.destroyed() || !Snap.visible(inst, slot.player) || n > 4096) return;
                bus.env.interactions.receive(slot.player, inst, invoke, Wire.readArgs(in, bus.env));
                return;
            }
            if (!(inst instanceof Remote remote) || remote.destroyed() || !Snap.visible(remote, slot.player)) return;
            if (mode == 1 && !remote.unreliable) return;
            if (!remote.function && mode != 0 && mode != 1) return;
            if (remote.function && mode != 2 && mode != 3) return;
            if (mode == 1 && n > 900) {
                warn(slot, "UnreliableRemoteEvent packet exceeds 900 bytes and was dropped");
                return;
            }
            byte[] args = new byte[n];
            System.arraycopy(body, body.length - n, args, 0, n);
            remoteCalls++;
            Remotes.deliver(bus.env, slot.player, remoteId, mode, invoke, error, args);
        } catch (RuntimeException ignored) {}
    }

    static void send(ServerPlayer sp, int kind, byte[] body) {
        if (sp.connection == null || !ServerPlayNetworking.canSend(sp, LuauNetPayload.TYPE)) return;
        ServerPlayNetworking.send(sp, new LuauNetPayload(kind, body));
    }

    @Override public void interaction(Instance target, int action, Object[] args) {
        Wire.Buf b = new Wire.Buf();
        b.limit = 4096;
        b.u8(4); b.varint(target.netId); b.varint(action); b.u8(0);
        Wire.writeArgs(b, env, args);
        byte[] body = b.bytes();
        for (Slot slot : slots.values()) if (slot.scripts && Snap.visible(target, slot.player) && admitOut(slot, body.length)) offer(slot, LuauNetPayload.REMOTE, body);
    }

    static byte[] header(int mode, int remoteId, int invoke, boolean error, byte[] args) {
        Wire.Buf b = new Wire.Buf();
        b.limit = 32;
        b.u8(mode);
        b.varint(remoteId);
        b.varint(Math.max(0, invoke));
        b.u8(error ? 1 : 0);
        byte[] head = b.bytes();
        byte[] out = new byte[head.length + args.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(args, 0, out, head.length, args.length);
        return out;
    }

    static long remoteCalls;

    void queue(Remote remote, Player player, boolean all, int mode, int invoke, boolean error, byte[] args) {
        if (remote.netId == 0) return;
        remoteCalls++;
        Out out = new Out();
        out.all = all;
        out.player = player != null && player.host instanceof McPlayerHost host ? host.player.getUUID() : null;
        out.unreliable = mode == 1;
        out.body = header(mode, remote.netId, invoke, error, args);
        if (!all && out.player == null) return;
        if (outCount >= MAX_OUT || outBytes + out.body.length > MAX_OUT_BYTES) {
            if (bus != null) bus.env.output.warn("Remote call dropped: outbound queue is full", null);
            return;
        }
        outCount++;
        outBytes += out.body.length;
        outgoing.add(out);
    }

    @Override
    public void parented(Instance instance) {
        ArrayList<Instance> all = new ArrayList<>();
        all.add(instance);
        instance.descendants(all);
        retarget(instance, true);
        for (int n = 1; n < all.size(); n++) retarget(all.get(n), false);
    }

    void retarget(Instance i, boolean parentMoved) {
        if (i.destroyed()) return;
        boolean live = Snap.rooted(i);
        if (live && i.netId == 0) Snap.assign(env, i);
        for (Slot slot : slots.values()) {
            boolean vis = live && Snap.visible(i, slot.player);
            if (vis) {
                boolean back = i.netId != 0 && slot.destroyed.remove(i.netId);
                if (back) slot.known.remove(i.netId);
                if (i.netId == 0 || !slot.known.contains(i.netId)) slot.created.add(i);
                else if (parentMoved) slot.parents.add(i);
            } else {
                slot.created.remove(i);
                slot.parents.remove(i);
                slot.props.remove(i);
                slot.attrs.remove(i);
                slot.tags.remove(i);
                if (i.netId != 0 && slot.known.contains(i.netId)) slot.destroyed.add(i.netId);
            }
        }
        if (!live) releaseIfIdle(i);
    }

    void releaseIfIdle(Instance i) {
        int id = i.netId;
        if (id == 0 || i.destroyed() || Snap.rooted(i)) return;
        for (Slot slot : slots.values()) {
            if (slot.known.contains(id) || slot.destroyed.contains(id) || slot.created.contains(i) || slot.parents.contains(i) || slot.props.containsKey(i) || slot.attrs.contains(i) || slot.tags.containsKey(i)) return;
        }
        if (env.byNet.get(id) == i) env.byNet.remove(id);
        if (i.netId == id) i.netId = 0;
    }

    @Override
    public void changed(Instance instance, String property) {
        if (instance.netId == 0) {
            if (!Snap.rooted(instance)) return;
            Snap.assign(env, instance);
        }
        for (Slot slot : slots.values()) {
            if (!Snap.visible(instance, slot.player)) continue;
            if (!slot.known.contains(instance.netId)) {
                slot.created.add(instance);
                continue;
            }
            if (slot.created.contains(instance)) continue;
            slot.props.computeIfAbsent(instance, k -> new HashSet<>()).add(property);
            if ("RunContext".equals(property)) slot.props.get(instance).add("Source");
        }
    }

    @Override
    public void attribute(Instance instance, String key) {
        if (!Snap.rooted(instance)) return;
        if (instance.netId == 0) Snap.assign(env, instance);
        for (Slot slot : slots.values()) {
            if (!Snap.visible(instance, slot.player)) continue;
            if (!slot.known.contains(instance.netId)) slot.created.add(instance);
            else if (!slot.created.contains(instance)) slot.attrs.add(instance);
        }
    }

    @Override
    public void tagged(Instance instance, String tag, boolean added) {
        if (!Snap.rooted(instance)) return;
        if (instance.netId == 0) Snap.assign(env, instance);
        for (Slot slot : slots.values()) {
            if (!Snap.visible(instance, slot.player)) continue;
            if (!slot.known.contains(instance.netId)) slot.created.add(instance);
            else if (!slot.created.contains(instance)) slot.tags.computeIfAbsent(instance, k -> new HashMap<>()).put(tag, added);
        }
    }

    @Override
    public void destroyed(Instance instance) {
        if (instance.netId == 0) return;
        env.byNet.remove(instance.netId);
        for (Slot slot : slots.values()) {
            slot.created.remove(instance);
            slot.props.remove(instance);
            slot.attrs.remove(instance);
            slot.tags.remove(instance);
            slot.parents.remove(instance);
            if (slot.known.contains(instance.netId)) slot.destroyed.add(instance.netId);
        }
    }

    @Override
    public void fire(Remote remote, Player player, boolean all, byte[] body, boolean unreliable) {
        queue(remote, player, all, unreliable ? 1 : 0, 0, false, body);
    }

    @Override
    public void invoke(Remote remote, Player player, int id, byte[] body) {
        queue(remote, player, false, 2, id, false, body);
    }

    @Override
    public void result(Remote remote, Player player, int id, boolean error, byte[] body) {
        queue(remote, player, false, 3, id, error, body);
    }

    static final class Slot {
        ServerPlayer sp;
        final Player player;
        boolean scripts = true;
        boolean snapped;
        boolean warned;
        boolean limitWarned;
        long window = System.nanoTime();
        int bytes;
        long rateWindow = System.nanoTime();
        int calls;
        int callBytes;
        long warnAt;
        long chatWindow = System.nanoTime();
        int chats, filterJobs;
        int inboxBytes;
        int queuedBytes;
        int snapQueued;
        int snapQueuedBytes;
        int tickTaken;
        boolean resnap;
        boolean snapping;
        boolean wantSnap;
        long lastSnap;
        long outWindow = System.nanoTime();
        int outCalls;
        int outCallBytes;
        long outWarnAt;
        final HashSet<Integer> known = new HashSet<>();
        final java.util.LinkedHashSet<Instance> parents = new java.util.LinkedHashSet<>();
        final java.util.LinkedHashSet<Instance> created = new java.util.LinkedHashSet<>();
        final IdentityHashMap<Instance, HashSet<String>> props = new IdentityHashMap<>();
        final HashSet<Instance> attrs = new HashSet<>();
        final IdentityHashMap<Instance, HashMap<String, Boolean>> tags = new IdentityHashMap<>();
        final HashSet<Integer> destroyed = new HashSet<>();
        final ArrayDeque<LuauNetPayload> queued = new ArrayDeque<>();
        final ConcurrentLinkedQueue<byte[]> inbox = new ConcurrentLinkedQueue<>();

        Slot(ServerPlayer sp, Player player) {
            this.sp = sp;
            this.player = player;
        }
    }

    static final class Out {
        UUID player;
        boolean all;
        boolean unreliable;
        byte[] body;
    }
}
