package com.roblocraft.client;

import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.physics.Material;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.level.block.state.BlockState;

final class PartVisual {
    int templateGeneration=-1;
    int version = -1;
    float sx, sy, sz, r, g, b, transparency, reflectance;
    int color, paint = -1;
    Material material = Material.Plastic;
    BlockState state;
    PhysicsPartEntity.RenderMode mode = PhysicsPartEntity.RenderMode.BOX;
    boolean building, neon, translucent, named, forceField;
    boolean scriptTween;

    long rawStamp = Long.MIN_VALUE;
    int rawBlock, rawSky;
    boolean lightDirty = true;
    int shadeInput = Integer.MIN_VALUE, shaded, open;
    int openInput;
    long shadeStamp = Long.MIN_VALUE, openAt = Long.MIN_VALUE, openKey = Long.MIN_VALUE;
    boolean shadeProvisional;
    com.roblocraft.client.lighting.RbxRender.Mode shadeMode;

    long templateKey = Long.MIN_VALUE;
    BlockState templateState;
    BakedQuad[] quads = new BakedQuad[0];
    float[] tint = new float[0];
    int quadCount;
    float ox, oy, oz;
    RenderType moving;

    int typeSignature = Integer.MIN_VALUE;
    Material typeMaterial;
    boolean typeTranslucent;
    PartMaterials.Maps typeMaps;
    RenderType top, bottom, side, decal;
    int faces = -1, typeFaces = -1;
    RenderType[] sides;

    String materialName;
    String variant;
    PartMaterials.Maps maps;
    boolean placeMaterial;
    int resolvedVersion = Integer.MIN_VALUE;
    int resolveAfter;
    int mapsVersion = Integer.MIN_VALUE;

    void reload(PhysicsPartEntity entity) {
        version = entity.dataVersion;
        var size = entity.size();
        sx = size.x;
        sy = size.y;
        sz = size.z;
        color = entity.color();
        r = (color >> 16 & 255) / 255f;
        g = (color >> 8 & 255) / 255f;
        b = (color & 255) / 255f;
        transparency = entity.transparency();
        reflectance = entity.reflectance();
        material = entity.material;
        state = entity.blockState();
        paint = entity.paintTint();
        mode = state != null ? PhysicsPartEntity.RenderMode.BLOCKSTATE : entity.avatarPart() >= 0 ? PhysicsPartEntity.RenderMode.AVATAR_PART : PhysicsPartEntity.RenderMode.BOX;
        building = entity.hasBuildingVisuals();
        faces = entity.buildingView().contains("Faces") ? entity.buildingView().getInt("Faces") : -1;
        neon = material == Material.Neon;
        named = entity.hasCustomName() || entity.isCustomNameVisible();
        translucent = transparency > 0 || entity.forceField();
        forceField = entity.forceField();
        templateKey = Long.MIN_VALUE;
        typeSignature = Integer.MIN_VALUE;
        typeMaterial = null;
        typeTranslucent = false;
        lightDirty = true;
    }

    void setTemplate(BakedQuad[] quads, float[] tint, int count, float ox, float oy, float oz) {
        this.quads = quads;
        this.tint = tint;
        this.quadCount = count;
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
    }
}

