package com.roblocraft;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record EquipStatePayload(boolean unequipped) implements CustomPacketPayload {
    public static final Type<EquipStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "equip_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EquipStatePayload> CODEC = StreamCodec.of((buf, value) -> buf.writeBoolean(value.unequipped), buf -> new EquipStatePayload(buf.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
