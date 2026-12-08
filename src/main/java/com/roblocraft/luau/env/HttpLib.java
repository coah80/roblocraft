package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.util.IdentityHashMap;
import java.util.UUID;

final class HttpLib {
    private HttpLib() {}

    static void register(RbxEnv env, ClassDesc c) {
        c.property("HttpEnabled", "bool", (e, s) -> false, (e, s, v) -> {}, Conv.BOOL)
            .method("JSONEncode", (e, s, a) -> {
                StringBuilder sb = new StringBuilder();
                encode(a, a.get(1), sb, new IdentityHashMap<>());
                a.L.lua_pushstring(sb.toString());
                return 1;
            })
            .method("JSONDecode", (e, s, a) -> {
                String text = a.string(1);
                int[] pos = {0};
                skip(text, pos);
                decode(a, text, pos);
                skip(text, pos);
                if (pos[0] != text.length()) throw a.fail("Can't parse JSON");
                return 1;
            })
            .method("GenerateGUID", (e, s, a) -> {
                String g = UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
                a.L.lua_pushstring(a.bool(1, true) ? "{" + g + "}" : g);
                return 1;
            })
            .method("UrlEncode", (e, s, a) -> {
                String in = a.string(1);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < in.length(); i++) {
                    char ch = in.charAt(i);
                    if (Character.isLetterOrDigit(ch) && ch < 128 || ch == '-' || ch == '_' || ch == '.' || ch == '~') sb.append(ch);
                    else sb.append('%').append(String.format("%02X", (int) ch & 0xff));
                }
                a.L.lua_pushstring(sb.toString());
                return 1;
            })
            .yielding("GetAsync", (e, s, a) -> http(e, a))
            .yielding("PostAsync", (e, s, a) -> http(e, a))
            .method("GetSecret", (e, s, a) -> { a.need(1); throw a.fail("Can't find secret with given key"); })
            .yielding("RequestAsync", (e, s, a) -> {
                if (!(a.get(1) instanceof LuaTable options) || options.getstr("Url") == null) throw a.fail("Invalid request options");
                return http(e, a);
            });
    }

    static int http(RbxEnv env, Args a) {
        if (env.client) throw a.fail("Http requests can only be executed by game server");
        throw a.fail("HTTP requests are not enabled. Enable via Experience Settings");
    }

    static void encode(Args a, Object v, StringBuilder sb, IdentityHashMap<Object, Boolean> seen) {
        if (v == null) sb.append("null");
        else if (v instanceof Boolean b) sb.append(b ? "true" : "false");
        else if (v instanceof Double d) {
            if (d.isNaN() || d.isInfinite()) sb.append("{\"m\":null,\"t\":\"numeric\",\"v\":\"").append(d.isNaN() ? "nan" : d > 0 ? "inf" : "-inf").append("\"}");
            else sb.append(LObject.num2str(d));
        } else if (v instanceof String s) quote(s, sb);
        else if (v instanceof LuaTable t) {
            if (seen.put(t, Boolean.TRUE) != null) throw a.fail("tables cannot be cyclic");
            int n = t.getn();
            Object[] kv = new Object[2];
            if (t.rawiter(0, kv) < 0) sb.append("[]");
            else if (t.getnum(1) != null) {
                sb.append('[');
                for (int i = 1; i <= n; i++) {
                    if (i > 1) sb.append(',');
                    encode(a, t.getnum(i), sb, seen);
                }
                sb.append(']');
            } else {
                sb.append('{');
                boolean first = true;
                for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                    if (!first) sb.append(',');
                    first = false;
                    try {
                        quote(Calls.keyText(a.L, kv[0]), sb);
                    } catch (Calls.CopyError ex) {
                        throw a.fail("%s", ex.getMessage());
                    }
                    sb.append(':');
                    encode(a, kv[1], sb, seen);
                }
                sb.append('}');
            }
            seen.remove(t);
        } else {
            sb.append("null");
        }
    }

    static void quote(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '/' -> sb.append("\\/");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    static void skip(String s, int[] p) {
        while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++;
    }

    static void decode(Args a, String s, int[] p) {
        LuaState L = a.L;
        skip(s, p);
        if (p[0] >= s.length()) throw a.fail("Can't parse JSON");
        char c = s.charAt(p[0]);
        if (c == '{') {
            p[0]++;
            L.lua_newtable();
            skip(s, p);
            if (p[0] < s.length() && s.charAt(p[0]) == '}') {
                p[0]++;
                return;
            }
            for (;;) {
                skip(s, p);
                if (p[0] >= s.length() || s.charAt(p[0]) != '"') throw a.fail("Can't parse JSON");
                L.lua_pushstring(readString(a, s, p));
                skip(s, p);
                if (p[0] >= s.length() || s.charAt(p[0]) != ':') throw a.fail("Can't parse JSON");
                p[0]++;
                decode(a, s, p);
                L.lua_rawset(-3);
                skip(s, p);
                if (p[0] < s.length() && s.charAt(p[0]) == ',') {
                    p[0]++;
                    continue;
                }
                if (p[0] < s.length() && s.charAt(p[0]) == '}') {
                    p[0]++;
                    return;
                }
                throw a.fail("Can't parse JSON");
            }
        } else if (c == '[') {
            p[0]++;
            L.lua_newtable();
            skip(s, p);
            if (p[0] < s.length() && s.charAt(p[0]) == ']') {
                p[0]++;
                return;
            }
            int i = 1;
            for (;;) {
                decode(a, s, p);
                L.lua_rawseti(-2, i++);
                skip(s, p);
                if (p[0] < s.length() && s.charAt(p[0]) == ',') {
                    p[0]++;
                    continue;
                }
                if (p[0] < s.length() && s.charAt(p[0]) == ']') {
                    p[0]++;
                    return;
                }
                throw a.fail("Can't parse JSON");
            }
        } else if (c == '"') {
            L.lua_pushstring(readString(a, s, p));
        } else if (s.startsWith("true", p[0])) {
            p[0] += 4;
            L.lua_pushboolean(true);
        } else if (s.startsWith("false", p[0])) {
            p[0] += 5;
            L.lua_pushboolean(false);
        } else if (s.startsWith("null", p[0])) {
            p[0] += 4;
            L.lua_pushnil();
        } else {
            int start = p[0];
            while (p[0] < s.length() && "+-0123456789.eE".indexOf(s.charAt(p[0])) >= 0) p[0]++;
            if (start == p[0]) throw a.fail("Can't parse JSON");
            Double d = LObject.str2num(s.substring(start, p[0]));
            if (d == null) throw a.fail("Can't parse JSON");
            L.lua_pushnumber(d);
        }
    }

    static String readString(Args a, String s, int[] p) {
        p[0]++;
        StringBuilder sb = new StringBuilder();
        while (p[0] < s.length()) {
            char c = s.charAt(p[0]++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (p[0] >= s.length()) break;
                char e = s.charAt(p[0]++);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> {
                        if (p[0] + 4 > s.length()) throw a.fail("Can't parse JSON");
                        int cp;
                        try {
                            cp = Integer.parseInt(s.substring(p[0], p[0] + 4), 16);
                        } catch (NumberFormatException ex) {
                            throw a.fail("Can't parse JSON");
                        }
                        p[0] += 4;
                        byte[] utf8 = new String(Character.toChars(cp)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        for (byte b : utf8) sb.append((char) (b & 0xff));
                    }
                    default -> sb.append(e);
                }
            } else sb.append(c);
        }
        throw a.fail("Can't parse JSON");
    }
}
