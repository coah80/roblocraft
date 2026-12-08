package com.roblocraft.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Invoker("pickBlock") void robloxPick();
    @Invoker("startUseItem") void robloxUse();
    @Accessor("fontManager") net.minecraft.client.gui.font.FontManager robloxFontManager();
}
