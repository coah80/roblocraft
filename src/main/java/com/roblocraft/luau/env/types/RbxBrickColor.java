package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class RbxBrickColor {
    public final int number;
    public final String name;
    public final RbxColor3 color;
    public final int paletteIndex;
    public final int rgb;

    public static final int DEFAULT_NUMBER = 194;

    static final Meta.Type<RbxBrickColor> TYPE = new Meta.Type<>("BrickColor", RbxTypes.TAG_BRICKCOLOR, RbxBrickColor.class);

    private static final String[] DATA = {
        "1,White,87,242,243,243",
        "2,Grey,-1,161,165,162",
        "3,Light yellow,-1,249,233,153",
        "5,Brick yellow,109,215,197,154",
        "6,Light green (Mint),-1,194,218,184",
        "9,Light reddish violet,88,232,186,200",
        "11,Pastel Blue,51,128,187,219",
        "12,Light orange brown,-1,203,132,66",
        "18,Nougat,110,204,142,105",
        "21,Bright red,68,196,40,28",
        "22,Med. reddish violet,-1,196,112,160",
        "23,Bright blue,21,13,105,172",
        "24,Bright yellow,71,245,205,48",
        "25,Earth orange,-1,98,71,50",
        "26,Black,3,27,42,53",
        "27,Dark grey,-1,109,110,108",
        "28,Dark green,8,40,127,71",
        "29,Medium green,59,161,196,140",
        "36,Lig. Yellowich orange,-1,243,207,155",
        "37,Bright green,25,75,151,75",
        "38,Dark orange,119,160,95,53",
        "39,Light bluish violet,-1,193,202,222",
        "40,Transparent,-1,236,236,236",
        "41,Tr. Red,-1,205,84,75",
        "42,Tr. Lg blue,-1,193,223,240",
        "43,Tr. Blue,-1,123,182,232",
        "44,Tr. Yellow,-1,247,241,141",
        "45,Light blue,63,180,210,228",
        "47,Tr. Flu. Reddish orange,-1,217,133,108",
        "48,Tr. Green,-1,132,182,141",
        "49,Tr. Flu. Green,-1,248,241,132",
        "50,Phosph. White,-1,236,232,222",
        "100,Light red,-1,238,196,182",
        "101,Medium red,101,218,134,122",
        "102,Medium blue,20,110,153,202",
        "103,Light grey,-1,199,193,183",
        "104,Bright violet,44,107,50,124",
        "105,Br. yellowish orange,94,226,155,64",
        "106,Bright orange,83,218,133,65",
        "107,Bright bluish green,2,0,143,156",
        "108,Earth yellow,-1,104,92,67",
        "110,Bright bluish violet,-1,67,84,147",
        "111,Tr. Brown,-1,191,183,177",
        "112,Medium bluish violet,-1,104,116,172",
        "113,Tr. Medi. reddish violet,-1,229,173,200",
        "115,Med. yellowish green,-1,199,210,60",
        "116,Med. bluish green,-1,85,165,175",
        "118,Light bluish green,-1,183,215,213",
        "119,Br. yellowish green,46,164,189,71",
        "120,Lig. yellowish green,-1,217,228,167",
        "121,Med. yellowish orange,-1,231,172,88",
        "123,Br. reddish orange,-1,211,111,76",
        "124,Bright reddish violet,-1,146,57,120",
        "125,Light orange,100,234,184,146",
        "126,Tr. Bright bluish violet,-1,165,165,203",
        "127,Gold,-1,220,188,129",
        "128,Dark nougat,-1,174,122,89",
        "131,Silver,-1,156,163,168",
        "133,Neon orange,82,213,115,61",
        "134,Neon green,-1,216,221,86",
        "135,Sand blue,19,116,134,157",
        "136,Sand violet,-1,135,124,144",
        "137,Medium orange,-1,224,152,100",
        "138,Sand yellow,-1,149,138,115",
        "140,Earth blue,-1,32,58,86",
        "141,Earth green,0,39,70,45",
        "143,Tr. Flu. Blue,-1,207,226,247",
        "145,Sand blue metallic,-1,121,136,161",
        "146,Sand violet metallic,-1,149,142,163",
        "147,Sand yellow metallic,-1,147,135,103",
        "148,Dark grey metallic,-1,87,88,87",
        "149,Black metallic,-1,22,29,50",
        "150,Light grey metallic,-1,171,173,172",
        "151,Sand green,34,120,144,130",
        "153,Sand red,114,149,121,119",
        "154,Dark red,-1,123,46,47",
        "157,Tr. Flu. Yellow,-1,255,246,123",
        "158,Tr. Flu. Red,-1,225,164,194",
        "168,Gun metallic,-1,117,108,98",
        "176,Red flip/flop,-1,151,105,91",
        "178,Yellow flip/flop,-1,180,132,85",
        "179,Silver flip/flop,-1,137,135,136",
        "180,Curry,-1,215,169,75",
        "190,Fire Yellow,-1,249,214,46",
        "191,Flame yellowish orange,-1,232,171,45",
        "192,Reddish brown,103,105,64,40",
        "193,Flame reddish orange,-1,207,96,36",
        "194,Medium stone grey,123,163,162,165",
        "195,Royal blue,-1,70,103,164",
        "196,Dark Royal blue,-1,35,71,139",
        "198,Bright reddish lilac,-1,142,66,133",
        "199,Dark stone grey,122,99,95,98",
        "200,Lemon metalic,-1,130,138,93",
        "208,Light stone grey,62,229,228,223",
        "209,Dark Curry,-1,176,142,68",
        "210,Faded green,-1,112,149,120",
        "211,Turquoise,-1,121,181,181",
        "212,Light Royal blue,-1,159,195,233",
        "213,Medium Royal blue,-1,108,129,183",
        "216,Rust,-1,144,76,42",
        "217,Brown,111,124,92,70",
        "218,Reddish lilac,-1,150,112,159",
        "219,Lilac,-1,107,98,155",
        "220,Light lilac,-1,167,169,206",
        "221,Bright purple,-1,205,98,152",
        "222,Light purple,-1,228,173,200",
        "223,Light pink,-1,220,144,149",
        "224,Light brick yellow,-1,240,213,160",
        "225,Warm yellowish orange,-1,235,184,127",
        "226,Cool yellow,73,253,234,141",
        "232,Dove blue,-1,125,187,221",
        "268,Medium lilac,-1,52,43,117",
        "301,Slime green,1,80,109,84",
        "302,Smoky grey,10,91,93,105",
        "303,Dark blue,5,0,16,176",
        "304,Parsley green,7,44,101,29",
        "305,Steel blue,11,82,124,174",
        "306,Storm blue,12,51,88,130",
        "307,Lapis,13,16,42,220",
        "308,Dark indigo,14,61,21,133",
        "309,Sea green,16,52,142,64",
        "310,Shamrock,17,91,154,76",
        "311,Fossil,29,159,161,172",
        "312,Mulberry,23,89,34,89",
        "313,Forest green,24,31,128,29",
        "314,Cadet blue,39,159,173,192",
        "315,Electric blue,30,9,137,207",
        "316,Eggplant,33,123,0,123",
        "317,Moss,35,124,156,107",
        "318,Artichoke,36,138,171,133",
        "319,Sage green,37,185,196,177",
        "320,Ghost grey,50,202,203,209",
        "321,Lilac,42,167,94,155",
        "322,Plum,43,123,47,123",
        "323,Olivine,47,148,190,129",
        "324,Laurel green,48,168,189,153",
        "325,Quill grey,49,223,223,222",
        "327,Crimson,56,151,0,0",
        "328,Mint,60,177,229,166",
        "329,Baby blue,64,152,194,219",
        "330,Carnation pink,65,255,152,220",
        "331,Persimmon,66,255,89,89",
        "332,Maroon,69,117,0,0",
        "333,Gold,70,239,184,56",
        "334,Daisy orange,72,248,217,109",
        "335,Pearl,75,231,231,236",
        "336,Fog,76,199,212,228",
        "337,Salmon,90,255,148,148",
        "338,Terra Cotta,79,190,104,98",
        "339,Cocoa,81,86,36,36",
        "340,Wheat,84,241,231,199",
        "341,Buttermilk,85,254,243,187",
        "342,Mauve,77,224,178,208",
        "343,Sunrise,78,212,144,189",
        "344,Tawny,91,150,85,85",
        "345,Rust,92,143,76,42",
        "346,Cashmere,95,211,190,150",
        "347,Khaki,96,226,220,188",
        "348,Lily white,97,237,234,234",
        "349,Seashell,98,233,218,218",
        "350,Burgundy,102,136,62,62",
        "351,Cork,104,188,155,93",
        "352,Burlap,105,199,172,120",
        "353,Beige,106,202,191,163",
        "354,Oyster,107,187,179,178",
        "355,Pine Cone,112,108,88,75",
        "356,Fawn brown,113,160,132,79",
        "357,Hurricane grey,115,149,137,136",
        "358,Cloudy grey,116,171,168,158",
        "359,Linen,117,175,148,131",
        "360,Copper,118,150,103,102",
        "361,Medium brown,120,86,66,54",
        "362,Bronze,121,126,104,63",
        "363,Flint,124,105,102,92",
        "364,Dark taupe,125,90,76,66",
        "365,Burnt Sienna,126,106,57,9",
        "1001,Institutional white,86,248,248,248",
        "1002,Mid gray,108,205,205,205",
        "1003,Really black,127,17,17,17",
        "1004,Really red,67,255,0,0",
        "1005,Deep orange,57,255,176,0",
        "1006,Alder,41,180,128,255",
        "1007,Dusty Rose,80,163,75,75",
        "1008,Olive,45,193,190,66",
        "1009,New Yeller,58,255,255,0",
        "1010,Really blue,22,0,0,255",
        "1011,Navy blue,6,0,32,96",
        "1012,Deep blue,4,33,84,185",
        "1013,Cyan,40,4,175,236",
        "1014,CGA brown,93,170,85,0",
        "1015,Magenta,55,170,0,170",
        "1016,Pink,53,255,102,204",
        "1017,Deep orange,-1,255,175,0",
        "1018,Teal,9,18,238,212",
        "1019,Toothpaste,18,0,255,255",
        "1020,Lime green,27,0,255,0",
        "1021,Camo,15,58,125,21",
        "1022,Grime,26,127,142,100",
        "1023,Lavender,31,140,91,159",
        "1024,Pastel light blue,38,175,221,255",
        "1025,Pastel orange,89,255,201,201",
        "1026,Pastel violet,52,177,167,255",
        "1027,Pastel blue-green,28,159,243,233",
        "1028,Pastel green,61,204,255,204",
        "1029,Pastel yellow,74,255,255,204",
        "1030,Pastel brown,99,255,204,153",
        "1031,Royal purple,32,98,37,209",
        "1032,Hot pink,54,255,0,191",
    };

    private static final Map<Integer, RbxBrickColor> BY_NUMBER = new LinkedHashMap<>();
    private static final Map<String, RbxBrickColor> BY_NAME = new HashMap<>();
    private static final RbxBrickColor[] PALETTE = new RbxBrickColor[128];
    private static final RbxBrickColor[] ALL;

    private RbxBrickColor(int number, String name, int paletteIndex, int r, int g, int b) {
        this.number = number;
        this.name = name;
        this.paletteIndex = paletteIndex;
        this.rgb = (r << 16) | (g << 8) | b;
        this.color = RbxColor3.fromRGB(r, g, b);
    }

    static {
        ALL = new RbxBrickColor[DATA.length];
        for (int i = 0; i < DATA.length; i++) {
            String[] p = DATA[i].split(",");
            RbxBrickColor c = new RbxBrickColor(Integer.parseInt(p[0]), p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                Integer.parseInt(p[4]), Integer.parseInt(p[5]));
            ALL[i] = c;
            BY_NUMBER.put(c.number, c);
            if (c.paletteIndex >= 0) PALETTE[c.paletteIndex] = c;
        }
        for (RbxBrickColor c : ALL) {
            RbxBrickColor prev = BY_NAME.get(c.name);
            if (prev == null || (prev.paletteIndex < 0 && c.paletteIndex >= 0)) BY_NAME.put(c.name, c);
        }
    }

    public static RbxBrickColor byNumber(int n) {
        RbxBrickColor c = BY_NUMBER.get(n);
        return c != null ? c : BY_NUMBER.get(DEFAULT_NUMBER);
    }

    public static RbxBrickColor byName(String name) {
        RbxBrickColor c = BY_NAME.get(name);
        return c != null ? c : BY_NUMBER.get(DEFAULT_NUMBER);
    }

    public static boolean isValidNumber(int n) {
        return BY_NUMBER.containsKey(n);
    }

    public static RbxBrickColor palette(int index) {
        return index >= 0 && index < 128 ? PALETTE[index] : null;
    }

    public static RbxBrickColor defaultColor() {
        return BY_NUMBER.get(DEFAULT_NUMBER);
    }

    public static RbxBrickColor[] all() {
        return ALL.clone();
    }

    public static RbxBrickColor nearest(float r, float g, float b) {
        RbxBrickColor best = defaultColor();
        float bestD = Float.POSITIVE_INFINITY;
        for (RbxBrickColor c : ALL) {
            float d = Math.abs(c.color.r - r) + Math.abs(c.color.g - g) + Math.abs(c.color.b - b);
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    public static RbxBrickColor nearest(RbxColor3 c) {
        return nearest(c.r, c.g, c.b);
    }

    public static RbxBrickColor from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxBrickColor check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public static RbxBrickColor opt(LuaState L, int idx, RbxBrickColor def) {
        return TYPE.opt(L, idx, def);
    }

    public static RbxBrickColor to(LuaState L, int idx) {
        return TYPE.to(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxBrickColor c && c.number == number;
    }

    @Override
    public int hashCode() {
        return number;
    }

    @Override
    public String toString() {
        return name;
    }

    static {
        TYPE.props("Number", "Name", "Color", "number", "name", "r", "g", "b");
        TYPE.tostring(RbxBrickColor::toString);
        TYPE.getter((L, c, key) -> {
            switch (key) {
                case "Number", "number" -> L.lua_pushnumber(c.number);
                case "Name", "name" -> L.lua_pushstring(c.name);
                case "Color" -> c.color.push(L);
                case "r" -> L.lua_pushnumber(c.color.r);
                case "g" -> L.lua_pushnumber(c.color.g);
                case "b" -> L.lua_pushnumber(c.color.b);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    private static int ctorNew(LuaState L) {
        if (L.lua_gettop() == 0) {
            byNumber(1003).push(L);
            return 1;
        }
        int t = L.lua_type(1);
        if (t == Lua.LUA_TNUMBER) {
            if (L.lua_gettop() >= 2) {
                nearest(Meta.loose(L, 1), Meta.loose(L, 2), Meta.loose(L, 3)).push(L);
            } else {
                byNumber((int) L.lua_tonumber(1)).push(L);
            }
            return 1;
        }
        if (t == Lua.LUA_TSTRING) {
            byName(L.lua_tostring(1)).push(L);
            return 1;
        }
        RbxColor3 c = RbxColor3.to(L, 1);
        if (c != null) {
            nearest(c).push(L);
            return 1;
        }
        L.luaL_typeerror(1, "Color3");
        return 0;
    }

    private static void shortcut(LuaState L, String fname, int number) {
        RbxBrickColor c = byNumber(number);
        Meta.reg(L, fname, l -> {
            c.push(l);
            return 1;
        });
    }

    static int random(LuaState l) {
        PALETTE[ThreadLocalRandom.current().nextInt(128)].push(l);
        return 1;
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 12);
        Meta.reg(L, "new", RbxBrickColor::ctorNew);
        Meta.reg(L, "palette", l -> {
            if (l.lua_isnoneornil(1)) l.luaL_errorPlain("Argument 1 missing or nil");
            if (l.lua_type(1) != Lua.LUA_TNUMBER) l.luaL_errorPlain("Unable to cast %s to int", l.luaL_typename(1));
            double d = l.lua_tonumber(1);
            int i = (int) d;
            RbxBrickColor c = palette(i);
            if (c == null || d < 0) l.luaL_errorPlain("palette index out of bounds (%d)", i);
            c.push(l);
            return 1;
        });
        Meta.reg(L, "random", RbxBrickColor::random);
        Meta.reg(L, "Random", RbxBrickColor::random);
        shortcut(L, "White", 1);
        shortcut(L, "Gray", 194);
        shortcut(L, "DarkGray", 199);
        shortcut(L, "Black", 26);
        shortcut(L, "Red", 21);
        shortcut(L, "Yellow", 24);
        shortcut(L, "Green", 28);
        shortcut(L, "Blue", 23);
        Meta.global(L, "BrickColor");
    }
}
