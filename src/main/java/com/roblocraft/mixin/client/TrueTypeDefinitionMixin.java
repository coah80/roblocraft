package com.roblocraft.mixin.client;

import com.mojang.blaze3d.font.GlyphProvider;
import com.roblocraft.client.ui.SourceSansGlyphProvider;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.io.IOException;
import java.io.UncheckedIOException;

@Mixin(TrueTypeGlyphProviderDefinition.class)
public abstract class TrueTypeDefinitionMixin {
    @Inject(method="load",at=@At("HEAD"),cancellable=true)
    private void robloxSourceSans(ResourceManager resources,CallbackInfoReturnable<GlyphProvider> cir){
        var definition=(TrueTypeGlyphProviderDefinition)(Object)this;
        if(!definition.location().getNamespace().equals("roblocraft"))return;
        try{cir.setReturnValue(com.roblocraft.client.ui.FallbackFonts.stack(SourceSansGlyphProvider.load(resources,definition.location(),definition.size(),definition.skip()),resources,definition.size(),com.roblocraft.client.ui.FallbackFonts.bold(definition.location().getPath())));}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
}
