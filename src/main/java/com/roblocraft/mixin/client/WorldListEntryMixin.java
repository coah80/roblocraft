package com.roblocraft.mixin.client;

import com.roblocraft.client.place.PlaceLabels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldSelectionList.WorldListEntry.class)
public abstract class WorldListEntryMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final LevelSummary summary;

    @Inject(method = "render", at = @At("TAIL"))
    private void roblocraft$placeLabel(GuiGraphics graphics, int index, int top, int left, int width, int height,
            int mouseX, int mouseY, boolean hovering, float partialTick, CallbackInfo ci) {
        if (!PlaceLabels.isPlace(this.summary)) {
            return;
        }
        Component label = Component.literal("Roblox place");
        Font font = this.minecraft.font;
        graphics.drawString(font, label, left + width - 40 - font.width(label), top + 1, 0xFF32B5FF, false);
    }
}
