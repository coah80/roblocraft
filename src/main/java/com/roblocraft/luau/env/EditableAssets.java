package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxContent;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxRect;
import com.roblocraft.luau.env.types.RbxUDim2;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.env.types.RbxVector3;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.Userdata;
import com.roblocraft.luau.mc.FxAssets;
import com.roblocraft.roblox.AvatarCache;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.roblox.AvatarPipeline;
import com.roblocraft.roblox.RbxMesh;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

public final class EditableAssets {
    public static final int MAX_DIM = 1024;
    public static final int DEFAULT_DIM = 512;
    public static final int MAX_VERTS = 60000;
    public static final int MAX_FACES = 20000;
    public static final int MAX_TRIANGLES = 20000;
    public static final int MAX_POINTS = 128;
    public static final int MAX_INFLIGHT = 32;
    public static final int CHUNK_RAW = 90_000;
    public static final long CLIENT_CAP = 64L * 1024 * 1024;
    public static final long SERVER_CAP = 256L * 1024 * 1024;
    public static final String MESH_ATTR = "RBX_EDITABLE_MESH";
    public static Consumer<Object> onRelease;
    static final IdentityHashMap<RbxEnv, Book> BOOKS = new IdentityHashMap<>();
    static final Map<String, String> SAFETY = loadSafety();
    static final Map<Instance, View> VIEWS = new WeakHashMap<>();

    private EditableAssets() {}

    public static final class Img {
        public final int w;
        public final int h;
        public byte[] pixels;
        public int rev = 1;
        public boolean dead;
        public long accounted;
        final RbxEnv env;

        Img(RbxEnv env, int w, int h) {
            this.env = env;
            this.w = w;
            this.h = h;
            this.pixels = new byte[w * h * 4];
            this.accounted = (long) w * h * 4 + 64;
        }
    }

    public static final class Stroke {
        public final float[] xy;
        public final double thickness;
        public final double transparency;
        public final float r, g, b;
        public final boolean visible;

        Stroke(float[] xy, double thickness, double transparency, float r, float g, float b, boolean visible) {
            this.xy = xy;
            this.thickness = thickness;
            this.transparency = transparency;
            this.r = r;
            this.g = g;
            this.b = b;
            this.visible = visible;
        }
    }

    static final class Book {
        LuaTable imageMeta;
        LuaTable meshMeta;
        LuaTable pointMeta;
        final ArrayList<WeakReference<Object>> tracked = new ArrayList<>();
        final java.util.WeakHashMap<Instance, Link> links = new java.util.WeakHashMap<>();
        final java.util.WeakHashMap<Instance, PathState> paths = new java.util.WeakHashMap<>();
        final ReferenceQueue<Instance> gone = new ReferenceQueue<>();
        final ArrayList<Hold> holds = new ArrayList<>();
        final Object pipeLock = new Object();
        AvatarPipeline pipeline;
        int inflight;
        int epoch;
        long bytes;
    }

    static final class Hold extends WeakReference<Instance> {
        final Mesh mesh;
        boolean live = true;

        Hold(Instance part, Mesh mesh, ReferenceQueue<Instance> queue) {
            super(part, queue);
            this.mesh = mesh;
        }
    }

    static final class Link {
        final Mesh mesh;
        final Hold hold;
        int published = -1;
        int chunks;

        Link(Mesh mesh, Hold hold) { this.mesh = mesh; this.hold = hold; }
    }

    static final class View {
        String header;
        float[] data;
    }

    static final class Slot {
        float x, y, z, w;
        boolean dead;
    }

    static final class Face {
        int[] v = new int[0];
        int[] n = new int[0];
        int[] u = new int[0];
        int[] c = new int[0];
        boolean dead;
    }

    static final class Mesh {
        final RbxEnv env;
        final ArrayList<Slot> verts = new ArrayList<>();
        final ArrayList<Slot> normals = new ArrayList<>();
        final ArrayList<Slot> uvs = new ArrayList<>();
        final ArrayList<Slot> colors = new ArrayList<>();
        final ArrayList<Face> faces = new ArrayList<>();
        boolean fixed;
        boolean dead;
        boolean freed;
        boolean owned;
        int holders;
        int rev = 1;
        long accounted = 256;
        long streamBytes;
        long packedBytes;
        float[] cached;
        int cachedRev = -1;

        Mesh(RbxEnv env, boolean fixed) {
            this.env = env;
            this.fixed = fixed;
        }
    }

    static final class Control {
        RbxUDim2 position = RbxUDim2.ZERO;
        RbxUDim2 left = RbxUDim2.ZERO;
        RbxUDim2 right = RbxUDim2.ZERO;
        Userdata lua;
        boolean live;
        Runnable changed;
    }

    static final class PathState {
        final ArrayList<Control> points = new ArrayList<>();
        int rev = 1;
        float[] cache;
        int cacheKey;
    }

    public static void install(RbxEnv env) {
        Book book = new Book();
        BOOKS.put(env, book);
        book.imageMeta = meta(env, "EditableImage", EditableAssets::imageIndex, EditableAssets::readOnly, EditableAssets::imageNamecall);
        book.meshMeta = meta(env, "EditableMesh", EditableAssets::meshIndex, EditableAssets::readOnly, EditableAssets::meshNamecall);
        book.pointMeta = meta(env, "Path2DControlPoint", EditableAssets::pointIndex, EditableAssets::pointNewIndex, null);
        ClassDesc assets = env.cls("AssetService");
        if (assets != null) {
            assets.method("CreateEditableImage", (e, s, a) -> openImage(e, a.L, false));
            assets.yielding("CreateEditableImageAsync", (e, s, a) -> openImage(e, a.L, true));
            assets.method("CreateEditableMesh", (e, s, a) -> openMesh(e, a.L, false));
            assets.yielding("CreateEditableMeshAsync", (e, s, a) -> openMesh(e, a.L, true));
            assets.yielding("CreateMeshPartAsync", (e, s, a) -> meshPart(e, a.L));
        }
        ClassDesc meshPart = env.cls("MeshPart");
        if (meshPart != null) meshPart.method("ApplyMesh", EditableAssets::applyMesh);
        ClassDesc path = env.cls("Path2D");
        if (path != null) {
            path.method("GetControlPoints", EditableAssets::getPoints);
            path.method("GetControlPoint", EditableAssets::getPoint);
            path.method("InsertControlPoint", EditableAssets::insertPoint);
            path.method("RemoveControlPoint", EditableAssets::removePoint);
            path.method("UpdateControlPoint", EditableAssets::updatePoint);
            path.method("SetControlPoints", EditableAssets::setPoints);
            path.method("GetPositionOnCurve", (e, s, a) -> curveAt(s, a, false, false));
            path.method("GetPositionOnCurveArcLength", (e, s, a) -> curveAt(s, a, false, true));
            path.method("GetTangentOnCurve", (e, s, a) -> curveAt(s, a, true, false));
            path.method("GetTangentOnCurveArcLength", (e, s, a) -> curveAt(s, a, true, true));
            path.method("GetLength", (e, s, a) -> { a.L.lua_pushnumber(length(s)); return 1; });
            path.method("GetBoundingRect", EditableAssets::bounds);
            path.method("GetSegmentCount", (e, s, a) -> { a.L.lua_pushnumber(segments(path(s), boolProp(s, "Closed"))); return 1; });
            path.method("GetMaxControlPoints", (e, s, a) -> { a.L.lua_pushnumber(MAX_POINTS); return 1; });
            if (path.member("Transparency") == null) {
                path.property("Transparency", "float", (e, s) -> {
                    Object v = s.gen.get("Transparency");
                    return v == null ? 0.0 : v;
                }, (e, s, v) -> s.gen.put("Transparency", v), Conv.FLOAT);
            }
        }
        LuaState L = env.L;
        L.lua_createtable(0, 1);
        L.lua_pushcfunction(l -> newControl(env, l), "new");
        L.lua_setfield(-2, "new");
        L.lua_setglobal("Path2DControlPoint");
        env.addFrameHook(() -> sync(env));
    }

    public static boolean loadsPending(RbxEnv env) {
        Book book = BOOKS.get(env);
        return book != null && book.inflight > 0;
    }

    public static void close(RbxEnv env) {
        synchronized (VIEWS) { VIEWS.keySet().removeIf(i -> i.env == env); }
        Book book = BOOKS.remove(env);
        if (book == null) return;
        book.epoch++;
        book.inflight = 0;
        book.pipeline = null;
        for (WeakReference<Object> ref : book.tracked) {
            Object o = ref.get();
            if (o instanceof Img img) dropImage(img);
            else if (o instanceof Mesh mesh) {
                mesh.holders = 0;
                mesh.freed = true;
                dropMesh(mesh);
            }
        }
        for (Link link : book.links.values()) if (link.hold != null) link.hold.live = false;
        book.links.clear();
        book.holds.clear();
        book.paths.clear();
        book.tracked.clear();
        book.imageMeta = null;
        book.meshMeta = null;
        book.pointMeta = null;
        LuaState L = env.L;
        if (L != null) {
            L.lua_pushnil();
            L.lua_setfield(Lua.LUA_REGISTRYINDEX, "roblocraft.EditableImage");
            L.lua_pushnil();
            L.lua_setfield(Lua.LUA_REGISTRYINDEX, "roblocraft.EditableMesh");
            L.lua_pushnil();
            L.lua_setfield(Lua.LUA_REGISTRYINDEX, "roblocraft.Path2DControlPoint");
        }
    }

    public static long bytes(RbxEnv env) {
        Book book = BOOKS.get(env);
        return book == null ? 0 : used(book);
    }

    public static Img imageOf(Object value) {
        Object o = value instanceof RbxContent c ? c.object : value;
        if (o instanceof Userdata u) o = u.data;
        return o instanceof Img img && !img.dead ? img : null;
    }

    public static float[] meshStream(Instance part) {
        if (part == null) return null;
        Book book = BOOKS.get(part.env);
        if (book != null) {
            sweep(book);
            Link link = book.links.get(part);
            if (link != null && link.mesh != null && !link.mesh.dead) return stream(link.mesh);
        }
        return meshFromPart(part);
    }

    public static boolean finiteStream(float[] verts) {
        if (verts == null || verts.length % 12 != 0) return false;
        for (float v : verts) if (!Float.isFinite(v)) return false;
        return true;
    }

    public static float[] meshBounds(Instance part) {
        float[] stream = meshStream(part);
        return stream == null ? null : boundsOf(stream);
    }

