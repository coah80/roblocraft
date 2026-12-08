package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.ToastContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.components.toasts.*;
import net.minecraft.world.item.ItemStack;

@Mixin(AdvancementToast.class)
public abstract class AdvancementToastMixin implements ToastContent {
    @Shadow private net.minecraft.advancements.AdvancementHolder advancement;
    public Content roblocraft$content(){return advancement.value().display().map(d->new Content(d.getTitle().getString(),d.getDescription().getString(),d.getIcon())).orElse(new Content("","",ItemStack.EMPTY,null,true));}
}
