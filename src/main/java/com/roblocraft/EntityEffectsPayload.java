package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The mod's per-entity effect state (Roblox flames, gear paint tint, ForceField expiry), sent only to clients that run the mod. */
public record EntityEffectsPayload(int entity, boolean burning, int tint, long forceUntil, boolean forceVisible) implements CustomPacketPayload {
    public static final Type<EntityEffectsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "entity_effects"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EntityEffectsPayload> CODEC = StreamCodec.of(
        (buf, value) -> { buf.writeVarInt(value.entity); buf.writeBoolean(value.burning); buf.writeInt(value.tint); buf.writeLong(value.forceUntil); buf.writeBoolean(value.forceVisible); },
        buf -> new EntityEffectsPayload(buf.readVarInt(), buf.readBoolean(), buf.readInt(), buf.readLong(), buf.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
