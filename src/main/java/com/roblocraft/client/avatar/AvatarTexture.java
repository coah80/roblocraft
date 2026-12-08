package com.roblocraft.client.avatar;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * An avatar color texture that also carries LabPBR style normal and specular maps. Iris asks for those when a shader pack is on: {@link AvatarIris} registers a loader for this class
 * (Iris only knows file based textures), which hands the maps over, so packs that read entity PBR see the SurfaceAppearance maps.
 */
public final class AvatarTexture extends DynamicTexture {
    private final NativeImage normal,specular;
    public AvatarTexture(NativeImage image,NativeImage normal,NativeImage specular){super(image);this.normal=normal;this.specular=specular;}
    boolean hasMaps(){return normal!=null||specular!=null;}
    NativeImage copyNormal(){return copy(normal);}
    NativeImage copySpecular(){return copy(specular);}
    private static NativeImage copy(NativeImage source){if(source==null)return null;var image=new NativeImage(source.getWidth(),source.getHeight(),false);image.copyFrom(source);return image;}
    @Override public void close(){super.close();if(normal!=null)normal.close();if(specular!=null)specular.close();}
}
