package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaVector;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

public final class OwnerWrites {
    public static final int MODE = 5;
    private static final Set<String> PART = Set.of("CustomPhysicalProperties", "AssemblyLinearVelocity", "AssemblyAngularVelocity");
    private static final Set<String> SKIP = Set.of("Attachment0", "Attachment1", "Color", "Visible", "Name", "Parent", "Archivable", "Active");
    private static final int MAX_BYTES = 16384, VELOCITY_BYTES = 60000;
    private static final long RECHECK_NANOS = 1_000_000_000L, IDLE_NANOS = 2_000_000_000L, WARN_NANOS = 10_000_000_000L;

    private final RbxEnv env;
    private final LinkedHashMap<Instance, LinkedHashSet<String>> dirty = new LinkedHashMap<>();
    private final IdentityHashMap<Instance, HashMap<String, byte[]>> sent = new IdentityHashMap<>();
    private final ArrayList<byte[]> impulses = new ArrayList<>();
    private final IdentityHashMap<ClassDesc, Boolean> controls = new IdentityHashMap<>();
    private final IdentityHashMap<Player, Owned> owned = new IdentityHashMap<>();
    private int flushes;
    private long warnedAt;

    private static final class Owned {
        final LinkedHashSet<BasePart> parts = new LinkedHashSet<>();
        final IdentityHashMap<Instance, HashMap<String, Object>> saved = new IdentityHashMap<>();
        BasePart seed;
        long checked, written;
    }

    OwnerWrites(RbxEnv env) {
        this.env = env;
    }

    private boolean control(Instance i) {
        return controls.computeIfAbsent(i.cls, c -> i.isA("Constraint") || i.isA("BodyMover") || i.isA("Motor") && !i.isA("Motor6D"));
    }

    private boolean tracked(Instance i, String property) {
        if (i instanceof BasePart) return PART.contains(property);
        return control(i) && !SKIP.contains(property);
    }

    void note(Instance i, String property) {
        if (i.netId == 0 || !tracked(i, property)) return;
        dirty.computeIfAbsent(i, k -> new LinkedHashSet<>()).add(property);
    }

    void forget(Instance i, String property) {
        var values = sent.get(i);
        if (values != null) values.remove(property);
    }

    private byte[] record(Instance i, String property, Object value) {
        Wire.Buf b = new Wire.Buf();
        b.limit = 4096;
        b.varint(i.netId);
        b.str(property);
        Wire.write(b, env, value);
        return b.bytes();
    }

    public void impulse(BasePart part) {
        if (part.netId != 0) {
            if (part.pendingImpulse != null) impulses.add(record(part, "@Impulse", part.pendingImpulse));
            if (part.pendingImpulseAt != null) impulses.add(record(part, "@At", part.pendingImpulseAt));
            if (part.pendingAngularImpulse != null) impulses.add(record(part, "@Angular", part.pendingAngularImpulse));
            impulses.add(record(part, "@Fire", true));
        }
        part.pendingImpulse = null;
        part.pendingImpulseAt = null;
        part.pendingAngularImpulse = null;
    }

    void input(InputActions.Action action, Object value) {
        impulses.add(record(action, "@Input", value));
    }

    private com.roblocraft.luau.env.types.RbxCFrame sentCamera;
    private double sentFov = -1;
    private com.roblocraft.luau.env.types.RbxVector2 sentViewport;

    public void camera() {
        Player player = env.localPlayer;
        Camera camera = env.game.workspace.current;
        if (player == null || camera == null || player.netId == 0 || !env.inputActions.serverAuthority()) return;
        if (sentCamera != camera.cframe) {
            sentCamera = camera.cframe;
            impulses.add(record(player, "@Camera", camera.cframe.toLua()));
        }
        if (sentFov != camera.fov) {
            sentFov = camera.fov;
            impulses.add(record(player, "@CameraFov", camera.fov));
        }
        var viewport = camera.viewport();
        if (sentViewport == null || sentViewport.x != viewport.x || sentViewport.y != viewport.y) {
            sentViewport = viewport;
            impulses.add(record(player, "@CameraViewport", viewport.toLua()));
        }
    }

