package com.roblocraft.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.avatar.AvatarClient;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(InventoryScreen.class)
public abstract class InventoryAvatarMixin {
    @Redirect(method="renderEntityInInventory",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/systems/RenderSystem;runAsFancy(Ljava/lang/Runnable;)V",remap=false))
    private static void inventoryDraw(Runnable draw){
        AvatarClient.inventoryDraw(true);
        try{RenderSystem.runAsFancy(draw);}
        finally{AvatarClient.inventoryDraw(false);}
    }
}
