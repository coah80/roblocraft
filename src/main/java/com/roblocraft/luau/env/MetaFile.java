package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxColorSequence;
import com.roblocraft.luau.env.types.RbxColorSequenceKeypoint;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxFont;
import com.roblocraft.luau.env.types.RbxNumberRange;
import com.roblocraft.luau.env.types.RbxNumberSequence;
import com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint;
import com.roblocraft.luau.env.types.RbxRect;
import com.roblocraft.luau.env.types.RbxUDim;
import com.roblocraft.luau.env.types.RbxUDim2;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.RbxModel;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;

public final class MetaFile {
    private MetaFile() {}
    private static final java.util.Set<String> unknownProperties = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Set<String> apiProperties = apiProperties();
    private static java.util.Set<String> apiProperties() {
        var names = new java.util.HashSet<String>();
        for (String line : ApiCompat.read()) { String[] f = line.split("\t", -1); if (f[0].equals("P")) names.add(f[2]); }
        return names;
    }
    static void unknown(String name) {
        if (!apiProperties.contains(name) && unknownProperties.add(name)) com.roblocraft.Roblocraft.LOGGER.debug("Meta file ignored unknown property: {}", name);
    }
    static void assign(RbxEnv env, Instance inst, ClassDesc.Property property, Object value) {
        if (property.setter != null) ModelFiles.assign(env, inst, property, value);
        else {
            inst.gen.put(property.name, value);
            if (property.type.equals("Content")) {
                var content = com.roblocraft.luau.env.types.RbxContent.from(value);
                if (content != null && content.uri != null && !content.uri.isEmpty()) {
                    ClassDesc.Property twin = ApiCompat.contentTwin(inst.cls, property.name);
                    if (twin != null) assign(env, inst, twin, content.uri);
                }
            }
        }
    }

    public static JsonObject read(Path file) {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 256 * 1024) return null;
            JsonElement el = JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    static String text(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
    }

