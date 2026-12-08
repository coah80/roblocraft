package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauNetPayload(int kind, byte[] body) implements CustomPacketPayload {
    public static final int HELLO = 1, SNAP = 2, DELTA = 3, RESET = 4, STATE = 5, REMOTE = 6, CHAT = 7, TRACKS = 8, VELOCITY = 9;
    public static final Type<LuauNetPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_net"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauNetPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.kind);
        b.writeVarInt(p.body.length);
        b.writeBytes(p.body);
    }, b -> {
        int kind = b.readVarInt();
        int n = b.readVarInt();
        if (n < 0 || n > 1_000_000) throw new IllegalArgumentException("luau packet");
        byte[] body = new byte[n];
        b.readBytes(body);
        return new LuauNetPayload(kind, body);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
