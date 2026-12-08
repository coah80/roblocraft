package com.roblocraft.mixin.client;

import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.FontTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;
import java.util.List;

@Mixin(FontSet.class)
public interface FontSetAccess {
    @Accessor("textures") List<FontTexture> robloxTextures();
    @Invoker("resetTextures") void robloxResetTextures();
}
