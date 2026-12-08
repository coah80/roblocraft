package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.ToastContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.components.toasts.*;
import net.minecraft.world.item.ItemStack;

@Mixin(RecipeToast.class)
public abstract class RecipeToastMixin implements ToastContent {
    @Shadow private java.util.List<net.minecraft.world.item.crafting.RecipeHolder<?>> recipes;
    public Content roblocraft$content(){var mc=net.minecraft.client.Minecraft.getInstance();var icon=recipes.isEmpty()||mc.level==null?ItemStack.EMPTY:recipes.get((int)(net.minecraft.Util.getMillis()/1000%recipes.size())).value().getResultItem(mc.level.registryAccess());return new Content(net.minecraft.network.chat.Component.translatable("recipe.toast.title").getString(),net.minecraft.network.chat.Component.translatable("recipe.toast.description").getString(),icon,null,recipes.isEmpty());}
}
