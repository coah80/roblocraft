package com.roblocraft.netown;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;

public record PartStatePayload(long stamp, boolean takeover, List<Entry> entries) implements CustomPacketPayload {
    public static final int SLEEPING = 1, DRAGGING = 2, DISCONTINUITY = 4;
    public static final int MAX_ENTRIES = com.roblocraft.parts.PhysicsLimit.MAX;

    public record Entry(int id, double x, double y, double z, float qx, float qy, float qz, float qw, float vx, float vy, float vz, float wx, float wy, float wz, int flags, int age) {
        public boolean sleeping() { return (flags & SLEEPING) != 0; }
        public boolean finite() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Float.isFinite(qx) && Float.isFinite(qy) && Float.isFinite(qz) && Float.isFinite(qw)
                && Float.isFinite(vx) && Float.isFinite(vy) && Float.isFinite(vz) && Float.isFinite(wx) && Float.isFinite(wy) && Float.isFinite(wz);
        }
    }

    public static final Type<PartStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "part_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PartStatePayload> CODEC = StreamCodec.of(PartStatePayload::write, PartStatePayload::read);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static int size(Entry e) {
        return varint(e.id) + 1 + varint(e.age) + zigzagSize(Math.round(e.x * 4096)) + zigzagSize(Math.round(e.y * 4096)) + zigzagSize(Math.round(e.z * 4096)) + 4 + 12;
    }

    private static int varint(int v) { return v < 128 ? 1 : v < 16384 ? 2 : v < 2097152 ? 3 : 4; }
    private static int zigzagSize(long v) { long z = v << 1 ^ v >> 63; int n = 1; while ((z >>>= 7) != 0) n++; return n; }

    private static void zigzag(RegistryFriendlyByteBuf buf, long v) { buf.writeVarLong(v << 1 ^ v >> 63); }
    private static long unzigzag(RegistryFriendlyByteBuf buf) { long z = buf.readVarLong(); return z >>> 1 ^ -(z & 1); }

    private static void write(RegistryFriendlyByteBuf buf, PartStatePayload p) {
        buf.writeVarLong(p.stamp);
        buf.writeBoolean(p.takeover);
        buf.writeVarInt(p.entries.size());
        for (Entry e : p.entries) {
            buf.writeVarInt(e.id);
            buf.writeByte(e.flags);
            buf.writeVarInt(e.age);
            zigzag(buf, Math.round(e.x * 4096));
            zigzag(buf, Math.round(e.y * 4096));
            zigzag(buf, Math.round(e.z * 4096));
            buf.writeInt(packRotation(e.qx, e.qy, e.qz, e.qw));
            buf.writeShort(clampShort(e.vx * 32)); buf.writeShort(clampShort(e.vy * 32)); buf.writeShort(clampShort(e.vz * 32));
            buf.writeShort(clampShort(e.wx * 64)); buf.writeShort(clampShort(e.wy * 64)); buf.writeShort(clampShort(e.wz * 64));
        }
    }

    private static PartStatePayload read(RegistryFriendlyByteBuf buf) {
        long stamp = buf.readVarLong();
        boolean takeover = buf.readBoolean();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) throw new IllegalArgumentException("Invalid part state count");
        List<Entry> list = new ArrayList<>(count);
        float[] q = new float[4];
        for (int i = 0; i < count; i++) {
            int id = buf.readVarInt(), flags = buf.readByte() & 0xff, age = buf.readVarInt();
            double x = unzigzag(buf) / 4096.0, y = unzigzag(buf) / 4096.0, z = unzigzag(buf) / 4096.0;
            unpackRotation(buf.readInt(), q);
            float vx = buf.readShort() / 32f, vy = buf.readShort() / 32f, vz = buf.readShort() / 32f;
            float wx = buf.readShort() / 64f, wy = buf.readShort() / 64f, wz = buf.readShort() / 64f;
            list.add(new Entry(id, x, y, z, q[0], q[1], q[2], q[3], vx, vy, vz, wx, wy, wz, flags, age));
        }
        return new PartStatePayload(stamp, takeover, list);
    }

    private static int clampShort(float v) { return Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v))); }

    private static final double HALF = .70710678;

    static int packRotation(float x, float y, float z, float w) {
        float[] c = {x, y, z, w};
        double length = Math.sqrt(x * x + y * y + z * z + w * w);
        if (!(length > 1e-9)) { c[0] = c[1] = c[2] = 0; c[3] = 1; length = 1; }
        int largest = 0;
        for (int i = 1; i < 4; i++) if (Math.abs(c[i]) > Math.abs(c[largest])) largest = i;
        double sign = c[largest] < 0 ? -1 : 1;
        int packed = largest << 30, shift = 20;
        for (int i = 0; i < 4; i++) {
            if (i == largest) continue;
            double v = Math.max(-HALF, Math.min(HALF, c[i] / length * sign));
            packed |= (int) Math.round((v + HALF) / (2 * HALF) * 1023) << shift;
            shift -= 10;
        }
        return packed;
    }

    static void unpackRotation(int packed, float[] out) {
        int largest = packed >>> 30, shift = 20;
        double sum = 0;
        double[] c = new double[4];
        for (int i = 0; i < 4; i++) {
            if (i == largest) continue;
            c[i] = ((packed >>> shift & 1023) / 1023.0) * 2 * HALF - HALF;
            sum += c[i] * c[i];
            shift -= 10;
        }
        c[largest] = Math.sqrt(Math.max(0, 1 - sum));
        for (int i = 0; i < 4; i++) out[i] = (float) c[i];
    }
}
