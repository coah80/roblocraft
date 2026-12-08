package com.roblocraft.mixin.client;

import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BakedGlyph.class)
public interface BakedGlyphAccess {
    @Accessor("renderTypes") GlyphRenderTypes robloxRenderTypes();
    @Accessor("u0") float robloxU0();
    @Accessor("u1") float robloxU1();
    @Accessor("v0") float robloxV0();
    @Accessor("v1") float robloxV1();
    @Accessor("left") float robloxLeft();
    @Accessor("right") float robloxRight();
    @Accessor("up") float robloxUp();
    @Accessor("down") float robloxDown();
}
