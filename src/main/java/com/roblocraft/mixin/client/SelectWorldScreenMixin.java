package com.roblocraft.mixin.client;

import com.roblocraft.client.F3xNoticeScreen;
import com.roblocraft.client.place.ImportPlaceScreen;
import com.roblocraft.client.place.PlaceImport;
import com.roblocraft.client.place.PlaceLabels;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void roblocraft$importButton(CallbackInfo ci) {
        Screen screen = (Screen)(Object)this;
        PlaceLabels.clear();
        for (GuiEventListener child : new ArrayList<GuiEventListener>(screen.children())) {
            if (child instanceof AbstractWidget widget && widget.getY() >= screen.height - 60) {
                widget.setY(widget.getY() - 24);
            }
        }
        Button button = Button.builder(Component.literal("Import Roblox place"), b -> roblocraft$openImport(screen))
                .bounds(screen.width / 2 - 154, screen.height - 28, 308, 20).build();
        ((ScreenAccess)this).roblocraft$addRenderableWidget(button);
    }

    @Unique
    private static void roblocraft$openImport(Screen parent) {
        Minecraft minecraft = Minecraft.getInstance();
        Path file;
        try {
            file = PlaceImport.pickFile();
        } catch (IOException e) {
            minecraft.setScreen(new F3xNoticeScreen(e.getMessage()));
            return;
        }
        if (file == null) {
            return;
        }
        ImportPlaceScreen.open(parent, file);
    }
}
