package com.roblocraft.roblox;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** A player's Roblox identity and rig choice. {@code rig} is 0 for R6 and 1 for R15; {@code height} is the R15 avatar height in studs (0 for R6). */
public record UsernamePayload(UUID player, String username, long userId, int rig, float height, long outfit) implements CustomPacketPayload {
    public UsernamePayload(UUID player, String username, long userId) { this(player, username, userId, 0, 0, 0); }
    public UsernamePayload(UUID player, String username, long userId, int rig, float height) { this(player, username, userId, rig, height, 0); }
    public static final Type<UsernamePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "username"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UsernamePayload> CODEC = StreamCodec.of(
        (buffer, payload) -> {
            buffer.writeUUID(payload.player());
            buffer.writeUtf(payload.username(), 20);
            buffer.writeLong(payload.userId());
            buffer.writeByte(payload.rig());
            buffer.writeFloat(payload.height());
            buffer.writeLong(payload.outfit());
        }, buffer -> new UsernamePayload(buffer.readUUID(), buffer.readUtf(20), buffer.readLong(), buffer.readByte() == 1 ? 1 : 0, buffer.readFloat(), buffer.readLong()));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
