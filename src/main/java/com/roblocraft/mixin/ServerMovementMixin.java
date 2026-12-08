package com.roblocraft.mixin;

import com.roblocraft.RobloxServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerMovementMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Inject(method="handlePlayerAction", at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V",shift=At.Shift.AFTER), cancellable=true)
    private void robloxNoHiddenSwap(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if(packet.getAction()==net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND && com.roblocraft.EquipState.unequipped(player))ci.cancel();
    }
    @Inject(method="handleSetCarriedItem", at=@At("HEAD"))
    private void robloxEquipSlot(net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (player.server.isSameThread() && packet.getSlot() >= 0 && packet.getSlot() < 9 && packet.getSlot() != player.getInventory().selected) ((com.roblocraft.EquipState)player).robloxUnequipped(false);
    }
    @ModifyConstant(method = "handleMovePlayer", constant = @Constant(floatValue = 100.0F))
    private float robloxSpeedCheck(float vanilla) { return RobloxServer.enabled(player) ? Float.MAX_VALUE : vanilla; }
    @ModifyConstant(method = "handleMovePlayer", constant = @Constant(doubleValue = 0.0625))
    private double robloxSubstepTolerance(double vanilla) { return RobloxServer.enabled(player) ? 1 : vanilla; }
    /** The character collides as a torso and head rather than the vanilla 0.6 x 1.8 box, so its position may overlap blocks the vanilla box cannot. */
    @Inject(method = "isPlayerCollidingWithAnythingNew", at = @At("HEAD"), cancellable = true)
    private void robloxMayOverlap(net.minecraft.world.level.LevelReader level, net.minecraft.world.phys.AABB box, double x, double y, double z, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci) { if (RobloxServer.enabled(player)) ci.setReturnValue(false); }
    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void robloxHang(ServerboundMovePlayerPacket packet, CallbackInfo ci) { if (RobloxServer.enabled(player)) clientIsFloating = false; }
}
