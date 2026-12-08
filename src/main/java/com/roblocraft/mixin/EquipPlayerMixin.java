package com.roblocraft.mixin;

import com.roblocraft.EquipState;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Player.class)
public abstract class EquipPlayerMixin implements EquipState {
    @Unique private static final EntityDataAccessor<Boolean> ROBLOX_UNEQUIPPED = SynchedEntityData.defineId(Player.class, EntityDataSerializers.BOOLEAN);
    @Inject(method="defineSynchedData", at=@At("TAIL"))
    private void robloxDefineEquip(SynchedEntityData.Builder builder, CallbackInfo ci) { builder.define(ROBLOX_UNEQUIPPED, false); }
    public boolean robloxUnequipped() { return ((Player)(Object)this).getEntityData().get(ROBLOX_UNEQUIPPED); }
    public void robloxUnequipped(boolean value) {
        var player = (Player)(Object)this;
        if (value) player.stopUsingItem();
        player.getEntityData().set(ROBLOX_UNEQUIPPED, value);
    }
    @Inject(method="getItemBySlot", at=@At("HEAD"), cancellable=true)
    private void robloxEmptyHand(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> ci) {
        if (slot == EquipmentSlot.MAINHAND && robloxUnequipped()) ci.setReturnValue(ItemStack.EMPTY);
        if(slot==EquipmentSlot.MAINHAND||slot==EquipmentSlot.OFFHAND){var p=(Player)(Object)this;var held=com.roblocraft.luau.mc.ToolBridge.held(p);if(held!=null&&(slot==EquipmentSlot.MAINHAND&&com.roblocraft.luau.mc.ToolBridge.id(p.getInventory().getSelected())!=held.netId||slot==EquipmentSlot.OFFHAND&&p.getInventory().offhand.getFirst().getItem() instanceof com.roblocraft.gear.GearItem))ci.setReturnValue(ItemStack.EMPTY);}
    }
    @Redirect(method="getDestroySpeed", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/player/Inventory;getDestroySpeed(Lnet/minecraft/world/level/block/state/BlockState;)F"))
    private float robloxMiningSpeed(Inventory inventory, net.minecraft.world.level.block.state.BlockState state) { return ((Player)(Object)this).getMainHandItem().getDestroySpeed(state); }
    @Redirect(method="hasCorrectToolForDrops", at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/player/Inventory;getSelected()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack robloxHarvestTool(Inventory inventory) { return ((Player)(Object)this).getMainHandItem(); }
}
