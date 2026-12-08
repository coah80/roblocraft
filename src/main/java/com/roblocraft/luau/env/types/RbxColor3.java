package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxColor3 {
    public final float r;
    public final float g;
    public final float b;

    static final Meta.Type<RbxColor3> TYPE = new Meta.Type<>("Color3", RbxTypes.TAG_COLOR3, RbxColor3.class);

    public RbxColor3(float r, float g, float b) {
        this.r = r;
        this.g = g;
        this.b = b;
    }

    public static RbxColor3 from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxColor3 check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxColor3 opt(LuaState L, int idx, RbxColor3 def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxColor3 to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    public static RbxColor3 fromRGB(float r, float g, float b) {
        float inv = 1.0f / 255.0f;
        return new RbxColor3(r * inv, g * inv, b * inv);
    }

    public static RbxColor3 fromRgbInt(int rgb) {
        return fromRGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    static int channel(float c) {
        float v = Math.max(0f, Math.min(1f, c)) * 255f;
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    public int toRgbInt() {
        return (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    public String toHex() {
        return String.format("%02x%02x%02x", channel(r), channel(g), channel(b));
    }

    public static RbxColor3 fromHSV(float h, float s, float v) {
        int i = (int) Math.floor(6.0 * h);
        i = Math.max(0, Math.min(5, i));
        float f = 6.0f * h - i;
        float m = v * (1.0f - s);
        float n = v * (1.0f - (s * f));
        float k = v * (1.0f - (s * (1 - f)));
        return switch (i) {
            case 0 -> new RbxColor3(v, k, m);
            case 1 -> new RbxColor3(n, v, m);
            case 2 -> new RbxColor3(m, v, k);
            case 3 -> new RbxColor3(m, n, v);
            case 4 -> new RbxColor3(k, m, v);
            default -> new RbxColor3(v, m, n);
        };
    }

    public float[] toHSV() {
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float h = 0f;
        float s = max == 0f ? 0f : delta / max;
        if (delta != 0f) {
            if (r == max) h = (g - b) / delta;
            else if (g == max) h = 2.0f + (b - r) / delta;
            else h = 4.0f + (r - g) / delta;
            h /= 6.0f;
            if (h <= 0f) h += 1.0f;
        }
        return new float[] {h, s, max};
    }

    public RbxColor3 truncatedToBytes() {
        return new RbxColor3(toByte(r) / 255f, toByte(g) / 255f, toByte(b) / 255f);
    }

    private static int toByte(float v) {
        return (int) (v * 255f + (v >= 0f ? 1e-4f : 0f)) & 255;
    }

    public RbxColor3 lerp(RbxColor3 o, float t) {
        return new RbxColor3(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxColor3 c && c.r == r && c.g == g && c.b == b;
    }

    @Override
    public int hashCode() {
        return Meta.hash(r, g, b);
    }

    @Override
    public String toString() {
        return Meta.g6(r) + ", " + Meta.g6(g) + ", " + Meta.g6(b);
    }

    private static int pushHSV(LuaState L, RbxColor3 c) {
        float[] hsv = c.toHSV();
        L.lua_pushnumber(hsv[0]);
        L.lua_pushnumber(hsv[1]);
        L.lua_pushnumber(hsv[2]);
        return 3;
    }

    static RbxColor3 parseHex(String s) {
        String h = s.startsWith("#") ? s.substring(1) : s;
        if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
        if (h.length() != 6) return null;
        int v = 0;
        for (int i = 0; i < 6; i++) {
            int d = Character.digit(h.charAt(i), 16);
            if (d < 0 || h.charAt(i) > 127) return null;
            v = v * 16 + d;
        }
        return fromRgbInt(v);
    }

    static {
        TYPE.props("R", "G", "B", "r", "g", "b");
        TYPE.tostring(RbxColor3::toString);
        TYPE.getter((L, c, key) -> {
            switch (key) {
                case "R", "r" -> L.lua_pushnumber(c.r);
                case "G", "g" -> L.lua_pushnumber(c.g);
                case "B", "b" -> L.lua_pushnumber(c.b);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.method((L, c) -> {
            RbxColor3 o = Meta.castArg(L, 1, TYPE, "Color3");
            c.lerp(o, Meta.castFloat(L, 2)).push(L);
            return 1;
        }, "Lerp", "lerp");
        TYPE.method(RbxColor3::pushHSV, "ToHSV");
        TYPE.method((L, c) -> {
            L.lua_pushstring(c.toHex());
            return 1;
        }, "ToHex");
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 6);
        Meta.reg(L, "new", l -> {
            new RbxColor3(Meta.loose(l, 1), Meta.loose(l, 2), Meta.loose(l, 3)).push(l);
            return 1;
        });
        Meta.reg(L, "fromRGB", l -> {
            fromRGB(Meta.loose(l, 1), Meta.loose(l, 2), Meta.loose(l, 3)).push(l);
            return 1;
        });
        Meta.reg(L, "fromHSV", l -> {
            if (l.lua_gettop() < 3) l.luaL_errorPlain("Color3.fromHSV requires three arguments");
            fromHSV(Meta.loose(l, 1), Meta.loose(l, 2), Meta.loose(l, 3)).push(l);
            return 1;
        });
        Meta.reg(L, "fromHex", l -> {
            if (l.lua_gettop() < 1) l.luaL_errorPlain("Color3.fromHex requires one argument");
            String s = l.lua_type(1) == com.roblocraft.luau.vm.Lua.LUA_TSTRING ? l.lua_tostring(1) : "";
            RbxColor3 c = parseHex(s);
            if (c == null) l.luaL_errorPlain("Unable to convert characters to hex value");
            c.push(l);
            return 1;
        });
        Meta.reg(L, "toHSV", l -> pushHSV(l, check(l, 1)));
        Meta.global(L, "Color3");
    }
}
