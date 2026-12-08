package com.roblocraft.netown;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class NetOwnPayloads {
    private NetOwnPayloads() {}
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) { return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, name)); }

    public record Hello(int protocol, boolean simulate) implements CustomPacketPayload {
        public static final Type<Hello> TYPE = typeOf("own_hello");
        public static final StreamCodec<RegistryFriendlyByteBuf, Hello> CODEC = StreamCodec.of((b, p) -> { b.writeVarInt(p.protocol); b.writeBoolean(p.simulate); }, b -> new Hello(b.readVarInt(), b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClockPing(double client) implements CustomPacketPayload {
        public static final Type<ClockPing> TYPE = typeOf("own_ping");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClockPing> CODEC = StreamCodec.of((b, p) -> b.writeDouble(p.client), b -> new ClockPing(b.readDouble()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClockPong(double client, double server) implements CustomPacketPayload {
        public static final Type<ClockPong> TYPE = typeOf("own_pong");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClockPong> CODEC = StreamCodec.of((b, p) -> { b.writeDouble(p.client); b.writeDouble(p.server); }, b -> new ClockPong(b.readDouble(), b.readDouble()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SimRadius(float radius) implements CustomPacketPayload {
        public static final Type<SimRadius> TYPE = typeOf("own_radius");
        public static final StreamCodec<RegistryFriendlyByteBuf, SimRadius> CODEC = StreamCodec.of((b, p) -> b.writeFloat(p.radius), b -> new SimRadius(b.readFloat()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
