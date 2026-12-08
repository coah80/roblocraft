package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PlaceImportPayload(boolean active, int percent, String place) implements CustomPacketPayload {
    public static final Type<PlaceImportPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "place_import"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceImportPayload> CODEC = StreamCodec.of(
        (b, p) -> {
            b.writeBoolean(p.active);
            b.writeVarInt(p.percent);
            b.writeUtf(p.place.length() <= 64 ? p.place : p.place.substring(0, 64), 64);
        },
        b -> new PlaceImportPayload(b.readBoolean(), b.readVarInt(), b.readUtf(64)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
