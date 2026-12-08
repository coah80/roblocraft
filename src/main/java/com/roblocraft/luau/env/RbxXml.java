package com.roblocraft.luau.env;

import com.roblocraft.roblox.RbxModel;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class RbxXml {
    private RbxXml() {}

    public static final class Doc {
        public final String xml;
        public final int dropped;

        Doc(String xml, int dropped) {
            this.xml = xml;
            this.dropped = dropped;
        }
    }

    public static Doc write(RbxModel.Node root) {
        return write(List.of(root));
    }

    public static Doc write(List<RbxModel.Node> roots) {
        return write(roots, new Context(roots, "RBX"));
    }

    static final class Context {
        final Map<RbxModel.Node, String> ids = new IdentityHashMap<>();
        final Map<String, String> keys = new HashMap<>();
        Context(List<RbxModel.Node> roots, String prefix) {
            List<RbxModel.Node> all = RbxModel.all(roots);
            for (int i = 0; i < all.size(); i++) {
                RbxModel.Node n = all.get(i);
                ids.put(n, prefix + i);
                if (n.referentId != null && !n.referentId.isEmpty()) keys.put("s:" + n.referentId, prefix + i);
                if (n.ref >= 0) keys.put("i:" + n.ref, prefix + i);
            }
        }
        String reference(Object value) { return keys.get(value instanceof Number n ? "i:" + n.intValue() : "s:" + String.valueOf(value).trim()); }
    }

    static Doc write(List<RbxModel.Node> roots, Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("<roblox version=\"4\">\n");
        int[] dropped = {0};
        for (RbxModel.Node root : roots) emit(sb, root, context.ids, context.keys, dropped, 1);
        sb.append("</roblox>\n");
        return new Doc(sb.toString(), dropped[0]);
    }

    static void emit(StringBuilder sb, RbxModel.Node node, Map<RbxModel.Node, String> ids, Map<String, String> keys, int[] dropped, int depth) {
        String pad = "  ".repeat(depth);
        sb.append(pad).append("<Item class=\"").append(esc(node.className)).append("\" referent=\"").append(ids.get(node)).append("\">\n");
        sb.append(pad).append("  <Properties>\n");
        for (var e : node.properties.entrySet()) {
            Object v = e.getValue();
            if (v == null) continue;
            writeProp(sb, pad + "    ", e.getKey(), v, tagOf(node, e.getKey(), v), keys, dropped);
        }
        if (node.properties.get("AttributesSerialize") instanceof String blob) for (var saved : MetaFile.handleRefs(blob).entrySet()) {
            String id = keys.get("i:" + saved.getValue());
            if (id != null && id.startsWith("RBXIMPORT_")) sb.append(pad).append("    <Ref name=\"").append(esc(ModelFiles.ATTRIBUTE_HANDLE + saved.getKey())).append("\">").append(id).append("</Ref>\n");
        }
        sb.append(pad).append("  </Properties>\n");
        for (RbxModel.Node child : node.children) emit(sb, child, ids, keys, dropped, depth + 1);
        sb.append(pad).append("</Item>\n");
    }

    static String tagOf(RbxModel.Node node, String name, Object value) {
        String tag = node.xmlTags.get(name);
        if (tag != null) tag = canonical(tag);
        Integer type = node.propTypes.get(name);
        if (tag == null && type != null) tag = binaryTag(type, name, node.byteStrings.contains(name));
        if (tag == null) tag = infer(name, value);
        if (tag.equals("SharedString")) return "BinaryString";
        if (node.byteStrings.contains(name) && (tag.equals("string") || tag.equals("ProtectedString"))) return "BinaryString";
        return tag;
    }

    static String canonical(String tag) {
        return switch (tag) {
            case "CFrame", "Quaternion" -> "CoordinateFrame";
            case "OptionalCFrame" -> "OptionalCoordinateFrame";
            case "int16" -> "int";
            case "SecurityCapabilities" -> "int64";
            default -> tag;
        };
    }

    static String binaryTag(int type, String name, boolean bytes) {
        return switch (type) {
            case 1 -> bytes ? "BinaryString" : name.equals("Source") ? "ProtectedString" : "string";
            case 2 -> "bool";
            case 3 -> "int";
            case 4 -> "float";
            case 5 -> "double";
            case 6 -> "UDim";
            case 7 -> "UDim2";
            case 8 -> "Ray";
            case 9 -> "Faces";
            case 10 -> "Axes";
            case 11 -> "BrickColor";
            case 12 -> "Color3";
            case 13 -> "Vector2";
            case 14 -> "Vector3";
            case 15 -> "Vector2int16";
            case 16, 17 -> "CoordinateFrame";
            case 18 -> "token";
            case 19 -> "Ref";
            case 20 -> "Vector3int16";
            case 21 -> "NumberSequence";
            case 22 -> "ColorSequence";
            case 23 -> "NumberRange";
            case 24 -> "Rect";
            case 25 -> "PhysicalProperties";
            case 26 -> "Color3uint8";
            case 27, 33 -> "int64";
            case 28, 29 -> "BinaryString";
            case 30 -> "OptionalCoordinateFrame";
            case 31 -> "UniqueId";
            case 32 -> "Font";
            case 34 -> "Content";
            default -> null;
        };
    }

    static String infer(String name, Object v) {
        if (v instanceof Boolean) return "bool";
        if (v instanceof String) return name.equals("Source") ? "ProtectedString" : "string";
        if (v instanceof Integer) return "int";
        if (v instanceof Long l) return l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE ? "int" : "int64";
        if (v instanceof Double) return "double";
        if (v instanceof String[]) return "Font";
        if (v instanceof double[] a) {
            if (name.endsWith("Range")) return "NumberRange";
            return switch (a.length) {
                case 2 -> "Vector2";
                case 3 -> name.contains("Color") ? "Color3" : "Vector3";
                case 4 -> "UDim2";
                case 6 -> "Ray";
                case 12 -> "CoordinateFrame";
                default -> "NumberSequence";
            };
        }
        return "string";
    }

    static void writeProp(StringBuilder sb, String pad, String name, Object v, String tag, Map<String, String> keys, int[] dropped) {
        switch (tag) {
            case "BinaryString" -> {
                byte[] b = String.valueOf(v).getBytes(StandardCharsets.ISO_8859_1);
                sb.append(pad).append("<BinaryString name=\"").append(esc(name)).append("\">")
                    .append(java.util.Base64.getEncoder().encodeToString(b)).append("</BinaryString>\n");
            }
            case "ProtectedString" -> {
                String s = String.valueOf(v);
                if (xmlSafe(s)) sb.append(pad).append("<ProtectedString name=\"").append(esc(name)).append("\">")
                    .append(esc(s)).append("</ProtectedString>\n");
                else sb.append(pad).append("<BinaryString name=\"").append(esc(name)).append("\">")
                    .append(java.util.Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8))).append("</BinaryString>\n");
            }
            case "string" -> {
                String s = String.valueOf(v);
                if (xmlSafe(s)) sb.append(pad).append("<string name=\"").append(esc(name)).append("\">").append(esc(s)).append("</string>\n");
                else sb.append(pad).append("<BinaryString name=\"").append(esc(name)).append("\">")
                    .append(java.util.Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8))).append("</BinaryString>\n");
            }
            case "bool" -> sb.append(pad).append("<bool name=\"").append(esc(name)).append("\">").append(v).append("</bool>\n");
            case "int", "int64", "token", "BrickColor", "Faces", "Axes" ->
                sb.append(pad).append('<').append(tag).append(" name=\"").append(esc(name)).append("\">")
                    .append(((Number) v).longValue()).append("</").append(tag).append(">\n");
            case "float", "double" -> sb.append(pad).append('<').append(tag).append(" name=\"").append(esc(name)).append("\">")
                .append(num(v)).append("</").append(tag).append(">\n");
            case "Vector2", "Vector3", "Vector2int16", "Vector3int16" -> {
                double[] a = (double[]) v;
                sb.append(pad).append('<').append(tag).append(" name=\"").append(esc(name)).append("\">");
                String[] axes = {"X", "Y", "Z"};
                for (int i = 0; i < a.length && i < axes.length; i++)
                    sb.append('<').append(axes[i]).append('>').append(num(a[i])).append("</").append(axes[i]).append('>');
                sb.append("</").append(tag).append(">\n");
            }
            case "Color3" -> {
                double[] a = (double[]) v;
                sb.append(pad).append("<Color3 name=\"").append(esc(name)).append("\">");
                String[] c = {"R", "G", "B"};
                for (int i = 0; i < 3 && i < a.length; i++) sb.append('<').append(c[i]).append('>').append(num(a[i])).append("</").append(c[i]).append('>');
                sb.append("</Color3>\n");
            }
            case "Color3uint8" -> {
                long packed = 0;
                if (v instanceof double[] a) packed = (long) a[0] << 16 | (long) a[1] << 8 | (long) a[2];
                else packed = ((Number) v).longValue();
                sb.append(pad).append("<Color3uint8 name=\"").append(esc(name)).append("\">").append(packed).append("</Color3uint8>\n");
            }
            case "UDim" -> {
                double[] a = (double[]) v;
                sb.append(pad).append("<UDim name=\"").append(esc(name)).append("\"><S>").append(num(at(a, 0))).append("</S><O>")
                    .append((long) at(a, 1)).append("</O></UDim>\n");
            }
            case "UDim2" -> {
                double[] a = (double[]) v;
                sb.append(pad).append("<UDim2 name=\"").append(esc(name)).append("\"><XS>").append(num(at(a, 0))).append("</XS><XO>")
                    .append((long) at(a, 1)).append("</XO><YS>").append(num(at(a, 2))).append("</YS><YO>")
                    .append((long) at(a, 3)).append("</YO></UDim2>\n");
            }
            case "CoordinateFrame", "OptionalCoordinateFrame" -> {
                double[] a = (double[]) v;
                String[] parts = {"X", "Y", "Z", "R00", "R01", "R02", "R10", "R11", "R12", "R20", "R21", "R22"};
                sb.append(pad).append('<').append(tag).append(" name=\"").append(esc(name)).append("\">");
                for (int i = 0; i < a.length && i < parts.length; i++)
                    sb.append('<').append(parts[i]).append('>').append(num(a[i])).append("</").append(parts[i]).append('>');
                sb.append("</").append(tag).append(">\n");
            }
            case "Ray" -> {
                double[] a = (double[]) v;
                String[] axes = {"X", "Y", "Z"};
                sb.append(pad).append("<Ray name=\"").append(esc(name)).append("\"><origin>");
                for (int i = 0; i < 3; i++) sb.append('<').append(axes[i]).append('>').append(num(at(a, i))).append("</").append(axes[i]).append('>');
                sb.append("</origin><direction>");
                for (int i = 0; i < 3; i++) sb.append('<').append(axes[i]).append('>').append(num(at(a, i + 3))).append("</").append(axes[i]).append('>');
                sb.append("</direction></Ray>\n");
            }
            case "Rect" -> {
                double[] a = (double[]) v;
                sb.append(pad).append("<Rect name=\"").append(esc(name)).append("\"><min><X>").append(num(at(a, 0))).append("</X><Y>")
                    .append(num(at(a, 1))).append("</Y></min><max><X>").append(num(at(a, 2))).append("</X><Y>")
                    .append(num(at(a, 3))).append("</Y></max></Rect>\n");
            }
            case "NumberRange" -> {
                double[] a = (double[]) v;
                sb.append(pad).append("<NumberRange name=\"").append(esc(name)).append("\">").append(num(at(a, 0))).append(' ')
                    .append(num(at(a, 1))).append("</NumberRange>\n");
            }
            case "NumberSequence", "ColorSequence" -> {
                double[] a = (double[]) v;
                sb.append(pad).append('<').append(tag).append(" name=\"").append(esc(name)).append("\">");
                for (int i = 0; i < a.length; i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(num(a[i]));
                }
                sb.append("</").append(tag).append(">\n");
            }
            case "PhysicalProperties" -> {
                double[] a = (double[]) v;
                String[] parts = {"Density", "Friction", "Elasticity", "FrictionWeight", "ElasticityWeight", "AcousticAbsorption"};
                sb.append(pad).append("<PhysicalProperties name=\"").append(esc(name)).append("\"><CustomPhysics>true</CustomPhysics>");
                for (int i = 0; i < a.length && i < parts.length; i++)
                    sb.append('<').append(parts[i]).append('>').append(num(a[i])).append("</").append(parts[i]).append('>');
                sb.append("</PhysicalProperties>\n");
            }
            case "Font" -> {
                String[] f = (String[]) v;
                sb.append(pad).append("<Font name=\"").append(esc(name)).append("\"><Family>").append(esc(f.length > 0 ? f[0] : ""))
                    .append("</Family><Weight>").append(esc(f.length > 1 ? f[1] : "400")).append("</Weight><Style>")
                    .append(esc(f.length > 2 ? f[2] : "Normal")).append("</Style><CachedFaceId>")
                    .append(esc(f.length > 3 ? f[3] : "")).append("</CachedFaceId></Font>\n");
            }
            case "UniqueId" -> sb.append(pad).append("<UniqueId name=\"").append(esc(name)).append("\">").append(esc(String.valueOf(v))).append("</UniqueId>\n");
            case "Content" -> {
                if (v instanceof Number n) {
                    String id = keys.get("i:" + n.intValue());
                    if (id == null) dropped[0]++;
                    sb.append(pad).append("<Ref name=\"").append(esc(name)).append("\">").append(id == null ? "null" : id).append("</Ref>\n");
                } else {
                    String s = String.valueOf(v);
                    if (s.isEmpty()) sb.append(pad).append("<Content name=\"").append(esc(name)).append("\"><null></null></Content>\n");
                    else sb.append(pad).append("<Content name=\"").append(esc(name)).append("\"><url>").append(esc(s)).append("</url></Content>\n");
                }
            }
            case "Ref" -> {
                String key = v instanceof Number n ? "i:" + n.intValue() : "s:" + String.valueOf(v).trim();
                String id = keys.get(key);
                String text = String.valueOf(v).trim();
                if (id == null && !text.isEmpty() && !text.equalsIgnoreCase("null")) dropped[0]++;
                sb.append(pad).append("<Ref name=\"").append(esc(name)).append("\">").append(id == null ? "null" : id).append("</Ref>\n");
            }
            default -> {
                sb.append(pad).append("<string name=\"").append(esc(name)).append("\">");
                if (v instanceof double[] a) for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(' '); sb.append(num(a[i])); }
                else sb.append(esc(String.valueOf(v)));
                sb.append("</string>\n");
            }
        }
    }

    static double at(double[] a, int i) {
        return i < a.length ? a[i] : 0;
    }

    static String num(Object v) {
        return v instanceof Number n ? num(n.doubleValue()) : String.valueOf(v);
    }

    static String num(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return Double.toString(v);
    }

    static boolean xmlSafe(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != 0x9 && c != 0xA && c != 0xD || c == 0xFFFE || c == 0xFFFF) return false;
            if (Character.isHighSurrogate(c)) { if (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1))) return false; i++; }
            else if (Character.isLowSurrogate(c)) return false;
        }
        return true;
    }

    static String esc(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\r' -> sb.append("&#13;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    static boolean validUtf8(byte[] b) {
        java.nio.charset.CharsetDecoder d = StandardCharsets.UTF_8.newDecoder();
        d.onMalformedInput(java.nio.charset.CodingErrorAction.REPORT);
        d.onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
        try {
            d.decode(java.nio.ByteBuffer.wrap(b));
            return true;
        } catch (java.nio.charset.CharacterCodingException e) {
            return false;
        }
    }
}
