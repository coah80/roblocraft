package com.roblocraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

public final class PaintTintAtlas {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("roblocraft", "dynamic/paint_tint_atlas");
    private static final float TARGET_MEAN = .78f, MIN_DEVIATION = .16f, MAX_DEVIATION = .3f;
    private static boolean built;

    private PaintTintAtlas() {}

    public static void reload() { built = false; }

    public static ResourceLocation texture() {
        if (!built) build();
        return ID;
    }

    private static void build() {
        var minecraft = Minecraft.getInstance();
        var atlas = minecraft.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        var access = (com.roblocraft.mixin.client.TextureAtlasAccess) atlas;
        var image = new NativeImage(NativeImage.Format.RGBA, access.roblocraft$width(), access.roblocraft$height(), true);
        int sprites = 0;
        for (var sprite : access.roblocraft$sprites().values()) {
            var contents = sprite.contents();
            var source = ((com.roblocraft.mixin.client.SpriteContentsAccess) contents).roblocraft$originalImage();
            int w = Math.min(contents.width(), source.getWidth()), h = Math.min(contents.height(), source.getHeight());
            source.copyRect(image, 0, 0, sprite.getX(), sprite.getY(), w, h, false, false);
            greyscale(image, sprite.getX(), sprite.getY(), w, h);
            sprites++;
        }
        minecraft.getTextureManager().register(ID, new DynamicTexture(image));
        com.roblocraft.Roblocraft.LOGGER.info("[PaintTint] built {}x{} grey atlas from {} sprites", image.getWidth(), image.getHeight(), sprites);
        built = true;
    }

    private static void greyscale(NativeImage image, int x0, int y0, int w, int h) {
        double sum = 0, squares = 0;
        int count = 0;
        for (int y = y0; y < y0 + h; y++)
            for (int x = x0; x < x0 + w; x++) {
                int abgr = image.getPixelRGBA(x, y);
                if ((abgr >>> 24) < 16) continue;
                float lum = luminance(abgr);
                sum += lum;
                squares += lum * lum;
                count++;
            }
        if (count == 0) return;
        float mean = (float) (sum / count);
        float deviation = (float) Math.sqrt(Math.max(0, squares / count - (double) mean * mean));
        float gain = Math.clamp(deviation, MIN_DEVIATION, MAX_DEVIATION) / Math.max(deviation, .005f);
        for (int y = y0; y < y0 + h; y++)
            for (int x = x0; x < x0 + w; x++) {
                int abgr = image.getPixelRGBA(x, y);
                int grey = Math.round(Math.clamp(TARGET_MEAN + (luminance(abgr) - mean) * gain, 0f, 1f) * 255f);
                image.setPixelRGBA(x, y, (abgr & 0xff000000) | grey << 16 | grey << 8 | grey);
            }
    }

    private static float luminance(int abgr) {
        float r = (abgr & 255) / 255f, g = (abgr >> 8 & 255) / 255f, b = (abgr >> 16 & 255) / 255f;
        return .299f * r + .587f * g + .114f * b;
    }
}
