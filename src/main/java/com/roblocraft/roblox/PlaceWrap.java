package com.roblocraft.roblox;

import com.roblocraft.client.avatar.R15Rig;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;

public final class PlaceWrap {
    private PlaceWrap() {}

    public record Layer(String name, int order, RbxMesh mesh, RbxMesh reference, RbxMesh cage, float[] referenceOrigin, float[] cageOrigin, float[] importOrigin, float puffiness, float shrink, String attachment, float[] meshScale, byte[] hidden) {}
    public record Target(RbxMesh cage, float[] origin, float[] importOrigin, float[] scale, RbxMesh mesh, float[] meshScale, byte[] hidden) {}
    public record Solved(RbxMesh[] layers, BuiltAvatar.Weights[] weights, RbxMesh[] bodies, List<String> notes) {}

    public static Solved fit(List<Layer> layers, Target[] targets, Matrix4f[] rest) {
        List<String> notes = new ArrayList<>();
        var bodies = new LayeredClothing.Body[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) if (targets[p] != null && targets[p].cage() != null) bodies[p] = new LayeredClothing.Body(targets[p].cage(), targets[p].origin(), targets[p].importOrigin(), targets[p].scale(), hidden(targets[p].hidden(), R15Rig.NAMES[p], notes));
        List<LayeredClothing.Item> items = new ArrayList<>();
        for (Layer l : layers) items.add(new LayeredClothing.Item(0, l.name(), l.order(), l.mesh(), l.reference(), l.cage(), l.referenceOrigin(), l.cageOrigin(), l.importOrigin(), null, 0xffffff, l.puffiness(), l.shrink(), BuiltAvatar.Surface.NONE, l.attachment(), l.meshScale(), hidden(l.hidden(), l.name(), notes)));
        var fit = LayeredClothing.build(items, bodies, rest, notes);
        RbxMesh[] meshes = new RbxMesh[layers.size()];
        BuiltAvatar.Weights[] weights = new BuiltAvatar.Weights[layers.size()];
        for (var built : fit.built()) {
            int index = items.indexOf(built.item());
            if (index < 0) continue;
            meshes[index] = built.result().mesh();
            weights[index] = built.result().weights();
        }
        RbxMesh[] shaped = new RbxMesh[R15Rig.PARTS];
        for (int p = 0; p < R15Rig.PARTS; p++) {
            Target t = targets[p];
            if (t == null || t.mesh() == null) continue;
            float[] s = t.meshScale();
            var piece = fit.apply(new BuiltAvatar.Piece(p, t.mesh(), "", null, 0xffffff, new Matrix4f().scale(s[0], s[1], s[2])), rest);
            if (piece.mesh() != t.mesh()) shaped[p] = piece.mesh();
        }
        return new Solved(meshes, weights, shaped, notes);
    }

    private static HsrData hidden(byte[] asset, String name, List<String> notes) {
        if (asset == null) return null;
        try { return HsrData.parse(asset); }
        catch (java.io.IOException | RuntimeException e) { notes.add("hidden surface data of " + name + " unreadable: " + e); return null; }
    }
}
