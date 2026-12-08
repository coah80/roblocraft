package com.roblocraft.mixin.client;

import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Redirect(method="pickBlock",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Inventory;findSlotMatchingItem(Lnet/minecraft/world/item/ItemStack;)I"))
    private int robloxPickEquip(net.minecraft.world.entity.player.Inventory inventory,net.minecraft.world.item.ItemStack item){
        int slot=inventory.findSlotMatchingItem(item);
        var player=Minecraft.getInstance().player;
        if((player.getAbilities().instabuild||slot!=-1)&&com.roblocraft.EquipState.unequipped(player))com.roblocraft.client.EquipClient.set(false);
        return slot;
    }
    @Inject(method="getFramerateLimit",at=@At("HEAD"),cancellable=true)
    private void autotestFrameLimit(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> ci){if(Boolean.getBoolean("roblocraft.autotest"))ci.setReturnValue(260);}
    @Inject(method="resizeDisplay",at=@At("TAIL"))
    private void robloxFontDensity(CallbackInfo ci){com.roblocraft.client.ui.RobloxFonts.sync(null);}
    @Inject(method="pauseGame",at=@At("HEAD"),cancellable=true)
    private void robloxPause(boolean pauseOnly,CallbackInfo ci){var mc=Minecraft.getInstance();if(com.roblocraft.client.ui.CoreGui.active()&&mc.screen==null){mc.setScreen(new com.roblocraft.client.ui.RobloxMenu());ci.cancel();}}

    @Inject(method="startAttack",at=@At("HEAD"),cancellable=true)
    private void gearAttack(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> ci){
        if(com.roblocraft.luau.client.ToolClient.click()){ci.setReturnValue(false);return;}
        if(com.roblocraft.client.F3xClient.equipped()){ci.setReturnValue(false);return;}
        var mc=Minecraft.getInstance();var held=mc.player;
        if(!com.roblocraft.gear.GearServer.holding(held))return;
        var item=(com.roblocraft.gear.GearItem)held.getMainHandItem().getItem();
        if(!item.leftClickActivates(held))return;
        boolean vanilla=com.roblocraft.client.gear.GearClient.mcMode(mc);
        com.roblocraft.client.gear.GearClient.click(vanilla?mc.options.keyAttack:null);
        if(!vanilla||mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult)ci.setReturnValue(false);
    }
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void gearContinue(boolean attack,CallbackInfo ci){var player=Minecraft.getInstance().player;if(com.roblocraft.luau.client.ToolClient.tool()!=null||com.roblocraft.gear.GearServer.holding(player)&&com.roblocraft.RobloxServer.enabled(player)||com.roblocraft.client.F3xClient.equipped())ci.cancel();}
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void gearRightClick(CallbackInfo ci){
        try{if(com.roblocraft.client.ui.GuiInput.consumesCurrentRight()){ci.cancel();return;}}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui press check failed",ex);}
        if(com.roblocraft.client.F3xClient.equipped()){ci.cancel();return;}
        var mc=Minecraft.getInstance();var held=mc.player;
        if(!com.roblocraft.gear.GearServer.holding(held))return;
        var item=(com.roblocraft.gear.GearItem)held.getMainHandItem().getItem();
        if(item.vanillaUse(held)||com.roblocraft.client.gear.GearClient.mcMode(mc)&&com.roblocraft.gear.GearHands.passive(item.kind))return;
        if(item.rightClickActivates(held)&&!com.roblocraft.client.gear.GearClient.useHeld(mc.options.keyUse))com.roblocraft.client.gear.GearClient.click(mc.options.keyUse);
        ci.cancel();
    }
    @Redirect(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z"))
    private boolean robloxBreakWithCursor(MouseHandler mouse) { return RobloxCamera.INSTANCE.active() || mouse.isMouseGrabbed(); }
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void robloxPerspective(CallbackInfo ci) {
        var mc=Minecraft.getInstance();
        com.roblocraft.client.gear.GearClient.poll();
        if(com.roblocraft.EquipState.unequipped(mc.player))while(mc.options.keySwapOffhand.consumeClick()){}
        if (RobloxCamera.INSTANCE.active()) while (Minecraft.getInstance().options.keyTogglePerspective.consumeClick()) {}
    }
}
