package com.roblocraft.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.client.NpcClient;
import com.roblocraft.parts.PhysicsPartEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Set;

public final class MeshInstances {
    private static final int TINT_UNKNOWN = 0, TINT_PART = 1, TINT_FIXED = 2;
    private static final int FLOATS = 20, STRIDE = FLOATS * 4, VERTEX_BYTES = 24, CHANGE_SETTLE = 100, KEY_VISITS = 2, LIGHT_REFRESH = 1200;
    private static final long GEOMETRY_LIMIT = 768L << 20, MIN_BUDGET = 4_000_000L, MAX_BUDGET = 250_000_000L;
    private static final String[] SAMPLERS = {"Sampler0", "Sampler1", "Sampler2", "Sampler3", "Sampler4", "Sampler5", "Sampler6", "Sampler7", "Sampler8", "Sampler9", "Sampler10", "Sampler11"};
    private static final String[] INSTANCE_ATTRIBUTES = {"InstancePosition", "InstanceRotation", "InstanceSize", "InstanceColor", "InstanceLight"};
    private static final IdentityHashMap<float[], Geometry> PLAIN = new IdentityHashMap<>(), TILED = new IdentityHashMap<>();
    private static final IdentityHashMap<RenderType, TypeGroup> PLAIN_TYPES = new IdentityHashMap<>(), TILED_TYPES = new IdentityHashMap<>();
    private static final ArrayList<TypeGroup> ORDER = new ArrayList<>(), TRANSLUCENT = new ArrayList<>();
    private static final Comparator<Entry> FAR_FIRST = (a, b) -> Float.compare(b.dist, a.dist);
    private static final Comparator<TypeGroup> FARTHEST_TYPE = (a, b) -> Float.compare(b.sorted.get(0).dist, a.sorted.get(0).dist);
    private static final ArrayList<PhysicsPartEntity> QUEUE = new ArrayList<>();
    private static final Set<PhysicsPartEntity> QUEUED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final ArrayList<Entry> LIGHTS = new ArrayList<>();
    private static final Capture CAPTURE = new Capture();
    private static final PoseStack POSES = new PoseStack();
    private static final VertexConsumer NO_VERTICES = new VertexConsumer() {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    };
    private static final MultiBufferSource REJECT = type -> { CAPTURE.rejected = true; return NO_VERTICES; };
    private static FloatBuffer floats = MemoryUtil.memAllocFloat(FLOATS * 1024);
    private static int instanceBuffer, cursor, entries, visible, translucentVisible;
    private static long geometryBytes, lastFrame;
    private static boolean drawnThisFrame;
    private static int refusedDraw, refusedKind, refusedCalls, refusedType, refusedRoom;

    private MeshInstances() {}

    public static final class Entry {
        final PhysicsPartEntity part;
        final float[] data = new float[FLOATS];
        Group group;
        Geometry geometry;
        float alpha = .99f, dist;
        int index, key, rawLight, visits, dataVersion = Integer.MIN_VALUE;
        long lightAt;
        double x, y, z, px, py, pz, span, bx, by, bz;
        float reach;
        AABB box;
        boolean loading, flowing, hadLook, skinned;
        float ox, oy, oz, tintR, tintG, tintB;
        int tint, shown, skinVersion;
        Entry(PhysicsPartEntity part) { this.part = part; }
    }

    private static final class Geometry {
        final int vao, vbo;
        final boolean owned;
        int vertices;
        long bytes;
        final int[] instance = new int[INSTANCE_ATTRIBUTES.length];
        int program = -1;
        Geometry(int vao, int vbo, int vertices, long bytes, boolean owned) { this.vao = vao; this.vbo = vbo; this.vertices = vertices; this.bytes = bytes; this.owned = owned; }
    }

    private static final class Group {
        final TypeGroup type;
        final Geometry geometry;
        final ArrayList<Entry> members = new ArrayList<>();
        int first, count, flowingCount;
        double bx, by, bz;
        float reach;
        boolean boundsDirty = true;
        Group(TypeGroup type, Geometry geometry) { this.type = type; this.geometry = geometry; }
        void updateBounds() {
            boundsDirty = false;
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
            for (int i = 0, n = members.size(); i < n; i++) {
                var e = members.get(i);
                double r = e.reach;
                if (e.bx - r < minX) minX = e.bx - r;
                if (e.by - r < minY) minY = e.by - r;
                if (e.bz - r < minZ) minZ = e.bz - r;
                if (e.bx + r > maxX) maxX = e.bx + r;
                if (e.by + r > maxY) maxY = e.by + r;
                if (e.bz + r > maxZ) maxZ = e.bz + r;
            }
            bx = (minX + maxX) * .5; by = (minY + maxY) * .5; bz = (minZ + maxZ) * .5;
            double dx = maxX - bx, dy = maxY - by, dz = maxZ - bz;
            reach = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    private static final class TypeGroup {
        final RenderType type;
        final boolean tiled;
        final IdentityHashMap<Geometry, Group> byGeometry = new IdentityHashMap<>();
        final ArrayList<Group> groups = new ArrayList<>();
        final ArrayList<Entry> sorted = new ArrayList<>();
        final boolean translucent;
        int visible, first;
        TypeGroup(RenderType type, boolean tiled) { this.type = type; this.tiled = tiled; translucent = !RbxRender.opaque(type); }
    }

    private static final class Capture implements VertexLighting.MeshSink {
        RenderType type;
        float[] vertices;
        float r, g, b, alpha, lx, ly, lz, sx, sy, sz, tileX, tileY, tileZ, shiftU, shiftV;
        int calls;
        boolean rejected, tiled;
        void reset() { type = null; vertices = null; calls = 0; rejected = false; tiled = false; tileX = tileY = tileZ = shiftU = shiftV = 0; }
        @Override public void mesh(float[] vertices, RenderType type, PoseStack.Pose pose, float r, float g, float b, float alpha) {
            calls++;
            if (!RbxRender.translucent(type) && (alpha < .999f || !RbxRender.opaque(type))) { rejected = true; return; }
            var m = pose.pose();
            this.type = type; this.vertices = vertices; this.r = r; this.g = g; this.b = b; this.alpha = alpha;
            lx = m.m30(); ly = m.m31(); lz = m.m32(); sx = m.m00(); sy = m.m11(); sz = m.m22();
        }
    }

    public static void tiles(boolean usable, float tileX, float tileY, float tileZ, float shiftU, float shiftV) {
        var c = CAPTURE;
        if (!usable) { c.rejected = true; return; }
        c.tiled = true; c.tileX = tileX; c.tileY = tileY; c.tileZ = tileZ; c.shiftU = shiftU; c.shiftV = shiftV;
    }

    static void initialize() {
        WorldRenderEvents.AFTER_ENTITIES.register(MeshInstances::afterEntities);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> closeGeometry());
    }

