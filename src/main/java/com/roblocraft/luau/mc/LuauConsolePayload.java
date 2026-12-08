package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauConsolePayload(int kind, List<Line> lines, List<Stat> stats) implements CustomPacketPayload {
    public static final int LINES = 0, HISTORY = 1, STATS = 2;
    public static final int GROUP_STATS = 0, GROUP_SCRIPTS = 1, GROUP_JOBS = 2;
    public static final int MAX_TEXT = 4096;

    public record Line(int type, long time, String text) {}
    public record Stat(int group, String name, double a, double b, double c) {}

    public static final Type<LuauConsolePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_console"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauConsolePayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.kind);
        b.writeVarInt(p.lines.size());
        for (Line l : p.lines) {
            b.writeVarInt(l.type);
            b.writeLong(l.time);
            b.writeUtf(l.text, MAX_TEXT);
        }
        b.writeVarInt(p.stats.size());
        for (Stat s : p.stats) {
            b.writeVarInt(s.group);
            b.writeUtf(s.name, 256);
            b.writeDouble(s.a);
            b.writeDouble(s.b);
            b.writeDouble(s.c);
        }
    }, b -> {
        int kind = b.readVarInt();
        int nl = b.readVarInt();
        if (nl < 0 || nl > 1024) throw new IllegalArgumentException("console lines");
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < nl; i++) lines.add(new Line(b.readVarInt(), b.readLong(), b.readUtf(MAX_TEXT)));
        int ns = b.readVarInt();
        if (ns < 0 || ns > 4096) throw new IllegalArgumentException("console stats");
        List<Stat> stats = new ArrayList<>();
        for (int i = 0; i < ns; i++) stats.add(new Stat(b.readVarInt(), b.readUtf(256), b.readDouble(), b.readDouble(), b.readDouble()));
        return new LuauConsolePayload(kind, lines, stats);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
