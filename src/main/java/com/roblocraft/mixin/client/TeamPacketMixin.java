package com.roblocraft.mixin.client;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class TeamPacketMixin {
    @Inject(method="handleSetPlayerTeamPacket",at=@At("TAIL"))
    private void team(ClientboundSetPlayerTeamPacket packet,CallbackInfo ci){com.roblocraft.client.ui.CoreGui.teamPacket(packet);}
}