    static boolean offer(PhysicsPartEntity part, long time, PhysicsPartRenderer renderer) {
        if (!StaticParts.meshMode()) return false;
        if (QUEUED.contains(part)) return true;
        boolean settled = still(part, time) && time - part.clientMeshChanged >= CHANGE_SETTLE;
        if (!settled && part.clientFlow instanceof Entry flow) return flowing(part, flow, renderer, time);
        if (part.netown.owned || part.netown.streamed || part.avatarPart() >= 0) return false;
        if (!settled && !flows(part)) return false;
        if (!renderer.meshEligible(part) || NpcClient.meshKey(part) == part.clientMeshReject) return false;
        QUEUED.add(part);
        QUEUE.add(part);
        return true;
    }

    static boolean verify(PhysicsPartEntity part, Entry entry, PhysicsPartRenderer renderer, long time) {
        if (!StaticParts.meshMode()) return false;
        boolean place = com.roblocraft.luau.client.VisualLighting.placeMaterials();
        if (!place) {
            int raw = renderer.rawLight(part);
            if (raw != entry.rawLight || time - entry.lightAt > LIGHT_REFRESH + (part.getId() & 1023)) {
                entry.rawLight = raw;
                entry.lightAt = time;
                LIGHTS.add(entry);
            }
        }
        boolean hasLook = ClientParts.of(part) != null;
        boolean changed = entry.loading || hasLook != entry.hadLook || hasLook || part.dataVersion != entry.dataVersion;
        if (changed || ++entry.visits >= 32) {
            entry.visits = 0;
            entry.dataVersion = part.dataVersion;
            entry.hadLook = hasLook;
            if (!renderer.meshEligible(part)) return false;
            if (NpcClient.meshKey(part) != entry.key || entry.shown != NpcClient.partRgb(part) && !recolor(part, entry)) {
                if (!entry.loading) part.clientMeshChanged = time;
                return false;
            }
        }
        return true;
    }

    private static boolean flows(PhysicsPartEntity part) {
        var look = ClientParts.of(part);
        return (look == null || look.batched()) && !part.isPassenger() && part.getPassengers().isEmpty();
    }

    private static boolean still(PhysicsPartEntity part, long time) {
        if (!StaticParts.settled(part, time) || NpcClient.characterPart(part) || NpcClient.isSkinnedWrap(part)) return false;
        var look = ClientParts.of(part);
        return look == null || !look.posed();
    }

    private static boolean flowing(PhysicsPartEntity part, Entry entry, PhysicsPartRenderer renderer, long time) {
        if (part.netown.owned || part.netown.streamed || !flows(part)) { drop(part); return false; }
        if (!com.roblocraft.luau.client.VisualLighting.placeMaterials()) {
            int raw = renderer.rawLight(part);
            if (raw != entry.rawLight) { entry.rawLight = raw; entry.lightAt = time; LIGHTS.add(entry); }
        }
        boolean hasLook = ClientParts.of(part) != null;
        boolean changed = entry.loading || hasLook != entry.hadLook || hasLook || part.dataVersion != entry.dataVersion;
        if (changed || ++entry.visits >= KEY_VISITS) {
            entry.visits = 0;
            entry.dataVersion = part.dataVersion;
            entry.hadLook = hasLook;
            if (!renderer.meshEligible(part)) { drop(part); return false; }
            if (NpcClient.meshKey(part) != entry.key || entry.shown != NpcClient.partRgb(part) && !recolor(part, entry)) { drop(part); return false; }
        }
        return true;
    }

    static void drop(PhysicsPartEntity part) {
        if (!(part.clientFlow instanceof Entry entry)) return;
        part.clientFlow = null;
        remove(entry);
    }

    private static final org.joml.Vector3d CENTER = new org.joml.Vector3d();
    private static final org.joml.Quaternionf TURN = new org.joml.Quaternionf();

