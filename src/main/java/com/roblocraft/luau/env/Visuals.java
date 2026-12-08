package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.Userdata;
import java.util.*;

public final class Visuals {
    private Visuals() {}
    public static final Set<String> NAMES = Set.of("Sky", "Atmosphere", "Clouds", "Beam", "Trail", "SurfaceAppearance", "MaterialVariant", "TerrainDetail", "Highlight");
    public static final class State {
        public final Set<Instance> nodes = Collections.newSetFromMap(new WeakHashMap<>());
        public final ArrayList<Instance> beams = new ArrayList<>();
        public final Set<CsgPart> parts = Collections.newSetFromMap(new WeakHashMap<>());
        public int pending;
        public long geometryBytes;
        public final Set<com.roblocraft.roblox.RbxCsg.Geometry> chargedGeometry = Collections.newSetFromMap(new IdentityHashMap<>());
        public final Map<String, com.roblocraft.roblox.RbxCsg.Geometry> parsedGeometry = Collections.synchronizedMap(new WeakHashMap<>());
        public final EmbeddedAnimations.State animations = new EmbeddedAnimations.State();
    }
    static final class Node extends Instance {
        Node(RbxEnv env, ClassDesc cls) { super(env, cls); if (cls.name.equals("Beam") || cls.name.equals("Trail")) { env.visuals.nodes.add(this); env.visuals.beams.add(this); } else if (cls.name.equals("Clouds")) env.visuals.nodes.add(this); }
        @Override protected void onDestroyed() { env.visuals.nodes.remove(this); env.visuals.beams.remove(this); }
    }
    public static boolean visual(String name, ClassDesc sup) { return NAMES.contains(name) || sup != null && sup.isA("PostEffect"); }
    public static boolean configured(Instance i) { return !i.gen.isEmpty() || i instanceof Lighting l && l.hours!=14; }
    public static Object get(Instance i, String name) {
        if (i == null) return null;
        Object member = i.cls.member(name);
        if (!(member instanceof ClassDesc.Property p) || p.getter == null) return null;
        Object v = p.getter.get(i.env, i);
        return v instanceof Userdata u ? u.data : v;
    }
    public static double number(Instance i, String name, double fallback) { Object v = get(i, name); return v instanceof Number n && Double.isFinite(n.doubleValue()) ? n.doubleValue() : fallback; }
    public static boolean bool(Instance i, String name, boolean fallback) { Object v = get(i, name); return v instanceof Boolean b ? b : fallback; }
    public static String text(Instance i, String name) { Object v = get(i, name); return v instanceof String s ? s : v instanceof RbxEnumItem e ? e.name : v instanceof RbxContent c && c.uri != null ? c.uri : ""; }
    public static RbxColor3 color(Instance i, String name, RbxColor3 fallback) { Object v = get(i, name); return v instanceof RbxColor3 c ? c : fallback; }
    public static RbxCFrame frame(Instance i) {
        if (i instanceof BasePart b) return b.cframe;
        if (i instanceof FxInstance f && f.isA("Attachment")) return f.worldFrame();
        return RbxCFrame.IDENTITY;
    }
    static void stored(ClassDesc c, String name, String type, Object fallback, ClassDesc.Converter conv, boolean scriptable) {
        Object cachedFallback = ApiCompat.luaValue(fallback);
        c.members.put(name, new ClassDesc.Property(name, type, (e,s) -> {
            Object v = s.gen.isEmpty() ? null : s.gen.get(name);
            return v == null ? cachedFallback : ApiCompat.luaValue(v);
        }, (e,s,v) -> {
            Object old = s.gen.put(name, v);
            if (!Objects.equals(old, v)) { s.changed(name); if (s instanceof CsgPart p) p.invalidate(); }
        }, conv, scriptable, true));
    }
    static void register(RbxEnv env) {
        stored(env.cls("Trail"), "_TrailClear", "int", 0.0, Conv.INT, false);
        env.cls("Trail").method("Clear", (e,s,a) -> { s.gen.put("_TrailClear", number(s,"_TrailClear",0) + 1); s.changed("_TrailClear"); return 0; });
        stored(env.cls("Beam"), "_TextureOffset", "float", 0.0, Conv.FLOAT, false);
        env.cls("Beam").method("SetTextureOffset", (e,s,a) -> { s.gen.put("_TextureOffset", a.number(1)); s.changed("_TextureOffset"); return 0; });
        ClassDesc part = env.cls("PartOperation");
        for (String name : List.of("AssetId","MeshData","MeshData2","SolidMeshHolder","PhysicalConfigData","PhysicsData","ChildData","ChildData2","SerializedCSGTree")) stored(part,name,"string","",Conv.STRING,false);
        stored(part,"InitialSize","Vector3",new com.roblocraft.luau.vm.LuaVector(0f,0f,0f),Conv.VECTOR3,false);
        ClassDesc meshPart = env.cls("MeshPart");
        if (meshPart != null) for (String name : List.of("MeshData","PhysicalConfigData","PhysicsData")) if (meshPart.member(name) == null) stored(meshPart,name,"string","",Conv.STRING,false);
        if (meshPart != null) {
            stored(meshPart,"InitialSize","Vector3",new com.roblocraft.luau.vm.LuaVector(0f,0f,0f),Conv.VECTOR3,false);
            meshPart.readonly("MeshSize","Vector3",(e,s) -> ApiCompat.luaValue(s.gen.getOrDefault("InitialSize",new com.roblocraft.luau.vm.LuaVector(0f,0f,0f))));
        }
        part.readonly("TriangleCount","int",(e,s) -> s instanceof CsgPart p && p.geometry != null ? (double) p.geometry.mesh().faces().length : 0.0);
        for (String method : List.of("UnionAsync","SubtractAsync","IntersectAsync")) env.cls("BasePart").yielding(method,(e,s,a) -> { throw a.fail(s.inDataModel()?"CSG is not supported":"CSG API requires at least one object to be linked to a DataModel"); });
        for (String name : List.of("SurfaceAppearance","MaterialVariant","TerrainDetail")) {
            ClassDesc c = env.cls(name);
            for (String p : List.of("ColorMap","NormalMap","RoughnessMap","MetalnessMap","EmissiveMask")) if (c.member(p) == null) stored(c,p,"ContentId","",Conv.CONTENT_ID,true);
        }
        for (String name : List.of("SurfaceAppearance","MaterialVariant")) { ClassDesc c = env.cls(name); for (String p : List.of("TexturePack","TexturePackContent")) if (c.member(p) == null) stored(c,p,"ContentId","",Conv.CONTENT_ID,false); }
        stored(env.cls("BasePart"),"MaterialVariant","string","",Conv.STRING,true);
        stored(env.cls("MaterialVariant"),"BaseMaterial","Material",RbxEnumItem.get("Material","Plastic"),PartClasses.enumConv("Material"),true);
        ClassDesc materials=env.cls("MaterialService");
        stored(materials,"_MaterialOverrides","string","",Conv.STRING,false);
        stored(materials,"Use2022Materials","bool",Boolean.TRUE,Conv.BOOL,true);
        materials.method("GetMaterialVariant",(e,s,a) -> { String name=a.string(2);for(Instance i:s.children)if(i.isA("MaterialVariant")&&i.name.equals(name)&&text(i,"BaseMaterial").equals(enumName(a.get(1))))return a.pushInstance(i);return a.pushInstance(null); });
        materials.method("GetBaseMaterialOverride",(e,s,a) -> a.push(overrides(s).getOrDefault(enumName(a.get(1)),"")));
        materials.method("SetBaseMaterialOverride",(e,s,a) -> { Map<String,String> values=overrides(s);values.put(enumName(a.get(1)),a.string(2));s.gen.put("_MaterialOverrides",new com.google.gson.Gson().toJson(values));s.changed("_MaterialOverrides");return 0; });
        EmbeddedAnimations.register(env);
    }
    static void step(RbxEnv env) {
        for (CsgPart p : new ArrayList<>(env.visuals.parts)) if (!p.destroyed) p.request();
        EmbeddedAnimations.step(env);
    }
    static String enumName(Object v) { RbxEnumItem item=RbxEnumItem.from(v);return item==null?Objects.toString(v,""):item.name; }
    static void fileOverride(Instance service,String material,String variant) {
        if(variant.isEmpty()||variant.equals(material))return;
        Map<String,String> values=overrides(service);values.put(material,variant);
        service.gen.put("_MaterialOverrides",new com.google.gson.Gson().toJson(values));service.changed("_MaterialOverrides");
    }
    public static Map<String,String> overrides(Instance service) {
        Map<String,String> out=new LinkedHashMap<>();
        String value=text(service,"_MaterialOverrides");if(value.isEmpty())return out;
        try { var json=com.google.gson.JsonParser.parseString(value).getAsJsonObject();for(var entry:json.entrySet())if(entry.getValue().isJsonPrimitive())out.put(entry.getKey(),entry.getValue().getAsString()); } catch(RuntimeException ignored){}
        return out;
    }
}
