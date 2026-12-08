package com.roblocraft.client.gear;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.Roblocraft;
import com.roblocraft.gear.GearKind;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import org.joml.Quaternionf;

public final class HeldTuning {
    private record Transform(float tx, float ty, float tz, float rx, float ry, float rz, float scale) {}

    private static final Transform IDENTITY = new Transform(0, 0, 0, 0, 0, 0, 1);
    private static final Map<GearKind, Transform> DEFAULTS = defaults();

    private static Map<GearKind, Transform> defaults() {
        try (var input = HeldTuning.class.getResourceAsStream("/assets/roblocraft/held_tuning.json")) {
            if (input == null) return Map.of();
            return read(JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject(), Map.of());
        } catch (Exception e) {
            Roblocraft.LOGGER.warn("Could not load held gear tuning", e);
            return Map.of();
        }
    }

    private static float number(JsonObject object, String key, float fallback) {
        if (!object.has(key)) return fallback;
        var value = object.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(key);
        float number = value.getAsFloat();
        if (!Float.isFinite(number) || key.equals("scale") && number <= 0) throw new IllegalArgumentException(key);
        return number;
    }

    private static Map<GearKind, Transform> read(JsonObject json, Map<GearKind, Transform> base) {
        var result = new EnumMap<GearKind, Transform>(GearKind.class);
        result.putAll(base);
        for (var kind : GearKind.values()) {
            if (kind.buildTool() || !json.has(kind.id)) continue;
            var object = json.getAsJsonObject(kind.id);
            var old = base.getOrDefault(kind, IDENTITY);
            result.put(kind, new Transform(number(object, "tx", old.tx), number(object, "ty", old.ty), number(object, "tz", old.tz),
                number(object, "rx", old.rx), number(object, "ry", old.ry), number(object, "rz", old.rz), number(object, "scale", old.scale)));
        }
        return result;
    }

    public static void apply(GearKind kind, boolean left, PoseStack pose) {
        var tuning = DEFAULTS.getOrDefault(kind, IDENTITY);
        float side = left ? -1 : 1;
        pose.translate(side * tuning.tx, tuning.ty, tuning.tz);
        pose.mulPose(new Quaternionf().rotateYXZ((float) Math.toRadians(side * tuning.ry), (float) Math.toRadians(tuning.rx), (float) Math.toRadians(side * tuning.rz)));
        pose.scale(tuning.scale, tuning.scale, tuning.scale);
    }

    private HeldTuning() {}
}
