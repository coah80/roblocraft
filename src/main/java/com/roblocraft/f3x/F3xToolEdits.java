package com.roblocraft.f3x;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.nbt.CompoundTag;
import java.util.Set;

final class F3xToolEdits {
    static final Set<String> ACTIONS = Set.of("surface", "mesh", "meshasset", "meshscale", "meshoffset", "meshcolor",
            "texture", "texalpha", "texu", "texv", "light", "lightcolor", "brightness", "range", "lightangle", "lightface");

    static int face(double value, boolean all) {
        if (!Double.isFinite(value) || value != Math.rint(value) || value < (all ? -1 : 0) || value > 5)
            throw new IllegalArgumentException("Invalid face");
        return (int) value;
    }

    private static double bounded(double value, double min, double max, String name) {
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(name + " must be " + min + " to " + max);
        return value;
    }

    static void edit(PhysicsPartEntity part, F3xPayload request) {
        var data = part.building();
        switch (request.action()) {
            case "surface" -> {
                if (!F3xProperties.SURFACES.contains(request.material())) throw new IllegalArgumentException("Unknown surface");
                int face = face(request.amount(), true);
                var surfaces = data.getCompound("Surfaces");
                for (int side = 0; side < 6; side++) if (face == -1 || face == side) surfaces.putString(Integer.toString(side), request.material());
                data.put("Surfaces", surfaces);
            }
            case "mesh" -> {
                if (request.material().equals("Remove")) data.remove("Mesh");
                else {
                    if (!F3xProperties.MESHES.contains(request.material())) throw new IllegalArgumentException("Unknown mesh type");
                    var mesh = data.contains("Mesh") ? data.getCompound("Mesh") : meshDefaults();
                    mesh.putString("Kind", request.material());
                    if (request.material().equals("FileMesh") && !F3xProperties.FILE_MESHES.contains(mesh.getString("Asset")))
                        mesh.putString("Asset", F3xProperties.FILE_MESHES.getFirst());
                    data.put("Mesh", mesh);
                }
            }
            case "meshasset", "meshscale", "meshoffset", "meshcolor" -> {
                if (!data.contains("Mesh")) throw new IllegalArgumentException("Add a mesh first");
                var mesh = data.getCompound("Mesh");
                switch (request.action()) {
                    case "meshasset" -> {
                        if (!mesh.getString("Kind").equals("FileMesh") || !F3xProperties.FILE_MESHES.contains(request.material()))
                            throw new IllegalArgumentException("Choose a shipped FileMesh");
                        mesh.putString("Asset", request.material());
                    }
                    case "meshscale" -> mesh.putDouble("Scale" + axis(request.axis()), bounded(request.amount(), .01, 100, "Mesh scale"));
                    case "meshoffset" -> mesh.putDouble("Offset" + axis(request.axis()), bounded(request.amount(), -100, 100, "Mesh offset"));
                    case "meshcolor" -> mesh.putInt("Color", request.color() & 0xffffff);
                }
                data.put("Mesh", mesh);
            }
            case "texture" -> {
                int face = face(request.amount(), false);
                var textures = data.getCompound("Textures");
                if (request.mode() == 2) textures.remove(Integer.toString(face));
                else {
                    if (!F3xProperties.TEXTURES.contains(request.material())) throw new IllegalArgumentException("Choose a built-in texture");
                    var texture = textures.getCompound(Integer.toString(face));
                    if (texture.isEmpty()) { texture.putDouble("U", 2); texture.putDouble("V", 2); }
                    texture.putString("Kind", request.mode() == 0 ? "Decal" : "Texture");
                    texture.putString("Asset", request.material());
                    textures.put(Integer.toString(face), texture);
                }
                data.put("Textures", textures);
            }
            case "texalpha", "texu", "texv" -> {
                int face = face(request.axis(), false);
                var textures = data.getCompound("Textures");
                String key = Integer.toString(face);
                if (!textures.contains(key)) throw new IllegalArgumentException("Add a texture on this face first");
                var texture = textures.getCompound(key);
                String property = request.action().equals("texalpha") ? "Transparency" : request.action().equals("texu") ? "U" : "V";
                texture.putDouble(property, bounded(request.amount(), property.equals("Transparency") ? 0 : .01, property.equals("Transparency") ? 1 : 1000, property));
                textures.put(key, texture); data.put("Textures", textures);
            }
            case "light" -> {
                if (request.material().equals("Remove")) data.remove("Light");
                else {
                    if (!Set.of("PointLight", "SpotLight").contains(request.material())) throw new IllegalArgumentException("Unknown light type");
                    var light = data.contains("Light") ? data.getCompound("Light") : new CompoundTag();
                    if (light.isEmpty()) {
                        light.putInt("Color", 0xffffff); light.putDouble("Brightness", 1);
                        light.putDouble("Range", request.material().equals("SpotLight") ? 16 : 8);
                        light.putDouble("Angle", 90); light.putInt("Face", 2);
                    }
                    light.putString("Kind", request.material()); data.put("Light", light);
                }
            }
            case "lightcolor", "brightness", "range", "lightangle", "lightface" -> {
                if (!data.contains("Light")) throw new IllegalArgumentException("Add a light first");
                var light = data.getCompound("Light");
                switch (request.action()) {
                    case "lightcolor" -> light.putInt("Color", request.color() & 0xffffff);
                    case "brightness" -> light.putDouble("Brightness", bounded(request.amount(), 0, 100, "Brightness"));
                    case "range" -> light.putDouble("Range", bounded(request.amount(), 0, 60, "Range"));
                    case "lightangle" -> light.putDouble("Angle", bounded(request.amount(), 0, 180, "Angle"));
                    case "lightface" -> light.putInt("Face", face(request.amount(), false));
                }
                data.put("Light", light);
            }
            default -> throw new IllegalArgumentException("Unknown property edit");
        }
        part.setBuilding(data);
    }

    private static String axis(int axis) {
        if (axis < 0 || axis > 2) throw new IllegalArgumentException("Invalid mesh axis");
        return new String[]{"X", "Y", "Z"}[axis];
    }

    private static CompoundTag meshDefaults() {
        var mesh = new CompoundTag();
        mesh.putString("Kind", "Brick"); mesh.putInt("Color", 0xffffff);
        mesh.putDouble("ScaleX", 1); mesh.putDouble("ScaleY", 1); mesh.putDouble("ScaleZ", 1);
        return mesh;
    }
}
