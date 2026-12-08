package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LuauHumanoidPayload(double walkSpeed, double jumpPower, boolean hasTarget, double tx, double ty, double tz, boolean jump, boolean sit)
    implements CustomPacketPayload {
    public static final Type<LuauHumanoidPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_humanoid"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LuauHumanoidPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeDouble(p.walkSpeed);
        b.writeDouble(p.jumpPower);
        b.writeBoolean(p.hasTarget);
        b.writeDouble(p.tx);
        b.writeDouble(p.ty);
        b.writeDouble(p.tz);
        b.writeBoolean(p.jump);
        b.writeBoolean(p.sit);
    }, b -> new LuauHumanoidPayload(b.readDouble(), b.readDouble(), b.readBoolean(), b.readDouble(), b.readDouble(), b.readDouble(), b.readBoolean(),
        b.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
