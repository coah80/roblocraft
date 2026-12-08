package com.roblocraft.luau.env;

import com.roblocraft.roblox.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class CsgPart extends BasePart {
    public volatile RbxCsg.Geometry geometry;
    public volatile RbxCsg.Geometry collision;
    PartHulls.Set queryHulls;
    RbxCsg.Geometry queryHullsOf;
    public String geometrySource = "";
    public String geometryError = "";
    public int geometryRevision;
    private int revision;
    private int attempted = -1;
    private boolean loading;
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(256),r -> { Thread t = new Thread(r,"Luau CSG assets"); t.setDaemon(true); return t; },new ThreadPoolExecutor.AbortPolicy());
    private static final Map<String, CompletableFuture<RbxCsg.Geometry>> ASSETS = new LinkedHashMap<>();
    private static long assetBytes;
    CsgPart(RbxEnv env, ClassDesc cls) {
        super(env,cls);
        java.util.Arrays.fill(surface, (byte) 0);
        color = new com.roblocraft.luau.env.types.RbxColor3(1f, 1f, 1f);
        if (cls.name.equals("NegateOperation")) {
            anchored = true;
            canCollide = false;
            transparency = 0.1f;
        }
        env.visuals.parts.add(this);
    }
    @Override protected int memorySize() { return 1536; }
    public void invalidate() { revision++; }
    private int measured = -1;
    private RbxCsg.Geometry measuredGeometry;
    private float[] boxCenter, boxExtent, centroid;
    private double volume;
    private void measure() {
        RbxCsg.Geometry loaded = geometry;
        if (measured == revision && measuredGeometry == loaded) return;
        measured = revision; measuredGeometry = loaded;
        boxCenter = boxExtent = centroid = null; volume = 0;
        RbxCsg.Geometry stored = stored("MeshData2","MeshData","SolidMeshHolder"), hull = stored("PhysicalConfigData","PhysicsData");
        RbxCsg.Geometry box = stored != null ? stored : hull;
        if (box != null) {
            float[] b = bounds(box);
            boxCenter = new float[] {(b[0]+b[3])*.5f,(b[1]+b[4])*.5f,(b[2]+b[5])*.5f};
            boxExtent = new float[] {b[3]-b[0],b[4]-b[1],b[5]-b[2]};
        }
        RbxCsg.Geometry solid = stored != null ? stored : loaded != null && loaded != collision ? loaded : hull;
        if (solid == null) return;
        double[] m = moments(solid.mesh());
        if (m[0] > 1e-9) { volume = m[0]; centroid = new float[] {(float)m[1],(float)m[2],(float)m[3]}; }
    }
    private RbxCsg.Geometry stored(String... names) {
        String data = first(names);
        if (data.isEmpty()) return null;
        try { return parsed(env,data); } catch (IOException | RuntimeException ex) { return null; }
    }
    private static double[] moments(RbxMesh mesh) {
        double v = 0, x = 0, y = 0, z = 0;
        for (int[] t : mesh.faces()) {
            float[] a = mesh.vertices()[t[0]], b = mesh.vertices()[t[1]], c = mesh.vertices()[t[2]];
            double d = (a[0]*(b[1]*c[2]-b[2]*c[1])-a[1]*(b[0]*c[2]-b[2]*c[0])+a[2]*(b[0]*c[1]-b[1]*c[0]))/6;
            v += d; x += d*(a[0]+b[0]+c[0])*.25; y += d*(a[1]+b[1]+c[1])*.25; z += d*(a[2]+b[2]+c[2])*.25;
        }
        if (Math.abs(v) < 1e-12) return new double[4];
        return new double[] {Math.abs(v),x/v,y/v,z/v};
    }
    private float initial(int axis) {
        return Visuals.get(this,"InitialSize") instanceof com.roblocraft.luau.vm.LuaVector v ? axis == 0 ? v.x : axis == 1 ? v.y : v.z : 0;
    }
    private float size(int axis) { return axis == 0 ? sx : axis == 1 ? sy : sz; }
    private float scale(int axis) {
        float base = initial(axis);
        if (base <= 1e-6f && boxExtent != null) base = boxExtent[axis];
        return base > 1e-6f ? size(axis)/base : 1;
    }
    @Override public float[] shapeCenter() {
        measure();
        if (boxCenter == null) return null;
        float x = boxCenter[0]*scale(0), y = boxCenter[1]*scale(1), z = boxCenter[2]*scale(2);
        return Math.abs(x) < 1e-3f && Math.abs(y) < 1e-3f && Math.abs(z) < 1e-3f ? null : new float[] {x,y,z};
    }
    @Override public float[] localCenterOfMass() {
        measure();
        return centroid == null ? null : new float[] {centroid[0]*scale(0),centroid[1]*scale(1),centroid[2]*scale(2)};
    }
    @Override public double robloxMass() {
        measure();
        if (volume <= 0) return super.robloxMass();
        return volume*scale(0)*scale(1)*scale(2)*(customPhys != null ? customPhys : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(material)).density;
    }
    public boolean collisionFrame(float[] sizeBlocks,double[] center,double[] scale) {
        measure();
        if (boxCenter == null) return false;
        for (int i = 0; i < 3; i++) {
            float k = scale(i);
            center[i] = boxCenter[i];
            scale[i] = size(i) > 1e-6f ? (double) sizeBlocks[i]/size(i)*k : 1;
        }
        return true;
    }
    public float[] drawScale(float[] bounds) {
        measure();
        float[] out = new float[3];
        boolean hullOnly = geometry == collision;
        for (int i = 0; i < 3; i++) {
            float extent = bounds[i+3]-bounds[i], base = initial(i);
            float use = hullOnly && base > 1e-6f ? base : extent > 1e-6f ? extent : base > 1e-6f ? base : size(i);
            out[i] = size(i)/use;
        }
        return out;
    }
    public void request() {
        if (loading || attempted == revision || env.visuals.pending >= 16) return;
        String mesh = first("MeshData2","MeshData","SolidMeshHolder"), physics = first("PhysicalConfigData","PhysicsData"), asset = Visuals.text(this,"AssetId");
        attempted = revision;
        if (mesh.isEmpty() && physics.isEmpty() && asset.isEmpty()) { geometryError = "No stored CSG geometry or asset reference"; return; }
        int version = revision;
        loading = true; env.visuals.pending++;
        try {
            CompletableFuture.supplyAsync(() -> {
                RbxCsg.Geometry shape = null, render = null; String source = "", error = "";
                try { if (!physics.isEmpty()) shape = parsed(env,physics); } catch (IOException ex) { error = ex.getMessage(); }
                try {
                    if (!mesh.isEmpty()) { render = parsed(env,mesh); source = "MeshData"; }
                    else if (!asset.isEmpty()) { render = asset(env,asset).join(); source = "AssetId"; }
                } catch (IOException | CompletionException ex) { Throwable cause=ex;while(cause.getCause()!=null)cause=cause.getCause();error="CSG render asset unavailable: "+Objects.toString(cause.getMessage(),cause.getClass().getSimpleName()); }
                if (render == null && shape != null) { render = shape; source = "PhysicalConfigData"; }
                return new Loaded(render,shape,source,error);
            },WORK).whenComplete((result,ex) -> env.post(() -> {
                loading = false; env.visuals.pending--;
                if (destroyed || version != revision) return;
                if (ex != null) { geometryError = "Unable to decode CSG geometry"; return; }
                for(RbxCsg.Geometry g:new RbxCsg.Geometry[]{result.render,result.collision})if(g!=null&&!env.visuals.chargedGeometry.contains(g)) {
                    long bytes=bytes(g);
                    if(env.visuals.geometryBytes+bytes>64L*1024*1024||env.L.global.totalbytes+bytes>RbxEnv.INSTANCE_LIMIT_BYTES){geometryError="CSG geometry memory limit reached";env.output.warn(geometryError,null);return;}
                    env.L.global.charge((int)bytes);env.visuals.geometryBytes+=bytes;env.visuals.chargedGeometry.add(g);
                }
                geometry = result.render; collision = result.collision; geometrySource = result.source; geometryError = result.error; geometryRevision++;
                changed("TriangleCount");
                if (geometry != null) env.host.partChanged(this,"CsgGeometry");
                else env.output.warn("CSG geometry unavailable for " + fullName() + ": " + geometryError,null);
            }));
        } catch (RejectedExecutionException ex) { loading = false; env.visuals.pending--; attempted = -1; }
    }
    private static RbxCsg.Geometry parsed(RbxEnv env,String data) throws IOException {
        RbxCsg.Geometry cached = env.visuals.parsedGeometry.get(data);
        if (cached != null) return cached;
        RbxCsg.Geometry geometry = RbxCsg.parse(data.getBytes(StandardCharsets.ISO_8859_1));
        RbxCsg.Geometry raced = env.visuals.parsedGeometry.putIfAbsent(data,geometry);
        return raced == null ? geometry : raced;
    }
    private String first(String... names) { for (String name : names) { String value = Visuals.text(this,name); if (!value.isEmpty()) return value; } return ""; }
    private record Loaded(RbxCsg.Geometry render,RbxCsg.Geometry collision,String source,String error) {}
    static synchronized CompletableFuture<RbxCsg.Geometry> asset(RbxEnv env,String content) {
        String key = env.assetGameDirectory.toAbsolutePath() + "|" + content;
        CompletableFuture<RbxCsg.Geometry> old = ASSETS.get(key);
        if (old != null) return old;
        while(ASSETS.size()>=128||assetBytes>48L*1024*1024) { var it=ASSETS.entrySet().iterator();boolean removed=false;while(it.hasNext()){var value=it.next().getValue();if(value.isDone()){if(!value.isCompletedExceptionally())assetBytes-=bytes(value.getNow(null));it.remove();removed=true;break;}}if(!removed)break; }
        if (ASSETS.size() >= 128) return CompletableFuture.failedFuture(new IOException("CSG asset cache limit reached"));
        CompletableFuture<RbxCsg.Geometry> value = new CompletableFuture<>(); ASSETS.put(key,value);
        try {
            long id = com.roblocraft.luau.mc.FxAssets.id(content);
            if (id <= 0) throw new IOException("Invalid CSG asset id");
            byte[] bytes = Inserts.fetch(env,id);
            try { var geometry=RbxCsg.parse(bytes);assetBytes+=bytes(geometry);value.complete(geometry); }
            catch (IOException ex) {
                RbxCsg.Geometry mesh = null;
                for (RbxModel.Node node : RbxModel.all(RbxModel.parse(bytes))) for (String name : List.of("MeshData2","MeshData")) if (node.properties.get(name) instanceof String s && !s.isEmpty()) { mesh = RbxCsg.parse(s.getBytes(StandardCharsets.ISO_8859_1)); break; }
                if (mesh == null) throw ex;
                assetBytes+=bytes(mesh);
                value.complete(mesh);
            }
        } catch (Exception ex) { value.completeExceptionally(ex); }
        return value;
    }
    private static long bytes(RbxCsg.Geometry geometry){return geometry==null?0:geometry.mesh().vertices().length*64L+geometry.mesh().faces().length*40L+(geometry.colors()==null?0:geometry.colors().length*40L)+geometry.hulls().size()*48L;}
    public float[] bounds() {
        RbxCsg.Geometry g = geometry;
        if (g == null) return new float[]{0,0,0,1,1,1};
        Box known = box;
        if (known == null || known.of != g) box = known = new Box(g,bounds(g));
        return known.bounds.clone();
    }
    private record Box(RbxCsg.Geometry of,float[] bounds) {}
    private Box box;
    private static float[] bounds(RbxCsg.Geometry g) {
        float[] b = {Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY};
        for (float[] v : g.mesh().vertices()) for (int j = 0; j < 3; j++) { b[j] = Math.min(b[j],v[j]); b[j+3] = Math.max(b[j+3],v[j]); }
        return b;
    }
    @Override protected void copyPropertiesTo(Instance copy) { super.copyPropertiesTo(copy); CsgPart p = (CsgPart) copy; p.geometry = geometry; p.collision = collision; p.geometrySource = geometrySource; p.geometryRevision = geometryRevision; }
    @Override protected void onDestroyed() { env.visuals.parts.remove(this); super.onDestroyed(); }
}
