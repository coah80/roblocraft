package com.roblocraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.mixin.client.VertexBufferAccess;
import com.roblocraft.parts.PhysicsPartEntity;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;

import org.lwjgl.opengl.GL15;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;

public final class StaticParts {
    public static final boolean ENABLED = !"false".equals(System.getProperty("roblocraft.staticParts"));
    private static final int CELL = 32, SETTLE_TICKS = 20, REBUILD_BUDGET_NANOS = 2_500_000;
    private static final int PENDING_BATCH = 12, PENDING_WAIT = 40, LIGHT_WAIT = 20, REFRESH_TICKS = 1200;
    private static final java.util.List<PhysicsPartEntity> ALL = ClientEntities.parts();
    private static final Long2ObjectOpenHashMap<Section> SECTIONS = new Long2ObjectOpenHashMap<>();
    private static final ArrayList<Section> QUEUE = new ArrayList<>(), VISIBLE = new ArrayList<>();
    private static final IdentityHashMap<RenderType, ArrayList<Batch>> BY_TYPE = new IdentityHashMap<>();
    private static final ByteBuffer ZEROS = ByteBuffer.allocateDirect(1 << 16);
    private static final Source SOURCE = new Source();
    private static boolean building, drawing, drawnThisFrame;
    private static int scanCursor, signature = Integer.MIN_VALUE;
    private static Object level;
    private static long drawnParts, drawnSections, builtParts, builds, buildNanos;
    private static double camX, camY, camZ;
    private static boolean nativeMode;
    private static final boolean NATIVE=!Boolean.getBoolean("roblocraft.parts.noNativeBatches");
    private static final org.joml.Matrix4f NATIVE_VIEW=new org.joml.Matrix4f();
    public static boolean nativeMode(){return nativeMode;}

    private static final class Batch {
        Section section;
        RenderType type;
        VertexBuffer buffer;
        int vertexSize;
        long patchedFirst = -1, patchedCount;
        final ArrayList<long[]> patches = new ArrayList<>();
    }

    private static final class Slot {
        Section section;
        int[] ranges;
        int light;
    }

    private static final class Section {
        long key;
        double ox, oy, oz;
        AABB bounds, cullBounds;
        float maxSize;
        final ArrayList<PhysicsPartEntity> members = new ArrayList<>(), pending = new ArrayList<>();
        Batch[] batches = new Batch[0];
        long builtAt = Long.MIN_VALUE, pendingAt = -1;
        int dead;
        boolean queued, lightStale;
    }

    public static boolean building() { return building; }

    static void capturing(boolean on) { building = on; }

    static boolean deferred() { return deferredMode; }

    static boolean meshMode() { return drawing && !nativeMode && com.roblocraft.luau.client.VisualLighting.placeMaterials() && MovingParts.instancing(); }

    public static boolean drawing() { return drawing && (!deferredMode || !com.roblocraft.client.avatar.VertexLighting.shadowPass()); }

    public static int partsDrawn() { return (int) drawnParts; }

