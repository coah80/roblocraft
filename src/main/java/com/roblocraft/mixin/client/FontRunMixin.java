package com.roblocraft.mixin.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.roblocraft.client.ui.RobloxTextRun;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

public final class FontRunMixin {
    private FontRunMixin(){}

    @Mixin(Font.class)
    public abstract static class Text {
        @Inject(method="renderText(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F",at=@At("HEAD"))
        private void robloxRunString(String text,float x,float y,int color,boolean shadow,Matrix4f pose,MultiBufferSource buffers,Font.DisplayMode mode,int background,int light,CallbackInfoReturnable<Float> cir){
            RobloxTextRun.begin((Font)(Object)this,text);
        }
        @Inject(method="renderText(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F",at=@At("HEAD"))
        private void robloxRunSequence(FormattedCharSequence text,float x,float y,int color,boolean shadow,Matrix4f pose,MultiBufferSource buffers,Font.DisplayMode mode,int background,int light,CallbackInfoReturnable<Float> cir){
            RobloxTextRun.begin((Font)(Object)this,text);
        }
    }

    @Mixin(targets="net.minecraft.client.gui.Font$StringRenderOutput")
    public abstract static class Output {
        @Inject(method="accept",at=@At("HEAD"))
        private void robloxNext(int index,Style style,int codePoint,CallbackInfoReturnable<Boolean> cir){RobloxTextRun.next();}
        @ModifyArg(method="accept",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/Font;renderChar(Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;ZZFFFLorg/joml/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFI)V"),index=4)
        private float robloxPen(float x){return x+RobloxTextRun.offset();}
        @ModifyArgs(method="accept",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/Font;renderChar(Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;ZZFFFLorg/joml/Matrix4f;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFI)V"))
        private void robloxEmojiColor(Args args){
            if(!com.roblocraft.client.ui.SourceSansGlyphProvider.colored(args.get(0)))return;
            args.set(8,1f);args.set(9,1f);args.set(10,1f);
        }
    }
}
