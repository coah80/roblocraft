package com.roblocraft.client.ui;

import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.components.toasts.TutorialToast;

public interface ToastContent {
    record Content(String title,String text,ItemStack item,TutorialToast.Icons tutorial,boolean hidden) {
        public Content(String title,String text,ItemStack item){this(title,text,item,null,false);}
    }
    Content roblocraft$content();
}
