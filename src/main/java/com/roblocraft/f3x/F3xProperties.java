package com.roblocraft.f3x;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.util.List;

public final class F3xProperties {
    public static final List<String> SHAPES = List.of("Normal", "Truss", "Wedge", "Corner", "Cylinder", "Ball", "Seat", "VehicleSeat", "Spawn");
    private static final List<String> PLACE_SHAPES = List.of("RbxWedge", "RbxCorner", "RbxTruss");
    public static final List<String> SURFACES = List.of("Studs", "Inlets", "Smooth", "Weld", "Glue", "Universal", "Hinge", "Motor", "SteppingMotor", "SmoothNoOutlines");
    public static final List<String> MESHES = List.of("Head", "Sphere", "Cylinder", "Brick", "Wedge", "FileMesh");
    public static final List<String> FILE_MESHES = List.of("head", "head_a", "head_b", "head_c", "head_d", "head_e", "head_f", "head_g", "head_h", "head_i", "head_j", "head_k", "head_l", "head_m", "head_n", "head_o", "head_p", "torso", "left_arm", "right_arm", "left_leg", "right_leg");
    public static final List<String> TEXTURES = List.of("face", "spawn", "roblox", "dirt", "grass", "studs", "inlets", "weld", "universal");

    private F3xProperties() {}

    public static int trussStyle(String style) {
        return style.equals("BridgeStyleSupports") ? 1 : style.equals("NoSupports") ? 2 : 0;
    }

    public static String shape(CompoundTag building) {
        return building.contains("Shape", Tag.TAG_STRING) ? building.getString("Shape") : "Normal";
    }

    public static CompoundTag validate(CompoundTag building) {
        if (building.contains("Shape") && !PLACE_SHAPES.contains(building.getString("Shape"))) choice(building, "Shape", SHAPES);
        if (building.contains("Surfaces")) {
            CompoundTag surfaces = compound(building, "Surfaces");
            for (String face : surfaces.getAllKeys()) { face(face); choice(surfaces, face, SURFACES); }
        }
        if (building.contains("Mesh")) {
            CompoundTag mesh = compound(building, "Mesh");
            choice(mesh, "Kind", MESHES);
            if (mesh.getString("Kind").equals("FileMesh")) choice(mesh, "Asset", FILE_MESHES);
            else if (mesh.contains("Asset") && !mesh.getString("Asset").isEmpty()) choice(mesh, "Asset", FILE_MESHES);
            for (String axis : List.of("X", "Y", "Z")) {
                number(mesh, "Scale" + axis, .001, 100, 1);
                number(mesh, "Offset" + axis, -1000, 1000, 0);
            }
            color(mesh, "Color");
        }
        if (building.contains("Textures")) {
            CompoundTag textures = compound(building, "Textures");
            for (String face : textures.getAllKeys()) {
                face(face);
                CompoundTag texture = compound(textures, face);
                choice(texture, "Kind", List.of("Decal", "Texture"));
                choice(texture, "Asset", TEXTURES);
                number(texture, "Transparency", 0, 1, 0);
                number(texture, "U", .01, 1000, 2);
                number(texture, "V", .01, 1000, 2);
            }
        }
        if (building.contains("Light")) {
            CompoundTag light = compound(building, "Light");
            choice(light, "Kind", List.of("PointLight", "SpotLight"));
            color(light, "Color");
            number(light, "Brightness", 0, 100, 1);
            number(light, "Range", 0, 60, 8);
            number(light, "Angle", 0, 180, 90);
            if (light.contains("Face") && (!light.contains("Face", Tag.TAG_INT) || light.getInt("Face") < 0 || light.getInt("Face") > 5))
                throw new IllegalArgumentException("Light face must be 0 to 5");
        }
        return building.copy();
    }

    public static double value(CompoundTag tag, String key, double fallback) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(key) : fallback;
    }

    private static CompoundTag compound(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid " + key);
        return tag.getCompound(key);
    }

    private static void choice(CompoundTag tag, String key, List<String> choices) {
        if (!tag.contains(key, Tag.TAG_STRING) || !choices.contains(tag.getString(key))) throw new IllegalArgumentException("Invalid " + key);
    }

    private static void face(String face) {
        if (!List.of("0", "1", "2", "3", "4", "5").contains(face)) throw new IllegalArgumentException("Face must be 0 to 5");
    }

    private static void color(CompoundTag tag, String key) {
        if (tag.contains(key) && (!tag.contains(key, Tag.TAG_INT) || tag.getInt(key) < 0 || tag.getInt(key) > 0xffffff)) throw new IllegalArgumentException("Invalid RGB color");
    }

    private static void number(CompoundTag tag, String key, double min, double max, double fallback) {
        double n = value(tag, key, fallback);
        if (tag.contains(key) && !tag.contains(key, Tag.TAG_ANY_NUMERIC) || !Double.isFinite(n) || n < min || n > max) throw new IllegalArgumentException("Invalid " + key);
    }
}