    private static void pose(Entry entry) {
        var part = entry.part;
        if (entry.skinned) {
            float[] verts = NpcClient.refreshSkinnedWrap(part);
            int ver = NpcClient.skinVersion(part);
            if (verts != null && verts.length >= 8 && ver != entry.skinVersion) {
                updateGeometry(entry.geometry, verts, entry.group.type.tiled);
                entry.skinVersion = ver;
            }
        }
        PhysicsPartRenderer.drawPose(part, CENTER, TURN);
        var q = TURN;
        float lx = entry.ox, ly = entry.oy, lz = entry.oz;
        float tx = 2 * (q.y * lz - q.z * ly), ty = 2 * (q.z * lx - q.x * lz), tz = 2 * (q.x * ly - q.y * lx);
        entry.x = CENTER.x + lx + q.w * tx + q.y * tz - q.z * ty;
        entry.y = CENTER.y + ly + q.w * ty + q.z * tx - q.x * tz;
        entry.z = CENTER.z + lz + q.w * tz + q.x * ty - q.y * tx;
        float[] d = entry.data;
        d[4] = q.x; d[5] = q.y; d[6] = q.z; d[7] = q.w;
        var size = part.size();
        entry.bx = CENTER.x; entry.by = CENTER.y; entry.bz = CENTER.z;
        entry.reach = (float) (Math.sqrt(size.x * size.x + size.y * size.y + size.z * size.z) * .5 + .5);
    }

    static void remove(Entry entry) {
        var group = entry.group;
        if (group == null) return;
        var members = group.members;
        int last = members.size() - 1;
        var moved = members.get(last);
        members.set(entry.index, moved);
        moved.index = entry.index;
        members.remove(last);
        if (entry.flowing) group.flowingCount--;
        group.boundsDirty = true;
        entry.group = null;
        entries--;
        if (entry.geometry != null && entry.geometry.owned && members.isEmpty()) {
            group.type.byGeometry.remove(entry.geometry);
            group.type.groups.remove(group);
            GL30.glDeleteVertexArrays(entry.geometry.vao);
            GL15.glDeleteBuffers(entry.geometry.vbo);
            geometryBytes -= entry.geometry.bytes;
        }
    }

    static void clear() {
        for (var type : ORDER) for (var group : type.groups) {
            for (var entry : group.members) { entry.group = null; if (entry.flowing) entry.part.clientFlow = null; }
            if (group.geometry.owned) {
                GL30.glDeleteVertexArrays(group.geometry.vao);
                GL15.glDeleteBuffers(group.geometry.vbo);
                geometryBytes -= group.geometry.bytes;
            }
        }
        ORDER.clear();
        TRANSLUCENT.clear();
        translucentVisible = 0;
        PLAIN_TYPES.clear();
        TILED_TYPES.clear();
        QUEUE.clear();
        QUEUED.clear();
        LIGHTS.clear();
        cursor = 0;
        entries = 0;
        visible = 0;
    }

    private static void closeGeometry() {
        clear();
        for (var map : java.util.List.of(PLAIN, TILED)) {
            for (var geometry : map.values()) {
                GL30.glDeleteVertexArrays(geometry.vao);
                GL15.glDeleteBuffers(geometry.vbo);
            }
            map.clear();
        }
        geometryBytes = 0;
    }

    private static void afterEntities(WorldRenderContext context) {
        if (VertexLighting.shadowPass()) return;
        long now = System.nanoTime();
        long frame = now - lastFrame;
        lastFrame = now;
        visible = 0;
        translucentVisible = 0;
        drawnThisFrame = false;
        if (!StaticParts.meshMode()) return;
        process(now, frame);
        collect(context);
        if (!StaticParts.deferred()) draw();
    }

