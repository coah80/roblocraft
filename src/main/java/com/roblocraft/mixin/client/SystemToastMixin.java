package com.roblocraft.mixin.client;

import com.roblocraft.client.ui.ToastContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.gui.components.toasts.*;
import net.minecraft.world.item.ItemStack;

@Mixin(SystemToast.class)
public abstract class SystemToastMixin implements ToastContent {
    @Shadow private net.minecraft.network.chat.Component title;
    @Shadow private java.util.List<net.minecraft.util.FormattedCharSequence> messageLines;
    @Shadow private boolean forceHide;
    public Content roblocraft$content(){var text=new StringBuilder();for(var line:messageLines){if(!text.isEmpty())text.append(' ');line.accept((i,s,c)->{text.appendCodePoint(c);return true;});}return new Content(title.getString(),text.toString(),ItemStack.EMPTY,null,forceHide);}
}
