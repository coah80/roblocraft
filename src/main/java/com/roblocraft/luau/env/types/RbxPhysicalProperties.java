package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import java.util.HashMap;
import java.util.Map;

public final class RbxPhysicalProperties {
    public final float density;
    public final float friction;
    public final float elasticity;
    public final float frictionWeight;
    public final float elasticityWeight;
    public final float acousticAbsorption;

    static final Meta.Type<RbxPhysicalProperties> TYPE =
        new Meta.Type<>("PhysicalProperties", RbxTypes.TAG_PHYSICALPROPERTIES, RbxPhysicalProperties.class);

    private static final String[] MATERIALS = {
        "Asphalt,2.36,0.8,0.2,0.3,1,0.4",
        "Basalt,2.691,0.7,0.15,0.3,1,0.2",
        "Brick,1.922,0.8,0.15,0.3,1,0.35",
        "Cardboard,0.7,0.5,0.05,1,2,0.55",
        "Carpet,1.1,0.4,0.25,1,2,0.65",
        "CeramicTiles,2.4,0.51,0.2,1,1,0.04",
        "ClayRoofTiles,2,0.51,0.2,1,1,0.3",
        "Cobblestone,2.691,0.5,0.17,1,1,0.45",
        "Concrete,2.403,0.7,0.2,0.3,1,0.05",
        "CorrodedMetal,7.85,0.7,0.2,1,1,0.15",
        "CrackedLava,2.691,0.65,0.15,1,1,0.35",
        "DiamondPlate,7.85,0.35,0.25,1,1,0.05",
        "Fabric,0.7,0.35,0.05,1,1,0.65",
        "Foil,2.7,0.4,0.25,1,1,0.1",
        "ForceField,2.403,0.25,0.2,1,1,0",
        "Glacier,0.919,0.05,0.15,2,1,0.7",
        "Glass,2.403,0.25,0.2,1,1,0.1",
        "Granite,2.691,0.4,0.2,1,1,0.2",
        "Grass,0.9,0.4,0.1,1,1.5,0.7",
        "Ground,0.9,0.45,0.1,1,1,0.6",
        "Ice,0.919,0.02,0.15,3,1,0.2",
        "LeafyGrass,0.9,0.4,0.1,2,2,0.75",
        "Leather,0.86,0.35,0.25,1,1,0.65",
        "Limestone,2.691,0.5,0.15,1,1,0.15",
        "Marble,2.563,0.2,0.17,1,1,0.01",
        "Metal,7.85,0.4,0.25,1,1,0.1",
        "Mud,0.9,0.3,0.07,3,4,0.65",
        "Neon,0.7,0.3,0.2,1,1,0.3",
        "Pavement,2.691,0.5,0.17,0.3,1,0.6",
        "Pebble,2.403,0.4,0.17,1,1.5,0.4",
        "Plaster,0.75,0.6,0.2,0.3,1,0.3",
        "Plastic,0.7,0.3,0.5,1,1,0.3",
        "Rock,2.691,0.5,0.17,1,1,0.15",
        "RoofShingles,2.36,0.8,0.2,0.3,1,0.3",
        "Rubber,1.3,1.5,0.95,3,2,0.5",
        "Salt,2.165,0.5,0.05,1,1,0.15",
        "Sand,1.602,0.5,0.05,5,2.5,0.55",
        "Sandstone,2.691,0.5,0.15,5,1,0.2",
        "SmoothPlastic,0.7,0.2,0.5,1,1,0.2",
        "Slate,2.691,0.4,0.2,1,1,0.03",
        "Snow,0.9,0.3,0.03,3,4,0.8",
        "Wood,0.35,0.48,0.2,1,1,0.25",
        "WoodPlanks,0.35,0.48,0.2,1,1,0.25",
        "Air,0.01,0.01,0.01,1,1,0.01",
        "Water,1,0.005,0.01,1,1,0.01",
    };

    private static final Map<String, RbxPhysicalProperties> BY_MATERIAL = new HashMap<>();
    public static final RbxPhysicalProperties DEFAULT = new RbxPhysicalProperties(0f, 0f, 0f, 0f, 0f, 0f);
    private static final String USAGE = "Invalid number of arguments: %d. Four ways to call PhysicalProperties.new:\n\t\t\t\t\t1. new(material: Material)  -- returns default properties for the given material\n\t\t\t\t\t2. new(density: number, friction: number, elasticity: number)\n\t\t\t\t\t3. new(density: number, friction: number, elasticity: number, frictionWeight: number, elasticityWeight: number)\n\t\t\t\t\t4. new(density: number, friction: number, elasticity: number, frictionWeight: number, elasticityWeight: number, acousticAbsorption: number)\n";