    private static void process(long now, long frame) {
        var renderer = PhysicsPartRenderer.instance();
        if (renderer == null || QUEUE.isEmpty() && LIGHTS.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long time = level.getGameTime(), budget = Math.clamp(frame / 4, MIN_BUDGET, MAX_BUDGET);
        RbxRender.refresh();
        com.roblocraft.client.lighting.SunShade.unlimited = true;
        try {
            for (var entry : LIGHTS) if (entry.group != null) storeLight(entry, renderer.meshLight(entry.part, entry.rawLight));
            LIGHTS.clear();
            while (cursor < QUEUE.size() && System.nanoTime() - now < budget) {
                var part = QUEUE.get(cursor++);
                QUEUED.remove(part);
                if (part.isRemoved() || part.clientStatic != null || part.netown.owned || part.netown.streamed || !renderer.meshEligible(part)) continue;
                boolean settled = still(part, time) && time - part.clientMeshChanged >= CHANGE_SETTLE;
                if (!settled && (part.clientFlow != null || !flows(part))) continue;
                capture(part, renderer, time, !settled);
            }
        } finally {
            com.roblocraft.client.lighting.SunShade.unlimited = false;
        }
        if (cursor >= QUEUE.size()) { QUEUE.clear(); cursor = 0; }
        else if (cursor > 4096) { QUEUE.subList(0, cursor).clear(); cursor = 0; }
    }

    private static void capture(PhysicsPartEntity part, PhysicsPartRenderer renderer, long time, boolean flowing) {
        int key = NpcClient.meshKey(part);
        boolean loading = NpcClient.meshPending;
        var c = CAPTURE;
        c.reset();
        boolean drew;
        NpcClient.tintKnown = false;
        VertexLighting.meshSink = c;
        StaticParts.capturing(true);
        try {
            drew = renderer.captureMesh(part, POSES, REJECT);
        } catch (RuntimeException error) {
            drew = false;
        } finally {
            VertexLighting.meshSink = null;
            StaticParts.capturing(false);
        }
        boolean skinned = NpcClient.isSkinnedWrap(part);
        var geometry = !drew || c.rejected || c.calls != 1 || c.type == null ? null : skinned ? ownedGeometry(c.vertices, c.tiled) : geometry(c.vertices, c.tiled);
        if (geometry == null) {
            if (!drew) refusedDraw++; else if (c.rejected) refusedKind++; else if (c.calls != 1) refusedCalls++; else if (c.type == null) refusedType++; else refusedRoom++;
            part.clientMeshReject = key;
            return;
        }
        var types = c.tiled ? TILED_TYPES : PLAIN_TYPES;
        var type = types.get(c.type);
        if (type == null) { type = new TypeGroup(c.type, c.tiled); types.put(c.type, type); ORDER.add(type); }
        var group = type.byGeometry.get(geometry);
        if (group == null) { group = new Group(type, geometry); type.byGeometry.put(geometry, group); type.groups.add(group); }
        drop(part);
        var entry = new Entry(part);
        entry.geometry = geometry;
        entry.flowing = flowing;
        entry.skinned = skinned;
        entry.skinVersion = skinned ? NpcClient.skinVersion(part) : 0;
        entry.ox = c.lx; entry.oy = c.ly; entry.oz = c.lz;
        entry.alpha = Math.min(c.alpha, .99f);
        var q = part.rotation();
        float tx = 2 * (q.y * c.lz - q.z * c.ly), ty = 2 * (q.z * c.lx - q.x * c.lz), tz = 2 * (q.x * c.ly - q.y * c.lx);
        entry.x = part.getX() + c.lx + q.w * tx + q.y * tz - q.z * ty;
        entry.y = part.getY() + c.ly + q.w * ty + q.z * tx - q.x * tz;
        entry.z = part.getZ() + c.lz + q.w * tz + q.x * ty - q.y * tx;
        float[] d = entry.data;
        d[3] = c.tileX; d[4] = q.x; d[5] = q.y; d[6] = q.z; d[7] = q.w; d[8] = c.sx; d[9] = c.sy; d[10] = c.sz; d[11] = c.tileY;
        d[12] = byteColor(c.r); d[13] = byteColor(c.g); d[14] = byteColor(c.b); d[15] = c.tileZ; d[18] = c.shiftU; d[19] = c.shiftV;
        entry.rawLight = renderer.rawLight(part);
        entry.lightAt = time;
        storeLight(entry, renderer.meshLight(part, entry.rawLight));
        entry.box = part.getBoundingBoxForCulling().inflate(.5);
        entry.px = part.getX(); entry.py = part.getY(); entry.pz = part.getZ();
        double span = part.getBoundingBox().getSize();
        entry.span = Double.isNaN(span) ? 1 : span;
        entry.bx = (entry.box.minX + entry.box.maxX) * .5; entry.by = (entry.box.minY + entry.box.maxY) * .5; entry.bz = (entry.box.minZ + entry.box.maxZ) * .5;
        entry.reach = (float) (Math.sqrt(entry.box.getXsize() * entry.box.getXsize() + entry.box.getYsize() * entry.box.getYsize() + entry.box.getZsize() * entry.box.getZsize()) * .5);
        entry.key = key;
        entry.dataVersion = part.dataVersion;
        entry.hadLook = ClientParts.of(part) != null;
        entry.tint = !NpcClient.tintKnown ? TINT_UNKNOWN : NpcClient.tintFixed ? TINT_FIXED : TINT_PART;
        entry.tintR = NpcClient.tintR; entry.tintG = NpcClient.tintG; entry.tintB = NpcClient.tintB;
        entry.shown = NpcClient.partRgb(part);
        entry.loading = loading;
        entry.group = group;
        entry.index = group.members.size();
        group.members.add(entry);
        if (flowing) group.flowingCount++;
        group.boundsDirty = true;
        entries++;
        if (flowing) { part.clientFlow = entry; return; }
        part.clientStatic = entry;
        ClientEntities.staticChanged();
    }

    private static float byteColor(float value) { return (int) (Math.clamp(value, 0, 1) * 255) / 255f; }

    private static void storeLight(Entry entry, int light) {
        entry.data[16] = (light & 65535) + entry.alpha;
        entry.data[17] = light >>> 16;
    }

    private static ByteBuffer uploadScratch;

    private static ByteBuffer packVertices(float[] vertices, boolean tiled, int count) {
        int bytes = count * VERTEX_BYTES;
        if (uploadScratch == null || uploadScratch.capacity() < bytes) {
            if (uploadScratch != null) MemoryUtil.memFree(uploadScratch);
            uploadScratch = MemoryUtil.memAlloc(Math.max(bytes, 1 << 16));
        }
        ByteBuffer data = uploadScratch;
        data.clear();
        for (int triangle = 0; triangle + 23 < vertices.length; triangle += 24) {
            float rule = tiled ? tileRule(vertices, triangle) : 0;
            for (int corner = 0; corner < 3; corner++) {
                int i = triangle + corner * 8;
                data.putFloat(vertices[i]).putFloat(vertices[i + 1]).putFloat(vertices[i + 2]);
                data.putFloat(tiled ? rule : vertices[i + 3]).putFloat(tiled ? 0 : vertices[i + 4]);
                data.put(normalByte(vertices[i + 5])).put(normalByte(vertices[i + 6])).put(normalByte(vertices[i + 7])).put((byte) 0);
            }
        }
        data.flip();
        return data;
    }

    private static Geometry ownedGeometry(float[] vertices, boolean tiled) {
        int count = vertices.length / 8;
        long bytes = count * (long) VERTEX_BYTES;
        if (count == 0 || geometryBytes + bytes > GEOMETRY_LIMIT) return null;
        ByteBuffer data = packVertices(vertices, tiled, count);
        VertexBuffer.unbind();
        int vao = GL30.glGenVertexArrays(), vbo = GL15.glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_DYNAMIC_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        geometryBytes += bytes;
        return new Geometry(vao, vbo, count, bytes, true);
    }

    private static void updateGeometry(Geometry geometry, float[] vertices, boolean tiled) {
        int count = vertices.length / 8;
        if (count == 0) return;
        long bytes = count * (long) VERTEX_BYTES;
        ByteBuffer data = packVertices(vertices, tiled, count);
        VertexBuffer.unbind();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, geometry.vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_DYNAMIC_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        geometryBytes += bytes - geometry.bytes;
        geometry.vertices = count;
        geometry.bytes = bytes;
    }

    private static Geometry geometry(float[] vertices, boolean tiled) {
        var map = tiled ? TILED : PLAIN;
        var known = map.get(vertices);
        if (known != null) return known;
        int count = vertices.length / 8;
        long bytes = count * (long) VERTEX_BYTES;
        if (count == 0 || geometryBytes + bytes > GEOMETRY_LIMIT) return null;
        ByteBuffer data = packVertices(vertices, tiled, count);
        VertexBuffer.unbind();
        int vao = GL30.glGenVertexArrays(), vbo = GL15.glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        var created = new Geometry(vao, vbo, count, bytes, false);
        map.put(vertices, created);
        geometryBytes += bytes;
        return created;
    }

    private static byte normalByte(float value) { return (byte) ((int) (Math.clamp(value, -1, 1) * 127) & 255); }

    private static float tileRule(float[] v, int t) {
        float nx = v[t + 5] + v[t + 13] + v[t + 21], ny = v[t + 6] + v[t + 14] + v[t + 22], nz = v[t + 7] + v[t + 15] + v[t + 23];
        float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        if (ay >= ax && ay >= az) return ny >= 0 ? 0 : 1;
        if (az >= ax) return nz >= 0 ? 2 : 3;
        return nx >= 0 ? 4 : 5;
    }

    private static final org.joml.FrustumIntersection VIEW = new org.joml.FrustumIntersection();
    private static final org.joml.Matrix4f VIEW_PROJ = new org.joml.Matrix4f();

    private static void collect(WorldRenderContext context) {
        if (entries == 0) return;
        var camera = context.camera().getPosition();
        var frustum = context.frustum();
        double cx = camera.x, cy = camera.y, cz = camera.z;
        if (floats.capacity() < entries * FLOATS) { MemoryUtil.memFree(floats); floats = MemoryUtil.memAllocFloat(entries * FLOATS * 2); }
        floats.clear();
        var options = Minecraft.getInstance().options;
        double far = 64 * Math.clamp(options.getEffectiveRenderDistance() / 8.0, 1.0, 2.5) * options.entityDistanceScaling().get();
        if (frustum != null) VIEW.set(VIEW_PROJ.set(context.projectionMatrix()).mul(context.positionMatrix()));
        int total = 0;
        for (var type : ORDER) {
            type.visible = 0;
            if (type.translucent) {
                total += sortTranslucent(type, frustum, cx, cy, cz, far, total);
                continue;
            }
            for (var group : type.groups) {
                group.first = total;
                var members = group.members;
                int n = members.size();
                if (n == 0) { group.count = 0; continue; }
                boolean testMembers = frustum != null;
                if (testMembers && group.flowingCount == 0 && n >= 2) {
                    if (group.boundsDirty) group.updateBounds();
                    int vis = VIEW.intersectSphere((float) (group.bx - cx), (float) (group.by - cy), (float) (group.bz - cz), group.reach);
                    if (vis == org.joml.FrustumIntersection.OUTSIDE) { group.count = 0; continue; }
                    if (vis == org.joml.FrustumIntersection.INSIDE) testMembers = false;
                }
                int count = 0;
                for (int i = 0; i < n; i++) {
                    var entry = members.get(i);
                    var part = entry.part;
                    if (entry.flowing) {
                        if (part.netown.owned || part.netown.streamed || part.hiddenBody()) continue;
                        pose(entry);
                        double ex = entry.x - cx, ey = entry.y - cy, ez = entry.z - cz;
                        if (!part.shouldRenderAtSqrDistance(ex * ex + ey * ey + ez * ez)) continue;
                        if (testMembers && !VIEW.testSphere((float) (entry.bx - cx), (float) (entry.by - cy), (float) (entry.bz - cz), entry.reach)) continue;
                    } else {
                        if (part.hiddenBody()) continue;
                        double ex = entry.px - cx, ey = entry.py - cy, ez = entry.pz - cz, limit = entry.span * far;
                        if (ex * ex + ey * ey + ez * ez >= limit * limit) continue;
                        if (testMembers && !VIEW.testSphere((float) (entry.bx - cx), (float) (entry.by - cy), (float) (entry.bz - cz), entry.reach)) continue;
                    }
                    float[] d = entry.data;
                    d[0] = (float) (entry.x - cx); d[1] = (float) (entry.y - cy); d[2] = (float) (entry.z - cz);
                    floats.put(d);
                    count++;
                }
                group.count = count;
                total += count;
                type.visible += count;
            }
        }
        floats.flip();
        visible = total;
    }

    private static int sortTranslucent(TypeGroup type, net.minecraft.client.renderer.culling.Frustum frustum, double cx, double cy, double cz, double far, int first) {
        var sorted = type.sorted;
        sorted.clear();
        type.first = first;
        for (var group : type.groups) {
            group.count = 0;
            var members = group.members;
            int n = members.size();
            if (n == 0) continue;
            boolean testMembers = frustum != null;
            if (testMembers && group.flowingCount == 0 && n >= 4) {
                if (group.boundsDirty) group.updateBounds();
                int vis = VIEW.intersectSphere((float) (group.bx - cx), (float) (group.by - cy), (float) (group.bz - cz), group.reach);
                if (vis == org.joml.FrustumIntersection.OUTSIDE) continue;
                if (vis == org.joml.FrustumIntersection.INSIDE) testMembers = false;
            }
            for (int i = 0; i < n; i++) {
                var entry = members.get(i);
                var part = entry.part;
                if (part.hiddenBody()) continue;
                double square;
                if (entry.flowing) {
                    if (part.netown.owned || part.netown.streamed) continue;
                    pose(entry);
                    double ex = entry.x - cx, ey = entry.y - cy, ez = entry.z - cz;
                    square = ex * ex + ey * ey + ez * ez;
                    if (!part.shouldRenderAtSqrDistance(square)) continue;
                } else {
                    double ex = entry.px - cx, ey = entry.py - cy, ez = entry.pz - cz, limit = entry.span * far;
                    square = ex * ex + ey * ey + ez * ez;
                    if (square >= limit * limit) continue;
                }
                if (testMembers && !VIEW.testSphere((float) (entry.bx - cx), (float) (entry.by - cy), (float) (entry.bz - cz), entry.reach)) continue;
                entry.dist = (float) square;
                sorted.add(entry);
            }
        }
        sorted.sort(FAR_FIRST);
        for (int i = 0, n = sorted.size(); i < n; i++) {
            var entry = sorted.get(i);
            float[] d = entry.data;
            d[0] = (float) (entry.x - cx); d[1] = (float) (entry.y - cy); d[2] = (float) (entry.z - cz);
            floats.put(d);
        }
        type.visible = sorted.size();
        translucentVisible += type.visible;
        return type.visible;
    }

    public static boolean pendingDeferred() { return StaticParts.deferred() && !drawnThisFrame && visible > 0; }

    public static boolean translucentPending() { return translucentVisible > 0; }

    public static void drawTranslucent() {
        if (translucentVisible == 0) return;
        translucentVisible = 0;
        draw();
        TRANSLUCENT.clear();
        for (var type : ORDER) if (type.translucent && type.visible > 0) TRANSLUCENT.add(type);
        TRANSLUCENT.sort(FARTHEST_TYPE);
        VertexBuffer.unbind();
        var modelView = RenderSystem.getModelViewMatrix();
        var projection = RenderSystem.getProjectionMatrix();
        var window = Minecraft.getInstance().getWindow();
        try {
            net.minecraft.client.renderer.ShaderInstance cachedShader = null;
            com.mojang.blaze3d.shaders.AbstractUniform uInst = null, uOrig = null;
            for (var type : TRANSLUCENT) {
                type.type.setupRenderState();
                var shader = RenderSystem.getShader();
                if (shader == null) { type.type.clearRenderState(); continue; }
                if (shader != cachedShader) { cachedShader = shader; uInst = shader.safeGetUniform("RbxInstanced"); uOrig = shader.safeGetUniform("RbxOrigin"); }
                shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, modelView, projection, window);
                for (int i = 0; i < SAMPLERS.length; i++) shader.setSampler(SAMPLERS[i], RenderSystem.getShaderTexture(i));
                uInst.set(type.tiled ? 3 : 2);
                uOrig.set(0f, 0f, 0f);
                shader.apply();
                int program = shader.getId();
                var sorted = type.sorted;
                for (int i = 0, n = sorted.size(), run; i < n; i += run) {
                    var geometry = sorted.get(i).geometry;
                    run = 1;
                    while (i + run < n && sorted.get(i + run).geometry == geometry) run++;
                    bind(geometry, program);
                    GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
                    long base = (type.first + i) * (long) STRIDE;
                    for (int a = 0; a < geometry.instance.length; a++) if (geometry.instance[a] >= 0) GL20.glVertexAttribPointer(geometry.instance[a], 4, GL11.GL_FLOAT, false, STRIDE, base + a * 16L);
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, geometry.vertices, run);
                }
                shader.clear();
                uInst.set(0);
                type.type.clearRenderState();
            }
        } finally {
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            VertexBuffer.unbind();
        }
    }

