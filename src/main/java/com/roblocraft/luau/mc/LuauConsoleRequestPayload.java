package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauConsoleRequestPayload(int action, String code) implements CustomPacketPayload {
    public static final int LOG_ON = 0, LOG_OFF = 1, STATS_ON = 2, STATS_OFF = 3, RUN = 4;
    public static final Type<LuauConsoleRequestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_console_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauConsoleRequestPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.action);
        b.writeUtf(p.code, 32000);
    }, b -> new LuauConsoleRequestPayload(b.readVarInt(), b.readUtf(32000)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