    static {
        for (String s : MATERIALS) {
            String[] p = s.split(",");
            BY_MATERIAL.put(p[0], new RbxPhysicalProperties(Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3]),
                Float.parseFloat(p[4]), Float.parseFloat(p[5]), Float.parseFloat(p[6])));
        }
    }

    public RbxPhysicalProperties(float density, float friction, float elasticity, float frictionWeight, float elasticityWeight,
        float acousticAbsorption) {
        this.density = density;
        this.friction = friction;
        this.elasticity = elasticity;
        this.frictionWeight = frictionWeight;
        this.elasticityWeight = elasticityWeight;
        this.acousticAbsorption = acousticAbsorption;
    }

    public static RbxPhysicalProperties clamped(float density, float friction, float elasticity, float frictionWeight, float elasticityWeight,
        float acousticAbsorption) {
        return new RbxPhysicalProperties(clamp(density, 0.0001f, 100f), clamp(friction, 0f, 2f), clamp(elasticity, 0f, 1f),
            clamp(frictionWeight, 0f, 100f), clamp(elasticityWeight, 0f, 100f), clamp(acousticAbsorption, 0f, 1f));
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    public static RbxPhysicalProperties forMaterial(String materialName) {
        RbxPhysicalProperties p = BY_MATERIAL.get(materialName);
        return p != null ? p : BY_MATERIAL.get("Plastic");
    }

    public static RbxPhysicalProperties from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxPhysicalProperties check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxPhysicalProperties p && p.density == density && p.friction == friction && p.elasticity == elasticity
            && p.frictionWeight == frictionWeight && p.elasticityWeight == elasticityWeight && p.acousticAbsorption == acousticAbsorption;
    }

    @Override
    public int hashCode() {
        return Meta.hash(density, friction, elasticity, frictionWeight, elasticityWeight, acousticAbsorption);
    }

    @Override
    public String toString() {
        if (equals(DEFAULT)) return "default";
        return Meta.g(density) + ", " + Meta.g(friction) + ", " + Meta.g(elasticity) + ", " + Meta.g(frictionWeight) + ", "
            + Meta.g(elasticityWeight) + ", " + Meta.g(acousticAbsorption);
    }

    static {
        TYPE.props("Density", "Friction", "Elasticity", "FrictionWeight", "ElasticityWeight", "AcousticAbsorption");
        TYPE.tostring(RbxPhysicalProperties::toString);
        TYPE.getter((L, p, key) -> {
            switch (key) {
                case "Density" -> L.lua_pushnumber(p.density);
                case "Friction" -> L.lua_pushnumber(p.friction);
                case "Elasticity" -> L.lua_pushnumber(p.elasticity);
                case "FrictionWeight" -> L.lua_pushnumber(p.frictionWeight);
                case "ElasticityWeight" -> L.lua_pushnumber(p.elasticityWeight);
                case "AcousticAbsorption" -> L.lua_pushnumber(p.acousticAbsorption);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            int count = l.lua_gettop();
            if (count == 1) {
                RbxEnumItem mat = RbxEnumItem.to(l, 1);
                if (mat == null) {
                    DEFAULT.push(l);
                    return 1;
                }
                if (!mat.isA("Material")) l.luaL_errorPlain("PhysicalProperties.new with 1 argument expects Enum.Material inputs");
                forMaterial(mat.name).push(l);
                return 1;
            }
            if (count != 3 && count != 5 && count != 6) l.luaL_errorPlain(USAGE, count);
            float d = Meta.num(l, 1);
            float f = Meta.num(l, 2);
            float e = Meta.num(l, 3);
            float fw = Meta.optNum(l, 4, 1f);
            float ew = Meta.optNum(l, 5, 1f);
            float aa = Meta.optNum(l, 6, 1f);
            clamped(d, f, e, fw, ew, aa).push(l);
            return 1;
        });
        Meta.global(L, "PhysicalProperties");
    }
}