    public static float[] meshFromAttribute(String packed) {
        if (packed == null || !packed.startsWith("v2,")) return null;
        try {
            byte[] raw = Base64.getDecoder().decode(packed.substring(3));
            if (raw.length % 4 != 0) return null;
            float[] out = new float[raw.length / 4];
            ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < out.length; i++) out[i] = buf.getFloat();
            return out.length % 12 == 0 ? out : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static Stroke stroke(Instance path) {
        if (path == null || !path.isA("Path2D")) return null;
        boolean visible = true;
        Object vis = prop(path, "Visible");
        if (vis instanceof Boolean b) visible = b;
        Object color = prop(path, "Color3");
        float r = 1, g = 1, b = 1;
        if (color instanceof RbxColor3 c) { r = c.r; g = c.g; b = c.b; }
        double thickness = num(prop(path, "Thickness"), 1);
        double transparency = num(prop(path, "Transparency"), 0);
        return new Stroke(localCurve(path), thickness, transparency, r, g, b, visible);
    }

    static LuaTable meta(RbxEnv env, String type, LuaCFunction index, LuaCFunction newindex, LuaCFunction namecall) {
        LuaState L = env.L;
        L.lua_newtable();
        L.lua_pushcfunction(index, "__index");
        L.lua_setfield(-2, "__index");
        L.lua_pushcfunction(newindex, "__newindex");
        L.lua_setfield(-2, "__newindex");
        if (namecall != null) {
            L.lua_pushcfunction(namecall, "__namecall");
            L.lua_setfield(-2, "__namecall");
        }
        L.lua_pushcfunction(l -> { l.lua_pushstring(type); return 1; }, "__tostring");
        L.lua_setfield(-2, "__tostring");
        L.lua_pushstring(type.equals("EditableImage") || type.equals("EditableMesh") ? "Object" : type);
        L.lua_setfield(-2, "__type");
        L.lua_pushstring("The metatable is locked");
        L.lua_setfield(-2, "__metatable");
        L.lua_pushvalue(-1);
        L.lua_setfield(Lua.LUA_REGISTRYINDEX, "roblocraft." + type);
        L.lua_setreadonly(-1, true);
        LuaTable table = (LuaTable) L.luaA_toobject(-1);
        L.lua_pop(1);
        return table;
    }

    static int readOnly(LuaState L) {
        L.luaL_error("%s is read-only", L.lua_tostring(2));
        return 0;
    }

    static long used(Book book) {
        long n = 0;
        Iterator<WeakReference<Object>> it = book.tracked.iterator();
        while (it.hasNext()) {
            Object o = it.next().get();
            if (o instanceof Img img && !img.dead) n += img.accounted;
            else if (o instanceof Mesh mesh && !mesh.dead) n += mesh.accounted;
            else it.remove();
        }
        book.bytes = n;
        return n;
    }

    static long cap(RbxEnv env) {
        return env.client ? CLIENT_CAP : SERVER_CAP;
    }

    static boolean room(RbxEnv env, long need) {
        Book book = BOOKS.get(env);
        return book != null && used(book) + need <= cap(env);
    }

    static void track(RbxEnv env, Object o) {
        Book book = BOOKS.get(env);
        if (book != null) book.tracked.add(new WeakReference<>(o));
    }

    static int openImage(RbxEnv env, LuaState L, boolean async) {
        if (BOOKS.get(env) == null) { L.luaL_error("Editable assets are closed"); return 0; }
        if (!async) {
            int w = DEFAULT_DIM, h = DEFAULT_DIM;
            if (!L.lua_isnoneornil(2)) {
                if (!L.lua_istable(2)) { L.luaL_error("Expected dictionary"); return 0; }
                L.lua_getfield(2, "Size");
                if (!L.lua_isnil(-1)) {
                    RbxVector2 size = RbxVector2.check(L, -1);
                    if (!integral(size.x) || !integral(size.y) || size.x < 1 || size.y < 1 || size.x > MAX_DIM || size.y > MAX_DIM) {
                        L.lua_pop(1);
                        L.luaL_error("Size must be a positive integer Vector2 at most %d", MAX_DIM);
                        return 0;
                    }
                    w = (int) size.x;
                    h = (int) size.y;
                }
                L.lua_pop(1);
            }
            return blank(env, L, w, h);
        }
        RbxContent content = RbxContent.to(L, 2);
        if (content == null) { L.luaL_error("Expected Content"); return 0; }
        if (!L.lua_isnoneornil(3)) {
            if (!L.lua_istable(3)) { L.luaL_error("Expected dictionary"); return 0; }
            L.lua_getfield(3, "Size");
            boolean sized = !L.lua_isnil(-1);
            L.lua_pop(1);
            if (sized) { L.luaL_error("Size is not supported by CreateEditableImageAsync"); return 0; }
        }
        if (content.object != null) {
            Img src = imageOf(content.object);
            if (src == null) { L.luaL_error("Invalid Content.Object. Expected EditableImage, got %s", typeName(content.object)); return 0; }
            if (src.pixels == null) { L.luaL_error("EditableImage is destroyed"); return 0; }
            byte[] pixels = Arrays.copyOf(src.pixels, src.pixels.length);
            int w = src.w, h = src.h;
            long need = src.accounted;
            return defer(env, L, () -> {
                if (!room(env, need)) return new Object[] {null};
                Img img = new Img(env, w, h);
                System.arraycopy(pixels, 0, img.pixels, 0, pixels.length);
                pushImage(env, L, img);
                Object ud = L.luaA_toobject(-1);
                L.lua_pop(1);
                return new Object[] {ud};
            });
        }
        long id = AvatarPipeline.id(content.uri);
        return submit(env, L, "Failed to load image data", () -> decodeImage(env, id), payload -> {
            long need = (long) payload.w * payload.h * 4 + 64;
            if (payload.pixels == null || !room(env, need)) return new Object[] {null};
            Img img = new Img(env, payload.w, payload.h);
            System.arraycopy(payload.pixels, 0, img.pixels, 0, Math.min(payload.pixels.length, img.pixels.length));
            pushImage(env, L, img);
            Object ud = L.luaA_toobject(-1);
            L.lua_pop(1);
            return new Object[] {ud};
        });
    }

    static int blank(RbxEnv env, LuaState L, int w, int h) {
        long need = (long) w * h * 4 + 64;
        if (!room(env, need)) { L.lua_pushnil(); return 1; }
        return pushImage(env, L, new Img(env, w, h));
    }

    static int pushImage(RbxEnv env, LuaState L, Img img) {
        Userdata u = L.lua_newuserdatadtor(img, (state, data) -> { if (data instanceof Img i) dropImage(i); });
        Book book = BOOKS.get(env);
        u.metatable = book.imageMeta;
        track(env, img);
        return 1;
    }

    static void dropImage(Img img) {
        if (img.dead) return;
        img.dead = true;
        img.pixels = null;
        img.accounted = 0;
        Consumer<Object> cb = onRelease;
        if (cb != null) try { cb.accept(img); } catch (RuntimeException ignored) {}
    }

    static int imageIndex(LuaState L) {
        Img img = selfImage(L);
        if (img == null) return 0;
        String key = L.lua_tostring(2);
        if ("Size".equals(key)) { guardRead(L, "EditableImage", "Size"); new RbxVector2(img.w, img.h).push(L); return 1; }
        if (!imageMethod(key) && safety("EditableImage", key, 'F') == null) {
            if (unsupported(key)) { L.luaL_error("%s is not supported", key); return 0; }
            L.lua_pushnil();
            return 1;
        }
        L.lua_pushcfunction(l -> imageCall(l, key), key);
        return 1;
    }

    static int imageNamecall(LuaState L) {
        return imageCall(L, L.lua_namecallatom());
    }

    static boolean imageMethod(String key) {
        return switch (key) {
            case "Destroy", "DrawCircle", "DrawImage", "DrawImageTransformed", "DrawLine", "DrawRectangle", "DrawTriangle", "ReadPixelsBuffer", "WritePixelsBuffer" -> true;
            default -> false;
        };
    }

    static int imageCall(LuaState L, String key) {
        guardCall(L, "EditableImage", key);
        Img img = selfImage(L);
        if (img == null) return 0;
        if (unsupported(key)) { L.luaL_error("%s is not supported", key); return 0; }
        switch (key) {
            case "Destroy" -> { dropImage(img); return 0; }
            case "DrawRectangle" -> drawRect(img, L);
            case "DrawCircle" -> drawCircle(img, L);
            case "DrawLine" -> drawLine(img, L);
            case "DrawTriangle" -> drawTri(img, L);
            case "DrawImage" -> drawImage(img, L, false);
            case "DrawImageTransformed" -> drawImage(img, L, true);
            case "ReadPixelsBuffer" -> { return readPixels(img, L); }
            case "WritePixelsBuffer" -> writePixels(img, L);
            default -> L.luaL_errorPlain("%s is not a valid member of EditableImage", key);
        }
        img.rev++;
        return 0;
    }

    static void drawRect(Img img, LuaState L) {
        RbxVector2 pos = finite2(L, 2);
        RbxVector2 size = finite2(L, 3);
        if (size.x <= 0 || size.y <= 0) L.luaL_error("Size must be positive");
        RbxColor3 color = RbxColor3.check(L, 4);
        double transparency = unit(L, 5, "Transparency");
        int mode = combine(L, 6, 5);
        int sr = chan(color.r), sg = chan(color.g), sb = chan(color.b), sa = chan(1 - transparency);
        int x0 = (int) Math.floor(pos.x), y0 = (int) Math.floor(pos.y);
        int x1 = (int) Math.ceil(pos.x + size.x), y1 = (int) Math.ceil(pos.y + size.y);
        for (int y = Math.max(0, y0); y < Math.min(img.h, y1); y++) for (int x = Math.max(0, x0); x < Math.min(img.w, x1); x++)
            blend(img.pixels, (y * img.w + x) * 4, sr, sg, sb, sa, mode);
    }

    static void drawCircle(Img img, LuaState L) {
        RbxVector2 c = finite2(L, 2);
        double radius = L.luaL_checknumber(3);
        if (!Double.isFinite(radius) || radius < 0) L.luaL_error("Radius must be a non-negative finite number");
        RbxColor3 color = RbxColor3.check(L, 4);
        double transparency = unit(L, 5, "Transparency");
        int mode = combine(L, 6, 5);
        boolean aa = aliasing(L, 7);
        int sr = chan(color.r), sg = chan(color.g), sb = chan(color.b), sa = chan(1 - transparency);
        int x0 = (int) Math.floor(c.x - radius - 1), y0 = (int) Math.floor(c.y - radius - 1);
        int x1 = (int) Math.ceil(c.x + radius + 1), y1 = (int) Math.ceil(c.y + radius + 1);
        for (int y = Math.max(0, y0); y < Math.min(img.h, y1); y++) for (int x = Math.max(0, x0); x < Math.min(img.w, x1); x++) {
            double d = Math.hypot(x + 0.5 - c.x, y + 0.5 - c.y);
            double cov = aa ? Math.clamp(radius + 0.5 - d, 0, 1) : (d <= radius ? 1 : 0);
            if (cov <= 0) continue;
            blend(img.pixels, (y * img.w + x) * 4, sr, sg, sb, (int) Math.round(sa * cov), mode);
        }
    }

    static void drawLine(Img img, LuaState L) {
        RbxVector2 a = finite2(L, 2), b = finite2(L, 3);
        RbxColor3 color = RbxColor3.check(L, 4);
        double transparency = unit(L, 5, "Transparency");
        int mode = combine(L, 6, 5);
        boolean aa = aliasing(L, 7);
        int sr = chan(color.r), sg = chan(color.g), sb = chan(color.b), sa = chan(1 - transparency);
        int x0 = (int) Math.floor(Math.min(a.x, b.x) - 1), y0 = (int) Math.floor(Math.min(a.y, b.y) - 1);
        int x1 = (int) Math.ceil(Math.max(a.x, b.x) + 1), y1 = (int) Math.ceil(Math.max(a.y, b.y) + 1);
        for (int y = Math.max(0, y0); y < Math.min(img.h, y1); y++) for (int x = Math.max(0, x0); x < Math.min(img.w, x1); x++) {
            double d = dist(x + 0.5, y + 0.5, a.x, a.y, b.x, b.y);
            double cov = aa ? Math.clamp(1 - d, 0, 1) : (d <= 0.5 ? 1 : 0);
            if (cov <= 0) continue;
            blend(img.pixels, (y * img.w + x) * 4, sr, sg, sb, (int) Math.round(sa * cov), mode);
        }
    }

    static void drawTri(Img img, LuaState L) {
        RbxVector2 a = finite2(L, 2), b = finite2(L, 3), c = finite2(L, 4);
        RbxColor3 color = RbxColor3.check(L, 5);
        double transparency = unit(L, 6, "Transparency");
        int sr = chan(color.r), sg = chan(color.g), sb = chan(color.b), sa = chan(1 - transparency);
        int x0 = (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x)));
        int y0 = (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y)));
        int x1 = (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x)));
        int y1 = (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y)));
        for (int y = Math.max(0, y0); y < Math.min(img.h, y1); y++) for (int x = Math.max(0, x0); x < Math.min(img.w, x1); x++) {
            if (!inside(x + 0.5, y + 0.5, a, b, c)) continue;
            blend(img.pixels, (y * img.w + x) * 4, sr, sg, sb, sa, 5);
        }
    }

    static void drawImage(Img img, LuaState L, boolean transformed) {
        RbxVector2 pos = finite2(L, 2);
        Img src;
        int mode;
        RbxVector2 scale = RbxVector2.ONE;
        double rotation = 0;
        RbxVector2 pivot = null;
        boolean pixelated = false;
        if (!transformed) {
            src = imageArg(L, 3);
            mode = combine(L, 4, 5);
        } else {
            scale = finite2(L, 3);
            rotation = L.luaL_checknumber(4);
            if (!Double.isFinite(rotation)) L.luaL_error("Rotation is not finite");
            src = imageArg(L, 5);
            mode = 5;
            if (!L.lua_isnoneornil(6)) {
                if (!L.lua_istable(6)) L.luaL_error("Expected dictionary");
                L.lua_getfield(6, "CombineType");
                if (!L.lua_isnil(-1)) mode = combine(L, -1, 5);
                L.lua_pop(1);
                L.lua_getfield(6, "SamplingMode");
                if (!L.lua_isnil(-1)) pixelated = pixelated(L, -1);
                L.lua_pop(1);
                L.lua_getfield(6, "PivotPoint");
                if (!L.lua_isnil(-1)) pivot = finite2(L, -1);
                L.lua_pop(1);
            }
        }
        if (src == null) return;
        if (pivot == null) pivot = new RbxVector2(src.w * 0.5f, src.h * 0.5f);
        byte[] pixels = src == img ? src.pixels.clone() : src.pixels;
        if (!transformed || (scale.x == 1 && scale.y == 1 && rotation == 0)) {
            for (int y = 0; y < src.h; y++) for (int x = 0; x < src.w; x++) {
                int dx = (int) Math.floor(pos.x) + x, dy = (int) Math.floor(pos.y) + y;
                if (dx < 0 || dy < 0 || dx >= img.w || dy >= img.h) continue;
                int s = (y * src.w + x) * 4;
                blend(img.pixels, (dy * img.w + dx) * 4, pixels[s] & 255, pixels[s + 1] & 255, pixels[s + 2] & 255, pixels[s + 3] & 255, mode);
            }
            return;
        }
        if (scale.x == 0 || scale.y == 0) return;
        double rad = Math.toRadians(rotation), cos = Math.cos(rad), sin = Math.sin(rad);
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            double sx = (i & 1) == 0 ? 0 : src.w, sy = (i & 2) == 0 ? 0 : src.h;
            double lx = (sx - pivot.x) * scale.x, ly = (sy - pivot.y) * scale.y;
            double rx = pos.x + lx * cos - ly * sin, ry = pos.y + lx * sin + ly * cos;
            minX = Math.min(minX, rx); minY = Math.min(minY, ry); maxX = Math.max(maxX, rx); maxY = Math.max(maxY, ry);
        }
        int x0 = Math.max(0, (int) Math.floor(minX)), y0 = Math.max(0, (int) Math.floor(minY));
        int x1 = Math.min(img.w, (int) Math.ceil(maxX)), y1 = Math.min(img.h, (int) Math.ceil(maxY));
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            double dx = x + 0.5 - pos.x, dy = y + 0.5 - pos.y;
            double lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
            double sx = lx / scale.x + pivot.x, sy = ly / scale.y + pivot.y;
            int[] sample = sample(pixels, src.w, src.h, sx, sy, pixelated);
            if (sample == null) continue;
            blend(img.pixels, (y * img.w + x) * 4, sample[0], sample[1], sample[2], sample[3], mode);
        }
    }

    static int[] sample(byte[] px, int w, int h, double x, double y, boolean pixelated) {
        if (pixelated) {
            int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
            if (ix < 0 || iy < 0 || ix >= w || iy >= h) return null;
            int i = (iy * w + ix) * 4;
            return new int[] {px[i] & 255, px[i + 1] & 255, px[i + 2] & 255, px[i + 3] & 255};
        }
        if (x < 0 || y < 0 || x >= w || y >= h) return null;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        int x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        double tx = x - x0, ty = y - y0;
        int[] out = new int[4];
        for (int c = 0; c < 4; c++) {
            double p00 = px[(y0 * w + x0) * 4 + c] & 255, p10 = px[(y0 * w + x1) * 4 + c] & 255;
            double p01 = px[(y1 * w + x0) * 4 + c] & 255, p11 = px[(y1 * w + x1) * 4 + c] & 255;
            out[c] = (int) Math.round((p00 * (1 - tx) + p10 * tx) * (1 - ty) + (p01 * (1 - tx) + p11 * tx) * ty);
        }
        return out;
    }

    static int readPixels(Img img, LuaState L) {
        int x = pixel(L, finite2(L, 2).x, "Position");
        int y = pixel(L, finite2(L, 2).y, "Position");
        int w = pixel(L, finite2(L, 3).x, "Size");
        int h = pixel(L, finite2(L, 3).y, "Size");
        if (w <= 0 || h <= 0) L.luaL_error("Size must be positive");
        if (x < 0 || y < 0 || x + w > img.w || y + h > img.h) L.luaL_error("Pixel region is outside the EditableImage");
        byte[] buf = L.lua_newbuffer(w * h * 4);
        for (int row = 0; row < h; row++) System.arraycopy(img.pixels, ((y + row) * img.w + x) * 4, buf, row * w * 4, w * 4);
        return 1;
    }

    static void writePixels(Img img, LuaState L) {
        int x = pixel(L, finite2(L, 2).x, "Position");
        int y = pixel(L, finite2(L, 2).y, "Position");
        int w = pixel(L, finite2(L, 3).x, "Size");
        int h = pixel(L, finite2(L, 3).y, "Size");
        if (w <= 0 || h <= 0) L.luaL_error("Size must be positive");
        if (x < 0 || y < 0 || x + w > img.w || y + h > img.h) L.luaL_error("Pixel region is outside the EditableImage");
        byte[] buf = L.lua_tobuffer(4);
        if (buf == null) L.luaL_typeerror(4, "buffer");
        if (buf.length != w * h * 4) L.luaL_error("Buffer size mismatch");
        for (int row = 0; row < h; row++) System.arraycopy(buf, row * w * 4, img.pixels, ((y + row) * img.w + x) * 4, w * 4);
    }

    static void blend(byte[] px, int i, int sr, int sg, int sb, int sa, int mode) {
        int dr = px[i] & 255, dg = px[i + 1] & 255, db = px[i + 2] & 255, da = px[i + 3] & 255;
        int r, g, b, a;
        if (mode == 2) { r = sr; g = sg; b = sb; a = sa; }
        else if (mode == 3) {
            r = Math.min(255, dr + sr * sa / 255); g = Math.min(255, dg + sg * sa / 255); b = Math.min(255, db + sb * sa / 255); a = Math.min(255, da + sa);
        } else if (mode == 4) {
            r = dr * sr / 255; g = dg * sg / 255; b = db * sb / 255; a = da * sa / 255;
        } else if (mode == 7) {
            r = Math.max(0, dr - sr * sa / 255); g = Math.max(0, dg - sg * sa / 255); b = Math.max(0, db - sb * sa / 255); a = Math.max(0, da - sa);
        } else if (mode == 6) {
            float sx = sr / 255f * 2 - 1, sy = sg / 255f * 2 - 1, sz = sb / 255f * 2 - 1;
            float dx = dr / 255f * 2 - 1, dy = dg / 255f * 2 - 1, dz = db / 255f * 2 - 1;
            float nx = dx + sx, ny = dy + sy, nz = dz + sz;
            float m = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (m < 1e-5f) m = 1;
            r = chan(nx / m * 0.5f + 0.5f); g = chan(ny / m * 0.5f + 0.5f); b = chan(nz / m * 0.5f + 0.5f);
            float outA = sa / 255f + da / 255f * (1 - sa / 255f);
            a = chan(outA);
        } else {
            float sA = sa / 255f, dA = da / 255f, outA = sA + dA * (1 - sA);
            a = chan(outA);
            if (outA <= 0) { r = g = b = 0; }
            else {
                r = chan((sr / 255f * sA + dr / 255f * dA * (1 - sA)) / outA);
                g = chan((sg / 255f * sA + dg / 255f * dA * (1 - sA)) / outA);
                b = chan((sb / 255f * sA + db / 255f * dA * (1 - sA)) / outA);
            }
        }
        px[i] = (byte) r; px[i + 1] = (byte) g; px[i + 2] = (byte) b; px[i + 3] = (byte) a;
    }

    static int openMesh(RbxEnv env, LuaState L, boolean async) {
        if (BOOKS.get(env) == null) { L.luaL_error("Editable assets are closed"); return 0; }
        if (!async) {
            if (!room(env, 256)) { L.lua_pushnil(); return 1; }
            return pushMesh(env, L, new Mesh(env, false));
        }
        RbxContent content = RbxContent.to(L, 2);
        if (content == null) { L.luaL_error("Expected Content"); return 0; }
        boolean fixed = true;
        if (!L.lua_isnoneornil(3)) {
            if (!L.lua_istable(3)) { L.luaL_error("Expected dictionary"); return 0; }
            L.lua_getfield(3, "FixedSize");
            if (!L.lua_isnil(-1)) fixed = L.lua_toboolean(-1);
            L.lua_pop(1);
        }
        if (content.object != null) {
            Mesh src = meshOf(content.object);
            if (src == null) { L.luaL_error("Invalid Content.Object. Expected EditableMesh, got %s", typeName(content.object)); return 0; }
            Mesh copy = copyMesh(env, src, fixed);
            return defer(env, L, () -> {
                if (!room(env, copy.accounted)) return new Object[] {null};
                pushMesh(env, L, copy);
                Object ud = L.luaA_toobject(-1);
                L.lua_pop(1);
                return new Object[] {ud};
            });
        }
        long id = AvatarPipeline.id(content.uri);
        boolean fixedSize = fixed;
        return submit(env, L, "Failed to load mesh asset.", () -> decodeMesh(env, id, fixedSize), payload -> {
            if (payload.mesh == null || !room(env, payload.mesh.accounted)) {
                if (payload.mesh != null) dropMesh(payload.mesh);
                return new Object[] {null};
            }
            pushMesh(env, L, payload.mesh);
            Object ud = L.luaA_toobject(-1);
            L.lua_pop(1);
            return new Object[] {ud};
        });
    }

    static Mesh copyMesh(RbxEnv env, Mesh src, boolean fixed) {
        Mesh mesh = new Mesh(env, fixed);
        for (Slot s : src.verts) mesh.verts.add(copySlot(s));
        for (Slot s : src.normals) mesh.normals.add(copySlot(s));
        for (Slot s : src.uvs) mesh.uvs.add(copySlot(s));
        for (Slot s : src.colors) mesh.colors.add(copySlot(s));
        for (Face f : src.faces) {
            Face c = new Face();
            c.v = f.v.clone(); c.n = f.n.clone(); c.u = f.u.clone(); c.c = f.c.clone(); c.dead = f.dead;
            mesh.faces.add(c);
        }
        mesh.accounted = Math.max(256, src.accounted - src.streamBytes - src.packedBytes);
        return mesh;
    }

    static Slot copySlot(Slot s) {
        Slot c = new Slot();
        c.x = s.x; c.y = s.y; c.z = s.z; c.w = s.w; c.dead = s.dead;
        return c;
    }

    static Mesh meshFromParsed(RbxEnv env, RbxMesh parsed, boolean fixed) {
        int triangles = 0;
        for (int[] f : parsed.faces()) if (f.length >= 3) triangles += f.length - 2;
        if (parsed.vertices().length > MAX_VERTS || triangles > MAX_TRIANGLES) return null;
        Mesh mesh = new Mesh(env, fixed);
        for (float[] v : parsed.vertices()) {
            Slot p = new Slot(); p.x = v[0]; p.y = v[1]; p.z = v[2]; mesh.verts.add(p);
            Slot n = new Slot(); n.x = v[3]; n.y = v[4]; n.z = v[5]; mesh.normals.add(n);
            Slot u = new Slot(); u.x = v[6]; u.y = v[7]; mesh.uvs.add(u);
        }
        for (int[] f : parsed.faces()) {
            if (f.length < 3) continue;
            Face face = new Face();
            face.v = new int[f.length]; face.n = new int[f.length]; face.u = new int[f.length]; face.c = new int[f.length];
            for (int i = 0; i < f.length; i++) {
                int id = f[i] + 1;
                face.v[i] = id; face.n[i] = id; face.u[i] = id;
            }
            mesh.faces.add(face);
        }
        mesh.accounted = 256L + mesh.verts.size() * 32L + mesh.normals.size() * 32L + mesh.uvs.size() * 24L + mesh.faces.size() * 64L;
        return mesh;
    }

    static int pushMesh(RbxEnv env, LuaState L, Mesh mesh) {
        mesh.owned = true;
        Userdata u = L.lua_newuserdatadtor(mesh, (state, data) -> {
            if (data instanceof Mesh m) {
                m.freed = true;
                if (m.holders <= 0) dropMesh(m);
            }
        });
        u.metatable = BOOKS.get(env).meshMeta;
        track(env, mesh);
        return 1;
    }

    static void dropMesh(Mesh mesh) {
        if (mesh.dead) return;
        mesh.dead = true;
        mesh.verts.clear(); mesh.normals.clear(); mesh.uvs.clear(); mesh.colors.clear(); mesh.faces.clear();
        mesh.cached = null;
        mesh.streamBytes = 0;
        mesh.packedBytes = 0;
        mesh.accounted = 0;
    }

    static int meshIndex(LuaState L) {
        Mesh mesh = selfMesh(L);
        if (mesh == null) return 0;
        String key = L.lua_tostring(2);
        if ("FixedSize".equals(key)) { guardRead(L, "EditableMesh", "FixedSize"); L.lua_pushboolean(mesh.fixed); return 1; }
        if (!meshMethod(key) && safety("EditableMesh", key, 'F') == null) {
            if (unsupported(key)) { L.luaL_error("%s is not supported", key); return 0; }
            L.lua_pushnil();
            return 1;
        }
        L.lua_pushcfunction(l -> meshCall(l, key), key);
        return 1;
    }

    static int meshNamecall(LuaState L) {
        return meshCall(L, L.lua_namecallatom());
    }

    static boolean meshMethod(String key) {
        return switch (key) {
            case "Destroy", "AddVertex", "SetPosition", "GetPosition", "AddNormal", "SetNormal", "GetNormal", "AddUV", "SetUV", "GetUV",
                "AddColor", "SetColor", "GetColor", "GetColorAlpha", "AddTriangle", "AddFace", "RemoveFace", "SetFaceVertices", "SetFaceNormals",
                "SetFaceUVs", "SetFaceColors", "GetFaceVertices", "GetFaceNormals", "GetFaceUVs", "GetFaceColors", "GetFaces", "GetVertices",
                "GetNormals", "GetUVs", "GetColors", "GetVertexFaces", "GetVertexNormals", "GetVertexUVs", "GetVertexColors", "GetAdjacentFaces",
                "GetAdjacentVertices", "GetCenter", "GetSize", "GetFaceCenter", "GetFaceNormal", "FindClosestPointOnSurface", "FindClosestVertex", "RaycastLocal" -> true;
            default -> false;
        };
    }

    static int meshCall(LuaState L, String key) {
        guardCall(L, "EditableMesh", key);
        Mesh mesh = selfMesh(L);
        if (mesh == null) return 0;
        if (unsupported(key)) { L.luaL_error("%s is not supported", key); return 0; }
        switch (key) {
            case "Destroy" -> { destroyMesh(mesh); return 0; }
            case "AddVertex" -> { return addSlot(mesh, L, mesh.verts, true, 32, MAX_VERTS, "vertex"); }
            case "AddNormal" -> { return addSlot(mesh, L, mesh.normals, true, 32, MAX_VERTS, "normal"); }
            case "AddUV" -> { return addSlot(mesh, L, mesh.uvs, false, 24, MAX_VERTS, "uv"); }
            case "AddColor" -> { return addColor(mesh, L); }
            case "SetPosition" -> setSlot(mesh, L, mesh.verts, true, "Vertex");
            case "SetNormal" -> setSlot(mesh, L, mesh.normals, true, "Normal");
            case "SetUV" -> setSlot(mesh, L, mesh.uvs, false, "UV");
            case "SetColor" -> setColor(mesh, L);
            case "GetPosition" -> { return getSlot(mesh, L, mesh.verts, true); }
            case "GetNormal" -> { return getSlot(mesh, L, mesh.normals, true); }
            case "GetUV" -> { return getSlot(mesh, L, mesh.uvs, false); }
            case "GetColor" -> { return getColor(mesh, L, false); }
            case "GetColorAlpha" -> { return getColor(mesh, L, true); }
            case "AddTriangle" -> { return addTriangle(mesh, L); }
            case "AddFace" -> { return addFace(mesh, L); }
            case "RemoveFace" -> removeFace(mesh, L);
            case "SetFaceVertices" -> setFace(mesh, L, 0);
            case "SetFaceNormals" -> setFace(mesh, L, 1);
            case "SetFaceUVs" -> setFace(mesh, L, 2);
            case "SetFaceColors" -> setFace(mesh, L, 3);
            case "GetFaceVertices" -> { return getFace(mesh, L, 0); }
            case "GetFaceNormals" -> { return getFace(mesh, L, 1); }
            case "GetFaceUVs" -> { return getFace(mesh, L, 2); }
            case "GetFaceColors" -> { return getFace(mesh, L, 3); }
            case "GetVertices" -> { return ids(L, mesh.verts); }
            case "GetNormals" -> { return ids(L, mesh.normals); }
            case "GetUVs" -> { return ids(L, mesh.uvs); }
            case "GetColors" -> { return ids(L, mesh.colors); }
            case "GetFaces" -> { return faceIds(L, mesh); }
            case "GetVertexFaces" -> { return vertexFaces(mesh, L); }
            case "GetVertexNormals" -> { return vertexAttr(mesh, L, 1); }
            case "GetVertexUVs" -> { return vertexAttr(mesh, L, 2); }
            case "GetVertexColors" -> { return vertexAttr(mesh, L, 3); }
            case "GetAdjacentFaces" -> { return adjacentFaces(mesh, L); }
            case "GetAdjacentVertices" -> { return adjacentVerts(mesh, L); }
            case "GetCenter" -> { float[] b = centerSize(mesh); RbxVector3.push(L, new LuaVector(b[0], b[1], b[2])); return 1; }
            case "GetSize" -> { float[] b = centerSize(mesh); RbxVector3.push(L, new LuaVector(b[3], b[4], b[5])); return 1; }
            case "GetFaceCenter" -> { return faceCenter(mesh, L); }
            case "GetFaceNormal" -> { return faceNormal(mesh, L); }
            case "FindClosestVertex" -> { return closestVertex(mesh, L); }
            case "FindClosestPointOnSurface" -> { return closestPoint(mesh, L); }
            case "RaycastLocal" -> { return raycast(mesh, L); }
            default -> L.luaL_errorPlain("%s is not a valid member of EditableMesh", key);
        }
        mesh.rev++;
        return 0;
    }

    static int addSlot(Mesh mesh, LuaState L, ArrayList<Slot> list, boolean vec3, int bytes, int limit, String what) {
        if (mesh.fixed) { L.luaL_error("Cannot add or remove elements on a fixed size EditableMesh"); return 0; }
        if (live(list) >= limit || list.size() >= limit) { L.luaL_error("EditableMesh %s limit is %d", what, limit); return 0; }
        if (!charge(mesh, bytes)) { L.luaL_error("EditableMesh memory budget exceeded"); return 0; }
        Slot s = new Slot();
        if (vec3) {
            LuaVector v = finite3(L, 2);
            s.x = v.x; s.y = v.y; s.z = v.z;
        } else {
            RbxVector2 v = finite2(L, 2);
            s.x = v.x; s.y = v.y;
        }
        list.add(s);
        mesh.rev++;
        L.lua_pushnumber(list.size());
        return 1;
    }

    static int addColor(Mesh mesh, LuaState L) {
        if (mesh.fixed) { L.luaL_error("Cannot add or remove elements on a fixed size EditableMesh"); return 0; }
        if (live(mesh.colors) >= MAX_VERTS) { L.luaL_error("EditableMesh color limit is %d", MAX_VERTS); return 0; }
        if (!charge(mesh, 32)) { L.luaL_error("EditableMesh memory budget exceeded"); return 0; }
        RbxColor3 color = RbxColor3.check(L, 2);
        float a = alpha(L, 3);
        Slot s = new Slot();
        s.x = color.r; s.y = color.g; s.z = color.b; s.w = a;
        mesh.colors.add(s);
        mesh.rev++;
        L.lua_pushnumber(mesh.colors.size());
        return 1;
    }

    static void setSlot(Mesh mesh, LuaState L, ArrayList<Slot> list, boolean vec3, String what) {
        Slot s = slot(L, list, id(L, 2), what);
        if (vec3) {
            LuaVector v = finite3(L, 3);
            s.x = v.x; s.y = v.y; s.z = v.z;
        } else {
            RbxVector2 v = finite2(L, 3);
            s.x = v.x; s.y = v.y;
        }
    }

    static void setColor(Mesh mesh, LuaState L) {
        Slot s = slot(L, mesh.colors, id(L, 2), "Color");
        RbxColor3 color = RbxColor3.check(L, 3);
        s.x = color.r; s.y = color.g; s.z = color.b; s.w = alpha(L, 4);
    }

    static int getSlot(Mesh mesh, LuaState L, ArrayList<Slot> list, boolean vec3) {
        Slot s = slot(L, list, id(L, 2), vec3 ? "Vertex" : "Attribute");
        if (vec3) RbxVector3.push(L, new LuaVector(s.x, s.y, s.z));
        else new RbxVector2(s.x, s.y).push(L);
        return 1;
    }

    static int getColor(Mesh mesh, LuaState L, boolean alpha) {
        Slot s = slot(L, mesh.colors, id(L, 2), "Color");
        if (alpha) L.lua_pushnumber(s.w);
        else new RbxColor3(s.x, s.y, s.z).push(L);
        return 1;
    }

    static int addTriangle(Mesh mesh, LuaState L) {
        int[] v = new int[] {id(L, 2), id(L, 3), id(L, 4)};
        for (int i : v) slot(L, mesh.verts, i, "Vertex");
        return pushFace(mesh, L, v);
    }

    static int addFace(Mesh mesh, LuaState L) {
        int[] v = readIds(L, 2);
        if (v.length < 3 || v.length > 16) L.luaL_error("Face must have between 3 and 16 vertices");
        for (int i : v) slot(L, mesh.verts, i, "Vertex");
        return pushFace(mesh, L, v);
    }

    static int pushFace(Mesh mesh, LuaState L, int[] verts) {
        if (mesh.fixed) { L.luaL_error("Cannot add or remove elements on a fixed size EditableMesh"); return 0; }
        if (verts.length >= 3 && liveTriangles(mesh) + verts.length - 2 > MAX_TRIANGLES) { L.luaL_error("EditableMesh triangle limit is %d", MAX_TRIANGLES); return 0; }
        if (liveFaces(mesh) >= MAX_FACES || mesh.faces.size() >= MAX_FACES) { L.luaL_error("EditableMesh face limit is %d", MAX_FACES); return 0; }
        if (!charge(mesh, 64L + verts.length * 16L)) { L.luaL_error("EditableMesh memory budget exceeded"); return 0; }
        Face f = new Face();
        f.v = verts; f.n = new int[verts.length]; f.u = new int[verts.length]; f.c = new int[verts.length];
        mesh.faces.add(f);
        mesh.rev++;
        L.lua_pushnumber(mesh.faces.size());
        return 1;
    }

    static void removeFace(Mesh mesh, LuaState L) {
        if (mesh.fixed) L.luaL_error("Cannot add or remove elements on a fixed size EditableMesh");
        Face f = face(mesh, L, id(L, 2));
        f.dead = true;
    }

    static void setFace(Mesh mesh, LuaState L, int kind) {
        Face f = face(mesh, L, id(L, 2));
        int[] ids = readIds(L, 3);
        if (kind == 0 && (ids.length < 3 || ids.length > 16)) L.luaL_error("Face must have between 3 and 16 vertices");
        if (kind == 0 && liveTriangles(mesh) - Math.max(0, f.v.length - 2) + Math.max(0, ids.length - 2) > MAX_TRIANGLES) L.luaL_error("EditableMesh triangle limit is %d", MAX_TRIANGLES);
        if (ids.length != f.v.length && kind != 0) L.luaL_error("Attribute count must match the face vertex count");
        ArrayList<Slot> list = switch (kind) { case 1 -> mesh.normals; case 2 -> mesh.uvs; case 3 -> mesh.colors; default -> mesh.verts; };
        String what = switch (kind) { case 1 -> "Normal"; case 2 -> "UV"; case 3 -> "Color"; default -> "Vertex"; };
        for (int i : ids) if (i != 0) slot(L, list, i, what);
        switch (kind) { case 1 -> f.n = ids; case 2 -> f.u = ids; case 3 -> f.c = ids; default -> f.v = ids; }
    }

    static int getFace(Mesh mesh, LuaState L, int kind) {
        Face f = face(mesh, L, id(L, 2));
        int[] ids = switch (kind) { case 1 -> f.n; case 2 -> f.u; case 3 -> f.c; default -> f.v; };
        pushIds(L, ids);
        return 1;
    }

    static int ids(LuaState L, ArrayList<Slot> list) {
        L.lua_createtable(live(list), 0);
        int n = 1;
        for (int i = 0; i < list.size(); i++) if (!list.get(i).dead) { L.lua_pushnumber(i + 1); L.lua_rawseti(-2, n++); }
        return 1;
    }

    static int faceIds(LuaState L, Mesh mesh) {
        L.lua_createtable(liveFaces(mesh), 0);
        int n = 1;
        for (int i = 0; i < mesh.faces.size(); i++) if (!mesh.faces.get(i).dead) { L.lua_pushnumber(i + 1); L.lua_rawseti(-2, n++); }
        return 1;
    }

    static int vertexFaces(Mesh mesh, LuaState L) {
        int v = id(L, 2);
        slot(L, mesh.verts, v, "Vertex");
        ArrayList<Integer> found = new ArrayList<>();
        for (int i = 0; i < mesh.faces.size(); i++) {
            Face f = mesh.faces.get(i);
            if (f.dead) continue;
            for (int id : f.v) if (id == v) { found.add(i + 1); break; }
        }
        pushList(L, found);
        return 1;
    }

    static int vertexAttr(Mesh mesh, LuaState L, int kind) {
        int v = id(L, 2);
        slot(L, mesh.verts, v, "Vertex");
        ArrayList<Integer> found = new ArrayList<>();
        for (Face f : mesh.faces) {
            if (f.dead) continue;
            int[] attr = kind == 1 ? f.n : kind == 2 ? f.u : f.c;
            for (int i = 0; i < f.v.length; i++) if (f.v[i] == v && i < attr.length && attr[i] != 0 && !found.contains(attr[i])) found.add(attr[i]);
        }
        pushList(L, found);
        return 1;
    }

    static int adjacentFaces(Mesh mesh, LuaState L) {
        Face face = face(mesh, L, id(L, 2));
        ArrayList<Integer> found = new ArrayList<>();
        for (int i = 0; i < mesh.faces.size(); i++) {
            Face other = mesh.faces.get(i);
            if (other == face || other.dead) continue;
            if (shares(face.v, other.v)) found.add(i + 1);
        }
        pushList(L, found);
        return 1;
    }

    static int adjacentVerts(Mesh mesh, LuaState L) {
        int v = id(L, 2);
        slot(L, mesh.verts, v, "Vertex");
        ArrayList<Integer> found = new ArrayList<>();
        for (Face f : mesh.faces) {
            if (f.dead) continue;
            for (int i = 0; i < f.v.length; i++) if (f.v[i] == v) {
                int prev = f.v[(i + f.v.length - 1) % f.v.length], next = f.v[(i + 1) % f.v.length];
                if (prev != 0 && !found.contains(prev)) found.add(prev);
                if (next != 0 && !found.contains(next)) found.add(next);
            }
        }
        pushList(L, found);
        return 1;
    }

    static int faceCenter(Mesh mesh, LuaState L) {
        Face f = face(mesh, L, id(L, 2));
        float x = 0, y = 0, z = 0;
        for (int id : f.v) { Slot s = mesh.verts.get(id - 1); x += s.x; y += s.y; z += s.z; }
        float n = f.v.length;
        RbxVector3.push(L, new LuaVector(x / n, y / n, z / n));
        return 1;
    }

    static int faceNormal(Mesh mesh, LuaState L) {
        float[] n = normal(mesh, face(mesh, L, id(L, 2)));
        RbxVector3.push(L, new LuaVector(n[0], n[1], n[2]));
        return 1;
    }

    static int closestVertex(Mesh mesh, LuaState L) {
        LuaVector p = finite3(L, 2);
        int best = 0;
        float bestD = Float.POSITIVE_INFINITY;
        for (int i = 0; i < mesh.verts.size(); i++) {
            Slot s = mesh.verts.get(i);
            if (s.dead) continue;
            float d = (s.x - p.x) * (s.x - p.x) + (s.y - p.y) * (s.y - p.y) + (s.z - p.z) * (s.z - p.z);
            if (d < bestD) { bestD = d; best = i + 1; }
        }
        if (best == 0) { L.lua_pushnil(); return 1; }
        L.lua_pushnumber(best);
        return 1;
    }

    static int closestPoint(Mesh mesh, LuaState L) {
        LuaVector p = finite3(L, 2);
        float best = Float.POSITIVE_INFINITY;
        float bx = 0, by = 0, bz = 0;
        int faceId = 0;
        for (int i = 0; i < mesh.faces.size(); i++) {
            Face f = mesh.faces.get(i);
            if (f.dead || f.v.length < 3) continue;
            for (int k = 1; k + 1 < f.v.length; k++) {
                Slot a = mesh.verts.get(f.v[0] - 1), b = mesh.verts.get(f.v[k] - 1), c = mesh.verts.get(f.v[k + 1] - 1);
                float[] q = closestTri(p.x, p.y, p.z, a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z);
                if (q[3] < best) { best = q[3]; bx = q[0]; by = q[1]; bz = q[2]; faceId = i + 1; }
            }
        }
        if (faceId == 0) { L.lua_pushnil(); return 1; }
        RbxVector3.push(L, new LuaVector(bx, by, bz));
        L.lua_pushnumber(faceId);
        return 2;
    }

    static int raycast(Mesh mesh, LuaState L) {
        LuaVector origin = finite3(L, 2), dir = finite3(L, 3);
        float best = Float.POSITIVE_INFINITY;
        int faceId = 0, va = 0, vb = 0, vc = 0;
        float u = 0, v = 0;
        for (int i = 0; i < mesh.faces.size(); i++) {
            Face f = mesh.faces.get(i);
            if (f.dead || f.v.length < 3) continue;
            for (int k = 1; k + 1 < f.v.length; k++) {
                Slot a = mesh.verts.get(f.v[0] - 1), b = mesh.verts.get(f.v[k] - 1), c = mesh.verts.get(f.v[k + 1] - 1);
                float[] hit = new float[3];
                if (!hit(origin.x, origin.y, origin.z, dir.x, dir.y, dir.z, a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, hit) || hit[0] >= best) continue;
                best = hit[0]; faceId = i + 1; va = f.v[0]; vb = f.v[k]; vc = f.v[k + 1]; u = hit[1]; v = hit[2];
            }
        }
        if (faceId == 0) { L.lua_pushnil(); return 1; }
        L.lua_pushnumber(faceId);
        RbxVector3.push(L, new LuaVector(origin.x + dir.x * best, origin.y + dir.y * best, origin.z + dir.z * best));
        RbxVector3.push(L, new LuaVector(1 - u - v, u, v));
        L.lua_pushnumber(va); L.lua_pushnumber(vb); L.lua_pushnumber(vc);
        return 6;
    }

    static void destroyMesh(Mesh mesh) {
        Book book = BOOKS.get(mesh.env);
        if (book != null) {
            Iterator<Map.Entry<Instance, Link>> it = book.links.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Instance, Link> e = it.next();
                if (e.getValue().mesh != mesh) continue;
                if (!e.getKey().destroyed()) publish(e.getKey(), e.getValue(), mesh);
                e.getValue().hold.live = false;
                it.remove();
            }
            book.holds.removeIf(h -> !h.live);
        }
        mesh.holders = 0;
        mesh.freed = true;
        dropMesh(mesh);
    }

    static int meshPart(RbxEnv env, LuaState L) {
        RbxContent content = RbxContent.to(L, 2);
        if (content == null && L.lua_type(2) == com.roblocraft.luau.vm.Lua.LUA_TSTRING) {
            String uri = L.lua_tostring(2);
            content = uri.isEmpty() ? RbxContent.NONE : new RbxContent(com.roblocraft.luau.env.types.RbxEnumItem.get("ContentSourceType", "Uri"), uri, null);
        }
        if (content == null) { L.luaL_error("Expected Content"); return 0; }
        if (content.uri == null && content.object == null) { L.luaL_errorPlain("Invalid Content.SourceType (None)"); return 0; }
        Map<String, Object> options = readOptions(env, L, 3);
        if (content.object != null) {
            Mesh mesh = meshOf(content.object);
            if (mesh == null) { L.luaL_error("Invalid Content.Object. Expected EditableMesh, got %s", typeName(content.object)); return 0; }
            if (liveFaces(mesh) == 0) { L.luaL_error("Failed to load mesh asset."); return 0; }
            return defer(env, L, () -> {
                NpcClasses.MeshPart part = makeMeshPart(env, mesh, null, options);
                return new Object[] {part.userdata(env)};
            });
        }
        long id = AvatarPipeline.id(content.uri);
        String uri = content.uri;
        return submit(env, L, "Failed to load mesh asset.", () -> decodeMesh(env, id, true), payload -> {
            if (payload.mesh == null || liveFaces(payload.mesh) == 0 || !room(env, payload.mesh.accounted)) {
                if (payload.mesh != null) dropMesh(payload.mesh);
                throw new AssetFailure("Failed to load mesh asset.");
            }
            track(env, payload.mesh);
            NpcClasses.MeshPart part = makeMeshPart(env, payload.mesh, uri, options);
            return new Object[] {part.userdata(env)};
        });
    }

    static int applyMesh(RbxEnv env, Instance self, Args a) {
        Instance other = Instance.from(a.get(1));
        if (!(self instanceof NpcClasses.MeshPart dst) || !(other instanceof NpcClasses.MeshPart src)) { a.L.luaL_error("Expected MeshPart"); return 0; }
        dst.meshId = src.meshId;
        dst.textureId = src.textureId;
        dst.changed("MeshId");
        dst.changed("TextureId");
        dst.setSize(src.sx, src.sy, src.sz);
        Book book = BOOKS.get(env);
        Link link = book == null ? null : book.links.get(src);
        if (link != null && !link.mesh.dead) {
            Mesh copy = copyMesh(env, link.mesh, true);
            if (!room(env, copy.accounted)) { a.L.luaL_error("EditableMesh memory budget exceeded"); return 0; }
            track(env, copy);
            link(env, dst, copy);
        } else copyMeshAttributes(src, dst);
        return 0;
    }

    static void copyMeshAttributes(Instance src, Instance dst) {
        for (var e : new ArrayList<>(src.attributes().entrySet())) {
            if (MESH_ATTR.equals(e.getKey()) || e.getKey().startsWith(MESH_ATTR + "_")) dst.setAttribute(e.getKey(), e.getValue());
        }
    }

    static void link(RbxEnv env, Instance part, Mesh mesh) {
        Book book = BOOKS.get(env);
        if (book == null || part.destroyed()) return;
        sweep(book);
        Link old = book.links.get(part);
        if (old != null) {
            if (old.mesh == mesh) return;
            old.hold.live = false;
            book.holds.remove(old.hold);
            releaseHolder(old.mesh);
        }
        Hold hold = new Hold(part, mesh, book.gone);
        book.holds.add(hold);
        Link link = new Link(mesh, hold);
        book.links.put(part, link);
        mesh.holders++;
        publish(part, link, mesh);
    }

    static void releaseHolder(Mesh mesh) {
        if (mesh.holders > 0) mesh.holders--;
        if (mesh.holders == 0 && (mesh.freed || !mesh.owned)) dropMesh(mesh);
    }

    static void sizeTo(BasePart part, float[] bounds) {
        part.setSize(bounds[0], bounds[1], bounds[2]);
    }

    static void applyOptions(RbxEnv env, Instance part, LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) return;
        if (!L.lua_istable(idx)) L.luaL_error("Expected dictionary");
        L.lua_pushnil();
        while (L.lua_next(idx) != 0) {
            if (L.lua_type(-2) == Lua.LUA_TSTRING) {
                String key = L.lua_tostring(-2);
                Object member = part.cls.member(key);
                if (member instanceof ClassDesc.Property p && p.setter != null && p.converter != null)
                    p.setter.set(env, part, p.converter.convert(env, p.name, L.luaA_toobject(-1)));
            }
            L.lua_pop(1);
        }
    }

    static void sync(RbxEnv env) {
        Book book = BOOKS.get(env);
        if (book == null) return;
        sweep(book);
        if (book.links.isEmpty()) return;
        for (var e : new ArrayList<>(book.links.entrySet())) {
            Instance part = e.getKey();
            Link link = e.getValue();
            if (part == null || part.destroyed()) {
                link.hold.live = false;
                releaseHolder(link.mesh);
                book.links.remove(part);
                continue;
            }
            Mesh mesh = link.mesh;
            if (mesh == null || mesh.dead || link.published == mesh.rev) continue;
            publish(part, link, mesh);
        }
    }

    static void publish(Instance part, Link link, Mesh mesh) {
        if (part.destroyed() || mesh.dead) return;
        float[] verts = stream(mesh);
        if (!finiteStream(verts) || verts.length / 36 > MAX_TRIANGLES) return;
        int previous = link.chunks;
        link.published = mesh.rev;
        String single = pack(verts);
        if (single != null) {
            part.setAttribute(MESH_ATTR, single);
            clearChunks(part, 0, previous);
            link.chunks = 0;
            rememberPacked(mesh, single.length());
            return;
        }
        byte[] raw = floatsToBytes(verts);
        int count = (raw.length + CHUNK_RAW - 1) / CHUNK_RAW;
        part.setAttribute(MESH_ATTR, "v3," + mesh.rev + "," + count + "," + verts.length);
        long chars = MESH_ATTR.length() + 32L;
        for (int i = 0; i < count; i++) {
            int from = i * CHUNK_RAW;
            int to = Math.min(raw.length, from + CHUNK_RAW);
            byte[] slice = Arrays.copyOfRange(raw, from, to);
            String chunk = "v3c," + mesh.rev + "," + i + "," + Base64.getEncoder().encodeToString(slice);
            part.setAttribute(MESH_ATTR + "_" + i, chunk);
            chars += chunk.length();
        }
        clearChunks(part, count, previous);
        link.chunks = count;
        rememberPacked(mesh, chars);
    }

    static void clearChunks(Instance part, int from, int to) {
        for (int i = from; i < to; i++) part.setAttribute(MESH_ATTR + "_" + i, null);
    }

    static String pack(float[] verts) {
        if (verts == null || verts.length > 720_000) return null;
        String packed = "v2," + Base64.getEncoder().encodeToString(floatsToBytes(verts));
        return packed.length() <= 180000 ? packed : null;
    }

    static byte[] floatsToBytes(float[] verts) {
        byte[] raw = new byte[verts.length * 4];
        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : verts) buf.putFloat(v);
        return raw;
    }

    static void rememberPacked(Mesh mesh, long chars) {
        long next = chars * 2L;
        mesh.accounted += next - mesh.packedBytes;
        mesh.packedBytes = next;
    }

    static float[] stream(Mesh mesh) {
        if (mesh.cached != null && mesh.cachedRev == mesh.rev) return mesh.cached;
        int count = 0;
        for (Face f : mesh.faces) if (!f.dead && f.v.length >= 3) count += (f.v.length - 2) * 3;
        float[] out = new float[count * 12];
        int at = 0;
        for (Face f : mesh.faces) {
            if (f.dead || f.v.length < 3) continue;
            float[] n = normal(mesh, f);
            for (int k = 1; k + 1 < f.v.length; k++) {
                int[] corners = {0, k, k + 1};
                for (int c : corners) {
                    Slot p = mesh.verts.get(f.v[c] - 1);
                    int ni = c < f.n.length ? f.n[c] : 0;
                    int ui = c < f.u.length ? f.u[c] : 0;
                    int ci = c < f.c.length ? f.c[c] : 0;
                    Slot normal = ni > 0 && ni <= mesh.normals.size() && !mesh.normals.get(ni - 1).dead ? mesh.normals.get(ni - 1) : null;
                    Slot uv = ui > 0 && ui <= mesh.uvs.size() && !mesh.uvs.get(ui - 1).dead ? mesh.uvs.get(ui - 1) : null;
                    Slot color = ci > 0 && ci <= mesh.colors.size() && !mesh.colors.get(ci - 1).dead ? mesh.colors.get(ci - 1) : null;
                    out[at++] = p.x; out[at++] = p.y; out[at++] = p.z;
                    out[at++] = uv == null ? 0 : uv.x; out[at++] = uv == null ? 0 : uv.y;
                    out[at++] = normal == null ? n[0] : normal.x; out[at++] = normal == null ? n[1] : normal.y; out[at++] = normal == null ? n[2] : normal.z;
                    out[at++] = color == null ? 1 : color.x; out[at++] = color == null ? 1 : color.y; out[at++] = color == null ? 1 : color.z; out[at++] = color == null ? 1 : color.w;
                }
            }
        }
        long next = (long) out.length * 4L;
        mesh.accounted += next - mesh.streamBytes;
        mesh.streamBytes = next;
        mesh.cached = out;
        mesh.cachedRev = mesh.rev;
        return out;
    }

    static float[] boundsOf(float[] stream) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        for (int i = 0; i + 11 < stream.length; i += 12) {
            minX = Math.min(minX, stream[i]); maxX = Math.max(maxX, stream[i]);
            minY = Math.min(minY, stream[i + 1]); maxY = Math.max(maxY, stream[i + 1]);
            minZ = Math.min(minZ, stream[i + 2]); maxZ = Math.max(maxZ, stream[i + 2]);
        }
        if (minX > maxX) return new float[] {1, 1, 1};
        return new float[] {Math.max(1e-4f, maxX - minX), Math.max(1e-4f, maxY - minY), Math.max(1e-4f, maxZ - minZ)};
    }

    static float[] centerSize(Mesh mesh) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        boolean any = false;
        for (Slot s : mesh.verts) {
            if (s.dead) continue;
            any = true;
            minX = Math.min(minX, s.x); maxX = Math.max(maxX, s.x);
            minY = Math.min(minY, s.y); maxY = Math.max(maxY, s.y);
            minZ = Math.min(minZ, s.z); maxZ = Math.max(maxZ, s.z);
        }
        if (!any) return new float[] {0, 0, 0, 0, 0, 0};
        return new float[] {(minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f, maxX - minX, maxY - minY, maxZ - minZ};
    }

    static float[] normal(Mesh mesh, Face f) {
        Slot a = mesh.verts.get(f.v[0] - 1), b = mesh.verts.get(f.v[1] - 1), c = mesh.verts.get(f.v[2] - 1);
        float x = (b.y - a.y) * (c.z - a.z) - (b.z - a.z) * (c.y - a.y);
        float y = (b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z);
        float z = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
        float m = (float) Math.sqrt(x * x + y * y + z * z);
        if (m < 1e-8f) return new float[] {0, 1, 0};
        return new float[] {x / m, y / m, z / m};
    }

    static int newControl(RbxEnv env, LuaState L) {
        int n = L.lua_gettop();
        if (n != 0 && n != 1 && n != 3) { L.luaL_error("Expected 0, 1 or 3 arguments"); return 0; }
        Control c = new Control();
        if (n >= 1) c.position = RbxUDim2.check(L, 1);
        if (n == 3) { c.left = RbxUDim2.check(L, 2); c.right = RbxUDim2.check(L, 3); }
        pushControl(env, L, c);
        return 1;
    }

    static void pushControl(RbxEnv env, LuaState L, Control c) {
        if (c.live && c.lua != null) { L.pushvalueRaw(c.lua); return; }
        c.lua = null;
        c.live = false;
        Userdata u = L.lua_newuserdatadtor(c, (state, data) -> {
            if (data instanceof Control ctrl) {
                ctrl.live = false;
                ctrl.lua = null;
            }
        });
        Book book = BOOKS.get(env);
        u.metatable = book == null ? null : book.pointMeta;
        c.lua = u;
        c.live = true;
    }

    public static void copyPath(Instance from, Instance to) {
        Book book = BOOKS.get(from.env);
        if (book == null || from == to) return;
        PathState src = book.paths.get(from);
        if (src == null) return;
        PathState dst = new PathState();
        for (Control c : src.points) {
            Control n = new Control();
            n.position = c.position;
            n.left = c.left;
            n.right = c.right;
            n.changed = () -> dst.rev++;
            dst.points.add(n);
        }
        dst.rev = 1;
        book.paths.put(to, dst);
    }

    public static void tracePath(Instance path, Consumer<Object> marker) {
        Book book = BOOKS.get(path.env);
        if (book == null) return;
        PathState st = book.paths.get(path);
        if (st == null) return;
        for (Control c : st.points) if (c.live && c.lua != null) marker.accept(c.lua);
    }

    static int pointIndex(LuaState L) {
        Control c = control(L, 1);
        String key = L.lua_tostring(2);
        RbxUDim2 v = switch (key == null ? "" : key) {
            case "Position" -> c.position;
            case "LeftTangent" -> c.left;
            case "RightTangent" -> c.right;
            default -> null;
        };
        if (v == null) { L.luaL_errorPlain("%s is not a valid member of Path2DControlPoint", key); return 0; }
        v.push(L);
        return 1;
    }

    static int pointNewIndex(LuaState L) {
        Control c = control(L, 1);
        String key = L.lua_tostring(2);
        RbxUDim2 v = RbxUDim2.check(L, 3);
        switch (key == null ? "" : key) {
            case "Position" -> c.position = v;
            case "LeftTangent" -> c.left = v;
            case "RightTangent" -> c.right = v;
            default -> { L.luaL_errorPlain("%s is not a valid member of Path2DControlPoint", key); return 0; }
        }
        if (c.changed != null) c.changed.run();
        return 0;
    }

    static PathState path(Instance s) {
        Book book = BOOKS.get(s.env);
        if (book == null) s.env.L.luaL_error("Editable assets are closed");
        return book.paths.computeIfAbsent(s, k -> new PathState());
    }

    static int getPoints(RbxEnv e, Instance s, Args a) {
        PathState st = path(s);
        a.L.lua_createtable(st.points.size(), 0);
        for (int i = 0; i < st.points.size(); i++) { pushControl(e, a.L, st.points.get(i)); a.L.lua_rawseti(-2, i + 1); }
        return 1;
    }

    static int getPoint(RbxEnv e, Instance s, Args a) {
        PathState st = path(s);
        int index = index(a.L, a.get(1), st.points.size());
        pushControl(e, a.L, st.points.get(index));
        return 1;
    }

    static int insertPoint(RbxEnv e, Instance s, Args a) {
        if (a.get(1) == null || a.get(2) == null) { a.L.luaL_error("Expected index and Path2DControlPoint"); return 0; }
        PathState st = path(s);
        if (st.points.size() >= MAX_POINTS) { a.L.luaL_error("Path2D control point limit is %d", MAX_POINTS); return 0; }
        int index = index(a.L, a.get(1), st.points.size() + 1);
        Control c = controlOf(a.get(2));
        if (c == null) { a.L.luaL_error("Expected Path2DControlPoint"); return 0; }
        c.changed = () -> st.rev++;
        st.points.add(index, c);
        st.rev++;
        fire(s, index + 1);
        return 0;
    }

    static int removePoint(RbxEnv e, Instance s, Args a) {
        PathState st = path(s);
        int index = index(a.L, a.get(1), st.points.size());
        st.points.remove(index);
        st.rev++;
        fire(s, index + 1);
        return 0;
    }

    static int updatePoint(RbxEnv e, Instance s, Args a) {
        PathState st = path(s);
        int index = index(a.L, a.get(1), st.points.size());
        Control c = controlOf(a.get(2));
        if (c == null) { a.L.luaL_error("Expected Path2DControlPoint"); return 0; }
        c.changed = () -> st.rev++;
        st.points.set(index, c);
        st.rev++;
        fire(s, index + 1);
        return 0;
    }

    static int setPoints(RbxEnv e, Instance s, Args a) {
        if (!a.L.lua_istable(2)) { a.L.luaL_error("Expected array of Path2DControlPoint"); return 0; }
        int n = a.L.lua_objlen(2);
        if (n > MAX_POINTS) { a.L.luaL_error("Path2D control point limit is %d", MAX_POINTS); return 0; }
        ArrayList<Control> next = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            a.L.lua_rawgeti(2, i);
            Control c = controlOf(a.L.luaA_toobject(-1));
            a.L.lua_pop(1);
            if (c == null) { a.L.luaL_error("Expected Path2DControlPoint"); return 0; }
            next.add(c);
        }
        PathState st = path(s);
        for (Control c : next) c.changed = () -> st.rev++;
        st.points.clear();
        st.points.addAll(next);
        st.rev++;
        fire(s, 0);
        return 0;
    }

    static int curveAt(Instance s, Args a, boolean tangent, boolean arc) {
        double t = a.L.luaL_checknumber(2);
        if (!Double.isFinite(t)) { a.L.luaL_error("Curve parameter is not finite"); return 0; }
        t = Math.clamp(t, 0, 1);
        double[] ph = parentSize(s);
        double[] at = eval(path(s), boolProp(s, "Closed"), ph[0], ph[1], ph[2], t, arc);
        if (tangent) new RbxVector2((float) at[2], (float) at[3]).push(a.L);
        else new RbxUDim2(0, (int) Math.round(at[0]), 0, (int) Math.round(at[1])).push(a.L);
        return 1;
    }

    static int bounds(RbxEnv e, Instance s, Args a) {
        PathState st = path(s);
        if (st.points.isEmpty()) { new RbxRect(0, 0, 0, 0).push(a.L); return 1; }
        float[] xy = localCurve(s);
        if (xy.length == 0) {
            double[] ph = parentSize(s);
            double[] p = resolve(st.points.get(0), ph[0], ph[1], ph[2]);
            new RbxRect((float) p[0], (float) p[1], (float) p[0], (float) p[1]).push(a.L);
            return 1;
        }
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i + 1 < xy.length; i += 2) {
            minX = Math.min(minX, xy[i]); maxX = Math.max(maxX, xy[i]);
            minY = Math.min(minY, xy[i + 1]); maxY = Math.max(maxY, xy[i + 1]);
        }
        new RbxRect(minX, minY, maxX, maxY).push(a.L);
        return 1;
    }

    static double length(Instance s) {
        float[] xy = localCurve(s);
        double n = 0;
        for (int i = 0; i + 3 < xy.length; i += 2) n += Math.hypot(xy[i + 2] - xy[i], xy[i + 3] - xy[i + 1]);
        return n;
    }

    static float[] localCurve(Instance s) {
        PathState st = path(s);
        double[] ph = parentSize(s);
        boolean closed = boolProp(s, "Closed");
        int key = st.rev * 31 + Double.hashCode(ph[0]) * 17 + Double.hashCode(ph[1]) * 13 + Double.hashCode(ph[2]) + (closed ? 1 : 0);
        if (st.cache != null && st.cacheKey == key) return st.cache;
        int segs = segments(st, closed);
        if (segs <= 0) { st.cache = new float[0]; st.cacheKey = key; return st.cache; }
        int steps = 32;
        float[] xy = new float[segs * steps * 2 + 2];
        int at = 0;
        double[] end = null;
        for (int seg = 0; seg < segs; seg++) {
            Control a = st.points.get(seg);
            Control b = st.points.get((seg + 1) % st.points.size());
            for (int step = 0; step <= steps; step++) {
                if (seg > 0 && step == 0) continue;
                double[] p = bezier(resolve(a, ph[0], ph[1], ph[2]), resolve(b, ph[0], ph[1], ph[2]), step / (double) steps);
                xy[at++] = (float) p[0]; xy[at++] = (float) p[1];
                end = p;
            }
        }
        if (at != xy.length && end != null) xy = java.util.Arrays.copyOf(xy, at);
        st.cache = xy;
        st.cacheKey = key;
        return xy;
    }

    static double[] eval(PathState st, boolean closed, double w, double h, double scale, double t, boolean arc) {
        int segs = segments(st, closed);
        if (segs <= 0) {
            if (st.points.isEmpty()) return new double[] {0, 0, 0, 0};
            double[] p = resolve(st.points.get(0), w, h, scale);
            return new double[] {p[0], p[1], 0, 0};
        }
        if (!arc) {
            double scaled = t * segs;
            int seg = Math.min(segs - 1, (int) Math.floor(scaled));
            double local = scaled >= segs ? 1 : scaled - seg;
            Control a = st.points.get(seg), b = st.points.get((seg + 1) % st.points.size());
            return bezier(resolve(a, w, h, scale), resolve(b, w, h, scale), local);
        }
        int steps = 32;
        double total = 0;
        double[] prev = null;
        double[][] samples = new double[segs * steps + 1][];
        int n = 0;
        for (int seg = 0; seg < segs; seg++) {
            Control a = st.points.get(seg), b = st.points.get((seg + 1) % st.points.size());
            double[] ra = resolve(a, w, h, scale), rb = resolve(b, w, h, scale);
            for (int step = 0; step <= steps; step++) {
                if (seg > 0 && step == 0) continue;
                double[] p = bezier(ra, rb, step / (double) steps);
                p[4] = seg + step / (double) steps;
                if (prev != null) total += Math.hypot(p[0] - prev[0], p[1] - prev[1]);
                p[5] = total;
                samples[n++] = p;
                prev = p;
            }
        }
        if (total <= 1e-8) return samples[0];
        double target = t * total;
        for (int i = 1; i < n; i++) {
            if (samples[i][5] < target) continue;
            double span = samples[i][5] - samples[i - 1][5];
            double f = span <= 1e-8 ? 0 : (target - samples[i - 1][5]) / span;
            double x = samples[i - 1][0] + (samples[i][0] - samples[i - 1][0]) * f;
            double y = samples[i - 1][1] + (samples[i][1] - samples[i - 1][1]) * f;
            return new double[] {x, y, samples[i][0] - samples[i - 1][0], samples[i][1] - samples[i - 1][1], 0, 0};
        }
        return samples[n - 1];
    }

    static double[] bezier(double[] a, double[] b, double t) {
        double u = 1 - t;
        double p0x = a[0], p0y = a[1], p1x = a[0] + a[4], p1y = a[1] + a[5], p2x = b[0] + b[2], p2y = b[1] + b[3], p3x = b[0], p3y = b[1];
        double x = u * u * u * p0x + 3 * u * u * t * p1x + 3 * u * t * t * p2x + t * t * t * p3x;
        double y = u * u * u * p0y + 3 * u * u * t * p1y + 3 * u * t * t * p2y + t * t * t * p3y;
        double dx = 3 * u * u * (p1x - p0x) + 6 * u * t * (p2x - p1x) + 3 * t * t * (p3x - p2x);
        double dy = 3 * u * u * (p1y - p0y) + 6 * u * t * (p2y - p1y) + 3 * t * t * (p3y - p2y);
        return new double[] {x, y, dx, dy, 0, 0};
    }

    static double[] resolve(Control c, double w, double h, double scale) {
        return new double[] {
            w * c.position.x.scale + c.position.x.offset * scale, h * c.position.y.scale + c.position.y.offset * scale,
            w * c.left.x.scale + c.left.x.offset * scale, h * c.left.y.scale + c.left.y.offset * scale,
            w * c.right.x.scale + c.right.x.offset * scale, h * c.right.y.scale + c.right.y.offset * scale
        };
    }

    static int segments(PathState st, boolean closed) {
        int n = st.points.size();
        if (n < 2) return 0;
        return closed ? n : n - 1;
    }

    static double[] parentSize(Instance path) {
        Instance parent = path.parent();
        if (!(parent instanceof GuiClasses.GuiInstance g)) return new double[] {0, 0, 1};
        double w = g.absW, h = g.absH, scale = g.uiScale == 0 ? 1 : g.uiScale;
        if (w == 0 && h == 0 && g.value("Size") instanceof RbxUDim2 size) {
            w = size.x.offset * scale;
            h = size.y.offset * scale;
        }
        return new double[] {w, h, scale};
    }

    static void fire(Instance s, int index) {
        RbxSignal signal = s.eventIfExists("ControlPointChanged");
        if (signal != null) signal.fire(index);
    }

    static int liveTriangles(Mesh mesh) {
        int n = 0;
        for (Face f : mesh.faces) if (!f.dead && f.v.length >= 3) n += f.v.length - 2;
        return n;
    }

    static Img selfImage(LuaState L) {
        Object o = L.luaA_toobject(1);
        if (!(o instanceof Userdata u) || !(u.data instanceof Img img)) { L.luaL_error("Expected EditableImage"); return null; }
        if (img.dead) { L.luaL_error("EditableImage is destroyed"); return null; }
        return img;
    }

    static Mesh selfMesh(LuaState L) {
        Object o = L.luaA_toobject(1);
        if (!(o instanceof Userdata u) || !(u.data instanceof Mesh mesh)) { L.luaL_error("Expected EditableMesh"); return null; }
        if (mesh.dead) { L.luaL_error("EditableMesh is destroyed"); return null; }
        return mesh;
    }

    static Mesh meshOf(Object value) {
        Object o = value instanceof RbxContent c ? c.object : value;
        if (o instanceof Userdata u) o = u.data;
        return o instanceof Mesh mesh && !mesh.dead ? mesh : null;
    }

    static Img imageArg(LuaState L, int idx) {
        Img img = imageOf(L.luaA_toobject(idx));
        if (img == null) L.luaL_error("Expected EditableImage");
        return img;
    }

    static Control control(LuaState L, int idx) {
        Control c = controlOf(L.luaA_toobject(idx));
        if (c == null) { L.luaL_error("Expected Path2DControlPoint"); return null; }
        return c;
    }

    static Control controlOf(Object value) {
        Object o = value instanceof Userdata u ? u.data : value;
        return o instanceof Control c ? c : null;
    }

    static Slot slot(LuaState L, ArrayList<Slot> list, int id, String what) {
        if (id < 1 || id > list.size() || list.get(id - 1).dead) { L.luaL_error("%s id is invalid", what); return null; }
        return list.get(id - 1);
    }

    static Face face(Mesh mesh, LuaState L, int id) {
        if (id < 1 || id > mesh.faces.size() || mesh.faces.get(id - 1).dead) { L.luaL_error("Face id is invalid"); return null; }
        return mesh.faces.get(id - 1);
    }

    static int id(LuaState L, int idx) {
        double n = L.luaL_checknumber(idx);
        if (!Double.isFinite(n) || n != Math.rint(n) || n < 1 || n > Integer.MAX_VALUE) L.luaL_error("Id is invalid");
        return (int) n;
    }

    static int[] readIds(LuaState L, int idx) {
        if (!L.lua_istable(idx)) L.luaL_error("Expected array");
        int n = L.lua_objlen(idx);
        int[] ids = new int[n];
        for (int i = 1; i <= n; i++) {
            L.lua_rawgeti(idx, i);
            ids[i - 1] = id(L, -1);
            L.lua_pop(1);
        }
        return ids;
    }

    static void pushIds(LuaState L, int[] ids) {
        L.lua_createtable(ids.length, 0);
        for (int i = 0; i < ids.length; i++) { L.lua_pushnumber(ids[i]); L.lua_rawseti(-2, i + 1); }
    }

    static void pushList(LuaState L, ArrayList<Integer> ids) {
        L.lua_createtable(ids.size(), 0);
        for (int i = 0; i < ids.size(); i++) { L.lua_pushnumber(ids.get(i)); L.lua_rawseti(-2, i + 1); }
    }

    static int index(LuaState L, Object value, int size) {
        if (!(value instanceof Double d)) { L.luaL_error("Control point index out of range"); return 0; }
        if (!Double.isFinite(d) || d != Math.rint(d)) { L.luaL_error("Control point index out of range"); return 0; }
        int index = d.intValue();
        if (index < 1 || index > size) { L.luaL_error("Control point index out of range"); return 0; }
        return index - 1;
    }

    static boolean charge(Mesh mesh, long bytes) {
        Book book = BOOKS.get(mesh.env);
        if (book == null || used(book) + bytes > cap(mesh.env)) return false;
        mesh.accounted += bytes;
        return true;
    }

    static int live(ArrayList<Slot> list) {
        int n = 0;
        for (Slot s : list) if (!s.dead) n++;
        return n;
    }

    static int liveFaces(Mesh mesh) {
        int n = 0;
        for (Face f : mesh.faces) if (!f.dead) n++;
        return n;
    }

    static boolean shares(int[] a, int[] b) {
        for (int x : a) for (int y : b) if (x != 0 && x == y) return true;
        return false;
    }

    static boolean unsupported(String key) {
        if (key == null) return false;
        return key.contains("Projected") || key.contains("Skin") || key.contains("Bone") || key.contains("Facs") || key.contains("FACS");
    }

    static String typeName(Object o) {
        if (o instanceof Userdata u) {
            if (u.data instanceof Img) return "EditableImage";
            if (u.data instanceof Mesh) return "EditableMesh";
            if (u.data instanceof Control) return "Path2DControlPoint";
            if (u.data instanceof Instance i) return i.className();
        }
        return o == null ? "nil" : "userdata";
    }

    static RbxVector2 finite2(LuaState L, int idx) {
        RbxVector2 v = RbxVector2.check(L, idx);
        if (!Float.isFinite(v.x) || !Float.isFinite(v.y)) L.luaL_error("Coordinate is not finite");
        return v;
    }

    static LuaVector finite3(LuaState L, int idx) {
        LuaVector v = RbxVector3.check(L, idx);
        if (!Float.isFinite(v.x) || !Float.isFinite(v.y) || !Float.isFinite(v.z)) L.luaL_error("Coordinate is not finite");
        return v;
    }

    static boolean integral(float v) {
        return Float.isFinite(v) && v == Math.rint(v);
    }

    static int pixel(LuaState L, float v, String what) {
        if (!integral(v)) L.luaL_error("%s must be a finite integer", what);
        return (int) v;
    }

    static int chan(double v) {
        return (int) Math.round(Math.clamp(v, 0, 1) * 255);
    }

    static double unit(LuaState L, int idx, String what) {
        double v = L.luaL_checknumber(idx);
        if (!Double.isFinite(v)) L.luaL_error("%s is not finite", what);
        return Math.clamp(v, 0, 1);
    }

    static float alpha(LuaState L, int idx) {
        double v = L.luaL_checknumber(idx);
        if (!Double.isFinite(v) || v < 0 || v > 1) L.luaL_error("Color alpha must be between 0 and 1");
        return (float) v;
    }

    static int combine(LuaState L, int idx, int def) {
        if (L.lua_isnoneornil(idx)) return def;
        RbxEnumItem item = RbxEnumItem.from(L.luaA_toobject(idx));
        if (item == null || !"ImageCombineType".equals(item.enumName)) L.luaL_error("Expected ImageCombineType");
        return switch (item.name) {
            case "Overwrite" -> 2;
            case "Add" -> 3;
            case "Multiply" -> 4;
            case "NormalMapBlend" -> 6;
            case "Subtract" -> 7;
            default -> 5;
        };
    }

    static boolean aliasing(LuaState L, int idx) {
        if (L.lua_isnoneornil(idx)) return true;
        RbxEnumItem item = RbxEnumItem.from(L.luaA_toobject(idx));
        if (item == null || !"AntiAliasing".equals(item.enumName)) L.luaL_error("Expected AntiAliasing");
        return "Enabled".equals(item.name);
    }

    static boolean pixelated(LuaState L, int idx) {
        RbxEnumItem item = RbxEnumItem.from(L.luaA_toobject(idx));
        if (item == null || !"ResamplerMode".equals(item.enumName)) L.luaL_error("Expected ResamplerMode");
        return "Pixelated".equals(item.name);
    }

    static Object prop(Instance s, String name) {
        Object v = s.gen.get(name);
        if (v == null) {
            Object member = s.cls.member(name);
            if (member instanceof ClassDesc.Property p) v = p.getter.get(s.env, s);
        }
        if (v instanceof Userdata u) return u.data;
        return v;
    }

    static boolean boolProp(Instance s, String name) {
        return Boolean.TRUE.equals(prop(s, name));
    }

    static double num(Object v, double def) {
        return v instanceof Number n ? n.doubleValue() : def;
    }

    static double dist(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
        double t = len <= 1e-12 ? 0 : Math.clamp(((px - ax) * dx + (py - ay) * dy) / len, 0, 1);
        return Math.hypot(px - (ax + dx * t), py - (ay + dy * t));
    }

    static boolean inside(double px, double py, RbxVector2 a, RbxVector2 b, RbxVector2 c) {
        double c1 = (b.x - a.x) * (py - a.y) - (b.y - a.y) * (px - a.x);
        double c2 = (c.x - b.x) * (py - b.y) - (c.y - b.y) * (px - b.x);
        double c3 = (a.x - c.x) * (py - c.y) - (a.y - c.y) * (px - c.x);
        return (c1 >= 0 && c2 >= 0 && c3 >= 0) || (c1 <= 0 && c2 <= 0 && c3 <= 0);
    }

    static boolean hit(float ox, float oy, float oz, float dx, float dy, float dz, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float[] out) {
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az, e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float px = dy * e2z - dz * e2y, py = dz * e2x - dx * e2z, pz = dx * e2y - dy * e2x;
        float det = e1x * px + e1y * py + e1z * pz;
        if (Math.abs(det) < 1e-8f) return false;
        float inv = 1f / det, tx = ox - ax, ty = oy - ay, tz = oz - az;
        float u = (tx * px + ty * py + tz * pz) * inv;
        if (u < 0 || u > 1) return false;
        float qx = ty * e1z - tz * e1y, qy = tz * e1x - tx * e1z, qz = tx * e1y - ty * e1x;
        float v = (dx * qx + dy * qy + dz * qz) * inv;
        if (v < 0 || u + v > 1) return false;
        float t = (e2x * qx + e2y * qy + e2z * qz) * inv;
        if (t < 0) return false;
        out[0] = t; out[1] = u; out[2] = v;
        return true;
    }

    static float[] closestTri(float px, float py, float pz, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz) {
        float abx = bx - ax, aby = by - ay, abz = bz - az, acx = cx - ax, acy = cy - ay, acz = cz - az, apx = px - ax, apy = py - ay, apz = pz - az;
        float d1 = abx * apx + aby * apy + abz * apz, d2 = acx * apx + acy * apy + acz * apz;
        if (d1 <= 0 && d2 <= 0) return pack(ax, ay, az, px, py, pz);
        float bpx = px - bx, bpy = py - by, bpz = pz - bz, d3 = abx * bpx + aby * bpy + abz * bpz, d4 = acx * bpx + acy * bpy + acz * bpz;
        if (d3 >= 0 && d4 <= d3) return pack(bx, by, bz, px, py, pz);
        float vc = d1 * d4 - d3 * d2;
        if (vc <= 0 && d1 >= 0 && d3 <= 0) { float v = d1 / (d1 - d3); return pack(ax + abx * v, ay + aby * v, az + abz * v, px, py, pz); }
        float cpx = px - cx, cpy = py - cy, cpz = pz - cz, d5 = abx * cpx + aby * cpy + abz * cpz, d6 = acx * cpx + acy * cpy + acz * cpz;
        if (d6 >= 0 && d5 <= d6) return pack(cx, cy, cz, px, py, pz);
        float vb = d5 * d2 - d1 * d6;
        if (vb <= 0 && d2 >= 0 && d6 <= 0) { float w = d2 / (d2 - d6); return pack(ax + acx * w, ay + acy * w, az + acz * w, px, py, pz); }
        float va = d3 * d6 - d5 * d4;
        if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
            float w = (d4 - d3) / ((d4 - d3) + (d5 - d6));
            return pack(bx + (cx - bx) * w, by + (cy - by) * w, bz + (cz - bz) * w, px, py, pz);
        }
        float denom = 1f / (va + vb + vc), v = vb * denom, w = vc * denom;
        return pack(ax + abx * v + acx * w, ay + aby * v + acy * w, az + abz * v + acz * w, px, py, pz);
    }

    static float[] pack(float x, float y, float z, float px, float py, float pz) {
        float dx = x - px, dy = y - py, dz = z - pz;
        return new float[] {x, y, z, dx * dx + dy * dy + dz * dz};
    }

    static final class Payload {
        String error;
        int w;
        int h;
        byte[] pixels;
        Mesh mesh;
    }

    static final class AssetFailure extends RuntimeException {
        AssetFailure(String message) { super(message); }
    }

    static int defer(RbxEnv env, LuaState L, java.util.function.Supplier<Object[]> body) {
        if (L.lua_isyieldable() == 0) L.luaL_error("attempt to yield across metamethod/C-call boundary");
        Book book = BOOKS.get(env);
        if (book == null || book.inflight >= MAX_INFLIGHT) L.luaL_error("Editable asset request limit reached");
        int epoch = book.epoch;
        book.inflight++;
        LuaState T = L;
        boolean[] once = {false};
        env.post(() -> finish(env, T, epoch, once, null, body));
        return L.lua_yield(0);
    }

    static int submit(RbxEnv env, LuaState L, String fallback, java.util.function.Supplier<Payload> work, java.util.function.Function<Payload, Object[]> apply) {
        if (L.lua_isyieldable() == 0) L.luaL_error("attempt to yield across metamethod/C-call boundary");
        Book book = BOOKS.get(env);
        if (book == null || book.inflight >= MAX_INFLIGHT) L.luaL_error("Editable asset request limit reached");
        int epoch = book.epoch;
        book.inflight++;
        LuaState T = L;
        boolean[] once = {false};
        try {
            FxAssets.EXECUTOR.execute(() -> {
                Payload payload;
                try {
                    payload = work.get();
                } catch (RuntimeException ex) {
                    payload = new Payload();
                    payload.error = fallback;
                }
                Payload got = payload;
                env.post(() -> finish(env, T, epoch, once, got, () -> {
                    if (got.error != null) throw new AssetFailure(got.error);
                    return apply.apply(got);
                }));
            });
        } catch (RejectedExecutionException ex) {
            if (book.inflight > 0) book.inflight--;
            L.luaL_error("Editable asset request limit reached");
        }
        return L.lua_yield(0);
    }

    static void finish(RbxEnv env, LuaState T, int epoch, boolean[] once, Payload payload, java.util.function.Supplier<Object[]> body) {
        if (once[0]) return;
        once[0] = true;
        Book book = BOOKS.get(env);
        if (book != null && book.epoch == epoch && book.inflight > 0) book.inflight--;
        if (book == null || book.epoch != epoch || !alive(env, T)) {
            if (payload != null && payload.mesh != null && !payload.mesh.owned) dropMesh(payload.mesh);
            return;
        }
        try {
            Object[] values = body.get();
            if (!alive(env, T)) {
                if (payload != null && payload.mesh != null && payload.mesh.holders <= 0) dropMesh(payload.mesh);
                return;
            }
            env.scheduler.resumeWith(T, values);
        } catch (AssetFailure ex) {
            if (payload != null && payload.mesh != null && payload.mesh.holders <= 0) dropMesh(payload.mesh);
            if (alive(env, T)) env.scheduler.resumeError(T, ex.getMessage());
        } catch (com.roblocraft.luau.vm.LuaException ex) {
            String msg = T.lua_gettop() > 0 ? T.lua_tostring(-1) : null;
            T.lua_settop(0);
            if (payload != null && payload.mesh != null && payload.mesh.holders <= 0) dropMesh(payload.mesh);
            if (alive(env, T)) env.scheduler.resumeError(T, msg == null || msg.isEmpty() ? "Failed to load image data" : msg);
        } catch (RuntimeException ex) {
            if (payload != null && payload.mesh != null && payload.mesh.holders <= 0) dropMesh(payload.mesh);
            if (alive(env, T)) env.scheduler.resumeError(T, ex.getMessage() == null ? "Failed to load image data" : ex.getMessage());
        }
    }

    static boolean alive(RbxEnv env, LuaState T) {
        if (env.closed || T == null || T.status != Lua.LUA_YIELD) return false;
        Scheduler.ThreadInfo info = env.scheduler.threads.get(T);
        return info != null && !info.cancelled;
    }

    static Payload decodeImage(RbxEnv env, long id) {
        Payload payload = new Payload();
        if (id <= 0) {
            payload.error = "Invalid Content";
            return payload;
        }
        AvatarPipeline pipe = pipeline(env);
        if (pipe == null) {
            payload.error = "Failed to load image data";
            return payload;
        }
        byte[] data;
        try {
            data = pipe.model(id);
        } catch (AvatarHttp.HttpError e) {
            payload.error = e.status == 401 || e.status == 403
                ? "The experience does not have access permission to asset id " + id
                : "Failed to load image data";
            return payload;
        } catch (IOException e) {
            payload.error = "Failed to load image data";
            return payload;
        }
        BufferedImage decoded;
        try {
            decoded = AvatarPipeline.image(data);
        } catch (IOException e) {
            payload.error = "Failed to load texture, unexpected format";
            return payload;
        }
        if (decoded.getWidth() > MAX_DIM || decoded.getHeight() > MAX_DIM) {
            payload.error = "EditableImage exceeds the 1024 dimension limit";
            return payload;
        }
        payload.w = decoded.getWidth();
        payload.h = decoded.getHeight();
        payload.pixels = new byte[payload.w * payload.h * 4];
        for (int y = 0; y < payload.h; y++) for (int x = 0; x < payload.w; x++) {
            int argb = decoded.getRGB(x, y);
            int i = (y * payload.w + x) * 4;
            payload.pixels[i] = (byte) ((argb >>> 16) & 255);
            payload.pixels[i + 1] = (byte) ((argb >>> 8) & 255);
            payload.pixels[i + 2] = (byte) (argb & 255);
            payload.pixels[i + 3] = (byte) ((argb >>> 24) & 255);
        }
        return payload;
    }

    static Payload decodeMesh(RbxEnv env, long id, boolean fixed) {
        Payload payload = new Payload();
        if (id <= 0) {
            payload.error = "Invalid Content";
            return payload;
        }
        AvatarPipeline pipe = pipeline(env);
        if (pipe == null) {
            payload.error = "Failed to load mesh asset.";
            return payload;
        }
        byte[] data;
        try {
            data = pipe.model(id);
        } catch (AvatarHttp.HttpError e) {
            payload.error = e.status == 401 || e.status == 403
                ? "The experience does not have access permission to asset id " + id
                : "Failed to load mesh asset.";
            return payload;
        } catch (IOException e) {
            payload.error = "Failed to load mesh asset.";
            return payload;
        }
        RbxMesh parsed;
        try {
            parsed = RbxMesh.parse(data);
        } catch (IOException e) {
            payload.error = "Failed to load mesh asset.";
            return payload;
        }
        Mesh mesh = meshFromParsed(env, parsed, fixed);
        if (mesh == null) {
            payload.error = "EditableMesh exceeds the documented vertex or triangle limit";
            return payload;
        }
        payload.mesh = mesh;
        return payload;
    }

    static AvatarPipeline pipeline(RbxEnv env) {
        Book book = BOOKS.get(env);
        if (book == null || env.assetGameDirectory == null) return null;
        AvatarPipeline ready = book.pipeline;
        if (ready != null) return ready;
        synchronized (book.pipeLock) {
            if (book.pipeline != null) return book.pipeline;
            if (BOOKS.get(env) != book) return null;
            book.pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(env.assetGameDirectory), Inserts.key(env));
            return book.pipeline;
        }
    }

    static NpcClasses.MeshPart makeMeshPart(RbxEnv env, Mesh mesh, String uri, Map<String, Object> options) {
        Instance created = env.create("MeshPart");
        if (!(created instanceof NpcClasses.MeshPart part)) throw new AssetFailure("Failed to load mesh asset.");
        link(env, part, mesh);
        if (uri != null) {
            part.meshId = uri;
            part.changed("MeshId");
        }
        sizeTo(part, boundsOf(stream(mesh)));
        if (options != null) for (var e : options.entrySet()) {
            Object member = part.cls.member(e.getKey());
            if (member instanceof ClassDesc.Property p && p.setter != null) p.setter.set(env, part, e.getValue());
        }
        return part;
    }

    static Map<String, Object> readOptions(RbxEnv env, LuaState L, int idx) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (L.lua_isnoneornil(idx)) return out;
        if (!L.lua_istable(idx)) L.luaL_error("Expected dictionary");
        ClassDesc cls = env.cls("MeshPart");
        L.lua_pushnil();
        while (L.lua_next(idx) != 0) {
            if (L.lua_type(-2) == Lua.LUA_TSTRING && cls != null) {
                String key = L.lua_tostring(-2);
                Object member = cls.member(key);
                if (member instanceof ClassDesc.Property p && p.setter != null && p.converter != null)
                    out.put(key, p.converter.convert(env, p.name, L.luaA_toobject(-1)));
            }
            L.lua_pop(1);
        }
        return out;
    }

    static void sweep(Book book) {
        Hold hold;
        while ((hold = (Hold) book.gone.poll()) != null) {
            book.holds.remove(hold);
            if (!hold.live) continue;
            hold.live = false;
            releaseHolder(hold.mesh);
        }
    }

    static float[] meshFromPart(Instance part) {
        Object header = part.getAttribute(MESH_ATTR);
        if (!(header instanceof String text)) return null;
        synchronized (VIEWS) {
            View cached = VIEWS.get(part);
            if (cached != null && text.equals(cached.header)) return cached.data;
        }
        float[] decoded = text.startsWith("v2,") ? meshFromAttribute(text) : text.startsWith("v3,") ? meshFromChunks(part, text) : null;
        if (!finiteStream(decoded)) return null;
        synchronized (VIEWS) {
            View view = new View();
            view.header = text;
            view.data = decoded;
            VIEWS.put(part, view);
        }
        return decoded;
    }

    static float[] meshFromChunks(Instance part, String header) {
        String[] bits = header.split(",");
        if (bits.length != 4) return null;
        int rev, count, floats;
        try {
            rev = Integer.parseInt(bits[1]);
            count = Integer.parseInt(bits[2]);
            floats = Integer.parseInt(bits[3]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (rev < 0 || count < 1 || count > 48 || floats <= 0 || floats > 720_000 || floats % 36 != 0 || floats / 36 > MAX_TRIANGLES) return null;
        int bytes = floats * 4;
        String[] encoded = new String[count];
        int sum = 0;
        for (int i = 0; i < count; i++) {
            Object value = part.getAttribute(MESH_ATTR + "_" + i);
            if (!(value instanceof String chunk)) return null;
            String prefix = "v3c," + rev + "," + i + ",";
            if (!chunk.startsWith(prefix) || chunk.length() > prefix.length() + 130_000) return null;
            String b64 = chunk.substring(prefix.length());
            int n = b64Length(b64);
            if (n < 0 || sum > bytes - n) return null;
            sum += n;
            encoded[i] = b64;
        }
        if (sum != bytes) return null;
        byte[] raw = new byte[bytes];
        int at = 0;
        try {
            for (String b64 : encoded) {
                byte[] piece = Base64.getDecoder().decode(b64);
                if (at + piece.length > raw.length) return null;
                System.arraycopy(piece, 0, raw, at, piece.length);
                at += piece.length;
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (at != bytes) return null;
        float[] out = new float[floats];
        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < floats; i++) out[i] = buf.getFloat();
        return finiteStream(out) ? out : null;
    }

    static int b64Length(String s) {
        int n = s.length();
        if (n == 0 || (n & 3) != 0) return -1;
        int pad = 0;
        if (s.charAt(n - 1) == '=') pad++;
        if (n > 1 && s.charAt(n - 2) == '=') pad++;
        return n / 4 * 3 - pad;
    }

    static void guardCall(LuaState L, String type, String name) {
        if (name == null || !ParallelLuau.isParallel(L)) return;
        if (!"S".equals(safety(type, name, 'F'))) L.luaL_error("Function %s.%s is not safe to call in parallel", type, name);
    }

    static void guardRead(LuaState L, String type, String name) {
        if (name == null || !ParallelLuau.isParallel(L)) return;
        if ("U".equals(safety(type, name, 'P'))) L.luaL_error("Property %s.%s is not safe to read in parallel", type, name);
    }

    static String safety(String type, String name, char kind) {
        return SAFETY.get(type + "\0" + name + "\0" + kind);
    }

    static Map<String, String> loadSafety() {
        HashMap<String, String> map = new HashMap<>();
        try (InputStream in = EditableAssets.class.getResourceAsStream("/assets/roblocraft/luau/threadsafety.tsv")) {
            if (in == null) throw new IllegalStateException("missing threadsafety.tsv");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                int a = line.indexOf('\t');
                int b = line.indexOf('\t', a + 1);
                int c = line.indexOf('\t', b + 1);
                if (a < 0 || b < 0 || c < 0) continue;
                map.put(line.substring(0, a) + "\0" + line.substring(a + 1, b) + "\0" + line.charAt(b + 1), line.substring(c + 1));
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return map;
    }
}