    private static boolean cameraRecord(Player sender, String property, Object lua) {
        switch (property) {
            case "@Camera" -> {
                var value = com.roblocraft.luau.env.types.RbxCFrame.from(lua);
                if (value != null) sender.cameraCFrame = value;
            }
            case "@CameraFov" -> {
                if (lua instanceof Double fov && Double.isFinite(fov)) sender.cameraFov = fov;
            }
            case "@CameraViewport" -> {
                var value = com.roblocraft.luau.env.types.RbxVector2.from(lua);
                if (value != null) sender.cameraViewport = value;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    public byte[] flush() {
        if (dirty.isEmpty() && impulses.isEmpty()) return null;
        if (++flushes % 200 == 0) sent.keySet().removeIf(Instance::destroyed);
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        Wire.Buf head = new Wire.Buf();
        head.u8(MODE);
        head.varint(0);
        head.varint(0);
        head.u8(0);
        byte[] prefix = head.bytes();
        records.writeBytes(prefix);
        for (byte[] impulse : impulses) records.writeBytes(impulse);
        impulses.clear();
        var entries = dirty.entrySet().iterator();
        while (entries.hasNext() && records.size() < MAX_BYTES) {
            var entry = entries.next();
            entries.remove();
            Instance i = entry.getKey();
            if (i.destroyed() || i.netId == 0) continue;
            for (String property : entry.getValue()) {
                if (!(i.cls.member(property) instanceof ClassDesc.Property p) || p.getter == null) continue;
                byte[] record;
                try {
                    record = record(i, property, p.getter.get(env, i));
                } catch (RuntimeException ex) {
                    warn("Could not send a physics write for " + i.fullName() + "." + property + ": " + ex.getMessage());
                    continue;
                }
                var values = sent.computeIfAbsent(i, k -> new HashMap<>());
                if (Arrays.equals(values.get(property), record)) continue;
                values.put(property, record);
                records.writeBytes(record);
            }
        }
        return records.size() == prefix.length ? null : records.toByteArray();
    }

    private void warn(String text) {
        long now = System.nanoTime();
        if (now - warnedAt < WARN_NANOS) return;
        warnedAt = now;
        env.output.warn(text, null);
    }

    private static BasePart[] ends(Instance i) {
        if (i instanceof BasePart p) return new BasePart[] {p};
        if (i instanceof Constraints.Cn c) return new BasePart[] {c.partOf(c.att0), c.partOf(c.att1)};
        if (i instanceof Joints.Link l && (l.part0() != null || l.part1() != null)) return new BasePart[] {l.part0(), l.part1()};
        return i.parent() instanceof BasePart p ? new BasePart[] {p} : new BasePart[0];
    }

    private boolean nearest(Set<BasePart> parts, Player sender) {
        BasePart at = parts.iterator().next();
        double best = Double.MAX_VALUE;
        Player closest = null;
        for (Player p : env.players().players()) {
            Humanoid h = p.humanoid();
            BasePart root = h == null ? null : h.rootPart();
            if (root == null) continue;
            double dx = root.cframe.x - at.cframe.x, dy = root.cframe.y - at.cframe.y, dz = root.cframe.z - at.cframe.z, d = dx * dx + dy * dy + dz * dz;
            if (d < best) { best = d; closest = p; }
        }
        return closest == sender;
    }

    private boolean ownedBy(Set<BasePart> parts, Player sender) {
        boolean manual = false;
        for (BasePart p : parts) {
            if (p.characterOwner == sender || p.netOwner == sender) return true;
            if (p.netOwner != null || p.netHeld) manual = true;
        }
        return !manual && nearest(parts, sender);
    }

    public Player owner(BasePart part) {
        if (part.netHeld) return null;
        if (part.netOwner != null) return part.netOwner;
        for (BasePart p : env.joints.mechanism(part)) {
            if (p.netOwner != null) return p.netOwner;
            if (p.characterOwner != null) return p.characterOwner;
        }
        return null;
    }

    private boolean owns(Player sender, Instance i, Owned state) {
        long now = System.nanoTime();
        if (now - state.checked >= RECHECK_NANOS) {
            state.parts.clear();
            state.checked = now;
        }
        BasePart[] ends = ends(i);
        for (BasePart end : ends) if (end != null && state.parts.contains(end)) return true;
        for (BasePart end : ends) {
            if (end == null) continue;
            var parts = env.joints.mechanism(end);
            if (!ownedBy(parts, sender)) continue;
            state.parts.clear();
            state.parts.addAll(parts);
            state.seed = end;
            return true;
        }
        return false;
    }

    private static boolean finite(Object value) {
        if (value instanceof Double d) return Double.isFinite(d);
        if (value instanceof LuaVector v) return Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z);
        return true;
    }

    private boolean impulse(Instance i, String property, Object raw) {
        if (!property.startsWith("@")) return false;
        if (!(i instanceof BasePart p)) return true;
        Object lua = Wire.lua(raw);
        LuaVector vector = lua instanceof LuaVector v && finite(v) ? v : null;
        switch (property) {
            case "@Impulse" -> p.pendingImpulse = vector;
            case "@At" -> p.pendingImpulseAt = vector;
            case "@Angular" -> p.pendingAngularImpulse = vector;
            case "@Fire" -> env.host.partChanged(p, "ApplyImpulse");
            default -> {}
        }
        return true;
    }

    public void apply(Player sender, Wire.In in) {
        Owned state = owned.computeIfAbsent(sender, k -> new Owned());
        boolean applying = env.applying, mute = env.muteSignals;
        var thread = env.currentThread();
        int mark = thread == null ? 0 : thread.lua_gettop();
        boolean authority = env.inputActions.serverAuthority();
        env.applying = true;
        env.muteSignals = true;
        try {
            while (in.left() > 0) {
                Instance i = env.byNet.get(in.varint());
                String property = in.str();
                Object raw = Wire.read(in, env);
                if (i == null || i.destroyed()) continue;
                if (i == sender && cameraRecord(sender, property, Wire.lua(raw))) continue;
                if (i instanceof InputActions.Action action) {
                    if (i.isDescendantOf(sender) && "@Input".equals(property)) env.inputActions.remote(action, Wire.lua(raw));
                    continue;
                }
                if (authority || !Snap.visible(i, sender) || !owns(sender, i, state)) continue;
                state.written = System.nanoTime();
                if (impulse(i, property, raw)) continue;
                if (!tracked(i, property) || !(i.cls.member(property) instanceof ClassDesc.Property p) || p.setter == null || p.getter == null) continue;
                Object lua = Wire.lua(raw);
                if (!finite(lua)) continue;
                Object converted = p.converter == null ? lua : p.converter.convert(env, property, lua);
                var saved = state.saved.computeIfAbsent(i, k -> new HashMap<>());
                if (!saved.containsKey(property)) saved.put(property, p.getter.get(env, i));
                p.setter.set(env, i, converted);
            }
        } catch (RuntimeException ex) {
            if (thread != null && thread.lua_gettop() > mark) thread.lua_settop(mark);
            warn("Ignored a physics write from " + sender.name() + ": " + ex.getMessage());
        } finally {
            env.applying = applying;
            env.muteSignals = mute;
        }
    }

    public void release(Player sender) {
        Owned state = owned.remove(sender);
        if (state == null) return;
        boolean applying = env.applying, mute = env.muteSignals;
        var thread = env.currentThread();
        int mark = thread == null ? 0 : thread.lua_gettop();
        env.applying = true;
        env.muteSignals = true;
        try {
            for (var entry : state.saved.entrySet()) {
                Instance i = entry.getKey();
                if (i.destroyed()) continue;
                for (var value : entry.getValue().entrySet()) {
                    if (!(i.cls.member(value.getKey()) instanceof ClassDesc.Property p) || p.setter == null) continue;
                    p.setter.set(env, i, p.converter == null ? value.getValue() : p.converter.convert(env, value.getKey(), value.getValue()));
                }
            }
        } catch (RuntimeException ex) {
            if (thread != null && thread.lua_gettop() > mark) thread.lua_settop(mark);
            warn("Could not restore physics values after " + sender.name() + " left: " + ex.getMessage());
        } finally {
            env.applying = applying;
            env.muteSignals = mute;
        }
    }

    public byte[] velocities(Player player) {
        Owned state = owned.get(player);
        if (state == null || state.seed == null) return null;
        long now = System.nanoTime();
        if (now - state.checked >= RECHECK_NANOS) {
            state.checked = now;
            state.parts.clear();
            if (state.seed.destroyed()) { state.seed = null; return null; }
            var parts = env.joints.mechanism(state.seed);
            boolean manual = false;
            for (BasePart p : parts) manual |= p.characterOwner == player || p.netOwner == player;
            if (!manual && now - state.written > IDLE_NANOS) { state.seed = null; return null; }
            state.parts.addAll(parts);
        }
        Wire.Buf b = new Wire.Buf();
        b.limit = VELOCITY_BYTES + 64;
        for (BasePart p : state.parts) {
            if (p.destroyed() || p.netId == 0 || p.anchored || p.characterOwner != null) continue;
            if (b.size() >= VELOCITY_BYTES) break;
            b.varint(p.netId);
            b.f32(p.velocity.x);
            b.f32(p.velocity.y);
            b.f32(p.velocity.z);
            b.f32(p.angularVelocity.x);
            b.f32(p.angularVelocity.y);
            b.f32(p.angularVelocity.z);
        }
        return b.size() == 0 ? null : b.bytes();
    }

    public void receive(byte[] body) {
        Wire.In in = new Wire.In(body);
        try {
            while (in.left() > 0) {
                Instance i = env.byNet.get(in.varint());
                LuaVector linear = new LuaVector(in.f32(), in.f32(), in.f32()), angular = new LuaVector(in.f32(), in.f32(), in.f32());
                if (!(i instanceof BasePart p) || p.anchored) continue;
                p.velocity = linear;
                p.angularVelocity = angular;
                p.velocityHeld = 10;
            }
        } catch (IllegalArgumentException ex) {
            warn("Dropped a malformed velocity update: " + ex.getMessage());
        }
    }
}
