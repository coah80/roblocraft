package com.roblocraft.mixin.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Font.class)
public interface FontAccess {
    @Invoker("getFontSet") FontSet robloxFontSet(ResourceLocation font);
    @Accessor("filterFishyGlyphs") boolean robloxFishy();
}
