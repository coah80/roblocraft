package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.ToastContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.components.toasts.*;
import net.minecraft.world.item.ItemStack;

@Mixin(TutorialToast.class)
public abstract class TutorialToastMixin implements ToastContent {
    @Shadow private net.minecraft.network.chat.Component title,message;
    @Shadow private TutorialToast.Icons icon;
    @Shadow private Toast.Visibility visibility;
    public Content roblocraft$content(){return new Content(title.getString(),message==null?"":message.getString(),ItemStack.EMPTY,icon,visibility==Toast.Visibility.HIDE);}
}