    public static void initialize() {
        if (!ENABLED) return;
        PhysicsPartEntity.staticDemote = StaticParts::demote;
        MeshInstances.initialize();
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof PhysicsPartEntity part) demote(part);
        });
        ClientTickEvents.END_CLIENT_TICK.register(StaticParts::tick);
        WorldRenderEvents.START.register(context -> frameStart());
        WorldRenderEvents.AFTER_ENTITIES.register(StaticParts::afterEntities);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearAll());
    }

    static final Object UNSEEN = new Object();

    private static boolean unseen(PhysicsPartEntity part) {
        if (part.bodyOwner() != null || ClientParts.of(part) != null || part.isPassenger() || !part.getPassengers().isEmpty()) return false;
        if (com.roblocraft.luau.client.NpcClient.meshMissing(part)) return true;
        return part.transparency() >= .99f && !part.forceField() && !part.isCustomNameVisible() && (!part.hasBuildingVisuals() || !part.buildingView().contains("Textures"));
    }

    public static void demote(PhysicsPartEntity part) {
        MeshInstances.drop(part);
        if (part.clientStatic == UNSEEN) { part.clientStatic = null; ClientEntities.staticChanged(); return; }
        if (part.clientStatic instanceof MeshInstances.Entry entry) {
            part.clientStatic = null; ClientEntities.staticChanged();
            MeshInstances.remove(entry);
            return;
        }
        if (!(part.clientStatic instanceof Slot slot)) return;
        part.clientStatic = null; ClientEntities.staticChanged();
        var section = slot.section;
        if (section == null) return;
        var batches = section.batches;
        int[] ranges = slot.ranges;
        for (int i = 0; i + 2 < ranges.length; i += 3) {
            if (ranges[i] >= batches.length) continue;
            batches[ranges[i]].patches.add(new long[]{ranges[i + 1], ranges[i + 2]});
        }
        section.dead++;
        if (!section.members.isEmpty() && section.dead * 3 > section.members.size() + 1) enqueue(section);
    }

    private static void enqueue(Section section) {
        if (!section.queued) { section.queued = true; QUEUE.add(section); }
    }

    private static void clearAll() {
        for (var section : SECTIONS.values()) closeBatches(section);
        SECTIONS.clear();
        BY_TYPE.clear();
        USED_TYPES.clear();
        QUEUE.clear();
        VISIBLE.clear();
        MeshInstances.clear();
        for (var part : ALL) { part.clientStatic = null; part.clientFlow = null; }
        ClientEntities.staticChanged();
        drawing = false;
    }

    private static void closeBatches(Section section) {
        for (var batch : section.batches) if (batch != null && batch.buffer != null) batch.buffer.close();
        section.batches = new Batch[0];
    }

    private static boolean deferredMode;

    private static RbxRender.Mode worldMode() {
        if (!RbxRender.ready()) return RbxRender.Mode.LEGACY;
        if (com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()) return RbxRender.packNative() ? RbxRender.Mode.NATIVE : RbxRender.Mode.DEFERRED;
        return RbxRender.Mode.INLINE;
    }

    private static boolean modeOk(RbxRender.Mode mode) {
        return mode == RbxRender.Mode.INLINE || mode == RbxRender.Mode.DEFERRED || mode == RbxRender.Mode.NATIVE&&NATIVE&&NativePartContext.available();
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null) return;
        if (level != mc.level) {
            level = mc.level;
            clearAll();
        }
        if (!drawing) return;
        long time = mc.level.getGameTime();
        int total = ALL.size();
        if (total == 0) return;
        int slice = Math.min(total, Math.max(128, total / 32));
        var renderer = PhysicsPartRenderer.instance();
        if (renderer == null) return;
        for (int n = 0; n < slice; n++) {
            if (scanCursor >= ALL.size()) scanCursor = 0;
            var part = ALL.get(scanCursor++);
            if (part.isRemoved()) continue;
            if (part.clientStatic instanceof MeshInstances.Entry entry) {
                if (!MeshInstances.verify(part, entry, renderer, time)) demote(part);
                continue;
            }
            if (part.clientStatic instanceof Slot slot) {
                if (com.roblocraft.luau.client.NpcClient.keepDynamic(part)) { demote(part); continue; }
                if (!com.roblocraft.luau.client.VisualLighting.placeMaterials()) {
                    if (slot.section != null && time - slot.section.builtAt > REFRESH_TICKS + (slot.section.key & 511) && !slot.section.queued) enqueue(slot.section);
                    else if (slot.section != null && renderer.rawLight(part) != slot.light) {
                        slot.section.lightStale = true;
                        if (time - slot.section.builtAt >= LIGHT_WAIT) enqueue(slot.section);
                    }
                }
                continue;
            }
            if (part.clientStatic == UNSEEN) { if (!unseen(part)) demote(part); continue; }
            if (settled(part, time) && unseen(part)) { MeshInstances.drop(part); part.clientStatic = UNSEEN; ClientEntities.staticChanged(); continue; }
            if (MeshInstances.offer(part, time, renderer)) continue;
            if (!candidate(part, time)) continue;
            var section = section(part);
            if (!section.pending.contains(part)) {
                if (section.pending.isEmpty()) section.pendingAt = time;
                section.pending.add(part);
            }
            if (section.pending.size() >= PENDING_BATCH || (section.pendingAt >= 0 && time - section.pendingAt >= PENDING_WAIT)) enqueue(section);
        }
        for (var section : SECTIONS.values()) {
            if (!section.pending.isEmpty() && section.pendingAt >= 0 && time - section.pendingAt >= PENDING_WAIT) enqueue(section);
        }
    }

    private static boolean candidate(PhysicsPartEntity part, long time) {
        if (part.netown.owned || part.netown.streamed) return false;
        if (part.avatarPart() >= 0) return false;
        var renderer = PhysicsPartRenderer.instance();
        if (renderer == null || !renderer.staticEligible(part)) return false;
        return settled(part, time);
    }

    static boolean settled(PhysicsPartEntity part, long time) {
        if (part.body != null && !part.sleeping() && !part.anchored) return false;
        if (part.sleeping() || part.anchored) {
            long since = part.clientPoseTime();
            if (since < 0) return part.tickCount > SETTLE_TICKS;
            if (time - since < SETTLE_TICKS) return false;
            return true;
        }
        return false;
    }

    private static Section section(PhysicsPartEntity part) {
        int cell=nativeMode?32:CELL;
        int cx = Math.floorDiv((int) Math.floor(part.getX()), cell), cy = Math.floorDiv((int) Math.floor(part.getY()), cell), cz = Math.floorDiv((int) Math.floor(part.getZ()), cell);
        long key = net.minecraft.core.BlockPos.asLong(cx, cy, cz);
        var section = SECTIONS.get(key);
        if (section == null) {
            section = new Section();
            section.key = key;
            section.ox = cx * (double) cell;
            section.oy = cy * (double) cell;
            section.oz = cz * (double) cell;
            SECTIONS.put(key, section);
        }
        return section;
    }

    private static void frameStart() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var mode = worldMode();
        boolean inWorld = modeOk(mode);
        deferredMode = mode == RbxRender.Mode.DEFERRED;
        nativeMode=mode==RbxRender.Mode.NATIVE&&NATIVE&&NativePartContext.available();
        int sig = mode.ordinal() | (com.roblocraft.client.avatar.AvatarConfig.blendedLighting ? 16 : 0) | (com.roblocraft.client.avatar.VertexLighting.cullBack ? 32 : 0) | RbxRender.generation << 8 | (PartMaterials.version() & 255) << 24;
        if (sig != signature) {
            signature = sig;
            clearAll();
        }
        if (drawing != inWorld && !inWorld) clearAll();
        drawing = inWorld;
        drawnThisFrame = false;
    }

    private static void process(Minecraft mc) {
        if (!drawing || QUEUE.isEmpty()) return;
        var renderer = PhysicsPartRenderer.instance();
        if (renderer == null) return;
        long start = System.nanoTime();
        com.roblocraft.client.lighting.SunShade.unlimited = true;
        try {
            int done = 0;
            while (!QUEUE.isEmpty() && System.nanoTime() - start < REBUILD_BUDGET_NANOS) {
                var section = pick();
                if (section == null) break;
                section.queued = false;
                rebuild(renderer, section, mc.level.getGameTime());
                done++;
            }
        } finally {
            com.roblocraft.client.lighting.SunShade.unlimited = false;
        }
        buildNanos += System.nanoTime() - start;
    }

    private static Section pick() {
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < QUEUE.size(); i++) {
            var s = QUEUE.get(i);
            double dx = s.ox + CELL / 2.0 - cam.x, dy = s.oy + CELL / 2.0 - cam.y, dz = s.oz + CELL / 2.0 - cam.z;
            double d = dx * dx + dy * dy + dz * dz - s.pending.size() * 64.0;
            if (d < bestDistance) { bestDistance = d; best = i; }
        }
        return best < 0 ? null : QUEUE.remove(best);
    }

    private static final class Build implements VertexConsumer {
        final RenderType type;
        final ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 16);
        final BufferBuilder builder;
        int vertices, partMark = -1, partStart;
        Build(RenderType type) { this.type = type; builder = new BufferBuilder(bytes, type.mode(), type.format()); }
        public VertexConsumer addVertex(float x, float y, float z) { vertices++; builder.addVertex(x, y, z); return this; }
        public VertexConsumer setColor(int r, int g, int b, int a) { builder.setColor(r, g, b, a); return this; }
        public VertexConsumer setUv(float u, float v) { builder.setUv(u, v); return this; }
        public VertexConsumer setUv1(int u, int v) { builder.setUv1(u, v); return this; }
        public VertexConsumer setUv2(int u, int v) { builder.setUv2(u, v); return this; }
        public VertexConsumer setNormal(float x, float y, float z) { builder.setNormal(x, y, z); return this; }
    }

    private static final class Source implements MultiBufferSource {
        final IdentityHashMap<RenderType, Build> builds = new IdentityHashMap<>();
        final ArrayList<Build> order = new ArrayList<>();
        int part;
        boolean rejected;
        @Override public VertexConsumer getBuffer(RenderType type) {
            if (type.sortOnUpload()) rejected = true;
            var build = builds.get(type);
            if (build == null) { build = new Build(type); builds.put(type, build); order.add(build); }
            if (build.partMark != part) { build.partMark = part; build.partStart = build.vertices; }
            return build;
        }
        void reset() {
            for (var build : order) { try { build.bytes.close(); } catch (RuntimeException ignored) { } }
            builds.clear();
            order.clear();
            part = 0;
            rejected = false;
        }
    }

    private static void rebuild(PhysicsPartRenderer renderer, Section section, long time) {
        var candidates = new ArrayList<PhysicsPartEntity>(section.members.size() + section.pending.size());
        var chosen = java.util.Collections.newSetFromMap(new IdentityHashMap<PhysicsPartEntity, Boolean>());
        for (var part : section.members) if (part.clientStatic instanceof Slot slot && slot.section == section && !part.isRemoved() && candidate(part, time) && chosen.add(part)) candidates.add(part);
        for (var part : section.pending) if (!part.isRemoved() && !(part.clientStatic instanceof Slot) && candidate(part, time) && chosen.add(part)) candidates.add(part);
        section.pending.clear();
        section.pendingAt = -1;
        for (var part : section.members) if (part.clientStatic instanceof Slot slot && slot.section == section && !chosen.contains(part)) demoteSilently(part);
        closeBatches(section);
        section.members.clear();
        section.dead = 0;
        section.lightStale = false;
        section.builtAt = time;
        if (candidates.isEmpty()) { SECTIONS.remove(section.key); return; }
        building = true;
        if(nativeMode)NativePartContext.begin();
        var source = SOURCE;
        source.reset();
        ArrayList<int[]> rangesByPart = new ArrayList<>(candidates.size());
        ArrayList<PhysicsPartEntity> accepted = new ArrayList<>(candidates.size());
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        float maxSize = 0;
        try {
            for (var part : candidates) {
                source.part++;
                source.rejected = false;
                boolean ok;
                try { ok = renderer.buildStatic(part, source, section.ox, section.oy, section.oz); } catch (RuntimeException error) { ok = true; }
                if (!ok) continue;
                accepted.add(part);
                var box = part.getBoundingBox();
                minX = Math.min(minX, box.minX); minY = Math.min(minY, box.minY); minZ = Math.min(minZ, box.minZ);
                maxX = Math.max(maxX, box.maxX); maxY = Math.max(maxY, box.maxY); maxZ = Math.max(maxZ, box.maxZ);
                maxSize = Math.max(maxSize, (float) ((box.maxX - box.minX + box.maxY - box.minY + box.maxZ - box.minZ) / 3));
                int[] ranges = new int[source.order.size() * 3];
                int used = 0;
                for (int i = 0; i < source.order.size(); i++) {
                    var build = source.order.get(i);
                    if (build.partMark != source.part) continue;
                    ranges[used++] = i;
                    ranges[used++] = build.partStart;
                    ranges[used++] = build.vertices - build.partStart;
                }
                rangesByPart.add(java.util.Arrays.copyOf(ranges, used));
            }
        } finally {
            building = false;
            if(nativeMode)NativePartContext.end();
        }
        var batches = new ArrayList<Batch>();
        var remap = new int[source.order.size()];
        for (int i = 0; i < source.order.size(); i++) {
            var build = source.order.get(i);
            remap[i] = -1;
            if (build.vertices == 0) continue;
            MeshData mesh;
            try { mesh = build.builder.build(); } catch (RuntimeException error) { mesh = null; }
            if (mesh == null) continue;
            var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(mesh);
            VertexBuffer.unbind();
            var batch = new Batch();
            batch.section = section;
            batch.type = build.type;
            batch.buffer = buffer;
            batch.vertexSize = buffer.getFormat().getVertexSize();
            remap[i] = batches.size();
            batches.add(batch);
        }
        source.reset();
        section.batches = batches.toArray(new Batch[0]);
        for (int n = 0; n < accepted.size(); n++) {
            var part = accepted.get(n);
            var original = rangesByPart.get(n);
            var slot = new Slot();
            slot.section = section;
            slot.light = renderer.rawLight(part);
            int[] mapped = new int[original.length];
            int used = 0;
            for (int i = 0; i + 2 < original.length; i += 3) {
                int batch = remap[original[i]];
                if (batch < 0) continue;
                mapped[used++] = batch;
                mapped[used++] = original[i + 1];
                mapped[used++] = original[i + 2];
            }
            slot.ranges = java.util.Arrays.copyOf(mapped, used);
            part.clientStatic = slot; ClientEntities.staticChanged();
            section.members.add(part);
        }
        section.bounds = accepted.isEmpty() ? null : new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        section.cullBounds = section.bounds == null ? null : section.bounds.inflate(.5);
        section.maxSize = maxSize;
        builtParts += accepted.size();
        builds++;
        if (accepted.isEmpty()) { closeBatches(section); SECTIONS.remove(section.key); }
    }

    private static void demoteSilently(PhysicsPartEntity part) {
        part.clientStatic = null; ClientEntities.staticChanged();
    }

    private static void afterEntities(WorldRenderContext context) {
        if (!drawing || SECTIONS.isEmpty()) { VISIBLE.clear(); return; }
        if (com.roblocraft.client.avatar.VertexLighting.shadowPass()) return;
        process(Minecraft.getInstance());
        var camera = context.camera().getPosition();
        camX = camera.x;
        camY = camera.y;
        camZ = camera.z;
        var frustum = context.frustum();
        double scale = Minecraft.getInstance().options.entityDistanceScaling().get();
        VISIBLE.clear();
        for (var section : SECTIONS.values()) {
            if (section.bounds == null || section.batches.length == 0) continue;
            double reach = 64.0 * Math.max(.5, section.maxSize) * scale;
            var b = section.bounds;
            double dx = Math.max(Math.max(b.minX - camX, camX - b.maxX), 0), dy = Math.max(Math.max(b.minY - camY, camY - b.maxY), 0), dz = Math.max(Math.max(b.minZ - camZ, camZ - b.maxZ), 0);
            if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
            if (frustum != null && !frustum.isVisible(section.cullBounds)) continue;
            VISIBLE.add(section);
        }
        if (!deferredMode) draw();
    }

    public static void drawDeferred() {
        if (deferredMode && drawing) draw();
    }

    public static boolean pendingDeferred() {
        return deferredMode && drawing && !drawnThisFrame && !VISIBLE.isEmpty();
    }

    private static final ArrayList<RenderType> USED_TYPES = new ArrayList<>();

    private static void draw() {
        if (drawnThisFrame || VISIBLE.isEmpty()) return;
        drawnThisFrame = true;
        long benchStart=nativeMode?PartsBench.renderBegin():0;
        USED_TYPES.clear();
        long parts = 0;
        for (var section : VISIBLE) {
            parts += section.members.size() - section.dead;
            for (var batch : section.batches) {
                if (!batch.patches.isEmpty()) patch(batch);
                var list = BY_TYPE.get(batch.type);
                if (list == null) { list = new ArrayList<>(); BY_TYPE.put(batch.type, list); }
                if (list.isEmpty()) USED_TYPES.add(batch.type);
                list.add(batch);
            }
        }
        drawnParts = parts;
        drawnSections = VISIBLE.size();
        var modelView = RenderSystem.getModelViewMatrix();
        var projection = RenderSystem.getProjectionMatrix();
        if(nativeMode)NativePartContext.begin();
        try{
        for (int ti = 0, tn = USED_TYPES.size(); ti < tn; ti++) {
            var type = USED_TYPES.get(ti);
            var list = BY_TYPE.get(type);
            type.setupRenderState();
            var shader = RenderSystem.getShader();
            if (shader == null) { list.clear(); type.clearRenderState(); continue; }
            var origin = shader.safeGetUniform("RbxOrigin");
            for (int bi = 0, bn = list.size(); bi < bn; bi++) {
                var batch = list.get(bi);
                var section = batch.section;
                origin.set((float) (section.ox - camX), (float) (section.oy - camY), (float) (section.oz - camZ));
                batch.buffer.bind();
                if(nativeMode){NATIVE_VIEW.set(modelView).translate((float)(section.ox-camX),(float)(section.oy-camY),(float)(section.oz-camZ));batch.buffer.drawWithShader(NATIVE_VIEW,projection,shader);}
                else batch.buffer.drawWithShader(modelView, projection, shader);
            }
            list.clear();
            origin.set(0f, 0f, 0f);
            VertexBuffer.unbind();
            type.clearRenderState();
        }
        }finally{
            for (int ti = 0, tn = USED_TYPES.size(); ti < tn; ti++) BY_TYPE.get(USED_TYPES.get(ti)).clear();
            USED_TYPES.clear();
            if(nativeMode)NativePartContext.end();
            PartsBench.renderEnd(benchStart,0);
        }
    }

    public static void drawNativeShadow(){
        if(!nativeMode||!drawing||SECTIONS.isEmpty())return;
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();camX=camera.x;camY=camera.y;camZ=camera.z;
        VISIBLE.clear();for(var section:SECTIONS.values())if(section.bounds!=null&&section.batches.length>0)VISIBLE.add(section);
        drawnThisFrame=false;draw();drawnThisFrame=false;
    }

    private static void patch(Batch batch) {
        if (batch.buffer == null || ((VertexBufferAccess) batch.buffer).roblocraft$vertexBufferId() < 0) { batch.patches.clear(); return; }
        int id = ((VertexBufferAccess) batch.buffer).roblocraft$vertexBufferId();
        com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, id);
        for (var range : batch.patches) {
            long offset = range[0] * batch.vertexSize, length = range[1] * batch.vertexSize;
            while (length > 0) {
                int chunk = (int) Math.min(length, ZEROS.capacity());
                ZEROS.clear();
                ZEROS.limit(chunk);
                GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, offset, ZEROS);
                offset += chunk;
                length -= chunk;
            }
        }
        batch.patches.clear();
        com.mojang.blaze3d.platform.GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    public static String stats() {
        return MeshInstances.stats() + " drawing=" + drawing + " deferred=" + deferredMode + " registry=" + ALL.size() + " others=" + ClientEntities.others().size() + " sections=" + SECTIONS.size() + " visible=" + VISIBLE.size() + " parts=" + drawnParts + " built=" + builtParts + " builds=" + builds + " buildMs=" + buildNanos / 1_000_000;
    }
}
