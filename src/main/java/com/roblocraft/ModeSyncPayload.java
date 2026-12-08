package com.roblocraft;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ModeSyncPayload(UUID player, boolean roblox) implements CustomPacketPayload {
    public static final Type<ModeSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "mode_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ModeSyncPayload> CODEC = StreamCodec.of((buf, value) -> { buf.writeUUID(value.player); buf.writeBoolean(value.roblox); }, buf -> new ModeSyncPayload(buf.readUUID(), buf.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