    public static void drawDeferred() {
        if (StaticParts.deferred()) draw();
    }

    private static int depthProgram, depthMvLoc, depthProjLoc, depthVao;
    private static boolean depthFailed;
    private static final float[] DEPTH_MAT = new float[16];

    private static boolean ensureDepthPrepass() {
        if (depthProgram != 0) return true;
        if (depthFailed) return false;
        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vs, "#version 150\nin vec3 Position;\nin vec4 InstancePosition;\nin vec4 InstanceRotation;\nin vec4 InstanceSize;\nuniform mat4 ModelViewMat;\nuniform mat4 ProjMat;\nvec3 partRotate(vec3 v, vec4 q){return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);}\nvoid main(){vec3 place = partRotate(Position * InstanceSize.xyz, InstanceRotation) + InstancePosition.xyz;gl_Position = ProjMat * ModelViewMat * vec4(place, 1.0);}");
        GL20.glCompileShader(vs);
        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fs, "#version 150\nvoid main(){}");
        GL20.glCompileShader(fs);
        if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == 0 || GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == 0) {
            GL20.glDeleteShader(vs); GL20.glDeleteShader(fs); depthFailed = true; return false;
        }
        int prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, vs); GL20.glAttachShader(prog, fs);
        GL20.glBindAttribLocation(prog, 0, "Position");
        GL20.glBindAttribLocation(prog, 1, "InstancePosition");
        GL20.glBindAttribLocation(prog, 2, "InstanceRotation");
        GL20.glBindAttribLocation(prog, 3, "InstanceSize");
        GL20.glLinkProgram(prog);
        GL20.glDeleteShader(vs); GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == 0) { GL20.glDeleteProgram(prog); depthFailed = true; return false; }
        depthProgram = prog;
        depthMvLoc = GL20.glGetUniformLocation(prog, "ModelViewMat");
        depthProjLoc = GL20.glGetUniformLocation(prog, "ProjMat");
        depthVao = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(depthVao);
        for (int i = 0; i < 4; i++) { GL20.glEnableVertexAttribArray(i); MovingParts.divisor(i, i == 0 ? 0 : 1); }
        GL30.glBindVertexArray(0);
        return true;
    }

    private static boolean depthPrepass(org.joml.Matrix4f modelView, org.joml.Matrix4f projection) {
        if (visible < 64 || !ensureDepthPrepass()) return false;
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        GL20.glUseProgram(depthProgram);
        modelView.get(DEPTH_MAT); GL20.glUniformMatrix4fv(depthMvLoc, false, DEPTH_MAT);
        projection.get(DEPTH_MAT); GL20.glUniformMatrix4fv(depthProjLoc, false, DEPTH_MAT);
        GL30.glBindVertexArray(depthVao);
        int lastCull = -1;
        for (var type : ORDER) {
            if (type.visible == 0 || type.translucent) continue;
            int mode = RbxRender.opaquePrepass(type.type);
            if (mode == 0) continue;
            if (mode != lastCull) {
                lastCull = mode;
                if (mode == 2) RenderSystem.enableCull(); else RenderSystem.disableCull();
            }
            for (var group : type.groups) {
                if (group.count == 0) continue;
                var geometry = group.geometry;
                GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, geometry.vbo);
                GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, VERTEX_BYTES, 0L);
                GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
                long base = group.first * (long) STRIDE;
                GL20.glVertexAttribPointer(1, 4, GL11.GL_FLOAT, false, STRIDE, base);
                GL20.glVertexAttribPointer(2, 4, GL11.GL_FLOAT, false, STRIDE, base + 16L);
                GL20.glVertexAttribPointer(3, 4, GL11.GL_FLOAT, false, STRIDE, base + 32L);
                GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, geometry.vertices, group.count);
            }
        }
        GL20.glUseProgram(0);
        GL30.glBindVertexArray(0);
        RenderSystem.enableCull();
        RenderSystem.colorMask(true, true, true, true);
        return true;
    }

    private static void draw() {
        if (drawnThisFrame || visible == 0) return;
        drawnThisFrame = true;
        VertexBuffer.unbind();
        if (instanceBuffer == 0) instanceBuffer = GL15.glGenBuffers();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, floats, GL15.GL_STREAM_DRAW);
        var modelView = RenderSystem.getModelViewMatrix();
        var projection = RenderSystem.getProjectionMatrix();
        var window = Minecraft.getInstance().getWindow();
        boolean prepassed = depthPrepass(modelView, projection);
        try {
            net.minecraft.client.renderer.ShaderInstance cachedShader = null;
            com.mojang.blaze3d.shaders.AbstractUniform uInst = null, uOrig = null;
            for (var type : ORDER) {
                if (type.visible == 0 || type.translucent) continue;
                boolean pre = prepassed && RbxRender.opaquePrepass(type.type) > 0;
                type.type.setupRenderState();
                var shader = RenderSystem.getShader();
                if (shader == null) { type.type.clearRenderState(); continue; }
                if (pre) RenderSystem.depthMask(false);
                if (shader != cachedShader) { cachedShader = shader; uInst = shader.safeGetUniform("RbxInstanced"); uOrig = shader.safeGetUniform("RbxOrigin"); }
                shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, modelView, projection, window);
                for (int i = 0; i < SAMPLERS.length; i++) shader.setSampler(SAMPLERS[i], RenderSystem.getShaderTexture(i));
                uInst.set(type.tiled ? 3 : 2);
                uOrig.set(0f, 0f, 0f);
                shader.apply();
                int program = shader.getId();
                for (var group : type.groups) {
                    if (group.count == 0) continue;
                    var geometry = group.geometry;
                    bind(geometry, program);
                    GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, instanceBuffer);
                    long base = group.first * (long) STRIDE;
                    for (int i = 0; i < geometry.instance.length; i++) if (geometry.instance[i] >= 0) GL20.glVertexAttribPointer(geometry.instance[i], 4, GL11.GL_FLOAT, false, STRIDE, base + i * 16L);
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, geometry.vertices, group.count);
                }
                shader.clear();
                uInst.set(0);
                if (pre) RenderSystem.depthMask(true);
                type.type.clearRenderState();
            }
        } finally {
            RenderSystem.depthMask(true);
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            VertexBuffer.unbind();
        }
    }

    private static void bind(Geometry geometry, int program) {
        GL30.glBindVertexArray(geometry.vao);
        if (geometry.program == program) return;
        if (geometry.program != -1) for (int i = 0; i < 16; i++) { GL20.glDisableVertexAttribArray(i); MovingParts.divisor(i, 0); }
        geometry.program = program;
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, geometry.vbo);
        pointer(program, "Position", 3, GL11.GL_FLOAT, false, 0L);
        pointer(program, "UV0", 2, GL11.GL_FLOAT, false, 12L);
        pointer(program, "Normal", 3, GL11.GL_BYTE, true, 20L);
        for (int i = 0; i < INSTANCE_ATTRIBUTES.length; i++) {
            int location = GL20.glGetAttribLocation(program, INSTANCE_ATTRIBUTES[i]);
            geometry.instance[i] = location;
            if (location < 0) continue;
            GL20.glEnableVertexAttribArray(location);
            MovingParts.divisor(location, 1);
        }
    }

    private static void pointer(int program, String name, int size, int type, boolean normalized, long offset) {
        int location = GL20.glGetAttribLocation(program, name);
        if (location < 0) return;
        GL20.glEnableVertexAttribArray(location);
        GL20.glVertexAttribPointer(location, size, type, normalized, VERTEX_BYTES, offset);
    }

    private static boolean recolor(PhysicsPartEntity part, Entry entry) {
        if (entry.tint == TINT_UNKNOWN) return false;
        int rgb = NpcClient.partRgb(part);
        if (rgb < 0) return false;
        entry.shown = rgb;
        if (entry.tint == TINT_FIXED) return true;
        float[] d = entry.data;
        d[12] = byteColor((rgb >> 16 & 255) / 255f * entry.tintR);
        d[13] = byteColor((rgb >> 8 & 255) / 255f * entry.tintG);
        d[14] = byteColor((rgb & 255) / 255f * entry.tintB);
        return true;
    }

    public static void changed(int id, String property) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(id) instanceof PhysicsPartEntity part)) return;
        Entry entry = part.clientStatic instanceof Entry fixed ? fixed : part.clientFlow instanceof Entry flow ? flow : null;
        if (entry == null) return;
        boolean color = "Color".equals(property) || "BrickColor".equals(property);
        if (color && recolor(part, entry)) return;
        if (entry.flowing) { if (color) drop(part); return; }
        part.clientMeshChanged = level.getGameTime();
        if (PhysicsPartEntity.staticDemote != null) PhysicsPartEntity.staticDemote.accept(part);
    }

    private static long debugStatAt = System.nanoTime();

    private static String debugStats() {
        long now = System.nanoTime();
        double secs = Math.max(.001, (now - debugStatAt) / 1e9);
        debugStatAt = now;
        String rates = " dynCalls/s=" + (long) (VertexLighting.debugDynCalls / secs) + " dynFloats/s=" + (long) (VertexLighting.debugDynFloats / secs) + " layouts/s=" + (long) (com.roblocraft.luau.env.GuiLayout.debugLayouts / secs) + " worldGuis/s=" + (long) (com.roblocraft.client.ui.GuiWorldRender.debugRenders / secs) + "/" + (long) (com.roblocraft.client.ui.GuiWorldRender.debugShown / secs);
        VertexLighting.debugDynCalls = 0;
        VertexLighting.debugDynFloats = 0;
        com.roblocraft.luau.env.GuiLayout.debugLayouts = 0;
        com.roblocraft.client.ui.GuiWorldRender.debugRenders = 0;
        com.roblocraft.client.ui.GuiWorldRender.debugShown = 0;
        int instanced = 0, section = 0, netown = 0, avatar = 0, unsettled = 0, rejected = 0, notMesh = 0, notPlain = 0, waiting = 0, flowing = 0, unseen = 0, see = 0, plain = 0, shaped = 0, special = 0, loose = 0;
        var renderer = PhysicsPartRenderer.instance();
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (renderer != null && level != null) {
            long time = level.getGameTime();
            for (var part : ClientEntities.parts()) {
                if (part.clientStatic instanceof Entry) instanced++;
                else if (part.clientStatic == StaticParts.UNSEEN) unseen++;
                else if (part.clientStatic != null) section++;
                else if (part.clientFlow != null) flowing++;
                else if (part.netown.owned || part.netown.streamed) netown++;
                else if (part.avatarPart() >= 0) avatar++;
                else if (!StaticParts.settled(part, time)) unsettled++;
                else if (part.clientMeshReject != 0) rejected++;
                else if (!com.roblocraft.luau.client.NpcClient.instancedMesh(part)) {
                    notMesh++;
                    var visual = renderer.instanceVisual(part);
                    if (visual.transparency > 0 || visual.translucent) see++;
                    else if (visual.building) shaped++;
                    else if (com.roblocraft.luau.client.NpcClient.keepDynamic(part)) special++;
                    else if (renderer.staticEligible(part)) plain++;
                    else loose++;
                }
                else if (!renderer.meshEligible(part)) notPlain++;
                else waiting++;
            }
        }
        var why = new StringBuilder(" dyn[");
        for (int i = 0; i < PhysicsPartRenderer.DYN_WHY.length; i++) {
            if (PhysicsPartRenderer.dynCalls[i] != 0) why.append(PhysicsPartRenderer.DYN_WHY[i]).append('=').append((long) (PhysicsPartRenderer.dynCalls[i] / secs)).append('/').append((long) (PhysicsPartRenderer.dynFloats[i] / secs / 1000)).append("k:").append(PhysicsPartRenderer.dynSample[i]).append(' ');
            PhysicsPartRenderer.dynCalls[i] = 0;
            PhysicsPartRenderer.dynFloats[i] = 0;
        }
        rates += why.append(']');
        var masks = new java.util.TreeMap<Integer, Integer>();
        for (var look : ClientParts.LOOKS.values()) masks.merge(look.mask, 1, Integer::sum);
        rates += " masks=" + masks;
        return rates + " instanced=" + instanced + " section=" + section + " netown=" + netown + " avatar=" + avatar + " unsettled=" + unsettled + " rejected=" + rejected + " notMesh=" + notMesh + " notPlain=" + notPlain + " waiting=" + waiting + " flowing=" + flowing + " unseen=" + unseen + " notMesh[see=" + see + " shaped=" + shaped + " special=" + special + " plain=" + plain + " other=" + loose + "]" + " looks=" + ClientParts.LOOKS.size() + " refused=" + refusedDraw + "/" + refusedKind + "/" + refusedCalls + "/" + refusedType + "/" + refusedRoom;
    }

    public static String stats() {
        int types = ORDER.size(), groups = 0;
        for (var type : ORDER) groups += type.groups.size();
        return "meshes=" + entries + " visible=" + visible + " types=" + types + " groups=" + groups + " queue=" + (QUEUE.size() - cursor) + " geometry=" + (PLAIN.size() + TILED.size()) + " geometryMb=" + (geometryBytes >> 20) + debugStats();
    }
}
