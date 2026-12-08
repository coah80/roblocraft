package com.roblocraft.mixin;

import com.roblocraft.avatar.AvatarServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class AvatarRespawnMixin {
    @Shadow public ServerPlayer player;
    @Inject(method="handleClientCommand",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V",shift=At.Shift.AFTER),cancellable=true)
    private void avatarGuard(ServerboundClientCommandPacket packet,CallbackInfo ci) {
        if(packet.getAction()==ServerboundClientCommandPacket.Action.PERFORM_RESPAWN && !player.isAlive() && !AvatarServer.canRespawn(player))ci.cancel();
    }
}