    static double[] doubles(JsonElement e) {
        if (e == null) return null;
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            ArrayList<Double> out = new ArrayList<>();
            for (JsonElement i : a) {
                if (i.isJsonArray()) {
                    for (JsonElement j : i.getAsJsonArray()) if (j.isJsonPrimitive() && j.getAsJsonPrimitive().isNumber()) out.add(j.getAsDouble());
                } else if (i.isJsonPrimitive() && i.getAsJsonPrimitive().isNumber()) out.add(i.getAsDouble());
                else return null;
            }
            double[] r = new double[out.size()];
            for (int i = 0; i < r.length; i++) r[i] = out.get(i);
            return r;
        }
        if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            JsonElement min = o.get("min") != null ? o.get("min") : o.get("Min");
            JsonElement max = o.get("max") != null ? o.get("max") : o.get("Max");
            if (min == null || max == null) return null;
            double[] a = doubles(min), b = doubles(max);
            if (a == null || b == null || a.length < 2 || b.length < 2) return null;
            return new double[] {a[0], a[1], b[0], b[1]};
        }
        return null;
    }

    static Object rawValue(String property, JsonElement v) {
        if (v == null || v.isJsonNull()) return null;
        if (v.isJsonPrimitive()) {
            var p = v.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsDouble();
            return p.getAsString();
        }
        if (v.isJsonObject() && v.getAsJsonObject().size() == 1) {
            var e = v.getAsJsonObject().entrySet().iterator().next();
            String type = e.getKey();
            JsonElement inner = e.getValue();
            return switch (type) {
                case "Vector3", "Vector2", "Color3", "Color3uint8", "UDim", "UDim2", "NumberRange", "CFrame", "CoordinateFrame",
                     "Rect", "Ray", "NumberSequence", "ColorSequence", "Vector2int16", "Vector3int16", "PhysicalProperties" -> doubles(inner);
                case "BrickColor" -> inner.isJsonPrimitive() && inner.getAsJsonPrimitive().isNumber() ? inner.getAsDouble() : text(inner);
                case "Enum" -> inner.isJsonPrimitive() && inner.getAsJsonPrimitive().isNumber() ? inner.getAsDouble() : text(inner);
                case "Font" -> {
                    JsonObject f = inner.isJsonObject() ? inner.getAsJsonObject() : null;
                    if (f == null) yield null;
                    String family = text(f.get("Family")) != null ? text(f.get("Family")) : text(f.get("family"));
                    Object w = f.has("Weight") || f.has("weight") ? rawText(f.get("Weight") != null ? f.get("Weight") : f.get("weight")) : "400";
                    Object s = f.has("Style") || f.has("style") ? rawText(f.get("Style") != null ? f.get("Style") : f.get("style")) : "Normal";
                    yield new String[] {family == null ? "" : family, String.valueOf(w), String.valueOf(s),
                        f.has("CachedFaceId") ? String.valueOf(rawText(f.get("CachedFaceId"))) : ""};
                }
                case "String", "Content", "BinaryString", "SharedString", "ProtectedString" -> {
                    if ("BinaryString".equals(type) || "SharedString".equals(type)) {
                        try {
                            yield new String(java.util.Base64.getMimeDecoder().decode(inner.getAsString().trim()), StandardCharsets.ISO_8859_1);
                        } catch (RuntimeException x) {
                            yield null;
                        }
                    }
                    yield text(inner);
                }
                case "Int32", "Int64", "Float32", "Float64", "Faces", "Axes" -> inner.isJsonPrimitive() && inner.getAsJsonPrimitive().isNumber() ? inner.getAsDouble() : null;
                default -> null;
            };
        }
        return null;
    }

    static Object rawText(JsonElement e) {
        if (e == null) return null;
        return e.getAsJsonPrimitive().isString() ? e.getAsString() : e.getAsDouble();
    }

    public static void apply(RbxEnv env, Instance inst, JsonObject meta, boolean applyName) {
        if (meta == null || inst == null) return;
        if(env.modelBoot!=null){
            String id=text(meta.get("referent"));
            if(id!=null&&id.startsWith("RBXIMPORT_"))env.modelBoot.importRefs.put(id,inst);
            JsonElement handles=meta.get("attributeRefs");
            if(handles!=null&&handles.isJsonObject())for(var entry:handles.getAsJsonObject().entrySet())env.modelBoot.importHandles.add(new ModelFiles.HandleLater(inst,entry.getKey(),text(entry.getValue())));
            JsonElement refs=meta.get("references");
            if(refs!=null&&refs.isJsonObject())for(var entry:refs.getAsJsonObject().entrySet()){
                Object member=inst.cls.member(entry.getKey());
                String target=text(entry.getValue());
                if(member instanceof ClassDesc.Property p&&p.setter!=null&&target!=null&&target.startsWith("RBXIMPORT_"))env.modelBoot.importLater.add(new ModelFiles.Later(inst,p,target));
            }
        }
        boolean mute = env.muteSignals;
        env.muteSignals = true;
        try {
            String name = text(meta.get("name"));
            if (applyName && name != null) inst.name = name;
            JsonElement propsEl = meta.get("properties");
            if (propsEl != null && propsEl.isJsonObject()) {
                for (Map.Entry<String, JsonElement> en : propsEl.getAsJsonObject().entrySet()) {
                    String key = ModelFiles.fileName(en.getKey());
                    if (key.equals("Tags") && en.getValue().isJsonArray()) {
                        for (JsonElement t : en.getValue().getAsJsonArray())
                            if (t.isJsonPrimitive() && inst.tags.add(t.getAsString()))
                                env.tagged.computeIfAbsent(t.getAsString(), k -> new LinkedHashSet<>()).add(inst);
                        continue;
                    }
                    if (ModelFiles.fileOnly(env, inst, key, rawValue(key, en.getValue()))) continue;
                    Object member = inst.cls.member(key);
                    if (!(member instanceof ClassDesc.Property p)) {
                        unknown(key);
                        continue;
                    }
                    Object raw = rawValue(key, en.getValue());
                    if (raw == null) {
                        continue;
                    }
                    Object lua = ModelFiles.luaValue(p, raw);
                    if (lua == null && !(raw instanceof Boolean)) {
                        continue;
                    }
                    assign(env, inst, p, lua);
                }
            }
            JsonElement attrsEl = meta.get("attributes");
            if (attrsEl != null && attrsEl.isJsonObject()) {
                for (Map.Entry<String, JsonElement> en : attrsEl.getAsJsonObject().entrySet()) {
                    Object v = attrLua(en.getValue());
                    if (v != null) inst.attributes.put(en.getKey(), v);
                }
            }
        } finally {
            env.muteSignals = mute;
        }
    }

    static Object attrLua(JsonElement v) {
        if (v == null || v.isJsonNull()) return null;
        if (v.isJsonPrimitive()) {
            var p = v.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsDouble();
            return ModelFiles.vmBytes(p.getAsString());
        }
        if (!v.isJsonObject() || v.getAsJsonObject().size() != 1) return null;
        var e = v.getAsJsonObject().entrySet().iterator().next();
        String type = e.getKey();
        JsonElement inner = e.getValue();
        double[] d = doubles(inner);
        switch (type) {
            case "Vector3": return d != null && d.length >= 3 ? new LuaVector(d[0], d[1], d[2]) : null;
            case "Vector2": return d != null && d.length >= 2 ? new RbxVector2((float) d[0], (float) d[1]).toLua() : null;
            case "Color3": return d != null && d.length >= 3 ? new RbxColor3((float) d[0], (float) d[1], (float) d[2]).toLua() : null;
            case "UDim": return d != null && d.length >= 2 ? new RbxUDim((float) d[0], (int) d[1]).toLua() : null;
            case "UDim2": return d != null && d.length >= 4 ? new RbxUDim2((float) d[0], (int) d[1], (float) d[2], (int) d[3]).toLua() : null;
            case "NumberRange": return d != null && d.length >= 2 ? new RbxNumberRange((float) d[0], (float) d[1]).toLua() : null;
            case "Rect": return d != null && d.length >= 4 ? new RbxRect((float) d[0], (float) d[1], (float) d[2], (float) d[3]).toLua() : null;
            case "CFrame": return d != null && d.length >= 12
                ? new RbxCFrame((float) d[0], (float) d[1], (float) d[2], (float) d[3], (float) d[4], (float) d[5], (float) d[6], (float) d[7],
                    (float) d[8], (float) d[9], (float) d[10], (float) d[11]).toLua() : null;
            case "BrickColor": {
                RbxBrickColor c = inner.isJsonPrimitive() && inner.getAsJsonPrimitive().isNumber()
                    ? RbxBrickColor.byNumber(inner.getAsInt()) : RbxBrickColor.byName(inner.getAsString());
                return c == null ? null : c.toLua();
            }
            case "Enum": {
                String s = inner.isJsonPrimitive() ? inner.getAsString() : null;
                if (s == null) return null;
                int dot = s.indexOf('.');
                RbxEnumItem it = dot < 0 ? RbxEnumItem.get("Enum", s) : RbxEnumItem.get(s.substring(0, dot), s.substring(dot + 1));
                return it == null ? null : it.toLua();
            }
            case "Font": {
                JsonObject f = inner.isJsonObject() ? inner.getAsJsonObject() : null;
                if (f == null) return null;
                String family = text(f.get("Family"));
                if (family == null) family = "";
                int weight = f.has("Weight") && f.get("Weight").isJsonPrimitive() ? (int) f.get("Weight").getAsDouble() : 400;
                String style = text(f.get("Style"));
                int st = style == null ? 0 : style.equals("Italic") ? 1 : style.equals("Normal") ? 0 : Integer.parseInt(style);
                return new RbxFont(family, weight, st).toLua();
            }
            case "NumberSequence": {
                if (d == null || d.length < 6 || d.length % 3 != 0) return null;
                RbxNumberSequenceKeypoint[] kp = new RbxNumberSequenceKeypoint[d.length / 3];
                for (int i = 0; i < kp.length; i++) kp[i] = new RbxNumberSequenceKeypoint((float) d[i * 3], (float) d[i * 3 + 1], (float) d[i * 3 + 2]);
                return new RbxNumberSequence(kp).toLua();
            }
            case "ColorSequence": {
                if (d == null || d.length < 8 || d.length % 4 != 0) return null;
                RbxColorSequenceKeypoint[] kp = new RbxColorSequenceKeypoint[d.length / 4];
                for (int i = 0; i < kp.length; i++)
                    kp[i] = new RbxColorSequenceKeypoint((float) d[i * 4], new RbxColor3((float) d[i * 4 + 1], (float) d[i * 4 + 2], (float) d[i * 4 + 3]));
                return new RbxColorSequence(kp).toLua();
            }
            case "BinaryString":
            case "SharedString":
                try {
                    return new String(java.util.Base64.getMimeDecoder().decode(inner.getAsString().trim()), StandardCharsets.ISO_8859_1);
                } catch (RuntimeException x) {
                    return null;
                }
            default: return null;
        }
    }

    static JsonArray nums(double... v) {
        JsonArray a = new JsonArray();
        for (double x : v) a.add(x);
        return a;
    }

    static JsonObject typed(String type, JsonElement value) {
        JsonObject o = new JsonObject();
        o.add(type, value);
        return o;
    }

    static JsonElement attrToJson(Object v) {
        if (v instanceof Boolean b) return new JsonPrimitive(b);
        if (v instanceof Number n) return new JsonPrimitive(n);
        if (v instanceof String s) {
            byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
            if (RbxXml.validUtf8(b)) return new JsonPrimitive(new String(b, StandardCharsets.UTF_8));
            return typed("BinaryString", new JsonPrimitive(java.util.Base64.getEncoder().encodeToString(b)));
        }
        if (v instanceof LuaVector vec) return typed("Vector3", nums(vec.x, vec.y, vec.z));
        RbxColor3 c3 = RbxColor3.from(v);
        if (c3 != null) return typed("Color3", nums(c3.r, c3.g, c3.b));
        RbxVector2 v2 = RbxVector2.from(v);
        if (v2 != null) return typed("Vector2", nums(v2.x, v2.y));
        RbxUDim ud = RbxUDim.from(v);
        if (ud != null) return typed("UDim", nums(ud.scale, ud.offset));
        RbxUDim2 ud2 = RbxUDim2.from(v);
        if (ud2 != null) return typed("UDim2", nums(ud2.x.scale, ud2.x.offset, ud2.y.scale, ud2.y.offset));
        RbxNumberRange nr = RbxNumberRange.from(v);
        if (nr != null) return typed("NumberRange", nums(nr.min, nr.max));
        RbxRect rc = RbxRect.from(v);
        if (rc != null) return typed("Rect", nums(rc.min.x, rc.min.y, rc.max.x, rc.max.y));
        RbxCFrame cf = RbxCFrame.from(v);
        if (cf != null) return typed("CFrame", nums(cf.x, cf.y, cf.z, cf.r00, cf.r01, cf.r02, cf.r10, cf.r11, cf.r12, cf.r20, cf.r21, cf.r22));
        RbxBrickColor bc = RbxBrickColor.from(v);
        if (bc != null) return typed("BrickColor", new JsonPrimitive(bc.number));
        RbxEnumItem ei = RbxEnumItem.from(v);
        if (ei != null) return typed("Enum", new JsonPrimitive(ei.enumName + "." + ei.name));
        RbxFont font = RbxFont.from(v);
        if (font != null) {
            JsonObject f = new JsonObject();
            f.addProperty("Family", font.family);
            f.addProperty("Weight", font.weight == null ? 400 : font.weight.value);
            f.addProperty("Style", font.style == null ? "Normal" : font.style.name);
            return typed("Font", f);
        }
        RbxNumberSequence ns = RbxNumberSequence.from(v);
        if (ns != null) {
            JsonArray arr = new JsonArray();
            for (RbxNumberSequenceKeypoint k : ns.keypoints()) arr.add(nums(k.time, k.value, k.envelope));
            return typed("NumberSequence", arr);
        }
        RbxColorSequence cs = RbxColorSequence.from(v);
        if (cs != null) {
            JsonArray arr = new JsonArray();
            for (RbxColorSequenceKeypoint k : cs.keypoints()) arr.add(nums(k.time, k.value.r, k.value.g, k.value.b));
            return typed("ColorSequence", arr);
        }
        return null;
    }

    public static JsonObject attributesJson(String blob) {
        JsonObject out = new JsonObject();
        ByteBuffer b = ByteBuffer.wrap(blob.getBytes(StandardCharsets.ISO_8859_1)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (b.remaining() < 4) return out;
            int count = b.getInt();
            if (count < 0 || count > 1024) return out;
            for (int n = 0; n < count; n++) {
                String key = ModelFiles.attributeString(b);
                Object value = ModelFiles.attributeValue(b, b.get() & 255);
                JsonElement j = attrToJson(value);
                if (j != null) out.add(key, j);
            }
        } catch (RuntimeException ignored) {
        }
        return out;
    }

    static Map<String,Integer> handleRefs(String blob) {
        Map<String,Integer> out = new java.util.LinkedHashMap<>();
        ByteBuffer b = ByteBuffer.wrap(blob.getBytes(StandardCharsets.ISO_8859_1)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (b.remaining() < 4) return out;
            int count = b.getInt();
            if (count < 0 || count > 1024) return out;
            for (int n = 0; n < count; n++) {
                String key = ModelFiles.attributeString(b);
                if (ModelFiles.attributeValue(b, b.get() & 255) instanceof ModelFiles.SavedHandle saved) out.put(key, saved.ref());
            }
        } catch (RuntimeException ignored) {
        }
        return out;
    }

    static JsonArray tagsJson(String blob) {
        JsonArray out = new JsonArray();
        for (String tag : blob.split("\u0000", -1)) if (!tag.isEmpty()) out.add(tag);
        return out;
    }

    public static JsonObject forNode(RbxEnv env, RbxModel.Node node, String encodedName) {
        JsonObject meta = new JsonObject();
        JsonObject props = new JsonObject();
        JsonObject attrs = null;
        for (var en : node.properties.entrySet()) {
            String name = en.getKey();
            Object value = en.getValue();
            if (name.equals("Name") || value == null) continue;
            if ((name.equals("AttributesSerialize") || name.equals("attributesSerialize")) && value instanceof String s) {
                attrs = attributesJson(s);
                continue;
            }
            if (name.equals("Tags") && value instanceof String s) {
                props.add("Tags", tagsJson(s));
                continue;
            }
            if (name.equals("Source")) continue;
            JsonElement j = propJson(env, node, name, value);
            if (j != null) props.add(name, j);
        }
        if (!node.className.equals("Folder") && !node.className.equals("Script") && !node.className.equals("LocalScript") && !node.className.equals("ModuleScript"))
            meta.addProperty("className", node.className);
        String real = node.name();
        if (!real.equals(encodedName) && !real.equals("?")) meta.addProperty("name", real);
        if (props.size() > 0) meta.add("properties", props);
        if (attrs != null && attrs.size() > 0) meta.add("attributes", attrs);
        return meta.size() == 0 ? null : meta;
    }

    public static JsonObject forScript(RbxEnv env, RbxModel.Node node, String encodedName) {
        JsonObject meta = forNode(env, node, encodedName);
        if (meta == null) meta = new JsonObject();
        meta.remove("className");
        String real = node.name();
        if (!real.equals(encodedName) && !real.equals("?")) meta.addProperty("name", real);
        return meta.size() == 0 ? null : meta;
    }

    static JsonElement propJson(RbxEnv env, RbxModel.Node node, String name, Object value) {
        String tag = RbxXml.tagOf(node, name, value);
        switch (tag) {
            case "bool": return new JsonPrimitive((Boolean) value);
            case "int", "int64", "float", "double", "Faces", "Axes": return new JsonPrimitive(((Number) value).doubleValue());
            case "token": {
                Object member = env != null && env.cls(node.className) != null ? env.cls(node.className).member(name) : null;
                String enumType = member instanceof ClassDesc.Property p && RbxEnumLookup(p) != null ? p.type : null;
                if (enumType != null && value instanceof Number n) {
                    RbxEnumItem item = RbxEnumItem.byValue(enumType, n.intValue());
                    if (item != null) return new JsonPrimitive(item.name);
                }
                return typed("Enum", new JsonPrimitive(((Number) value).intValue()));
            }
            case "BrickColor": return typed("BrickColor", new JsonPrimitive(((Number) value).intValue()));
            case "string", "ProtectedString", "Content", "UniqueId": return new JsonPrimitive(String.valueOf(value));
            case "BinaryString": return name.equals(CollisionGroups.DATA) ? typed("BinaryString", new JsonPrimitive(java.util.Base64.getEncoder().encodeToString(String.valueOf(value).getBytes(StandardCharsets.ISO_8859_1)))) : null;
            case "Vector3": { double[] a = (double[]) value; return typed("Vector3", nums(a[0], a[1], a[2])); }
            case "Vector2": { double[] a = (double[]) value; return typed("Vector2", nums(a[0], a[1])); }
            case "Color3": { double[] a = (double[]) value; return typed("Color3", nums(a[0], a[1], a[2])); }
            case "Color3uint8": { double[] a = (double[]) value; return typed("Color3", nums(a[0] / 255.0, a[1] / 255.0, a[2] / 255.0)); }
            case "Vector2int16": { double[] a = (double[]) value; return typed("Vector2int16", nums(a[0], a[1])); }
            case "Vector3int16": { double[] a = (double[]) value; return typed("Vector3int16", nums(a[0], a[1], a[2])); }
            case "CoordinateFrame", "OptionalCoordinateFrame": { double[] a = (double[]) value; return typed("CFrame", nums(a)); }
            case "UDim": { double[] a = (double[]) value; return typed("UDim", nums(a)); }
            case "UDim2": { double[] a = (double[]) value; return typed("UDim2", nums(a)); }
            case "NumberRange": { double[] a = (double[]) value; return typed("NumberRange", nums(a)); }
            case "Rect": { double[] a = (double[]) value; return typed("Rect", nums(a)); }
            case "Ray": { double[] a = (double[]) value; return typed("Ray", nums(a)); }
            case "NumberSequence": case "ColorSequence": { double[] a = (double[]) value; return typed(tag, nums(a)); }
            case "PhysicalProperties": { double[] a = (double[]) value; return typed("PhysicalProperties", nums(a)); }
            case "Font": {
                String[] f = (String[]) value;
                JsonObject o = new JsonObject();
                o.addProperty("Family", f.length > 0 ? f[0] : "");
                o.addProperty("Weight", f.length > 1 ? f[1] : "400");
                o.addProperty("Style", f.length > 2 ? f[2] : "Normal");
                return typed("Font", o);
            }
            default: return null;
        }
    }

    static Object RbxEnumLookup(ClassDesc.Property p) {
        return com.roblocraft.luau.env.types.RbxEnum.get(p.type);
    }
}
