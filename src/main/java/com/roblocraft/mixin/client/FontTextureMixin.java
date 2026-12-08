package com.roblocraft.mixin.client;

import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.roblocraft.client.ui.ExactTextType;
import com.roblocraft.client.ui.SnappedGlyph;
import com.roblocraft.client.ui.SourceSansGlyphProvider;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FontTexture.class)
public abstract class FontTextureMixin {
    @Unique private GlyphRenderTypes robloxExact;
    @Inject(method="add",at=@At("RETURN"),cancellable=true)
    private void robloxSnapped(SheetGlyphInfo info,CallbackInfoReturnable<BakedGlyph> cir){
        BakedGlyph glyph=cir.getReturnValue();
        if(glyph==null||!(info instanceof SourceSansGlyphProvider.Sheet sheet))return;
        ((FontTexture)(Object)this).setFilter(true,false);
        var a=(BakedGlyphAccess)glyph;
        GlyphRenderTypes types=a.robloxRenderTypes();
        if(sheet.exact()){
            if(robloxExact==null)robloxExact=ExactTextType.types((FontTexture)(Object)this);
            types=robloxExact;
        }
        cir.setReturnValue(new SnappedGlyph(types,a.robloxU0(),a.robloxU1(),a.robloxV0(),a.robloxV1(),a.robloxLeft(),a.robloxRight(),a.robloxUp(),a.robloxDown(),sheet.snapX()));
    }
}
